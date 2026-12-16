package com.yumi.artificegunfumaids.modifier;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import io.redspace.irons_artifice.data.ComponentType;
import io.redspace.irons_artifice.data.Value;
import net.minecraft.resources.ResourceLocation;

/**
 * 扩展巧械模组射击组件：
 * 提供空尖弹头、空心弹头、穿甲弹头、扩容弹仓容量百分比/保底增容供子弹Profile与事件系统读取。
 */
public final class CustomShotComponents {
    public static final ComponentType<Value> HOLLOW_POINT = new ComponentType<>(
            ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "hollow_point"),
            () -> Value.of(0),
            ComponentType.Sentiment.POSITIVE
    );

    public static final ComponentType<Value> HOLLOW_CORE = new ComponentType<>(
            ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "hollow_core"),
            () -> Value.of(0),
            ComponentType.Sentiment.POSITIVE
    );

    public static final ComponentType<Value> ARMOR_PIERCING = new ComponentType<>(
            ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "armor_piercing"),
            () -> Value.of(0),
            ComponentType.Sentiment.POSITIVE
    );

    public static final ComponentType<Value> TRUE_ARMOR_PIERCE = new ComponentType<>(
            ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "true_armor_pierce"),
            () -> Value.of(0),
            ComponentType.Sentiment.POSITIVE
    );

    public static final ComponentType<Value> EXTENDED_MAG_PERCENT = new ComponentType<>(
            ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "extended_mag_percent"),
            () -> Value.of(0),
            ComponentType.Sentiment.POSITIVE
    );

    public static final ComponentType<Value> EXTENDED_MAG_MIN_BONUS = new ComponentType<>(
            ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "extended_mag_min_bonus"),
            () -> Value.of(0),
            ComponentType.Sentiment.POSITIVE
    );

    public static final ComponentType<Value> LUCKY_RICOCHET = new ComponentType<>(
            ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "lucky_ricochet"),
            () -> Value.of(0),
            ComponentType.Sentiment.POSITIVE
    );

    private CustomShotComponents() {
    }
}
