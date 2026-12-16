package com.yumi.artificegunfumaids.dualwield.client;

import net.minecraft.client.renderer.entity.ArmorStandRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * 客户端注册双枪挂带穿戴渲染层到玩家皮肤（宽/窄臂）与盔甲架。
 */
public final class DualHolsterClientSetup {

    private DualHolsterClientSetup() {
    }

    public static void init(IEventBus modEventBus) {
        modEventBus.addListener(DualHolsterClientSetup::onAddLayers);
    }

    private static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new DualHolsterArmorLayer<>(playerRenderer));
            }
        }
        if (event.getRenderer(EntityType.ARMOR_STAND) instanceof ArmorStandRenderer armorStandRenderer) {
            armorStandRenderer.addLayer(new DualHolsterArmorLayer<>(armorStandRenderer));
        }
    }
}
