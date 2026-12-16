package com.yumi.artificegunfumaids.modifier;

import io.redspace.irons_artifice.data.ShotComponentMap;
import io.redspace.irons_artifice.data.ShotComponents;
import io.redspace.irons_artifice.data.ValueModifier;
import io.redspace.irons_artifice.modifier.GunModifier;
import io.redspace.irons_artifice.utils.Utils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * 弹槽改装件（铜制快装减容 / 钢铁扩容 / 下界合金扩容）：
 * - capacityBonusPercent > 0：按原弹匣容量百分比向上取整扩容（带保底至少 +N 发），并附带装填速度减成；
 * - capacityBonusPercent < 0：按百分比缩减弹匣容量（如 -0.20 = 80% 容量，至少保留 1 发），大幅提升装填速度（如 +40% = 140%）并提升射速（如 +10% = 110%）；
 *   若安装在基础弹容为 1 发的单发武器上，弹容不减为 0，而是在装填加成基础上减少 singleShotReloadPenalty（140% -> 125%），
 *   并将射速加成替换为子弹速度加成（+5% = 105% 子弹速度）。
 */
public final class ExtendedMagazineModifier implements GunModifier {
    private final double capacityBonusPercent;
    private final int minBonusRounds;
    private final double reloadSpeedDelta;
    private final double fireRateDelta;
    private final double singleShotReloadPenalty;
    private final double singleShotBulletSpeedDelta;
    private final ValueModifier reloadSpeedModifier;
    private final ValueModifier fireRateModifier;

    public ExtendedMagazineModifier(double capacityBonusPercent, int minBonusRounds, double reloadSpeedDelta) {
        this(capacityBonusPercent, minBonusRounds, reloadSpeedDelta, 0.0, 0.0, 0.0);
    }

    public ExtendedMagazineModifier(
            double capacityBonusPercent,
            int minBonusRounds,
            double reloadSpeedDelta,
            double fireRateDelta,
            double singleShotReloadPenalty,
            double singleShotBulletSpeedDelta
    ) {
        this.capacityBonusPercent = capacityBonusPercent;
        this.minBonusRounds = minBonusRounds;
        this.reloadSpeedDelta = reloadSpeedDelta;
        this.fireRateDelta = fireRateDelta;
        this.singleShotReloadPenalty = Math.max(0.0, singleShotReloadPenalty);
        this.singleShotBulletSpeedDelta = singleShotBulletSpeedDelta;
        this.reloadSpeedModifier = new ValueModifier(
                reloadSpeedDelta,
                ValueModifier.Operation.MULTIPLY_TOTAL,
                reloadSpeedDelta >= 0.0 ? ValueModifier.Type.BENEFICIAL : ValueModifier.Type.HARMFUL
        );
        this.fireRateModifier = new ValueModifier(
                fireRateDelta,
                ValueModifier.Operation.MULTIPLY_TOTAL,
                fireRateDelta >= 0.0 ? ValueModifier.Type.BENEFICIAL : ValueModifier.Type.HARMFUL
        );
    }

    public double capacityBonusPercent() {
        return capacityBonusPercent;
    }

    public int minBonusRounds() {
        return minBonusRounds;
    }

    public double reloadSpeedDelta() {
        return reloadSpeedDelta;
    }

    public double fireRateDelta() {
        return fireRateDelta;
    }

    public double singleShotReloadPenalty() {
        return singleShotReloadPenalty;
    }

    public double singleShotBulletSpeedDelta() {
        return singleShotBulletSpeedDelta;
    }

    @Override
    public void apply(ShotComponentMap components) {
        components.modifyValue(
                CustomShotComponents.EXTENDED_MAG_PERCENT,
                new ValueModifier(
                        capacityBonusPercent,
                        ValueModifier.Operation.ADD,
                        capacityBonusPercent >= 0.0 ? ValueModifier.Type.BENEFICIAL : ValueModifier.Type.HARMFUL
                )
        );
        if (minBonusRounds != 0) {
            components.modifyValue(
                    CustomShotComponents.EXTENDED_MAG_MIN_BONUS,
                    new ValueModifier(minBonusRounds, ValueModifier.Operation.ADD, ValueModifier.Type.BENEFICIAL)
            );
        }
        if (Math.abs(reloadSpeedModifier.amount()) > 1.0e-6) {
            components.modifyValue(ShotComponents.RELOAD_SPEED_MULTIPLIER, reloadSpeedModifier);
        }
        if (Math.abs(fireRateModifier.amount()) > 1.0e-6) {
            components.modifyValue(ShotComponents.FIRE_RATE, fireRateModifier);
        }
    }

    @Override
    public void getDescriptionText(Consumer<Component> builder) {
        if (capacityBonusPercent < 0.0) {
            int remainPct = Math.max(1, (int) Math.round((1.0 + capacityBonusPercent) * 100.0));
            builder.accept(Component.translatable("tooltip.artifice_gunfu_maids.modifier.ext_mag.cap_reduce", remainPct)
                    .withStyle(ChatFormatting.RED));
        } else {
            int capPct = (int) Math.round(capacityBonusPercent * 100.0);
            builder.accept(Component.translatable("tooltip.artifice_gunfu_maids.modifier.ext_mag.cap", capPct, minBonusRounds)
                    .withStyle(ChatFormatting.GREEN));
        }
        if (Math.abs(reloadSpeedModifier.amount()) > 1.0e-6) {
            builder.accept(Utils.formatValueModifierDescription(reloadSpeedModifier, ShotComponents.RELOAD_SPEED_MULTIPLIER));
        }
        if (Math.abs(fireRateModifier.amount()) > 1.0e-6) {
            builder.accept(Utils.formatValueModifierDescription(fireRateModifier, ShotComponents.FIRE_RATE));
        }
        if (singleShotReloadPenalty > 1.0e-6 && reloadSpeedDelta > 0.0) {
            int reducedReloadPct = Math.max(1, (int) Math.round((1.0 + Math.max(0.0, reloadSpeedDelta - singleShotReloadPenalty)) * 100.0));
            int bulletSpeedPct = Math.max(1, (int) Math.round((1.0 + singleShotBulletSpeedDelta) * 100.0));
            builder.accept(Component.translatable(
                    "tooltip.artifice_gunfu_maids.modifier.ext_mag.single_shot_note",
                    reducedReloadPct,
                    bulletSpeedPct
            ).withStyle(ChatFormatting.GRAY));
        }
    }
}
