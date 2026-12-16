package com.yumi.artificegunfumaids.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yumi.artificegunfumaids.dualwield.client.OffhandMuzzleFlashEmitter;
import io.redspace.irons_artifice.api.GunBones;
import io.redspace.irons_artifice.client.gun.GunInHandRenderer;
import io.redspace.irons_artifice.item.GunItem;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoItemRenderer;

import java.util.function.Consumer;

/**
 * 分流主手与副手的枪口火光发射骨骼：
 * 渲染副手手枪模型时，只消费 OffhandMuzzleFlashEmitter 的副手队列并拦截原版主手消费，
 * 确保左枪开火只亮左枪口、右枪开火只亮右枪口。
 */
@Mixin(GunInHandRenderer.class)
public abstract class GunInHandRendererMixin extends GeoItemRenderer<GunItem> {

    protected GunInHandRendererMixin(GeoModel<GunItem> model) {
        super(model);
    }

    @Shadow
    protected abstract @Nullable LivingEntity currentItemOwner();

    @Shadow
    protected abstract void atBonePivot(PoseStack poseStack, GeoBone bone, Consumer<PoseStack> action);

    @Inject(method = "handleMuzzleFlashEmission", at = @At("HEAD"), cancellable = true)
    private void artificeGunFuMaids$routeOffhandMuzzleFlash(PoseStack poseStack, GeoBone bone, CallbackInfo ci) {
        if (!GunBones.SOCKET_MUZZLE.equals(bone.getName()) || !GunInHandRenderer.isHandPerspective(this.renderPerspective)) {
            return;
        }
        LivingEntity owner = currentItemOwner();
        if (owner == null) {
            return;
        }

        boolean isOffhandRender;
        if (this.currentItemStack != null && this.currentItemStack == owner.getOffhandItem()) {
            isOffhandRender = true;
        } else if (this.currentItemStack != null && this.currentItemStack == owner.getMainHandItem()) {
            isOffhandRender = false;
        } else {
            boolean isLeftPerspective = GunInHandRenderer.isLeftHandPerspective(this.renderPerspective);
            boolean mainIsRight = owner.getMainArm() == HumanoidArm.RIGHT;
            isOffhandRender = (isLeftPerspective == mainIsRight);
        }

        if (isOffhandRender) {
            int ownerId = owner.getId();
            atBonePivot(poseStack, bone, pose -> OffhandMuzzleFlashEmitter.tryEmit(ownerId, pose));
            ci.cancel();
        }
    }
}
