package com.yumi.artificegunfumaids.mixin.client;

import com.yumi.artificegunfumaids.effect.FocusEffect;
import io.redspace.irons_artifice.client.RecoilManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 「专注」效果客户端后坐/准星扩张恢复加速：
 * 与服务端 RecoilStateMixin 同步，每级提升 10% 衰减速率，使开火后的镜头上跳与准星扩散更快收拢。
 */
@Mixin(value = RecoilManager.class, remap = false)
public abstract class RecoilManagerMixin {

    @Inject(method = "decay", at = @At("HEAD"), cancellable = true)
    private static void artificeGunFuMaids$accelerateClientRecoilDecay(float value, CallbackInfoReturnable<Float> cir) {
        LocalPlayer player = Minecraft.getInstance().player;
        double mult = FocusEffect.getRecoverySpeedMultiplier(player);
        if (mult <= 1.0) {
            return;
        }
        float decayed = (float) (value * Math.pow(0.75, mult));
        cir.setReturnValue(Math.abs(decayed) < 0.01f ? 0.0f : decayed);
    }
}
