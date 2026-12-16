package com.yumi.artificegunfumaids.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.inventory.handler.BaubleItemHandler;
import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import com.yumi.artificegunfumaids.registry.ModItems;

/**
 * 女仆战斗能力加成快照（全面改由女仆好感度 0~3 级自然驱动成长）：
 * - 好感度 0 级：基础射程与标准枪械操控；
 * - 好感度 1 / 2 / 3 级：逐级提升索敌射程、射速、散射精准度、换弹速度、聚焦回稳与移动目标提前量预判；
 * - 「双枪快拔协同挂带」仍独立作为饰品减免双持惩罚；食用「左轮/火铳状饼干」获得的「专注」药水效果则由 FocusEffectEvents 独立叠加。
 */
public record MaidCombatBonus(
        int favorabilityLevel,
        boolean hasDualHolster,
        float attackRange,
        float fireRateBoost,
        float fireIntervalScale,
        float spreadMultiplier,
        float reloadSpeedBoost,
        float focusRecoveryMultiplier,
        float leadPredictionFactor,
        float dualPenaltyReduction
) {
    public boolean hasFavorabilityBonus() {
        return favorabilityLevel > 0;
    }

    public static MaidCombatBonus of(EntityMaid maid) {
        if (maid == null) {
            return new MaidCombatBonus(
                    0, false, Config.MAID_BASE_RANGE.get().floatValue(),
                    1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 0.0f, 0.0f
            );
        }

        int fav = 0;
        try {
            fav = Math.max(0, Math.min(3, maid.getFavorabilityManager().getLevel()));
        } catch (RuntimeException ignored) {
            fav = 0;
        }

        BaubleItemHandler baubles = maid.getMaidBauble();
        boolean hasHolster = (baubles != null && baubles.containsItem(ModItems.DUAL_HOLSTER_BAUBLE.get()))
                || DualWieldHelper.hasPlayerDualHolster(maid);

        float range = Config.MAID_BASE_RANGE.get().floatValue()
                + fav * Config.MAID_BASE_FAVORABILITY_RANGE_STEP.get().floatValue();
        double rateBoost = 1.0;
        float spreadMult = 1.0f;
        float reloadBoost = 1.0f;
        float focusRecovery = 1.0f;
        float leadFactor = 0.0f;

        boolean allowLead = Config.MAID_BISCUIT_LEAD_PREDICTION.get();
        double cfgRateBoost = Math.max(1.0, Config.MAID_BISCUIT_FIRE_RATE_MULTIPLIER.get());
        double cfgRangeBonus = Config.MAID_BISCUIT_RANGE_BONUS.get();
        float cfgSpreadMult = Config.MAID_BISCUIT_SPREAD_MULTIPLIER.get().floatValue();

        switch (fav) {
            case 1 -> {
                // 好感度 1 级：原 I 级成长档位
                range += (float) Math.round(cfgRangeBonus * 0.55);
                rateBoost = 1.0 + (cfgRateBoost - 1.0) * 0.48;
                spreadMult = Math.max(0.25f, Math.min(0.95f, 1.0f - (1.0f - cfgSpreadMult) * 0.48f));
                reloadBoost = 1.10f;
                focusRecovery = 1.15f;
                if (allowLead) {
                    leadFactor = 0.35f;
                }
            }
            case 2 -> {
                // 好感度 2 级：原 II 级成长档位
                range += (float) cfgRangeBonus + Config.MAID_BISCUIT_FAVORABILITY_STEP.get().floatValue();
                rateBoost = cfgRateBoost;
                spreadMult = Math.max(0.20f, cfgSpreadMult);
                reloadBoost = 1.20f;
                focusRecovery = 1.30f;
                if (allowLead) {
                    leadFactor = 0.70f;
                }
            }
            case 3 -> {
                // 好感度 3 级：满好感大师档位
                range += (float) Math.round(cfgRangeBonus * 1.45) + Config.MAID_BISCUIT_FAVORABILITY_STEP.get().floatValue() * 2.0f;
                rateBoost = Math.max(1.50, cfgRateBoost * 1.15);
                spreadMult = Math.max(0.15f, cfgSpreadMult - 0.15f);
                reloadBoost = 1.30f;
                focusRecovery = 1.45f;
                if (allowLead) {
                    leadFactor = 0.95f;
                }
            }
            default -> {
            }
        }

        float intervalScale = (float) (1.0 / Math.max(1.0, rateBoost));
        float dualReduction = hasHolster ? 0.55f : 0.0f;
        return new MaidCombatBonus(
                fav,
                hasHolster,
                range,
                (float) rateBoost,
                intervalScale,
                spreadMult,
                reloadBoost,
                focusRecovery,
                leadFactor,
                dualReduction
        );
    }
}
