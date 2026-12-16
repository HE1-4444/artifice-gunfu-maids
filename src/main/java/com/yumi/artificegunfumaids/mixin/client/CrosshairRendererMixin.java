package com.yumi.artificegunfumaids.mixin.client;

import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import com.yumi.artificegunfumaids.effect.FocusEffect;
import io.redspace.irons_artifice.client.gui.CrosshairRenderer;
import io.redspace.irons_artifice.item.GunItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 1. 副手单持手枪动态准星与换弹旋转同步；
 * 2. 「专注」效果下，当瞄准准星正在从扩散状态向内收拢时，每级加快 10% 扩散恢复速率。
 */
@Mixin(CrosshairRenderer.class)
public abstract class CrosshairRendererMixin {

    @Redirect(
            method = {"renderGunCrosshair", "updateCrosshairCursor", "updateReloadProgress"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getMainHandItem()Lnet/minecraft/world/item/ItemStack;")
    )
    private static ItemStack artificeGunFuMaids$resolveCrosshairGun(LocalPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof GunItem) {
            return main;
        }
        if (DualWieldHelper.isOffhandSinglePistol(player)) {
            return player.getOffhandItem();
        }
        return main;
    }

    @Redirect(
            method = "updateCrosshairCursor",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;lerp(FFF)F")
    )
    private static float artificeGunFuMaids$accelerateFocusSpreadRecovery(float delta, float start, float end) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && end < start) {
            double mult = FocusEffect.getRecoverySpeedMultiplier(player);
            if (mult > 1.0) {
                delta = (float) Math.min(0.95, delta * mult);
            }
        }
        return Mth.lerp(delta, start, end);
    }
}
