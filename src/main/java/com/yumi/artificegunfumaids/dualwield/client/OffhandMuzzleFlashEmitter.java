package com.yumi.artificegunfumaids.dualwield.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.yumi.artificegunfumaids.network.S2COffhandMuzzleFlashPacket;
import io.redspace.irons_artifice.client.compat.IrisHelper;
import io.redspace.irons_artifice.data.ParticleBurst;
import io.redspace.irons_artifice.network.packets.MuzzleFlashVisuals;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 副手专用枪口火花生成器：
 * 仅由副手渲染通道（或帧末兜底 backupPos）消费，彻底解决左右手特效全部挤在主手枪口的问题。
 */
public final class OffhandMuzzleFlashEmitter {
    private static final Map<Integer, S2COffhandMuzzleFlashPacket> PENDING = new HashMap<>();

    public static void enqueue(S2COffhandMuzzleFlashPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        PENDING.put(packet.entityId(), packet);
    }

    public static void tryEmit(int entityId, PoseStack poseStack) {
        if (IrisHelper.isRenderingShadowPass()) {
            return;
        }
        S2COffhandMuzzleFlashPacket packet = PENDING.remove(entityId);
        if (packet == null) {
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        spawn(level, packet, worldPosFromBone(poseStack, packet.extraForwardOffset()));
    }

    @SubscribeEvent
    public static void onRenderFrame(RenderFrameEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || PENDING.isEmpty() || mc.isPaused()) {
            return;
        }
        Iterator<S2COffhandMuzzleFlashPacket> iterator = PENDING.values().iterator();
        while (iterator.hasNext()) {
            S2COffhandMuzzleFlashPacket packet = iterator.next();
            spawn(level, packet, packet.backupPos());
            iterator.remove();
        }
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        PENDING.clear();
    }

    private static Vec3 worldPosFromBone(PoseStack poseStack, float extraForwardOffset) {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Matrix4f poseToWorld = new Matrix4f()
                .rotation(camera.rotation())
                .mul(RenderSystem.getModelViewMatrix())
                .mul(poseStack.last().pose());
        Vector3f origin = poseToWorld.transformPosition(new Vector3f());
        Vector3f forward = poseToWorld.transformDirection(new Vector3f(0f, 0f, -1f));
        if (forward.lengthSquared() > 1.0e-6f) {
            forward.normalize();
        }
        return camera.getPosition().add(origin.x, origin.y, origin.z)
                .add(forward.x * extraForwardOffset, forward.y * extraForwardOffset, forward.z * extraForwardOffset);
    }

    private static void spawn(ClientLevel level, S2COffhandMuzzleFlashPacket msg, Vec3 pos) {
        MuzzleFlashVisuals visuals = msg.visuals();
        if (level.isFluidAtPosition(BlockPos.containing(pos), s -> s.is(FluidTags.WATER))
                && !visuals.underwaterBursts().isEmpty()) {
            for (ParticleBurst burst : visuals.underwaterBursts()) {
                spawnBurst(level, burst, pos);
            }
            return;
        }
        visuals.flash().ifPresent(flash -> {
            Vec3 random = new Vec3(
                    level.getRandom().nextDouble() - 0.5,
                    level.getRandom().nextDouble() - 0.5,
                    level.getRandom().nextDouble() - 0.5
            ).scale(2).scale(0.02);
            Vec3 motion = msg.entityMotion().scale(0.5).add(random);
            level.addAlwaysVisibleParticle(flash, true, pos.x, pos.y, pos.z, motion.x, motion.y, motion.z);
        });
        for (ParticleBurst burst : visuals.airBursts()) {
            spawnBurst(level, burst, pos);
        }
    }

    private static void spawnBurst(ClientLevel level, ParticleBurst burst, Vec3 pos) {
        for (int i = 0; i < burst.count(); i++) {
            Vec3 motion = new Vec3(
                    level.getRandom().nextDouble() - 0.5,
                    level.getRandom().nextDouble() - 0.5,
                    level.getRandom().nextDouble() - 0.5
            ).scale(2).scale(burst.velocityScale());
            level.addAlwaysVisibleParticle(burst.particle(), burst.force(), pos.x, pos.y, pos.z, motion.x, motion.y, motion.z);
        }
    }

    private OffhandMuzzleFlashEmitter() {}
}
