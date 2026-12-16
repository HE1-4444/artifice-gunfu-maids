package com.yumi.artificegunfumaids.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.yumi.artificegunfumaids.grimflame.client.GrimFlameClientState;
import com.yumi.artificegunfumaids.grimflame.client.GrimFlameMaterials;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.resources.model.Material;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 第一人称屏底火焰贴图替换：当玩家自身身负红色「冥火」时，眼前燃烧的屏底火苗同步呈现红色冥火。
 */
@Mixin(value = ScreenEffectRenderer.class, priority = 10000)
public abstract class GrimFlameScreenEffectMixin {

    @ModifyExpressionValue(
            method = "renderFire",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/client/resources/model/ModelBakery;FIRE_1:Lnet/minecraft/client/resources/model/Material;"
            )
    )
    private static Material artificeGunFuMaids$grimFlameFirstPerson(Material original, @Local(argsOnly = true) Minecraft minecraft) {
        if (minecraft != null && minecraft.player != null && GrimFlameClientState.isGrimFlame(minecraft.player)) {
            return GrimFlameMaterials.GRIM_FLAME_1;
        }
        return original;
    }
}
