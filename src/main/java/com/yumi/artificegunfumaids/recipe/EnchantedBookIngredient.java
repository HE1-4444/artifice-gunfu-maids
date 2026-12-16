package com.yumi.artificegunfumaids.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.yumi.artificegunfumaids.registry.ModIngredientTypes;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.neoforge.common.crafting.ICustomIngredient;
import net.neoforged.neoforge.common.crafting.IngredientType;

import java.util.stream.Stream;

/**
 * 自定义附魔书合成原料：
 * - 只要物品是附魔书且其 stored_enchantments 中包含指定附魔（等级 >= minLevel）即匹配成功，
 *   允许玩家使用带有多条附魔的复合附魔书（如「无限 + 耐久」），避免严苛组件全等匹配导致无法合成。
 * - 同时在 JEI / EMI / 原版配方书中正确展示带有目标附魔光效的附魔书图标。
 */
public record EnchantedBookIngredient(Holder<Enchantment> enchantment, int minLevel) implements ICustomIngredient {

    public static final MapCodec<EnchantedBookIngredient> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Enchantment.CODEC.fieldOf("enchantment").forGetter(EnchantedBookIngredient::enchantment),
            Codec.INT.optionalFieldOf("min_level", 1).forGetter(EnchantedBookIngredient::minLevel)
    ).apply(instance, EnchantedBookIngredient::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, EnchantedBookIngredient> STREAM_CODEC = StreamCodec.composite(
            Enchantment.STREAM_CODEC, EnchantedBookIngredient::enchantment,
            ByteBufCodecs.VAR_INT, EnchantedBookIngredient::minLevel,
            EnchantedBookIngredient::new
    );

    @Override
    public boolean test(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.is(Items.ENCHANTED_BOOK)) {
            return false;
        }
        ItemEnchantments stored = stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
        return stored.getLevel(enchantment) >= minLevel;
    }

    @Override
    public Stream<ItemStack> getItems() {
        int displayLevel = Math.max(1, minLevel);
        return Stream.of(EnchantedBookItem.createForEnchantment(new EnchantmentInstance(enchantment, displayLevel)));
    }

    @Override
    public boolean isSimple() {
        return false;
    }

    @Override
    public IngredientType<?> getType() {
        return ModIngredientTypes.ENCHANTED_BOOK.get();
    }
}
