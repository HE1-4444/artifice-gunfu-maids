package com.yumi.artificegunfumaids.mixin.client;

import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import io.redspace.irons_artifice.client.gun.GunArmPoses;
import io.redspace.irons_artifice.item.ReloadState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 双持手枪时禁用原版换弹跨手摆臂（animateCrossbowCharge 会同时抢占左右两只手臂），
 * 让主副手各自仅驱动持枪的这一只手臂完成单手换弹倾斜动作，互不干涉。
 */
@Mixin(GunArmPoses.class)
public abstract class GunArmPosesMixin {

    @Inject(
            method = "applyPistolPose(Lnet/minecraft/client/model/HumanoidModel;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/HumanoidArm;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void artificeGunFuMaids$singleArmReloadPoseWhenDualWielding(
            HumanoidModel<?> model,
            LivingEntity entity,
            HumanoidArm arm,
            CallbackInfo ci
    ) {
        if (!DualWieldHelper.isDualWielding(entity)) {
            return;
        }
        ItemStack armStack = (arm == entity.getMainArm()) ? entity.getMainHandItem() : entity.getOffhandItem();
        ReloadState reloadState = ReloadState.get(armStack);
        if (reloadState == null || reloadState.isFinished()) {
            // 非换弹态下放行原版 applyPistolPose，它只修改持枪的那一只手臂
            return;
        }

        float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
        ModelPart holdingArm = (arm == HumanoidArm.RIGHT) ? model.rightArm : model.leftArm;
        holdingArm.yRot = (arm == HumanoidArm.RIGHT ? -0.35F : 0.35F) + model.head.yRot * 0.35F;
        holdingArm.xRot = -0.85F + Mth.sin(reloadState.percent(partialTick) * Mth.TWO_PI) * 0.12F;
        if (entity.isCrouching()) {
            holdingArm.xRot -= 0.4F;
        }
        ci.cancel();
    }
}
