package com.yumi.artificegunfumaids.mixin;

import com.yumi.artificegunfumaids.modifier.MagazineCapacityHelper;
import io.redspace.irons_artifice.menu.GunContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 改装界面的防溢出退款保障：
 * 当玩家从枪械改装台摘下扩容子弹仓时，将超出新弹容的子弹自动退回背包并同步更新弹匣容量。
 */
@Mixin(GunContainer.class)
public abstract class GunContainerMixin {

    @Shadow
    private ItemStack stack;

    @Unique
    private Player artificeGunFuMaids$lastPlayer;

    @Inject(method = "stillValid", at = @At("HEAD"))
    private void artificeGunFuMaids$capturePlayerFromStillValid(Player player, CallbackInfoReturnable<Boolean> cir) {
        if (player != null) {
            this.artificeGunFuMaids$lastPlayer = player;
        }
    }

    @Inject(method = "setChanged", at = @At("TAIL"))
    private void artificeGunFuMaids$clampOverflowAmmoOnModifierChange(CallbackInfo ci) {
        MagazineCapacityHelper.clampAndRefundOverflow(this.stack, this.artificeGunFuMaids$lastPlayer);
    }
}
