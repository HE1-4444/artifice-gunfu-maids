package com.yumi.artificegunfumaids.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.player.Player;

/**
 * 巧械女仆远程接敌寻路行为（对齐车万女仆 MaidRangedWalkToTarget）：
 * - 当目标被方块遮挡或超出射程时，设置 closeEnoughDist = 0 的 WalkTarget 真正绕墙走过去；
 * - 当女仆长时间开枪但无法命中目标时，主动向前寻路靠近以提升命中率，同时严格守住安全距离底线；
 * - 遵守「允许的远离主人范围」与居家活动范围边界，且绝不覆盖 MaidFollowOwnerTask 设置的返程寻路。
 */
public final class MaidGunApproachBehavior {

    private MaidGunApproachBehavior() {
    }

    public static BehaviorControl<EntityMaid> create(float speedModifier) {
        return BehaviorBuilder.create(instance -> instance.group(
                        instance.registered(MemoryModuleType.WALK_TARGET),
                        instance.registered(MemoryModuleType.LOOK_TARGET),
                        instance.present(MemoryModuleType.ATTACK_TARGET)
                )
                .apply(instance, (walkTargetMemory, lookTargetMemory, attackTargetMemory) ->
                        (level, maid, gameTime) -> {
                            if (maid.isOrderedToSit() || maid.isPassenger() || !ArtificeGunTask.holdingGun(maid)) {
                                return false;
                            }
                            if (MaidLineOfSightUtil.isWalkingToOwner(maid)) {
                                return false;
                            }

                            LivingEntity target = instance.get(attackTargetMemory);
                            if (!target.isAlive() || target.isRemoved() || target.level() != maid.level()) {
                                return false;
                            }

                            boolean clearShot = MaidLineOfSightUtil.hasClearShotToEntity(maid, target);
                            double distance = maid.distanceTo(target);
                            float maxRange = MaidCombatBonus.of(maid).attackRange();
                            boolean missApproaching = MaidCombatTracker.isMissApproaching(maid, target, gameTime);
                            boolean multiPellet = MaidCombatTracker.isMultiPelletWeapon(maid);
                            boolean isRifle = MaidGunMoveBehavior.isRifleWeapon(maid);

                            // 多弹丸武器优先靠近至「正常安全距离」外沿，绝不超过安全距离；
                            // 长时间未命中压进则下探到 missApproachSafeFloor（二者同时满足时取允许更近的底线但仍严守安全范围）
                            double normalSafeMin = MaidGunMoveBehavior.preferredMinDistance(maid, target);
                            double activeSafeFloor = missApproaching
                                    ? MaidCombatTracker.getMissApproachSafeFloor(maid, isRifle, target)
                                    : normalSafeMin;
                            double desiredApproachStop = activeSafeFloor + (multiPellet ? 2.5 : 2.0);

                            // 判断是否需要主动压近：长时间打不中，或手持多弹丸武器希望拉近到安全距离附近输出
                            boolean wantCloseIn = (missApproaching || multiPellet)
                                    && clearShot
                                    && distance > desiredApproachStop
                                    && MaidGunMoveBehavior.nearestHostileDistance(level, maid, target, activeSafeFloor) >= activeSafeFloor;

                            if (clearShot && distance <= maxRange * 0.90 && !wantCloseIn) {
                                // 已有清晰射界、在有效射程内且无需额外压进，交由 MaidGunMoveBehavior 负责绕圈走位
                                walkTargetMemory.erase();
                                return true;
                            }

                            // 边界约束：遵守允许的远离主人范围 / 居家守卫半径，不把主人或据点抛在身后太远
                            if (!maid.hasRestriction()
                                    && maid.getOwner() instanceof Player owner
                                    && owner.level() == maid.level()) {
                                double leashDist = MaidCombatTracker.getEffectiveOwnerLeashRange(maid);
                                double maidToOwner = maid.distanceTo(owner);
                                if (maidToOwner >= leashDist && target.distanceTo(owner) > maidToOwner + 1.5) {
                                    walkTargetMemory.erase();
                                    return true;
                                }
                            } else if (maid.hasRestriction() && (!clearShot || wantCloseIn)) {
                                BlockPos center = maid.getRestrictCenter();
                                double targetToHome = Math.sqrt(target.distanceToSqr(center.getX(), center.getY(), center.getZ()));
                                if (targetToHome > maid.getRestrictRadius() + maxRange * 0.4) {
                                    walkTargetMemory.erase();
                                    return true;
                                }
                            }

                            if (clearShot) {
                                lookTargetMemory.set(new EntityTracker(target, true));
                            }
                            // 隔墙或超射程时 closeEnoughDist 必须为 0 以真正绕开掩体；
                            // 仅因未命中或多弹丸武器压进时设在安全底线外沿，避免寻路冲进安全距离以内
                            int closeEnough = wantCloseIn ? Math.max(1, (int) Math.ceil(activeSafeFloor + 1.0)) : 0;
                            walkTargetMemory.set(new WalkTarget(new EntityTracker(target, false), speedModifier, closeEnough));
                            return true;
                        }));
    }
}
