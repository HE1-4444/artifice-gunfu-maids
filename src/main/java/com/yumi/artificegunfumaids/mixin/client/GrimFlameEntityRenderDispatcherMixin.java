package com.yumi.artificegunfumaids.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.yumi.artificegunfumaids.grimflame.client.GrimFlameClientState;
import com.yumi.artificegunfumaids.grimflame.client.GrimFlameMaterials;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.resources.model.Material;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 客户端实体火焰贴图替换（priority = 1100，在 irons_lib 灵魂火之后链式执行，完全兼容不冲突）：
 * 当实体处于「冥火（Grim Flame）」燃烧态时，将其身上燃烧的火焰替换为专属深酒紫红->绯红->暖白芯动态火焰贴图。
 */
@Mixin(value = EntityRenderDispatcher.class, priority = 10000)
public abstract class GrimFlameEntityRenderDispatcherMixin {

    @ModifyExpressionValue(
            method = "renderFlame",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/client/resources/model/ModelBakery;FIRE_0:Lnet/minecraft/client/resources/model/Material;"
            )
    )
    private Material artificeGunFuMaids$grimFlame0(Material original, @Local(argsOnly = true) Entity entity) {
        return GrimFlameClientState.isGrimFlame(entity) ? GrimFlameMaterials.GRIM_FLAME_0 : original;
    }

    @ModifyExpressionValue(
            method = "renderFlame",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/client/resources/model/ModelBakery;FIRE_1:Lnet/minecraft/client/resources/model/Material;"
            )
    )
    private Material artificeGunFuMaids$grimFlame1(Material original, @Local(argsOnly = true) Entity entity) {
        return GrimFlameClientState.isGrimFlame(entity) ? GrimFlameMaterials.GRIM_FLAME_1 : original;
    }
}
