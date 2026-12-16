package com.yumi.artificegunfumaids.mixin.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.task.MaidFollowOwnerTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.compat.maid.ArtificeGunTask;
import com.yumi.artificegunfumaids.compat.maid.MaidCombatTracker;
import com.yumi.artificegunfumaids.compat.maid.MaidLineOfSightUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 车万女仆「看情况跟随主人」与「战斗允许远离主人范围」协同 Mixin：
 * - 脱战、居家模式、或水下换气时完全放行车万女仆原版跟随逻辑；
 * - 仅在「巧械枪手」模式且正处于接战状态时，用可配置的 combatOwnerLeashRange / combatOwnerTeleportRange
 *   取代原版写死的 (restrictRadius - 2) / (restrictRadius + 2)，避免女仆刚往前压几步就被硬拉回或强行瞬移；
 * - 主人真正走远超出允许范围后，女仆会自然收手归队或瞬移跟上。
 */
@Mixin(value = MaidFollowOwnerTask.class, remap = false)
public abstract class MaidFollowOwnerTaskMixin {
    @Shadow
    @Final
    private float speedModifier;

    @Shadow
    @Final
    private int stopDistance;

    @Inject(
            method = "start(Lnet/minecraft/server/level/ServerLevel;Lcom/github/tartaricacid/touhoulittlemaid/entity/passive/EntityMaid;J)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void artifice$smartCombatFollowOwner(ServerLevel worldIn, EntityMaid maid, long gameTimeIn, CallbackInfo ci) {
        if (!Config.MAID_OWNER_FOLLOW_SMART.get()) {
            return;
        }
        if (maid == null || !ArtificeGunTask.UID.equals(maid.getTask().getUid())) {
            return;
        }
        // 居家模式、无法移动或正在水下换气时，不干涉原版逻辑
        if (maid.isHomeModeEnable() || !maid.canBrainMoving() || maid.getSwimManager().isGoingToBreath()) {
            return;
        }
        LivingEntity owner = maid.getOwner();
        if (owner == null || owner.isSpectator() || owner.isDeadOrDying() || owner.level() != maid.level()) {
            return;
        }

        // 脱战状态（没有有效战斗目标）时，直接放行原版跟随，紧跟主人
        LivingEntity target = maid.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
        if (target == null || !target.isAlive() || target.isRemoved() || target.level() != maid.level()) {
            return;
        }

        double leashRange = MaidCombatTracker.getEffectiveOwnerLeashRange(maid);
        double teleportRange = MaidCombatTracker.getEffectiveOwnerTeleportRange(maid);

        // 情况 1：仍在允许的战斗远离范围内 -> 暂不拉回，让女仆专注走位/压进/输出
        if (maid.closerThan(owner, leashRange)) {
            ci.cancel();
            return;
        }

        // 情况 2：主人已远超瞬移归队上限 -> 立刻结束纠缠并瞬移回主人身边
        if (!maid.closerThan(owner, teleportRange)) {
            maid.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
            MaidCombatTracker.clear(maid);
            MaidLineOfSightUtil.resetCombatMotion(maid, target);
            maid.teleportToOwner(owner);
            maid.getNavigationManager().resetNavigation();
            ci.cancel();
            return;
        }

        // 情况 3：介于 leashRange 与 teleportRange 之间 -> 向主人靠拢；若目标也很远或已被遮挡则顺势脱战归队
        if (target.distanceTo(owner) > leashRange + 4.0 || !MaidLineOfSightUtil.hasClearShotToEntity(maid, target)) {
            maid.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
            MaidCombatTracker.clear(maid);
            MaidLineOfSightUtil.resetCombatMotion(maid, target);
        }
        if (!MaidLineOfSightUtil.isWalkingToOwner(maid)) {
            BehaviorUtils.setWalkAndLookTargetMemories(maid, owner, this.speedModifier, this.stopDistance);
        }
        ci.cancel();
    }
}
