package com.yumi.artificegunfumaids.mixin.client;

import com.yumi.artificegunfumaids.registry.ModMobEffects;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 本地玩家中「死眼时滞」期间锁定鼠标视角转动。
 */
@Mixin(Entity.class)
public abstract class EntityTurnMixin {

    @Inject(method = "turn", at = @At("HEAD"), cancellable = true)
    private void artificeGunFuMaids$lockVictimPlayerTurn(double yRot, double xRot, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && (Object) this == mc.player && mc.player.hasEffect(ModMobEffects.DEAD_EYE_STASIS)) {
            ci.cancel();
        }
    }
}
