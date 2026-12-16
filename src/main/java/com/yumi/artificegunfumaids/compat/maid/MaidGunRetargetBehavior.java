package com.yumi.artificegunfumaids.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 巧械女仆战斗中动态索敌刷新行为：
 * - 原版 StartAttacking 仅在当前无 ATTACK_TARGET 时触发，容易导致女仆死盯远处怪而忽略近点扑向主人/女仆的高威胁敌人；
 * - 本行为每 12 tick（0.6 秒）在接战期间复扫一次可见目标，结合仇恨（指向主人/女仆）与距离评分，
 *   仅当新目标威胁分显著高于当前目标（带迟滞防抖）时果断转火，兼顾护主响应速度与射击稳定性。
 */
public final class MaidGunRetargetBehavior {
    private static final long REFRESH_INTERVAL_TICKS = 12L;
    private static final double SWITCH_SCORE_HYSTERESIS = 55.0;
    private static final Map<UUID, Long> LAST_REFRESH_TICK = new ConcurrentHashMap<>();

    private MaidGunRetargetBehavior() {
    }

    public static BehaviorControl<EntityMaid> create(ArtificeGunTask task) {
        return BehaviorBuilder.create(instance -> instance.group(
                        instance.present(MemoryModuleType.ATTACK_TARGET),
                        instance.registered(MemoryModuleType.LOOK_TARGET)
                )
                .apply(instance, (attackTargetMemory, lookTargetMemory) ->
                        (level, maid, gameTime) -> {
                            if (!ArtificeGunTask.canStartCombat(maid)) {
                                return false;
                            }
                            if (LAST_REFRESH_TICK.size() > 256) {
                                LAST_REFRESH_TICK.clear();
                            }
                            Long lastTick = LAST_REFRESH_TICK.get(maid.getUUID());
                            if (lastTick != null && (gameTime - lastTick) < REFRESH_INTERVAL_TICKS) {
                                return false;
                            }
                            LAST_REFRESH_TICK.put(maid.getUUID(), gameTime);

                            LivingEntity currentTarget = instance.get(attackTargetMemory);
                            if (!currentTarget.isAlive() || currentTarget.isRemoved() || currentTarget.level() != maid.level()) {
                                return false;
                            }

                            Optional<LivingEntity> betterOpt = task.findHigherPriorityTarget(
                                    maid,
                                    currentTarget,
                                    SWITCH_SCORE_HYSTERESIS
                            );
                            if (betterOpt.isEmpty()) {
                                return false;
                            }

                            LivingEntity better = betterOpt.get();
                            attackTargetMemory.set(better);
                            lookTargetMemory.set(new EntityTracker(better, true));
                            // 切换目标时清空旧目标的连续未命中/遮挡计数，避免把旧目标的状态带到新目标上
                            MaidCombatTracker.clear(maid);
                            return true;
                        }));
    }
}
