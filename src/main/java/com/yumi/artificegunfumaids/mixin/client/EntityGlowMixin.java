package com.yumi.artificegunfumaids.mixin.client;

import com.yumi.artificegunfumaids.deadeye.client.DeadEyeClientState;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.entity.PartEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 让死神之眼锁定的目标实体（含多部件 Boss 的子碰撞箱）高亮发光，配合 EntityGlowColorMixin 呈现红色环绕轮廓。
 */
@Mixin(Minecraft.class)
public abstract class EntityGlowMixin {

    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
    private void artificeGunFuMaids$glowMarkedTargets(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (entity == null) {
            return;
        }
        if (DeadEyeClientState.isMarked(entity.getId())) {
            cir.setReturnValue(true);
            return;
        }
        if (entity instanceof PartEntity<?> part && part.getParent() != null
                && DeadEyeClientState.isMarked(part.getParent().getId())) {
            cir.setReturnValue(true);
        }
    }
}
