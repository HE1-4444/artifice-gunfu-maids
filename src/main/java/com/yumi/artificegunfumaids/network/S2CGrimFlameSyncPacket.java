package com.yumi.artificegunfumaids.network;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import com.yumi.artificegunfumaids.grimflame.client.GrimFlameClientState;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 服务端 -> 客户端同步实体是否处于红色「冥火（Grim Flame）」燃烧状态。
 */
public record S2CGrimFlameSyncPacket(
        int entityId,
        boolean burning
) implements CustomPacketPayload {

    public static final Type<S2CGrimFlameSyncPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "grim_flame_sync")
    );

    public static final StreamCodec<ByteBuf, S2CGrimFlameSyncPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, S2CGrimFlameSyncPacket::entityId,
            ByteBufCodecs.BOOL, S2CGrimFlameSyncPacket::burning,
            S2CGrimFlameSyncPacket::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(S2CGrimFlameSyncPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> GrimFlameClientState.setBurning(packet.entityId, packet.burning));
    }
}
