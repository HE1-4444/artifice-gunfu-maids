package com.yumi.artificegunfumaids.network;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 网络数据包注册。
 */
public final class ModNetworking {
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(ArtificeGunFuMaids.MOD_ID).versioned("1.0");
        registrar.playToClient(
                S2CDeadEyeSyncPacket.TYPE,
                S2CDeadEyeSyncPacket.STREAM_CODEC,
                S2CDeadEyeSyncPacket::handleClient
        );
        registrar.playToClient(
                S2COffhandMuzzleFlashPacket.TYPE,
                S2COffhandMuzzleFlashPacket.STREAM_CODEC,
                S2COffhandMuzzleFlashPacket::handleClient
        );
        registrar.playToClient(
                S2CLuckyCoinSyncPacket.TYPE,
                S2CLuckyCoinSyncPacket.STREAM_CODEC,
                S2CLuckyCoinSyncPacket::handleClient
        );
        registrar.playToClient(
                S2CGrimFlameSyncPacket.TYPE,
                S2CGrimFlameSyncPacket.STREAM_CODEC,
                S2CGrimFlameSyncPacket::handleClient
        );
        registrar.playToServer(
                C2SOffhandActionPacket.TYPE,
                C2SOffhandActionPacket.STREAM_CODEC,
                C2SOffhandActionPacket::handleServer
        );
        registrar.playToServer(
                C2STossLuckyCoinPacket.TYPE,
                C2STossLuckyCoinPacket.STREAM_CODEC,
                C2STossLuckyCoinPacket::handleServer
        );
    }

    private ModNetworking() {}
}
