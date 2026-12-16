package com.yumi.artificegunfumaids.registry;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import com.yumi.artificegunfumaids.recipe.EnchantedBookIngredient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.crafting.IngredientType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * 自定义配方原料类型注册表。
 */
public final class ModIngredientTypes {
    public static final DeferredRegister<IngredientType<?>> INGREDIENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.INGREDIENT_TYPES, ArtificeGunFuMaids.MOD_ID);

    public static final DeferredHolder<IngredientType<?>, IngredientType<EnchantedBookIngredient>> ENCHANTED_BOOK =
            INGREDIENT_TYPES.register("enchanted_book",
                    () -> new IngredientType<>(EnchantedBookIngredient.CODEC, EnchantedBookIngredient.STREAM_CODEC));

    public static void register(IEventBus modEventBus) {
        INGREDIENT_TYPES.register(modEventBus);
    }

    private ModIngredientTypes() {}
}
