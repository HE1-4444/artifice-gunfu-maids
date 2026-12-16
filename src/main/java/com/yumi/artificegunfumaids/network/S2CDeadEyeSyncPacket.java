package com.yumi.artificegunfumaids.network;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import com.yumi.artificegunfumaids.deadeye.client.DeadEyeClientState;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/**
 * 服务端 -> 客户端 死神之眼实时状态同步包：
 * 传递当前阶段、渐进强度、活跃/冷却剩余时间、蓄弹数量，以及所有被高亮和被时停的实体 ID。
 */
public record S2CDeadEyeSyncPacket(
        int phaseOrdinal,
        float rampProgress,
        float entitySpeedScale,
        int activeRemainingTicks,
        int maxActiveTicks,
        int cooldownRemainingTicks,
        int maxCooldownTicks,
        int queuedShots,
        List<Integer> markedEntityIds,
        List<Integer> slowedEntityIds
) implements CustomPacketPayload {

    public static final Type<S2CDeadEyeSyncPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "dead_eye_sync")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, S2CDeadEyeSyncPacket> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public S2CDeadEyeSyncPacket decode(RegistryFriendlyByteBuf buf) {
            int phase = buf.readVarInt();
            float ramp = buf.readFloat();
            float scale = buf.readFloat();
            int actRem = buf.readVarInt();
            int maxAct = buf.readVarInt();
            int cdRem = buf.readVarInt();
            int maxCd = buf.readVarInt();
            int shots = buf.readVarInt();
            int markedCount = buf.readVarInt();
            List<Integer> marked = new ArrayList<>(markedCount);
            for (int i = 0; i < markedCount; i++) {
                marked.add(buf.readVarInt());
            }
            int slowedCount = buf.readVarInt();
            List<Integer> slowed = new ArrayList<>(slowedCount);
            for (int i = 0; i < slowedCount; i++) {
                slowed.add(buf.readVarInt());
            }
            return new S2CDeadEyeSyncPacket(phase, ramp, scale, actRem, maxAct, cdRem, maxCd, shots, marked, slowed);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, S2CDeadEyeSyncPacket pkt) {
            buf.writeVarInt(pkt.phaseOrdinal);
            buf.writeFloat(pkt.rampProgress);
            buf.writeFloat(pkt.entitySpeedScale);
            buf.writeVarInt(pkt.activeRemainingTicks);
            buf.writeVarInt(pkt.maxActiveTicks);
            buf.writeVarInt(pkt.cooldownRemainingTicks);
            buf.writeVarInt(pkt.maxCooldownTicks);
            buf.writeVarInt(pkt.queuedShots);
            buf.writeVarInt(pkt.markedEntityIds.size());
            for (int id : pkt.markedEntityIds) {
                buf.writeVarInt(id);
            }
            buf.writeVarInt(pkt.slowedEntityIds.size());
            for (int id : pkt.slowedEntityIds) {
                buf.writeVarInt(id);
            }
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(S2CDeadEyeSyncPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> DeadEyeClientState.applySync(pkt));
    }
}
