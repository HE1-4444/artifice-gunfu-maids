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
 * 空尖弹头改装件：
 * - 110% 伤害（+10% 伤害倍率）；
 * - 命中降低敌人移速 5 秒（缓慢 I）；
 * - 1.5 秒内连续命中同一敌人会刷新时效并叠层增伤，每下 +2%，最高叠加至 +50%；
 * - 副作用：+1 子弹散射（沿用铁艺军械官方 ADD 写法）。
 */
public final class HollowPointModifier implements GunModifier {
    public static final double DAMAGE_BONUS_RATIO = 0.10;
    public static final double SPREAD_PENALTY_ADD = 1.0;

    private static final ValueModifier DAMAGE_BONUS = new ValueModifier(
            DAMAGE_BONUS_RATIO,
            ValueModifier.Operation.MULTIPLY_TOTAL,
            ValueModifier.Type.BENEFICIAL
    );

    private static final ValueModifier SPREAD_PENALTY = new ValueModifier(
            SPREAD_PENALTY_ADD,
            ValueModifier.Operation.ADD,
            ValueModifier.Type.HARMFUL
    );

    @Override
    public void apply(ShotComponentMap components) {
        components.modifyValue(
                CustomShotComponents.HOLLOW_POINT,
                new ValueModifier(1.0, ValueModifier.Operation.ADD, ValueModifier.Type.BENEFICIAL)
        );
        components.modifyValue(ShotComponents.DAMAGE, DAMAGE_BONUS);
        components.modifyValue(ShotComponents.SPREAD, SPREAD_PENALTY);
    }

    @Override
    public void getDescriptionText(Consumer<Component> builder) {
        builder.accept(Utils.formatValueModifierDescription(DAMAGE_BONUS, ShotComponents.DAMAGE));
        builder.accept(Component.translatable("tooltip.artifice_gunfu_maids.modifier.hollow_point.slow")
                .withStyle(ChatFormatting.GREEN));
        builder.accept(Component.translatable("tooltip.artifice_gunfu_maids.modifier.hollow_point.ramp")
                .withStyle(ChatFormatting.GREEN));
        builder.accept(Utils.formatValueModifierDescription(SPREAD_PENALTY, ShotComponents.SPREAD));
    }
}
