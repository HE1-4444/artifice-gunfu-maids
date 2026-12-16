package com.yumi.artificegunfumaids.registry;

import com.mojang.serialization.Codec;
import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Unit;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 物品数据组件注册：
 * - DEAD_EYE_OPTIC 挂载在装有「死神之眼战术瞄具」的枪械上（通过 ModifierItem.getPatch 注入），
 *   并配置 networkSynchronized 确保客户端同步生效。
 */
public final class ModDataComponents {
    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ArtificeGunFuMaids.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Unit>> DEAD_EYE_OPTIC =
            DATA_COMPONENTS.registerComponentType(
                    "grim_flame_possession",
                    builder -> builder
                            .persistent(Unit.CODEC)
                            .networkSynchronized(StreamCodec.unit(Unit.INSTANCE))
            );

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Unit>> LUCKY_COIN_MODIFIER =
            DATA_COMPONENTS.registerComponentType(
                    "lucky_coin_modifier",
                    builder -> builder
                            .persistent(Unit.CODEC)
                            .networkSynchronized(StreamCodec.unit(Unit.INSTANCE))
            );

    /** 每把装配幸运硬币配件的枪械独立唯一 ID，确保硬币储量与冷却进度跟随枪械本身而非绑定左右手槽位 */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> LUCKY_COIN_GUN_ID =
            DATA_COMPONENTS.registerComponentType(
                    "lucky_coin_gun_id",
                    builder -> builder
                            .persistent(Codec.STRING)
                            .networkSynchronized(ByteBufCodecs.STRING_UTF8)
            );

    public static void register(IEventBus bus) {
        DATA_COMPONENTS.register(bus);
    }

    private ModDataComponents() {}
}
