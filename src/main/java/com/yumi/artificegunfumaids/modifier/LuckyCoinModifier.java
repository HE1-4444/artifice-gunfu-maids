package com.yumi.artificegunfumaids.modifier;

import com.yumi.artificegunfumaids.registry.ModDataComponents;
import io.redspace.irons_artifice.data.ShotComponentMap;
import io.redspace.irons_artifice.modifier.GunModifier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Unit;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * 「幸运硬币」枪械配件：
 * 1. 通过 getPatch() 写入 LUCKY_COIN_MODIFIER 组件，解锁快捷键抛币与子弹 UI 上方的储币指示器；
 * 2. 最多储存 2 枚硬币，使用后进入冷却变灰；硬币下落速度为原版魂火硬币的 1.5 倍；
 * 3. 子弹击中硬币时赋予自身幸运效果、精准弹射向附近敌人，造成 200% 伤害且无视护甲，并可与死神之眼联动。
 */
public final class LuckyCoinModifier implements GunModifier {

    @Override
    public void apply(ShotComponentMap components) {
        // 配件效果通过快捷键抛币与击中硬币时的弹道强化触发，不修改普通射击面板
    }

    @Override
    public Optional<DataComponentPatch> getPatch() {
        return Optional.of(
                DataComponentPatch.builder()
                        .set(ModDataComponents.LUCKY_COIN_MODIFIER.get(), Unit.INSTANCE)
                        .build()
        );
    }

    @Override
    public void getDescriptionText(Consumer<Component> builder) {
        Component keyDisplay = Component.literal("[")
                .append(Component.keybind("key.artifice_gunfu_maids.toss_lucky_coin"))
                .append("]")
                .withStyle(ChatFormatting.WHITE);
        builder.accept(Component.translatable("tooltip.artifice_gunfu_maids.lucky_coin.summary", keyDisplay)
                .withStyle(ChatFormatting.GOLD));
        builder.accept(Component.translatable("tooltip.artifice_gunfu_maids.lucky_coin.detail1").withStyle(ChatFormatting.YELLOW));
        builder.accept(Component.translatable("tooltip.artifice_gunfu_maids.lucky_coin.detail3").withStyle(ChatFormatting.GRAY));
    }
}
