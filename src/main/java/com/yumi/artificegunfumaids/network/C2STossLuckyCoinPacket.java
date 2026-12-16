package com.yumi.artificegunfumaids.network;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import com.yumi.artificegunfumaids.luckycoin.LuckyCoinManager;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 客户端按下幸运硬币快捷键时发往服务端的抛币请求包。
 */
public record C2STossLuckyCoinPacket() implements CustomPacketPayload {
    public static final C2STossLuckyCoinPacket INSTANCE = new C2STossLuckyCoinPacket();

    public static final Type<C2STossLuckyCoinPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "toss_lucky_coin")
    );

    public static final StreamCodec<ByteBuf, C2STossLuckyCoinPacket> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(C2STossLuckyCoinPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer serverPlayer) {
                LuckyCoinManager.tryTossCoin(serverPlayer);
            }
        });
    }
}
