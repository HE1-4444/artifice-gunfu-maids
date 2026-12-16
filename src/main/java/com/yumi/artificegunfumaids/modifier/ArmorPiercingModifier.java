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
 * 穿甲弹头改装件：
 * - 实弹结算护甲减免时无视目标 40% 护甲值与韧性（累计叠加上限 90%）；
 * - 副作用：附带 90% 子弹速度（-10% 弹速）。
 */
public final class ArmorPiercingModifier implements GunModifier {
    public static final double PIERCE_RATIO = 0.40;
    public static final double BULLET_SPEED_DELTA = -0.10;

    private static final ValueModifier BULLET_SPEED_PENALTY = new ValueModifier(
            BULLET_SPEED_DELTA,
            ValueModifier.Operation.MULTIPLY_TOTAL,
            ValueModifier.Type.HARMFUL
    );

    @Override
    public void apply(ShotComponentMap components) {
        components.modifyValue(
                CustomShotComponents.ARMOR_PIERCING,
                new ValueModifier(PIERCE_RATIO, ValueModifier.Operation.ADD, ValueModifier.Type.BENEFICIAL)
        );
        components.modifyValue(ShotComponents.BULLET_SPEED, BULLET_SPEED_PENALTY);
    }

    @Override
    public void getDescriptionText(Consumer<Component> builder) {
        builder.accept(Component.translatable("tooltip.artifice_gunfu_maids.modifier.armor_piercing")
                .withStyle(ChatFormatting.AQUA));
        builder.accept(Utils.formatValueModifierDescription(BULLET_SPEED_PENALTY, ShotComponents.BULLET_SPEED));
    }
}
