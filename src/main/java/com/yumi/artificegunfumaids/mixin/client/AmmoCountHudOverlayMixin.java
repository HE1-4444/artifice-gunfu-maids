package com.yumi.artificegunfumaids.mixin.client;

import com.yumi.artificegunfumaids.modifier.MagazineCapacityHelper;
import io.redspace.irons_artifice.client.gui.AmmoCountHudOverlay;
import io.redspace.irons_artifice.item.GunItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 同步更新 Iron's Artifice 主手弹药 HUD 右上/右下角显示的最大容量上限。
 */
@Mixin(AmmoCountHudOverlay.class)
public abstract class AmmoCountHudOverlayMixin {

    @Redirect(
            method = "render",
            at = @At(value = "INVOKE", target = "Lio/redspace/irons_artifice/item/GunItem;magazineCapacity()I")
    )
    private static int artificeGunFuMaids$useEffectiveMainhandCapacity(GunItem gunItem) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            ItemStack main = player.getMainHandItem();
            if (main.getItem() == gunItem) {
                return MagazineCapacityHelper.getEffectiveCapacity(main);
            }
        }
        return gunItem.magazineCapacity();
    }
}
