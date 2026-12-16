package com.yumi.artificegunfumaids.mixin;

import com.yumi.artificegunfumaids.effect.FocusEffect;
import io.redspace.irons_artifice.data.RecoilState;
import io.redspace.irons_artifice.registry.DataAttachmentRegistry;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 「专注」效果服务端后坐偏移回稳加速：
 * 当射击者带有「专注」状态时，按每级 +10% 加速 RecoilState 随时间的指数衰减，使连续射击更早恢复准度。
 */
@Mixin(value = RecoilState.class, remap = false)
public abstract class RecoilStateMixin {

    @Inject(method = "current", at = @At("HEAD"), cancellable = true)
    private static void artificeGunFuMaids$accelerateRecoilRecovery(
            LivingEntity entity,
            long now,
            CallbackInfoReturnable<RecoilState> cir
    ) {
        double mult = FocusEffect.getRecoverySpeedMultiplier(entity);
        if (mult <= 1.0) {
            return;
        }
        RecoilState prev = entity.getData(DataAttachmentRegistry.RECOIL);
        int elapsed = (int) Math.max(0L, now - prev.tick());
        if (elapsed <= 0) {
            cir.setReturnValue(prev);
            return;
        }
        float factor = (float) Math.pow(0.75, elapsed * mult);
        cir.setReturnValue(new RecoilState(prev.pitch() * factor, prev.yaw() * factor, now));
    }
}
