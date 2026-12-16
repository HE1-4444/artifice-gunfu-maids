package com.yumi.artificegunfumaids.mixin.client;

import com.yumi.artificegunfumaids.deadeye.client.DeadEyeClientState;
import com.yumi.artificegunfumaids.luckycoin.LuckyCoinEntity;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.entity.PartEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 将被死神之眼锁定的目标高亮颜色覆写：
 * - 幸运硬币呈现璀璨金色 (0xFFD700)；
 * - 敌人与多部件 Boss 子部件呈现醒目绯红色 (0xFF2828)。
 */
@Mixin(Entity.class)
public abstract class EntityTeamColorMixin {

    @Shadow
    public abstract int getId();

    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
    private void artificeGunFuMaids$redDeadEyeGlowColor(CallbackInfoReturnable<Integer> cir) {
        if (DeadEyeClientState.isMarked(this.getId())) {
            if (((Object) this) instanceof LuckyCoinEntity) {
                cir.setReturnValue(0xFFD700);
            } else {
                cir.setReturnValue(0xFF2828);
            }
            return;
        }
        if (((Object) this) instanceof PartEntity<?> part && part.getParent() != null
                && DeadEyeClientState.isMarked(part.getParent().getId())) {
            cir.setReturnValue(0xFF2828);
        }
    }
}
