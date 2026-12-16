package com.yumi.artificegunfumaids.deadeye;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 单个玩家的「冥火凭依（Grim Flame Possession）」服务端状态机：
 * - IDLE：空闲
 * - RAMPING：索敌准备阶段（渐进滤镜 + 逐步锁定/扩圈索敌，尚未施加凝滞效果；此刻松手不触发冷却）
 * - ACTIVE：正式激活（施加「冥火凝滞」效果给目标、零后座+射速翻倍+实弹悬停+50%附加火焰伤害与永燃红冥火）
 * - COOLDOWN：按正式激活时长 * 7 进入冷却，击杀生物可加速冷却恢复
 */
public final class DeadEyeState {
    public enum Phase {
        IDLE,
        RAMPING,
        ACTIVE,
        COOLDOWN
    }

    public Phase phase = Phase.IDLE;
    public int rampTicks = 0;
    public int activeTicks = 0;
    public int maxActiveTicks = 80;
    public int cooldownTicks = 0;
    public float cooldownTicksRemaining = 0.0F;
    public int maxCooldownTicks = 0;
    public float cooldownSpeedMultiplier = 1.0F;
    public int cooldownBoostRemainingTicks = 0;
    public float rampProgress = 0f;
    public int suspendedShotCount = 0;

    public final Set<Integer> markedEntityIds = new LinkedHashSet<>();
    public final Set<Integer> markedCoinIds = new LinkedHashSet<>();

    public void resetSkillRuntime() {
        rampTicks = 0;
        activeTicks = 0;
        rampProgress = 0f;
        suspendedShotCount = 0;
        markedEntityIds.clear();
        markedCoinIds.clear();
    }

    public void resetCooldownBoost() {
        cooldownSpeedMultiplier = 1.0F;
        cooldownBoostRemainingTicks = 0;
    }

    public boolean isRampingOrActive() {
        return phase == Phase.RAMPING || phase == Phase.ACTIVE;
    }

    public boolean isActive() {
        return phase == Phase.ACTIVE;
    }
}
