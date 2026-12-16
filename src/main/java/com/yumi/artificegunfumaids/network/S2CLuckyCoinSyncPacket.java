package com.yumi.artificegunfumaids.network;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import com.yumi.artificegunfumaids.luckycoin.client.LuckyCoinClientState;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 服务端同步玩家主手/副手当前所执幸运硬币枪的唯一标识、上限、当前储币数、高精度冷却进度与连击恢复加速倍率到客户端。
 * 携带 gunId 可确保左右手切枪或换枪时静默切换显示状态，绝不误播充能完成光效。
 */
public record S2CLuckyCoinSyncPacket(
        String mainGunId,
        int mainMaxCharges,
        int mainCharges,
        float mainRechargeRemaining,
        int mainMaxRecharge,
        String offGunId,
        int offMaxCharges,
        int offCharges,
        float offRechargeRemaining,
        int offMaxRecharge,
        float rechargeSpeedMultiplier
) implements CustomPacketPayload {

    public static final Type<S2CLuckyCoinSyncPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "lucky_coin_sync")
    );

    public static final StreamCodec<ByteBuf, S2CLuckyCoinSyncPacket> STREAM_CODEC = StreamCodec.of(
            (buf, pkt) -> {
                ByteBufCodecs.STRING_UTF8.encode(buf, pkt.mainGunId == null ? "" : pkt.mainGunId);
                ByteBufCodecs.VAR_INT.encode(buf, pkt.mainMaxCharges);
                ByteBufCodecs.VAR_INT.encode(buf, pkt.mainCharges);
                ByteBufCodecs.FLOAT.encode(buf, pkt.mainRechargeRemaining);
                ByteBufCodecs.VAR_INT.encode(buf, pkt.mainMaxRecharge);
                ByteBufCodecs.STRING_UTF8.encode(buf, pkt.offGunId == null ? "" : pkt.offGunId);
                ByteBufCodecs.VAR_INT.encode(buf, pkt.offMaxCharges);
                ByteBufCodecs.VAR_INT.encode(buf, pkt.offCharges);
                ByteBufCodecs.FLOAT.encode(buf, pkt.offRechargeRemaining);
                ByteBufCodecs.VAR_INT.encode(buf, pkt.offMaxRecharge);
                ByteBufCodecs.FLOAT.encode(buf, pkt.rechargeSpeedMultiplier);
            },
            buf -> new S2CLuckyCoinSyncPacket(
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.FLOAT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.FLOAT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.FLOAT.decode(buf)
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(S2CLuckyCoinSyncPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> LuckyCoinClientState.update(
                packet.mainGunId,
                packet.mainMaxCharges,
                packet.mainCharges,
                packet.mainRechargeRemaining,
                packet.mainMaxRecharge,
                packet.offGunId,
                packet.offMaxCharges,
                packet.offCharges,
                packet.offRechargeRemaining,
                packet.offMaxRecharge,
                packet.rechargeSpeedMultiplier
        ));
    }
}
