package com.yumi.artificegunfumaids.mixin;

import com.yumi.artificegunfumaids.modifier.CustomShotComponents;
import io.redspace.irons_artifice.damage.DamageSources;
import io.redspace.irons_artifice.entity.Bullet;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 穿甲弹头核心护甲削弱注入：
 * 当实弹携带 ARMOR_PIERCING 配件时，按穿甲比例（单枚 40%，累计叠加上限 90%）无视目标护甲与护甲韧性。
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityArmorMixin {

    @Shadow
    protected abstract void hurtArmor(DamageSource damageSource, float damageAmount);

    @Inject(method = "getDamageAfterArmorAbsorb", at = @At("HEAD"), cancellable = true)
    private void artificeGunFuMaids$applyBulletArmorPiercing(
            DamageSource damageSource,
            float damageAmount,
            CallbackInfoReturnable<Float> cir
    ) {
        if (damageSource.is(DamageTypeTags.BYPASSES_ARMOR) || damageSource.is(DamageSources.SOUL_DAMAGE_TYPE)) {
            return;
        }
        if (!(damageSource.getDirectEntity() instanceof Bullet bullet)) {
            return;
        }
        // 幸运硬币弹射等 100% 真穿甲效果：直接跳过所有护甲与护甲韧性减伤
        if (bullet.getProfile().value(CustomShotComponents.TRUE_ARMOR_PIERCE) >= 1.0) {
            cir.setReturnValue(damageAmount);
            return;
        }
        double ap = bullet.getProfile().value(CustomShotComponents.ARMOR_PIERCING);
        if (ap <= 0.0) {
            return;
        }

        double effectivePierce = Math.min(0.90, ap);
        float keep = (float) Math.max(0.0, 1.0 - effectivePierce);
        LivingEntity self = (LivingEntity) (Object) this;
        this.hurtArmor(damageSource, damageAmount);

        float effectiveArmor = self.getArmorValue() * keep;
        float effectiveToughness = (float) self.getAttributeValue(Attributes.ARMOR_TOUGHNESS) * keep;
        float reduced = CombatRules.getDamageAfterAbsorb(self, damageAmount, damageSource, effectiveArmor, effectiveToughness);
        cir.setReturnValue(reduced);
    }
}
