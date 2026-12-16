package com.yumi.artificegunfumaids.registry;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 独立创造模式物品栏标签。
 */
public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ArtificeGunFuMaids.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN_TAB = TABS.register(
            "main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.artifice_gunfu_maids"))
                    .icon(() -> new ItemStack(ModItems.MOD_TAB_ICON.get()))
                    .displayItems((params, output) -> {
                        output.accept(ModItems.DEAD_EYE_MODIFIER.get());
                        output.accept(ModItems.LUCKY_COIN_MODIFIER.get());
                        output.accept(ModItems.COPPER_EXTENDED_MAGAZINE_MODIFIER.get());
                        output.accept(ModItems.IRON_EXTENDED_MAGAZINE_MODIFIER.get());
                        output.accept(ModItems.NETHERITE_EXTENDED_MAGAZINE_MODIFIER.get());
                        output.accept(ModItems.HOLLOW_POINT_MODIFIER.get());
                        output.accept(ModItems.HOLLOW_CORE_MODIFIER.get());
                        output.accept(ModItems.ARMOR_PIERCING_MODIFIER.get());
                        output.accept(ModItems.PHANTOM_BULLET_MODIFIER.get());
                        output.accept(ModItems.LUCKY_RICOCHET_MODIFIER.get());
                        output.accept(ModItems.HEAVY_BULLET_BOX.get());
                        output.accept(ModItems.FOCUS_TRAINING_BISCUIT.get());
                        output.accept(ModItems.FOCUS_TRAINING_BISCUIT_T2.get());
                        output.accept(ModItems.DUAL_HOLSTER_BAUBLE.get());
                    })
                    .build()
    );

    public static void register(IEventBus bus) {
        TABS.register(bus);
    }

    private ModCreativeTabs() {}
}
