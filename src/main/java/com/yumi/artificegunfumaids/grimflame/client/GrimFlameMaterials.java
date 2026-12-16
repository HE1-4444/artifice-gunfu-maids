package com.yumi.artificegunfumaids.grimflame.client;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.Material;
import net.minecraft.resources.ResourceLocation;

/**
 * 红色「冥火」双层动态火焰材质定义（自动由 blocks 图集加载 textures/block/grim_flame_0 & 1）。
 */
public final class GrimFlameMaterials {
    public static final Material GRIM_FLAME_0 = new Material(
            TextureAtlas.LOCATION_BLOCKS,
            ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "block/grim_flame_0")
    );
    public static final Material GRIM_FLAME_1 = new Material(
            TextureAtlas.LOCATION_BLOCKS,
            ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "block/grim_flame_1")
    );

    private GrimFlameMaterials() {}
}
