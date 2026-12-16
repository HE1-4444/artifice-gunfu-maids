package com.yumi.artificegunfumaids.grimflame;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * 红色「冥火」服务端事件监听：
 * - 维持冥火永不被动熄灭并检测水/雨/细雪主动灭火；
 * - 将燃烧中实体的原版 1 点无主着火跳伤升级为参考灵魂火的 2.0 点带归属火焰伤害；
 * - 同步冥火状态给新进入追踪范围或切换维度的客户端。
 */
public final class GrimFlameEvents {

    private GrimFlameEvents() {}

    @SubscribeEvent
    public static void onEntityTickPost(EntityTickEvent.Post event) {
        GrimFlameManager.tickServerEntity(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide() || GrimFlameManager.isDealingGrimFlameDot()) {
            return;
        }
        // 冥火持续灼烧现由 GrimFlameManager.tickServerEntity 按灵魂火节奏独立结算；
        // 此处拦截 Entity.baseTick 产生的无主 1.0 点普通着火伤害，避免非火免目标同时叠吃两份火伤。
        if (event.getSource().is(DamageTypes.ON_FIRE)
                && event.getSource().getEntity() == null
                && event.getSource().getDirectEntity() == null
                && GrimFlameManager.isGrimFlameActive(victim)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide()) {
            // 死亡后停止持续跳伤但保留客户端红焰直至尸体消失，防止倒地动画闪回原版橘黄火
            GrimFlameManager.onEntityDeath(event.getEntity());
        }
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide()) {
            GrimFlameManager.clearRuntimeOnly(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer) {
            GrimFlameManager.syncToPlayer(viewer, event.getTarget());
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            GrimFlameManager.syncToPlayer(sp, sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            GrimFlameManager.extinguish(sp, true, false);
            GrimFlameManager.forceSyncOff(sp);
        }
    }
}
