package com.yumi.artificegunfumaids.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.grimflame.GrimFlameManager;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 阻止原版 LivingEntity.baseTick() 每 tick 对 fireImmune() 防火生物（监守者、烈焰人、凋灵骷髅、僵尸猪灵、岩浆怪等）
 * 无条件调用 clearFire() 而瞬间熄灭红色「冥火」。
 * 水、淋雨、细雪、喷溅水瓶、炼药锅等主动灭火仍正常触发 clearFire() 扑灭冥火。
 */
@Mixin(LivingEntity.class)
public abstract class GrimFlameLivingEntityMixin {

    @WrapWithCondition(
            method = "baseTick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;clearFire()V"
            )
    )
    private boolean artificeGunFuMaids$preventFireImmuneAutoClear(LivingEntity self) {
        if (self.level().isClientSide()) {
            return true;
        }
        return !(Config.GRIM_FLAME_BURN_FIRE_IMMUNE.get() && GrimFlameManager.isGrimFlameActive(self));
    }
}
