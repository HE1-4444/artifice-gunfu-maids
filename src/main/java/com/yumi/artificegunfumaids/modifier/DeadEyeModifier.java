package com.yumi.artificegunfumaids.modifier;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import com.yumi.artificegunfumaids.registry.ModDataComponents;
import io.redspace.irons_artifice.data.ShotComponents;
import io.redspace.irons_artifice.data.ValueModifier;
import io.redspace.irons_artifice.modifier.ValueStackModifier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Unit;

import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * 「死神之眼战术瞄具」枪械改装件：
 * 1. 通过 getPatch() 写入 ModDataComponents.DEAD_EYE_OPTIC，让枪支持轻度变焦瞄准与死神之眼时停。
 * 2. 本身减少常态散布（-0.8 ADD），核心爆发留给死神之眼激活阶段（99%聚焦 + 1.5x 伤害）。
 */
public class DeadEyeModifier extends ValueStackModifier {
    public static final ResourceLocation ATTACHMENT_KEY = ResourceLocation.fromNamespaceAndPath(
            ArtificeGunFuMaids.MOD_ID, "grim_flame_possession"
    );

    public DeadEyeModifier() {
        super(Map.of(
                ShotComponents.SPREAD,
                new ValueModifier(-0.8, ValueModifier.Operation.ADD, ValueModifier.Type.BENEFICIAL)
        ));
    }

    @Override
    public Optional<DataComponentPatch> getPatch() {
        return Optional.of(
                DataComponentPatch.builder()
                        .set(ModDataComponents.DEAD_EYE_OPTIC.get(), Unit.INSTANCE)
                        .build()
        );
    }

    @Override
    public void getDescriptionText(Consumer<Component> out) {
        out.accept(Component.translatable("tooltip.artifice_gunfu_maids.dead_eye.detail1").withStyle(ChatFormatting.GRAY));
        out.accept(Component.translatable("tooltip.artifice_gunfu_maids.dead_eye.detail2").withStyle(ChatFormatting.GRAY));
        out.accept(Component.translatable("tooltip.artifice_gunfu_maids.dead_eye.detail3").withStyle(ChatFormatting.RED));
        out.accept(Component.translatable("tooltip.artifice_gunfu_maids.dead_eye.cooldown").withStyle(ChatFormatting.DARK_AQUA));
        super.getDescriptionText(out);
    }
}
