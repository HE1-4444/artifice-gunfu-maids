package com.yumi.artificegunfumaids.mixin.client;

import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import com.yumi.artificegunfumaids.registry.ModMobEffects;
import io.redspace.irons_artifice.client.InputHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1. 双持手枪期间接管开火按键分发；
 * 2. 中了「死眼时滞」状态时禁止一切开火输入。
 */
@Mixin(InputHandler.class)
public abstract class InputHandlerMixin {

    @Inject(method = "handleFireInput", at = @At("HEAD"), cancellable = true)
    private static void artificeGunFuMaids$overrideDualWieldFireInput(
            Minecraft minecraft,
            LocalPlayer player,
            CallbackInfo ci
    ) {
        if (player != null && (DualWieldHelper.isDualWielding(player) || player.hasEffect(ModMobEffects.DEAD_EYE_STASIS))) {
            ci.cancel();
        }
    }
}
