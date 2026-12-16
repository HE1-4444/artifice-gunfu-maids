package com.yumi.artificegunfumaids.luckycoin.client;

import com.yumi.artificegunfumaids.registry.ModEntities;
import net.minecraft.client.KeyMapping;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

/**
 * 幸运硬币客户端注册入口：
 * 1. 注册可自定义抛币快捷键（默认 C 键）；
 * 2. 注册 LuckyCoinEntity 实体渲染器。
 */
public final class LuckyCoinKeybinds {
    public static final String KEY_CATEGORY = "key.categories.artifice_gunfu_maids";

    public static final KeyMapping TOSS_LUCKY_COIN = new KeyMapping(
            "key.artifice_gunfu_maids.toss_lucky_coin",
            GLFW.GLFW_KEY_C,
            KEY_CATEGORY
    );

    private LuckyCoinKeybinds() {}

    public static void init(IEventBus modEventBus) {
        modEventBus.addListener(LuckyCoinKeybinds::onRegisterKeyMappings);
        modEventBus.addListener(LuckyCoinKeybinds::onRegisterRenderers);
    }

    private static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(TOSS_LUCKY_COIN);
    }

    private static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.LUCKY_COIN.get(), LuckyCoinRenderer::new);
    }
}
