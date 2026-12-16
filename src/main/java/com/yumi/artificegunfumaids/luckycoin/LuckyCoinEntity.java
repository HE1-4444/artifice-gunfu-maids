package com.yumi.artificegunfumaids.luckycoin;

import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.deadeye.DeadEyeClientBridge;
import com.yumi.artificegunfumaids.deadeye.DeadEyeManager;
import com.yumi.artificegunfumaids.registry.ModEntities;
import io.redspace.irons_artifice.utils.Utils;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 「幸运硬币」抛射实体：
 * 1. 基础重力为原版魂火硬币（0.01）的 1.5 倍（默认 0.015，可配置），下落节奏更干脆凌厉；
 * 2. 被子弹击中后触发 200% 伤害且 100% 无视护甲的精准追踪弹射，并给予射手幸运效果；
 * 3. 与死神之眼深度联动：激活期间在飞出 6 tick 后自动悬停半空并金色高亮，解除死神之眼后恢复重力下落。
 */
public class LuckyCoinEntity extends Entity {
    public static final int ARMING_TICKS = 2;
    public static final int LIFETIME_TICKS = 10 * 20;
    public static final int DEAD_EYE_HOVER_DRIFT_TICKS = 6;
    private static final double BASE_SOULFIRE_GRAVITY = 0.01;
    private static final double HOVER_COVERAGE_RADIUS = 48.0;

    @Nullable
    private UUID ownerUuid;
    private boolean triggered;
    @Nullable
    private Vec3 hoverAnchorPos;
    @Nullable
    private Vec3 hoverStoredVelocity;

    public LuckyCoinEntity(EntityType<? extends LuckyCoinEntity> type, Level level) {
        super(type, level);
        this.setInvulnerable(true);
    }

    /**
     * 由玩家按快捷键抛出一枚幸运硬币。
     */
    public static LuckyCoinEntity launchFromPlayer(ServerLevel level, ServerPlayer player, boolean fromOffhand) {
        return launchFromLiving(level, player, fromOffhand, null);
    }

    /**
     * 由任意持枪生物（玩家或车万女仆）抛出一枚幸运硬币：
     * - 继承部分水平/向上惯性，确保奔跑或跳跃抛币时硬币依然稳定划过准星前方便于补射；
     * - fromOffhand=true/false 时按对应手臂方向微偏移 0.12 格，双持连抛两枚不会重叠挡视线；
     * - aimOverride 非空时（如女仆朝敌人方向抛币）沿指定方向抛出并采用更便于 AI 补射的柔和抛物线。
     */
    public static LuckyCoinEntity launchFromLiving(
            ServerLevel level,
            LivingEntity thrower,
            boolean fromOffhand,
            @Nullable Vec3 aimOverride
    ) {
        LuckyCoinEntity coin = new LuckyCoinEntity(ModEntities.LUCKY_COIN.get(), level);
        coin.ownerUuid = thrower.getUUID();

        Vec3 rawLook = (aimOverride != null && aimOverride.lengthSqr() > 1.0E-6)
                ? aimOverride
                : thrower.getLookAngle();
        Vec3 look = rawLook.lengthSqr() > 1.0E-6 ? rawLook.normalize() : new Vec3(0.0, 0.0, 1.0);
        Vec3 right = look.cross(new Vec3(0.0, 1.0, 0.0));
        if (right.lengthSqr() > 1.0E-6) {
            right = right.normalize();
        } else {
            right = Vec3.ZERO;
        }
        // 主手为右手时：主手抛略偏右(+1)、副手抛略偏左(-1)；左手主手时自动镜像
        boolean isRightSide = (thrower.getMainArm() == HumanoidArm.RIGHT) != fromOffhand;
        double sideSign = isRightSide ? 1.0 : -1.0;

        Vec3 spawnPos = thrower.getEyePosition()
                .add(look.scale(0.55))
                .add(right.scale(0.12 * sideSign))
                .add(0.0, -0.08, 0.0);
        coin.setPos(spawnPos);

        boolean isPlayer = thrower instanceof ServerPlayer;
        double forwardSpeed = isPlayer ? 0.62 : 0.46;
        double upSpeed = isPlayer ? 0.36 : 0.32;
        Vec3 throwerVel = thrower.getDeltaMovement();
        Vec3 velocity = look.scale(forwardSpeed)
                .add(right.scale(0.025 * sideSign))
                .add(0.0, upSpeed, 0.0)
                .add(throwerVel.x * 0.65, Math.max(0.0, throwerVel.y * 0.4), throwerVel.z * 0.65);
        coin.setDeltaMovement(velocity);
        coin.hurtMarked = true;

        level.addFreshEntity(coin);
        level.playSound(
                null,
                thrower.getX(),
                thrower.getEyeY(),
                thrower.getZ(),
                SoundEvents.EXPERIENCE_ORB_PICKUP,
                SoundSource.PLAYERS,
                0.65F,
                1.65F
        );
        level.playSound(
                null,
                thrower.getX(),
                thrower.getEyeY(),
                thrower.getZ(),
                SoundEvents.CHAIN_HIT,
                SoundSource.PLAYERS,
                0.45F,
                1.8F
        );

        // 若抛出时玩家正处于死神之眼激活态，立即加入死神之眼硬币高亮列表
        if (thrower instanceof ServerPlayer sp && DeadEyeManager.isPlayerActiveDeadEye(sp)) {
            DeadEyeManager.addMarkedCoin(sp, coin.getId());
        }
        return coin;
    }

    @Nullable
    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public boolean consumeIfNotTriggered() {
        if (this.triggered || this.isRemoved()) {
            return false;
        }
        this.triggered = true;
        return true;
    }

    public boolean isTriggered() {
        return triggered;
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide()) {
            if (shouldHoverInDeadEye()) {
                tickHoveringServer();
                return;
            } else if (this.hoverAnchorPos != null) {
                releaseHoverServer();
            }
        } else if (DeadEyeClientBridge.isAnyDeadEyeActiveClient()
                && this.tickCount >= DEAD_EYE_HOVER_DRIFT_TICKS
                && this.getDeltaMovement().lengthSqr() < 1.0e-4) {
            this.setInvulnerable(false);
            this.setOldPosAndRot();
            this.setDeltaMovement(Vec3.ZERO);
            if (this.random.nextFloat() < 0.30F) {
                double y = this.getY() + this.getBbHeight() * 0.5;
                this.level().addParticle(ParticleTypes.WAX_ON, this.getX(), y, this.getZ(), 0.0, 0.015, 0.0);
            }
            return;
        }

        super.tick();
        this.setInvulnerable(this.tickCount < ARMING_TICKS);
        this.applyGravity();
        this.move(MoverType.SELF, this.getDeltaMovement());
        this.setDeltaMovement(this.getDeltaMovement().scale(0.9));

        if (this.level() instanceof ServerLevel serverLevel) {
            if (this.onGround() || this.tickCount >= LIFETIME_TICKS) {
                disappear(serverLevel);
            }
        } else {
            double y = this.getY() + this.getBbHeight() * 0.5;
            if (this.random.nextFloat() < 0.45F) {
                this.level().addParticle(ParticleTypes.CRIT, this.getX(), y, this.getZ(), 0.0, 0.01, 0.0);
            }
            if (this.random.nextFloat() < 0.25F) {
                this.level().addParticle(ParticleTypes.WAX_ON, this.getX(), y, this.getZ(), 0.0, 0.02, 0.0);
            }
        }
    }

    private boolean shouldHoverInDeadEye() {
        if (this.isRemoved() || this.onGround() || this.triggered || this.tickCount < DEAD_EYE_HOVER_DRIFT_TICKS) {
            return false;
        }
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return false;
        }
        if (this.ownerUuid != null && DeadEyeManager.isCasterActiveInLevel(this.ownerUuid, serverLevel)) {
            return true;
        }
        return DeadEyeManager.isAnyActiveNear(serverLevel, this.position(), HOVER_COVERAGE_RADIUS);
    }

    private void tickHoveringServer() {
        if (this.hoverAnchorPos == null) {
            this.hoverAnchorPos = this.position();
            this.hoverStoredVelocity = this.getDeltaMovement();
        }
        this.setInvulnerable(false);
        this.setPos(this.hoverAnchorPos);
        this.setOldPosAndRot();
        this.setDeltaMovement(Vec3.ZERO);

        if (this.level() instanceof ServerLevel serverLevel
                && (serverLevel.getGameTime() + Math.abs(this.getId())) % 3L == 0L) {
            double y = this.getY() + this.getBbHeight() * 0.5;
            serverLevel.sendParticles(ParticleTypes.WAX_ON, this.getX(), y, this.getZ(), 1, 0.05, 0.05, 0.05, 0.01);
        }
    }

    private void releaseHoverServer() {
        Vec3 resume = this.hoverStoredVelocity;
        this.hoverAnchorPos = null;
        this.hoverStoredVelocity = null;
        if (resume != null) {
            if (resume.lengthSqr() > 0.35 * 0.35) {
                resume = resume.normalize().scale(0.25);
            }
            this.setDeltaMovement(resume);
            this.hurtMarked = true;
        }
    }

    public record RedirectTarget(LivingEntity entity, Vec3 aimPoint) {}

    /**
     * 为击中幸运硬币的子弹寻找最佳追踪目标：
     * 1. 过滤一切技术性实体（盔甲架/无敌/不可选中/MISC 占位体/NoAI 装饰体等），保留试验假人；
     * 2. 若射手处于死神之眼，优先锁定死神之眼已标记的最近可见敌人；
     * 3. 否则在 36 格范围内按「敌对生物 > 试验假人 > 普通生物 > 环境生物」优先级，同级按距离由近到远选取。
     */
    @Nullable
    public RedirectTarget findRedirectTarget(@Nullable Entity shooter) {
        double searchRange = 36.0;
        AABB searchBox = this.getBoundingBox().inflate(searchRange);

        // 优先尝试死神之眼已标记目标
        if (shooter instanceof ServerPlayer sp) {
            Set<Integer> markedIds = DeadEyeManager.getMarkedEntityIds(sp.getUUID());
            if (!markedIds.isEmpty()) {
                LivingEntity markedEntity = this.level().getEntitiesOfClass(
                                LivingEntity.class,
                                searchBox,
                                candidate -> markedIds.contains(candidate.getId()) && isValidRedirectTarget(candidate, shooter, searchRange)
                        ).stream()
                        .min(Comparator
                                .comparingInt((LivingEntity c) -> CombatTargetFilter.getPriorityTier(c, shooter))
                                .thenComparingDouble(this::distanceToSqr))
                        .orElse(null);
                if (markedEntity != null) {
                    Vec3 aim = resolveAimPoint(markedEntity);
                    if (aim != null) {
                        return new RedirectTarget(markedEntity, aim);
                    }
                }
            }
        }

        // 常规搜索范围内最高优先级且最近的可攻击生物
        List<LivingEntity> candidates = this.level().getEntitiesOfClass(
                LivingEntity.class,
                searchBox,
                candidate -> isValidRedirectTarget(candidate, shooter, searchRange)
        );
        LivingEntity best = candidates.stream()
                .min(Comparator
                        .comparingInt((LivingEntity c) -> CombatTargetFilter.getPriorityTier(c, shooter))
                        .thenComparingDouble(this::distanceToSqr))
                .orElse(null);
        if (best == null) {
            return null;
        }
        Vec3 aim = resolveAimPoint(best);
        return aim != null ? new RedirectTarget(best, aim) : null;
    }

    private boolean isValidRedirectTarget(@Nullable LivingEntity candidate, @Nullable Entity shooter, double range) {
        if (!CombatTargetFilter.isValidCombatTarget(candidate, shooter)) {
            return false;
        }
        if (this.distanceToSqr(candidate) > range * range) {
            return false;
        }
        return resolveAimPoint(candidate) != null;
    }

    @Nullable
    public static Vec3 resolveAimPointFrom(Entity origin, LivingEntity target) {
        if (Utils.hasLineOfSight(origin, target)) {
            return target.getBoundingBox().getCenter();
        }
        if (target.isMultipartEntity() && target.getParts() != null) {
            for (PartEntity<?> part : target.getParts()) {
                if (part != null && part.isAlive() && Utils.hasLineOfSight(origin, part)) {
                    return part.getBoundingBox().getCenter();
                }
            }
        }
        return null;
    }

    @Nullable
    private Vec3 resolveAimPoint(LivingEntity target) {
        return resolveAimPointFrom(this, target);
    }

    public void shatterOnHit(ServerLevel level) {
        double y = this.getY() + this.getBbHeight() * 0.5;
        level.sendParticles(ParticleTypes.CRIT, this.getX(), y, this.getZ(), 14, 0.18, 0.18, 0.18, 0.25);
        level.sendParticles(ParticleTypes.WAX_ON, this.getX(), y, this.getZ(), 10, 0.15, 0.15, 0.15, 0.18);
        this.discard();
    }

    private void disappear(ServerLevel level) {
        double y = this.getY() + this.getBbHeight() * 0.5;
        level.sendParticles(ParticleTypes.CRIT, this.getX(), y, this.getZ(), 6, 0.12, 0.12, 0.12, 0.08);
        this.playSound(SoundEvents.CHAIN_BREAK, 0.55F, 1.65F);
        this.discard();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.level() instanceof ServerLevel serverLevel && !this.isRemoved()) {
            shatterOnHit(serverLevel);
        }
        return true;
    }

    @Override
    protected double getDefaultGravity() {
        return BASE_SOULFIRE_GRAVITY * Config.LUCKY_COIN_GRAVITY_MULTIPLIER.get();
    }

    @Override
    public boolean isPickable() {
        return !this.isInvulnerable() && this.isAlive() && !this.triggered;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
