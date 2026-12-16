package com.yumi.artificegunfumaids.registry;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * 数据包标签：
 * - DUAL_WIELDABLE_PISTOLS：允许双持的手枪白名单，玩家/作者后续自制手枪只需加进此标签即可双持。
 * - DUAL_WIELD_BLACKLIST：强制禁止双持的黑名单。
 */
public final class ModTags {
    public static final TagKey<Item> DUAL_WIELDABLE_PISTOLS = TagKey.create(
            Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "dual_wieldable_pistols")
    );

    public static final TagKey<Item> DUAL_WIELD_BLACKLIST = TagKey.create(
            Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "dual_wield_blacklist")
    );

    private ModTags() {}
}
