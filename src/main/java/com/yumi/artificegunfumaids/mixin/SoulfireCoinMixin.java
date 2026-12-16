package com.yumi.artificegunfumaids.mixin;

import com.yumi.artificegunfumaids.deadeye.DeadEyeClientBridge;
import com.yumi.artificegunfumaids.soulcoin.SoulfireCoinTracker;
import io.redspace.irons_artifice.entity.SoulfireCoin;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 魂火硬币在死神之眼激活期间的半空悬停控制：
 * 弹出飘浮约 10 tick（已超过 5 tick 装弹保护期）后停在空中，暂停重力与寿命倒计时，方便点射追击。
 */
@Mixin(SoulfireCoin.class)
public abstract class SoulfireCoinMixin {

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void artificeGunFuMaids$hoverCoinDuringDeadEye(CallbackInfo ci) {
        SoulfireCoin self = (SoulfireCoin) (Object) this;
        if (!self.level().isClientSide()) {
            if (SoulfireCoinTracker.shouldHoverCoin(self)) {
                SoulfireCoinTracker.tickHoveringCoin(self);
                ci.cancel();
            } else {
                SoulfireCoinTracker.releaseHoverIfEnded(self);
            }
        } else if (DeadEyeClientBridge.isAnyDeadEyeActiveClient()
                && self.tickCount >= SoulfireCoinTracker.DEAD_EYE_HOVER_DRIFT_TICKS
                && self.getDeltaMovement().lengthSqr() < 1.0e-4) {
            self.setInvulnerable(false);
            self.setOldPosAndRot();
            self.setDeltaMovement(Vec3.ZERO);
            if (self.getRandom().nextFloat() < 0.25f) {
                double y = self.getY() + self.getBbHeight() * 0.5;
                self.level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, self.getX(), y, self.getZ(), 0, 0.015, 0);
            }
            ci.cancel();
        }
    }
}
