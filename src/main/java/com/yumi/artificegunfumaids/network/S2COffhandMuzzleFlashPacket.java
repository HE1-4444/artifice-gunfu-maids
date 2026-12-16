package com.yumi.artificegunfumaids.network;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import com.yumi.artificegunfumaids.dualwield.client.OffhandMuzzleFlashEmitter;
import io.redspace.irons_artifice.network.packets.MuzzleFlashVisuals;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 服务端 -> 客户端副手枪口火光与粒子数据包：
 * 与原版 ClientboundMuzzleFlashPacket 隔离，防止副手开火特效被误挂载到主手枪口骨骼上。
 */
public record S2COffhandMuzzleFlashPacket(
        MuzzleFlashVisuals visuals,
        int entityId,
        Vec3 entityMotion,
        float extraForwardOffset,
        Vec3 backupPos
) implements CustomPacketPayload {

    public static final Type<S2COffhandMuzzleFlashPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "offhand_muzzle_flash")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, S2COffhandMuzzleFlashPacket> STREAM_CODEC =
            StreamCodec.of(
                    (buf, pkt) -> {
                        MuzzleFlashVisuals.STREAM_CODEC.encode(buf, pkt.visuals);
                        buf.writeVarInt(pkt.entityId);
                        buf.writeDouble(pkt.entityMotion.x);
                        buf.writeDouble(pkt.entityMotion.y);
                        buf.writeDouble(pkt.entityMotion.z);
                        buf.writeFloat(pkt.extraForwardOffset);
                        buf.writeDouble(pkt.backupPos.x);
                        buf.writeDouble(pkt.backupPos.y);
                        buf.writeDouble(pkt.backupPos.z);
                    },
                    buf -> new S2COffhandMuzzleFlashPacket(
                            MuzzleFlashVisuals.STREAM_CODEC.decode(buf),
                            buf.readVarInt(),
                            new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()),
                            buf.readFloat(),
                            new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble())
                    )
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(S2COffhandMuzzleFlashPacket msg, IPayloadContext ctx) {
        if (FMLEnvironment.dist.isClient()) {
            ctx.enqueueWork(() -> ClientOnly.enqueue(msg));
        }
    }

    private static final class ClientOnly {
        private static void enqueue(S2COffhandMuzzleFlashPacket msg) {
            OffhandMuzzleFlashEmitter.enqueue(msg);
        }
    }
}
