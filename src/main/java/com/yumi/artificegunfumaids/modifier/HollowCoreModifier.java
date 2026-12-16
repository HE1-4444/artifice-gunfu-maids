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
 * 空心弹头改装件（承接旧版空尖弹机制并强化弹速）：
 * - 120% 子弹速度（+20% 弹速倍率）；
 * - 命中无护甲目标伤害 +25%，但对穿戴护甲/拥有护甲值的目标伤害 -20%。
 */
public final class HollowCoreModifier implements GunModifier {
    public static final double BULLET_SPEED_BONUS_DELTA = 0.20;

    private static final ValueModifier BULLET_SPEED_BONUS = new ValueModifier(
            BULLET_SPEED_BONUS_DELTA,
            ValueModifier.Operation.MULTIPLY_TOTAL,
            ValueModifier.Type.BENEFICIAL
    );

    @Override
    public void apply(ShotComponentMap components) {
        components.modifyValue(
                CustomShotComponents.HOLLOW_CORE,
                new ValueModifier(1.0, ValueModifier.Operation.ADD, ValueModifier.Type.BENEFICIAL)
        );
        components.modifyValue(ShotComponents.BULLET_SPEED, BULLET_SPEED_BONUS);
    }

    @Override
    public void getDescriptionText(Consumer<Component> builder) {
        builder.accept(Utils.formatValueModifierDescription(BULLET_SPEED_BONUS, ShotComponents.BULLET_SPEED));
        builder.accept(Component.translatable("tooltip.artifice_gunfu_maids.modifier.hollow_core.bonus")
                .withStyle(ChatFormatting.GREEN));
        builder.accept(Component.translatable("tooltip.artifice_gunfu_maids.modifier.hollow_core.penalty")
                .withStyle(ChatFormatting.RED));
    }
}
