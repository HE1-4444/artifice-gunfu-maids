package com.yumi.artificegunfumaids.mixin;

import com.yumi.artificegunfumaids.effect.OpenWoundEvents;
import com.yumi.artificegunfumaids.registry.ModMobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 标记玩家饱食度自然生命恢复阶段，使「开放创伤」能够精准阻断自然回血，
 * 同时让药水治疗等其他回血走 LivingHealEvent 按 1/3 削减而不误杀。
 */
@Mixin(FoodData.class)
public abstract class FoodDataMixin {

    @Inject(method = "tick", at = @At("HEAD"))
    private void artificeGunFuMaids$enterNaturalRegen(Player player, CallbackInfo ci) {
        if (player != null && !player.level().isClientSide() && player.hasEffect(ModMobEffects.OPEN_WOUND)) {
            OpenWoundEvents.setNaturalRegenActive(true);
        }
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void artificeGunFuMaids$exitNaturalRegen(Player player, CallbackInfo ci) {
        OpenWoundEvents.setNaturalRegenActive(false);
    }
}
