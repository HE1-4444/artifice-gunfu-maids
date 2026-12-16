package com.yumi.artificegunfumaids.dualwield;

import com.yumi.artificegunfumaids.Config;
import net.minecraft.world.entity.LivingEntity;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 聚焦失稳追踪器：
 * 每次开火会瞬间推高该实体的失稳度 (0.0 -> 1.0)，每 tick 按基础速度回稳。
 * 处于双持状态时，回稳速度显著下降（聚焦时间更久），导致连续倾泻火力时散射更大。
 */
public final class FocusPenaltyTracker {
    private static final float BASE_RECOVERY_PER_TICK = 0.045f; // 单持约 1.1s 完全回稳
    private static final float SHOT_INSTABILITY_SPIKE = 0.42f;

    private static final Map<UUID, Float> INSTABILITY_BY_ENTITY = new ConcurrentHashMap<>();

    public static void onShotFired(LivingEntity shooter) {
        if (shooter == null) {
            return;
        }
        INSTABILITY_BY_ENTITY.compute(shooter.getUUID(), (id, cur) -> {
            float v = (cur == null ? 0f : cur) + SHOT_INSTABILITY_SPIKE;
            return Math.min(1.0f, v);
        });
    }

    public static void tickRecovery(LivingEntity entity, boolean dualWielding, double recoverySpeedBonusMultiplier) {
        if (entity == null) {
            return;
        }
        UUID id = entity.getUUID();
        Float cur = INSTABILITY_BY_ENTITY.get(id);
        if (cur == null || cur <= 0f) {
            return;
        }
        float divisor = dualWielding ? (float) Math.max(1.0, Config.DUAL_WIELD_FOCUS_RECOVERY_DIVISOR.get()) : 1.0f;
        float step = (float) ((BASE_RECOVERY_PER_TICK / divisor) * Math.max(0.25, recoverySpeedBonusMultiplier));
        float next = cur - step;
        if (next <= 0.001f) {
            INSTABILITY_BY_ENTITY.remove(id);
        } else {
            INSTABILITY_BY_ENTITY.put(id, next);
        }
    }

    public static float getInstability(LivingEntity entity) {
        if (entity == null) {
            return 0f;
        }
        return INSTABILITY_BY_ENTITY.getOrDefault(entity.getUUID(), 0f);
    }

    public static void clear(LivingEntity entity) {
        if (entity != null) {
            INSTABILITY_BY_ENTITY.remove(entity.getUUID());
        }
    }

    private FocusPenaltyTracker() {}
}
