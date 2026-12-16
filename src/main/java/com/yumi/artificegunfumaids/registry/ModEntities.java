package com.yumi.artificegunfumaids.registry;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import com.yumi.artificegunfumaids.luckycoin.LuckyCoinEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 模组实体注册：
 * - LUCKY_COIN：由幸运硬币配件抛出的可击中弹射硬币实体。
 */
public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, ArtificeGunFuMaids.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<LuckyCoinEntity>> LUCKY_COIN =
            ENTITIES.register(
                    "lucky_coin",
                    () -> EntityType.Builder.<LuckyCoinEntity>of(LuckyCoinEntity::new, MobCategory.MISC)
                            // 略小于原版魂火硬币（0.50 x 0.50），与缩小后的视觉模型匹配
                            .sized(0.38F, 0.38F)
                            .clientTrackingRange(64)
                            .updateInterval(1)
                            .build("lucky_coin")
            );

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
    }

    private ModEntities() {}
}
