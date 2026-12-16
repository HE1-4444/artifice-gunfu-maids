package com.yumi.artificegunfumaids.mixin;

import com.yumi.artificegunfumaids.grimflame.GrimFlameClientBridge;
import com.yumi.artificegunfumaids.grimflame.GrimFlameManager;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 红色「冥火」实体基础行为 Mixin：
 * 1. 当外部机制（喷溅水瓶、炼药锅、灭火指令等）调用 Entity.clearFire() 时，同步扑灭冥火；
 * 2. 重写 displayFireAnimation()：让被红色冥火点燃的防火生物（烈焰人、凋灵骷髅、僵尸猪灵等）也能在身上正常燃烧显示红色冥火。
 */
@Mixin(Entity.class)
public abstract class GrimFlameEntityMixin {

    @Inject(method = "clearFire", at = @At("TAIL"))
    private void artificeGunFuMaids$onClearFire(CallbackInfo ci) {
        GrimFlameManager.onVanillaClearFire((Entity) (Object) this);
    }

    @Inject(method = "displayFireAnimation", at = @At("HEAD"), cancellable = true)
    private void artificeGunFuMaids$allowGrimFlameOnFireImmune(CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity) (Object) this;
        if (self.isSpectator()) {
            return;
        }
        if (self.level().isClientSide()) {
            if (GrimFlameClientBridge.isClientMarkedBurning(self.getId())) {
                cir.setReturnValue(true);
            }
        } else if (GrimFlameManager.isGrimFlameActive(self)) {
            cir.setReturnValue(true);
        }
    }
}
