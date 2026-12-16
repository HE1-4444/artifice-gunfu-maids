package com.yumi.artificegunfumaids.deadeye;

import com.yumi.artificegunfumaids.deadeye.client.DeadEyeClientState;
import io.redspace.irons_artifice.entity.Bullet;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 死神之眼「实弹悬停发射」管理器：
 * - 开启死神之眼后，每次开火都会真正在枪口前方先射出 Bullet 实体并悬停定格在半空中；
 * - 等玩家松开瞄准（或技能时间结束）那一刻，再把所有悬停中的实弹按原高速矢量瞬间一并激发，
 *   避免慢动作期间逐发推进与后坐力堆积导致的连射扩散/打偏问题。
 */
public final class SuspendedBulletManager {
    private static final double HOVER_DISTANCE = 1.15;
    private static final double MIN_HOVER_DISTANCE = 0.25;
    private static final long MAX_SUSPEND_SAFETY_TICKS = 240L;

    private static final DustParticleOptions CORE_SPARK =
            new DustParticleOptions(new Vector3f(1.0f, 0.78f, 0.22f), 0.72f);
    private static final DustParticleOptions TRAIL_SPARK =
            new DustParticleOptions(new Vector3f(0.95f, 0.18f, 0.16f), 0.45f);

    private static final ThreadLocal<UUID> CAPTURING_SHOOTER = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> COIN_SPAWNED_THIS_SHOT = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final Map<UUID, SuspendedEntry> ENTRIES = new ConcurrentHashMap<>();
    private static final Map<UUID, List<UUID>> SHOOTER_BULLETS = new ConcurrentHashMap<>();
    /** 标记已由死神之眼齐发释放的实弹 UUID，供 BulletMixin 命中时绕过原版受击无敌帧 */
    private static final Set<UUID> DEAD_EYE_RELEASED_BULLETS = ConcurrentHashMap.newKeySet();

    public record SuspendedEntry(
            UUID shooterId,
            UUID bulletId,
            int bulletEntityId,
            Vec3 anchorPos,
            Vec3 storedVelocity,
            float storedYRot,
            float storedXRot,
            long expireGameTime
    ) {}

    private SuspendedBulletManager() {
    }

    public static void beginCapture(ServerPlayer shooter) {
        if (shooter != null) {
            CAPTURING_SHOOTER.set(shooter.getUUID());
            COIN_SPAWNED_THIS_SHOT.set(Boolean.FALSE);
        }
    }

    public static void endCapture() {
        CAPTURING_SHOOTER.remove();
        COIN_SPAWNED_THIS_SHOT.remove();
    }

    public static boolean isCapturingFor(@Nullable Entity owner) {
        UUID capturing = CAPTURING_SHOOTER.get();
        return capturing != null && owner != null && capturing.equals(owner.getUUID());
    }

    /**
     * 在 Bullet 加入世界瞬间将其悬停到枪口前方，保存原本高速矢量并通知 DeadEyeManager 刷新计数。
     */
    public static void suspendBullet(ServerLevel level, ServerPlayer shooter, Bullet bullet) {
        if (level == null || shooter == null || bullet == null || bullet.isRemoved()) {
            return;
        }
        Vec3 storedVel = bullet.getDeltaMovement();
        if (storedVel.lengthSqr() < 1.0e-5) {
            Vec3 look = shooter.getLookAngle();
            storedVel = (look.lengthSqr() > 1.0e-5 ? look.normalize() : new Vec3(0.0, 0.0, 1.0)).scale(Bullet.BASE_SPEED);
        }

        Vec3 dir = storedVel.normalize();
        Vec3 origin = bullet.position();
        Vec3 desired = origin.add(dir.scale(HOVER_DISTANCE));

        HitResult blockHit = level.clip(new ClipContext(
                origin,
                desired,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                CollisionContext.empty()
        ));
        Vec3 clipEnd = blockHit.getType() != HitResult.Type.MISS ? blockHit.getLocation() : desired;

        AABB search = new AABB(origin, clipEnd).inflate(0.35);
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                level,
                bullet,
                origin,
                clipEnd,
                search,
                ent -> ent != shooter && ent instanceof LivingEntity living && living.isAlive()
        );
        if (entityHit != null && origin.distanceToSqr(entityHit.getLocation()) < origin.distanceToSqr(clipEnd)) {
            clipEnd = entityHit.getLocation();
        }

        double allowedDist = origin.distanceTo(clipEnd) - 0.15;
        Vec3 anchorPos;
        if (allowedDist <= 0.05) {
            anchorPos = origin.add(dir.scale(Math.min(MIN_HOVER_DISTANCE, Math.max(0.05, origin.distanceTo(clipEnd) * 0.5))));
        } else {
            double step = Math.max(MIN_HOVER_DISTANCE, Math.min(HOVER_DISTANCE, allowedDist));
            anchorPos = origin.add(dir.scale(Math.min(step, origin.distanceTo(clipEnd))));
        }

        float yRot = bullet.getYRot();
        float xRot = bullet.getXRot();

        bullet.setPos(anchorPos);
        bullet.setOldPosAndRot();
        bullet.setDeltaMovement(Vec3.ZERO);
        bullet.setNoGravity(true);
        bullet.hurtMarked = true;

        UUID bulletUuid = bullet.getUUID();
        SuspendedEntry entry = new SuspendedEntry(
                shooter.getUUID(),
                bulletUuid,
                bullet.getId(),
                anchorPos,
                storedVel,
                yRot,
                xRot,
                level.getGameTime() + MAX_SUSPEND_SAFETY_TICKS
        );
        ENTRIES.put(bulletUuid, entry);
        SHOOTER_BULLETS.compute(shooter.getUUID(), (k, list) -> {
            List<UUID> target = list != null ? list : new ArrayList<>();
            target.add(bulletUuid);
            return target;
        });

        // 霰弹等一次射出多发弹丸时，同一次开火只判定生成一次魂火硬币
        if (!COIN_SPAWNED_THIS_SHOT.get()) {
            COIN_SPAWNED_THIS_SHOT.set(Boolean.TRUE);
            DeadEyeManager.tryTriggerDeadEyeSoulCoin(shooter, bullet, origin, dir);
        }
    }

    public static boolean isSuspended(@Nullable Bullet bullet) {
        if (bullet == null) {
            return false;
        }
        if (!bullet.level().isClientSide()) {
            return ENTRIES.containsKey(bullet.getUUID());
        }
        return DeadEyeClientBridge.isBulletSuspendedClient(bullet);
    }

    /**
     * 每 tick 固定悬停子弹位置并绘制枪口前方的发光凝滞尾迹，超时则自动兜底放飞。
     */
    public static void tickSuspendedBullet(Bullet bullet) {
        if (bullet.level().isClientSide()) {
            bullet.setDeltaMovement(Vec3.ZERO);
            return;
        }
        if (!(bullet.level() instanceof ServerLevel level)) {
            return;
        }
        SuspendedEntry entry = ENTRIES.get(bullet.getUUID());
        if (entry == null) {
            return;
        }
        if (level.getGameTime() >= entry.expireGameTime()) {
            releaseSingleEntry(level, entry, true);
            return;
        }

        bullet.setPos(entry.anchorPos());
        bullet.setYRot(entry.storedYRot());
        bullet.setXRot(entry.storedXRot());
        bullet.setOldPosAndRot();
        bullet.setDeltaMovement(Vec3.ZERO);

        if ((level.getGameTime() + Math.abs(entry.bulletEntityId())) % 2L == 0L) {
            Vec3 dir = entry.storedVelocity().normalize();
            Vec3 p = entry.anchorPos();
            level.sendParticles(CORE_SPARK, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
            Vec3 tail = p.subtract(dir.scale(0.22));
            Vec3 nose = p.add(dir.scale(0.22));
            level.sendParticles(TRAIL_SPARK, tail.x, tail.y, tail.z, 1, 0.0, 0.0, 0.0, 0.0);
            level.sendParticles(TRAIL_SPARK, nose.x, nose.y, nose.z, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    /**
     * 死神之眼结束：同时放飞该名玩家全部悬停子弹，恢复原始高速弹道并立刻结算第一 tick 飞行。
     */
    public static int releaseAllFor(@Nullable ServerLevel level, UUID shooterId) {
        if (shooterId == null) {
            return 0;
        }
        List<UUID> bulletIds = SHOOTER_BULLETS.remove(shooterId);
        if (bulletIds == null || bulletIds.isEmpty()) {
            return 0;
        }
        int released = 0;
        for (UUID bulletId : bulletIds) {
            SuspendedEntry entry = ENTRIES.remove(bulletId);
            if (entry != null && level != null) {
                if (releaseSingleEntry(level, entry, false)) {
                    released++;
                }
            }
        }
        return released;
    }

    private static boolean releaseSingleEntry(ServerLevel level, SuspendedEntry entry, boolean removeFromShooterList) {
        ENTRIES.remove(entry.bulletId());
        if (removeFromShooterList) {
            SHOOTER_BULLETS.computeIfPresent(entry.shooterId(), (k, list) -> {
                list.remove(entry.bulletId());
                return list.isEmpty() ? null : list;
            });
        }
        Entity ent = level.getEntity(entry.bulletId());
        if (!(ent instanceof Bullet bullet) || !bullet.isAlive() || bullet.isRemoved()) {
            return false;
        }
        bullet.setNoGravity(false);
        bullet.setPos(entry.anchorPos());
        bullet.setYRot(entry.storedYRot());
        bullet.setXRot(entry.storedXRot());
        bullet.setOldPosAndRot();
        bullet.setDeltaMovement(entry.storedVelocity());
        // 跳过前 5 tick 右手偏置补偿，直接从悬停位置沿准确射线起飞
        bullet.tickCount = Math.max(bullet.tickCount, Bullet.TRAIL_COMPENSATION_TICKS);
        bullet.hurtMarked = true;
        if (DEAD_EYE_RELEASED_BULLETS.size() > 512) {
            DEAD_EYE_RELEASED_BULLETS.clear();
        }
        DEAD_EYE_RELEASED_BULLETS.add(bullet.getUUID());
        bullet.tick();
        return true;
    }

    public static boolean isDeadEyeReleasedBullet(@Nullable Entity bullet) {
        return bullet != null && DEAD_EYE_RELEASED_BULLETS.contains(bullet.getUUID());
    }

    public static void cleanupReleasedBullet(@Nullable UUID bulletId) {
        if (bulletId != null) {
            DEAD_EYE_RELEASED_BULLETS.remove(bulletId);
        }
    }

    public static int getSuspendedCount(UUID shooterId) {
        List<UUID> list = SHOOTER_BULLETS.get(shooterId);
        return list == null ? 0 : list.size();
    }

    public static List<Integer> getSuspendedEntityIds(UUID shooterId) {
        List<UUID> list = SHOOTER_BULLETS.get(shooterId);
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        List<Integer> ids = new ArrayList<>(list.size());
        for (UUID id : list) {
            SuspendedEntry entry = ENTRIES.get(id);
            if (entry != null) {
                ids.add(entry.bulletEntityId());
            }
        }
        return ids;
    }
}
