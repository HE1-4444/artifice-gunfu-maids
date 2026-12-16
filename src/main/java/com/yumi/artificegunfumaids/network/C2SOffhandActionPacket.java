package com.yumi.artificegunfumaids.network;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import com.yumi.artificegunfumaids.dualwield.OffhandGunManager;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 客户端 -> 服务端双持副手指令包：
 * - ACTION_FIRE: 玩家右键发射副手手枪
 * - ACTION_RELOAD: 玩家按 R 时若主手已在换弹或无需换弹，补触发副手手枪同时换弹
 */
public record C2SOffhandActionPacket(
        byte action,
        double dirX,
        double dirY,
        double dirZ
) implements CustomPacketPayload {

    public static final byte ACTION_FIRE = 0;
    public static final byte ACTION_RELOAD = 1;

    public static final Type<C2SOffhandActionPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "offhand_action")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, C2SOffhandActionPacket> STREAM_CODEC = StreamCodec.of(
            (buf, pkt) -> {
                buf.writeByte(pkt.action);
                buf.writeDouble(pkt.dirX);
                buf.writeDouble(pkt.dirY);
                buf.writeDouble(pkt.dirZ);
            },
            buf -> new C2SOffhandActionPacket(
                    buf.readByte(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble()
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(C2SOffhandActionPacket msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!player.isAlive() || player.isSpectator() || !DualWieldHelper.canFireOffhandPistol(player)) {
                return;
            }
            if (msg.action == ACTION_FIRE) {
                Vec3 dir = sanitizeDirection(msg.dirX, msg.dirY, msg.dirZ, player.getLookAngle());
                OffhandGunManager.tryFireOffhand(player, dir);
            } else if (msg.action == ACTION_RELOAD) {
                OffhandGunManager.startOffhandReload(player, true, null);
            }
        });
    }

    private static Vec3 sanitizeDirection(double x, double y, double z, Vec3 fallback) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            return fallback;
        }
        Vec3 dir = new Vec3(x, y, z);
        if (dir.lengthSqr() < 1e-6) {
            return fallback;
        }
        return dir.normalize();
    }
}
