package com.yumi.artificegunfumaids.dualwield;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * 供通用 Mixin 安全调用客户端双持/副手单持逻辑的桥接类，防止专用服务端加载客户端类。
 */
public final class DualWieldClientBridge {

    public static boolean handleSingleOffhandUseClient(Player player, ItemStack offhand) {
        if (!FMLEnvironment.dist.isClient()) {
            return false;
        }
        return ClientOnly.handleSingleOffhandUse(player, offhand);
    }

    private static final class ClientOnly {
        private static boolean handleSingleOffhandUse(Player player, ItemStack offhand) {
            return com.yumi.artificegunfumaids.dualwield.client.DualWieldClientEvents.onSingleOffhandUse(player, offhand);
        }
    }

    private DualWieldClientBridge() {}
}
