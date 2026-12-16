package com.yumi.artificegunfumaids.grimflame.client;

import com.yumi.artificegunfumaids.grimflame.GrimFlameClientBridge;
import com.yumi.artificegunfumaids.grimflame.client.GrimFlameClientState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import org.joml.Vector3f;

/**
 * 客户端红色「冥火」氛围火星粒子与缓存清理。
 */
public final class GrimFlameClientEvents {
    private static final DustParticleOptions BRIGHT_RED_SPARK =
            new DustParticleOptions(new Vector3f(0.992F, 0.329F, 0.286F), 0.78F); // #FD5449
    private static final DustParticleOptions DEEP_CRIMSON_SPARK =
            new DustParticleOptions(new Vector3f(0.561F, 0.059F, 0.212F), 0.88F); // #8F0F36
    private static final DustParticleOptions WINE_PURPLE_TIP =
            new DustParticleOptions(new Vector3f(0.388F, 0.051F, 0.231F), 0.72F); // #630D3B

    private GrimFlameClientEvents() {}

    public static void registerClientBridge() {
        GrimFlameClientBridge.registerClientCheck(GrimFlameClientState::isMarkedBurning);
    }

    @SubscribeEvent
    public static void onClientTickPost(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.isPaused()) {
            return;
        }
        if ((level.getGameTime() & 3L) != 0L) {
            return;
        }
        RandomSource rng = level.random;
        for (Entity entity : level.entitiesForRendering()) {
            if (!GrimFlameClientState.isGrimFlame(entity)) {
                continue;
            }
            double w = Math.max(0.4, entity.getBbWidth());
            double h = Math.max(0.6, entity.getBbHeight());
            double px = entity.getX() + (rng.nextDouble() - 0.5) * w * 1.1;
            double py = entity.getY() + rng.nextDouble() * h * 0.9;
            double pz = entity.getZ() + (rng.nextDouble() - 0.5) * w * 1.1;
            DustParticleOptions dust = rng.nextBoolean() ? BRIGHT_RED_SPARK : (rng.nextBoolean() ? DEEP_CRIMSON_SPARK : WINE_PURPLE_TIP);
            level.addParticle(dust, px, py, pz, 0.0, 0.04 + rng.nextDouble() * 0.03, 0.0);
            if (rng.nextInt(4) == 0) {
                level.addParticle(ParticleTypes.SMOKE, px, py + 0.15, pz, 0.0, 0.03, 0.0);
            }
        }
    }

    @SubscribeEvent
    public static void onEntityLeaveClient(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            GrimFlameClientState.remove(event.getEntity().getId());
        }
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        GrimFlameClientState.clear();
    }
}
