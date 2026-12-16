package com.yumi.artificegunfumaids.modifier;

import io.redspace.irons_artifice.data.ShotComponents;
import io.redspace.irons_artifice.data.ValueModifier;
import io.redspace.irons_artifice.modifier.ValueStackModifier;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.Map;
import java.util.function.Consumer;

/**
 * 幻影子弹改装件：
 * 借助原版 AMMO_CONSUME_CHANCE 与 AmmoEvent.Consume，使每次射击仅 50% 概率消耗弹匣子弹（即 50% 概率不消耗弹药）。
 */
public final class PhantomBulletModifier extends ValueStackModifier {
    public static final double SAVE_CHANCE = 0.50;

    public PhantomBulletModifier() {
        super(Map.of(
                ShotComponents.AMMO_CONSUME_CHANCE,
                new ValueModifier(-SAVE_CHANCE, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.BENEFICIAL)
        ));
    }

    @Override
    public void getDescriptionText(Consumer<Component> builder) {
        builder.accept(Component.translatable("tooltip.artifice_gunfu_maids.modifier.phantom_bullet")
                .withStyle(ChatFormatting.LIGHT_PURPLE));
    }
}
