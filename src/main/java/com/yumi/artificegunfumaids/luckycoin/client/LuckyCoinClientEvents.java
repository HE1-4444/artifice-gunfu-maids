package com.yumi.artificegunfumaids.luckycoin.client;

import com.yumi.artificegunfumaids.luckycoin.LuckyCoinManager;
import com.yumi.artificegunfumaids.network.C2STossLuckyCoinPacket;
import com.yumi.artificegunfumaids.registry.ModMobEffects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 幸运硬币客户端按键触发监听：
 * 按下自定义抛币键（默认 C）时，向服务端请求抛出一枚幸运硬币（兼容主手、副手及双持双仓轮替）。
 */
public final class LuckyCoinClientEvents {
    private LuckyCoinClientEvents() {}

    @SubscribeEvent
    public static void onClientTickPost(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.screen != null) {
            return;
        }
        while (LuckyCoinKeybinds.TOSS_LUCKY_COIN.consumeClick()) {
            if (!player.isAlive() || player.isSpectator() || player.hasEffect(ModMobEffects.DEAD_EYE_STASIS)) {
                continue;
            }
            boolean mainReady = LuckyCoinManager.hasMainHandCoinGun(player) && LuckyCoinClientState.getMainCharges() > 0;
            boolean offReady = LuckyCoinManager.hasOffhandCoinGun(player) && LuckyCoinClientState.getOffCharges() > 0;
            if (!mainReady && !offReady) {
                continue;
            }
            PacketDistributor.sendToServer(C2STossLuckyCoinPacket.INSTANCE);
        }
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        LuckyCoinClientState.reset();
    }
}
