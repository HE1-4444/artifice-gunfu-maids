package com.yumi.artificegunfumaids.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.yumi.artificegunfumaids.deadeye.DeadEyeStasisTracker;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 在 LivingEntity.tick() 内拦截 aiStep() 调用，彻底冻结末影龙、凋灵及真菌感染灾厄级等
 * 免疫原版药水效果的 Boss，同时完整保留 Entity.baseTick()、伤害结算与死亡流程。
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityStasisMixin {

    @WrapWithCondition(
            method = "tick",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;aiStep()V")
    )
    private boolean artificeGunFuMaids$skipAiStepWhenInStasis(LivingEntity self) {
        if (!(self instanceof Player) && DeadEyeStasisTracker.isInStasis(self)) {
            DeadEyeStasisTracker.enforceNonPlayerStasis(self);
            return false;
        }
        return true;
    }
}
