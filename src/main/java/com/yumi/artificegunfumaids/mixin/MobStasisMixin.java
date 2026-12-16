package com.yumi.artificegunfumaids.mixin;

import com.yumi.artificegunfumaids.deadeye.DeadEyeStasisTracker;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 怪物「死眼时滞」AI 冻结（取代旧版危险的 0 tick 实体停走）：
 * 正常保留 Entity.tick()、药水效果结算与受击判定，仅在持有时滞状态（含药水免疫 Boss 的追踪器记录）时跳过 Mob AI 思考与寻路推动。
 */
@Mixin(Mob.class)
public abstract class MobStasisMixin {

    @Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
    private void artificeGunFuMaids$freezeStasisMobAi(CallbackInfo ci) {
        Mob self = (Mob) (Object) this;
        if (DeadEyeStasisTracker.isInStasis(self)) {
            DeadEyeStasisTracker.enforceNonPlayerStasis(self);
            ci.cancel();
        }
    }
}
