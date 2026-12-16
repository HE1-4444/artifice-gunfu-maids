package com.yumi.artificegunfumaids.mixin;

import io.redspace.irons_artifice.item.TopLoadConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 防断档保护：当散装/顶装步枪装了扩容弹仓导致 roundsToLoad 大于原动画循环次数时，
 * 钳制 resumeFrom >= loopStart，避免换弹动画时间线回跳或卡顿。
 */
@Mixin(TopLoadConfig.class)
public abstract class TopLoadConfigMixin {

    @Shadow
    private double loopStart;

    @Inject(method = "resumeFrom", at = @At("RETURN"), cancellable = true)
    private void artificeGunFuMaids$clampResumeFromLoopStart(int roundsToLoad, CallbackInfoReturnable<Double> cir) {
        if (cir.getReturnValue() < this.loopStart) {
            cir.setReturnValue(this.loopStart);
        }
    }
}
