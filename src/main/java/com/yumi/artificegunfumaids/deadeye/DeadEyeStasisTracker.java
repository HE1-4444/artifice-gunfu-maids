package com.yumi.artificegunfumaids.deadeye;

import com.yumi.artificegunfumaids.registry.ModMobEffects;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 死神之眼时滞状态追踪器（服务端权威状态 + 客户端同步查询）：
 * - 记录每个被定身实体的空间锚点（位置与朝向）与服务端到期时间，供药水 tick 与 Mixin 锁死位移/AI；
 * - 对末影龙、凋灵、真菌感染灾厄级等免疫药水效果的 Boss，依然可以通过该权威注册表与 Mixin 彻底冻结；
 * - 使用施加者引用计数，确保多名玩家同时开启死神之眼时不会提前解冻彼此锁定的共同目标。
 */
public final class DeadEyeStasisTracker {
    public record Anchor(Vec3 pos, float yRot, float xRot, float yHeadRot, float yBodyRot) {}

    private static final Map<UUID, Anchor> ANCHORS = new ConcurrentHashMap<>();
    private static final Map<UUID, Set<UUID>> STASIS_SOURCES = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> EXPIRY_GAME_TIME = new ConcurrentHashMap<>();

    private DeadEyeStasisTracker() {
    }

    public static Anchor captureAnchor(LivingEntity entity) {
        return new Anchor(
                entity.position(),
                entity.getYRot(),
                entity.getXRot(),
                entity.getYHeadRot(),
                entity.yBodyRot
        );
    }

    @Nullable
    public static Anchor getAnchor(UUID entityId) {
        return ANCHORS.get(entityId);
    }

    public static Anchor getOrCaptureAnchor(LivingEntity entity) {
        return ANCHORS.computeIfAbsent(entity.getUUID(), unused -> captureAnchor(entity));
    }

    /**
     * 对指定生物或可攻击玩家施加/续期「死眼时滞」效果，并绑定本次施法者引用计数与到期时间。
     * 注意：部分 Boss 会拦截 addEffect 返回 false，因此必须独立写入 EXPIRY_GAME_TIME 兜底。
     */
    public static void applyStasisFromCaster(ServerPlayer caster, LivingEntity target, int durationTicks) {
        if (caster == null || target == null || !target.isAlive() || target.isRemoved()) {
            return;
        }
        UUID targetId = target.getUUID();
        ANCHORS.computeIfAbsent(targetId, unused -> captureAnchor(target));
        STASIS_SOURCES.computeIfAbsent(targetId, unused -> Collections.synchronizedSet(new HashSet<>()))
                .add(caster.getUUID());
        long expireAt = target.level().getGameTime() + Math.max(2, durationTicks);
        EXPIRY_GAME_TIME.merge(targetId, expireAt, Math::max);

        MobEffectInstance existing = target.getEffect(ModMobEffects.DEAD_EYE_STASIS);
        if (existing == null || existing.getDuration() <= Math.max(2, durationTicks / 2)) {
            target.addEffect(new MobEffectInstance(
                    ModMobEffects.DEAD_EYE_STASIS,
                    durationTicks,
                    0,
                    false,
                    false,
                    true
            ));
        }
    }

    /**
     * 权威判断目标是否处于死神之眼时滞冻结状态（兼容免疫原版/自定义药水效果的大 Boss）。
     */
    public static boolean isInStasis(@Nullable LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity.isDeadOrDying() || entity.isRemoved()) {
            return false;
        }
        if (entity.level().isClientSide()) {
            return entity.hasEffect(ModMobEffects.DEAD_EYE_STASIS)
                    || DeadEyeClientBridge.isEntityInStasisClient(entity.getId());
        }
        if (entity.hasEffect(ModMobEffects.DEAD_EYE_STASIS)) {
            return true;
        }
        UUID targetId = entity.getUUID();
        Long expireAt = EXPIRY_GAME_TIME.get(targetId);
        if (expireAt == null || !STASIS_SOURCES.containsKey(targetId)) {
            return false;
        }
        if (entity.level().getGameTime() <= expireAt) {
            return true;
        }
        clearEntity(targetId);
        return false;
    }

    /**
     * 强制冻结非玩家实体的位移、朝向与导航（供 Mixin 与 tick 兜底在服务端与客户端统一调用）。
     * 客户端仅停掉插值残余动量，防止末影龙翅膀/位置在视觉上抖动。
     */
    public static void enforceNonPlayerStasis(LivingEntity entity) {
        if (entity == null || entity instanceof Player) {
            return;
        }
        if (entity.level().isClientSide()) {
            entity.setDeltaMovement(Vec3.ZERO);
            entity.setOldPosAndRot();
            return;
        }
        Anchor anchor = getOrCaptureAnchor(entity);
        if (entity instanceof Mob mob) {
            if (!mob.getNavigation().isDone()) {
                mob.getNavigation().stop();
            }
            mob.getMoveControl().strafe(0.0F, 0.0F);
            mob.setZza(0.0F);
            mob.setXxa(0.0F);
            mob.setYya(0.0F);
        }
        entity.setDeltaMovement(Vec3.ZERO);
        entity.resetFallDistance();
        entity.setPos(anchor.pos().x, anchor.pos().y, anchor.pos().z);
        entity.setYRot(anchor.yRot());
        entity.setXRot(anchor.xRot());
        entity.setYHeadRot(anchor.yHeadRot());
        entity.yBodyRot = anchor.yBodyRot();
        entity.setOldPosAndRot();
        entity.hurtMarked = true;
    }

    /**
     * 释放某位施法者当前冻结的全部目标；若目标不再被其他施法者锁定，则立即移除时滞效果。
     */
    public static void releaseAllForCaster(@Nullable ServerLevel level, UUID casterId) {
        if (casterId == null) {
            return;
        }
        Iterator<Map.Entry<UUID, Set<UUID>>> it = STASIS_SOURCES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Set<UUID>> entry = it.next();
            UUID targetId = entry.getKey();
            Set<UUID> casters = entry.getValue();
            boolean changed;
            synchronized (casters) {
                changed = casters.remove(casterId);
            }
            if (!changed) {
                continue;
            }
            boolean empty;
            synchronized (casters) {
                empty = casters.isEmpty();
            }
            if (empty) {
                it.remove();
                ANCHORS.remove(targetId);
                EXPIRY_GAME_TIME.remove(targetId);
                if (level != null) {
                    Entity ent = level.getEntity(targetId);
                    if (ent instanceof LivingEntity living && living.hasEffect(ModMobEffects.DEAD_EYE_STASIS)) {
                        living.removeEffect(ModMobEffects.DEAD_EYE_STASIS);
                    }
                }
            }
        }
    }

    public static void clearEntity(UUID entityId) {
        if (entityId != null) {
            ANCHORS.remove(entityId);
            STASIS_SOURCES.remove(entityId);
            EXPIRY_GAME_TIME.remove(entityId);
        }
    }
}
