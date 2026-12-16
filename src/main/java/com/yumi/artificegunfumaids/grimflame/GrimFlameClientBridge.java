package com.yumi.artificegunfumaids.grimflame;

import java.util.function.IntPredicate;

/**
 * 冥火服务端-客户端桥接（避免公共 Mixin 直接引用 client 包导致专用服务器类加载崩溃）。
 */
public final class GrimFlameClientBridge {
    private static volatile IntPredicate clientBurningCheck = id -> false;

    private GrimFlameClientBridge() {}

    public static void registerClientCheck(IntPredicate check) {
        clientBurningCheck = check != null ? check : id -> false;
    }

    public static boolean isClientMarkedBurning(int entityId) {
        return clientBurningCheck.test(entityId);
    }
}
