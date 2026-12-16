package com.yumi.artificegunfumaids.effect;

import com.yumi.artificegunfumaids.registry.ModMobEffects;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;

/**
 * 「专注」正面战术药水效果（玩家与车万女仆等持枪生物均可受益）：
 * - 每级按铁艺军械官方 ADD 写法直接降低 0.2 点子弹散射（相当于在原先 10% 基础上强化至 20% / -0.2）；
 * - 每级提升 10% 射速；
 * - 每级加快 10% 瞄准扩散/后坐回稳与聚焦恢复；
 * - 每级提升 10% 填装速度。
 */
public class FocusEffect extends MobEffect {
    public static final double PER_LEVEL_STEP = 0.10;
    /** 官方 ADD 散射减免步长：每级 -0.2 点子弹散射 */
    public static final double SPREAD_REDUCTION_PER_LEVEL_ADD = 0.20;

    public FocusEffect() {
        super(MobEffectCategory.BENEFICIAL, 0xE8B94B);
    }

    /**
     * 返回实体当前的「专注」有效等级（无效果返回 0，I 级返回 1，III 级返回 3）。
     */
    public static int getLevel(@Nullable LivingEntity entity) {
        if (entity == null) {
            return 0;
        }
        MobEffectInstance inst = entity.getEffect(ModMobEffects.FOCUS);
        if (inst == null) {
            return 0;
        }
        return Math.max(1, inst.getAmplifier() + 1);
    }

    /**
     * 每级 +10% 的基础增幅比例（I 级 = 0.10，III 级 = 0.30）。
     */
    public static double getPerLevelBonus(@Nullable LivingEntity entity) {
        return getLevel(entity) * PER_LEVEL_STEP;
    }

    /**
     * 每级 -0.2 点子弹散射减免（I 级 = 0.2，III 级 = 0.6）。
     */
    public static double getSpreadReductionAdd(@Nullable LivingEntity entity) {
        return getLevel(entity) * SPREAD_REDUCTION_PER_LEVEL_ADD;
    }

    /**
     * 每级 +10% 的瞄准扩散与后坐回稳速率倍率（无效果 = 1.0，I 级 = 1.1，III 级 = 1.3）。
     */
    public static double getRecoverySpeedMultiplier(@Nullable LivingEntity entity) {
        return 1.0 + getPerLevelBonus(entity);
    }
}
