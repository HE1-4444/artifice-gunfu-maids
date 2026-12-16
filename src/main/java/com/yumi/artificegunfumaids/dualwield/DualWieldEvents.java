package com.yumi.artificegunfumaids.dualwield;

import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.effect.FocusEffect;
import io.redspace.irons_artifice.api.ComposeShotEvent;
import io.redspace.irons_artifice.api.GunAnimations;
import io.redspace.irons_artifice.api.GunShootEvent;
import io.redspace.irons_artifice.data.ShotComponents;
import io.redspace.irons_artifice.data.ValueModifier;
import io.redspace.irons_artifice.item.GunItem;
import io.redspace.irons_artifice.item.GunplayManager;
import io.redspace.irons_artifice.network.packets.ClientboundEquipSoundPacket;
import io.redspace.irons_artifice.network.packets.ClientboundGunAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import software.bernie.geckolib.animatable.GeoItem;

/**
 * 双持事件总线处理器：
 * 1. ComposeShotEvent：对双持手枪施加散射倍率放大、聚焦失稳额外散射、后坐力惩罚与 +25% 换弹耗时惩罚；
 * 2. GunShootEvent.Post：记录连射聚焦失稳（玩家改为左键主手、右键副手独立开火，不再自动联动齐射）；
 * 3. Tick：推进副手装填进度与聚焦回稳计数。
 */
public final class DualWieldEvents {

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onComposeShot(ComposeShotEvent event) {
        LivingEntity shooter = event.getEntity();
        if (shooter == null) {
            return;
        }
        if (DualWieldHelper.isDualWielding(shooter)) {
            // 玩家在护腿栏、Curios 腰带栏或女仆饰品栏佩戴「双枪快拔协同挂带」时，使双持惩罚减轻 55%
            double penaltyScale = DualWieldHelper.hasPlayerDualHolster(shooter) ? 0.45 : 1.0;

            // 双持基础散射惩罚：例如 1.55x -> 佩戴挂带后仅 1.2475x
            double spreadMult = 1.0 + (Config.DUAL_WIELD_SPREAD_MULTIPLIER.get() - 1.0) * penaltyScale;
            if (spreadMult > 1.0) {
                event.getShotProfile().modifyValue(
                        ShotComponents.SPREAD,
                        new ValueModifier(spreadMult - 1.0, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.HARMFUL)
                );
            }

            // 双持聚焦失稳惩罚：连续射击导致更长时间才能重新收准；
            // 0.25 秒同步激发窗口内，后开火的一只手沿用先开火那只手之前的聚焦基准，避免同轮齐射第二发打歪
            ItemStack dualShotStack = event.getShotProfile().itemStack();
            InteractionHand firingHand = (OffhandGunManager.isFiringOffhand()
                    || (!dualShotStack.isEmpty() && dualShotStack == shooter.getOffhandItem()))
                    ? InteractionHand.OFF_HAND
                    : InteractionHand.MAIN_HAND;
            float instability = DualWieldSyncRecoilTracker.getEffectiveInstability(shooter, firingHand);
            double maxExtraDeg = Config.DUAL_WIELD_FOCUS_MAX_PENALTY_DEG.get() * penaltyScale;
            if (instability > 0.01f && maxExtraDeg > 0.0) {
                event.getShotProfile().modifyValue(
                        ShotComponents.SPREAD,
                        new ValueModifier(instability * maxExtraDeg, ValueModifier.Operation.ADD, ValueModifier.Type.HARMFUL)
                );
            }

            // 双持镜头后坐力惩罚
            double recoilMult = 1.0 + (Config.DUAL_WIELD_RECOIL_MULTIPLIER.get() - 1.0) * penaltyScale;
            if (recoilMult > 1.0) {
                event.getShotProfile().modifyValue(
                        ShotComponents.CAMERA_RECOIL_MULTIPLIER,
                        new ValueModifier(recoilMult - 1.0, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.HARMFUL)
                );
            }

            // 双持换弹耗时惩罚：默认 +25% 换弹时间 -> 佩戴挂带后仅 +11.25%
            double reloadTimeMult = 1.0 + (Config.DUAL_WIELD_RELOAD_TIME_MULTIPLIER.get() - 1.0) * penaltyScale;
            if (reloadTimeMult > 1.0) {
                double speedDelta = (1.0 / reloadTimeMult) - 1.0;
                event.getShotProfile().modifyValue(
                        ShotComponents.RELOAD_SPEED_MULTIPLIER,
                        new ValueModifier(speedDelta, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.HARMFUL)
                );
            }

            // 双持伤害惩罚：默认 -10% 伤害 -> 佩戴挂带后减免至 -4.5%
            double damagePenalty = Config.DUAL_WIELD_DAMAGE_PENALTY.get() * penaltyScale;
            if (damagePenalty > 0.0) {
                event.getShotProfile().modifyValue(
                        ShotComponents.DAMAGE,
                        new ValueModifier(-damagePenalty, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.HARMFUL)
                );
            }
            return;
        }

        // 副手单持手枪（与双持完全互斥，绝不叠加）：+10% 扩散惩罚，且副手禁止瞄准
        ItemStack shotStack = event.getShotProfile().itemStack();
        boolean isOffhandShot = OffhandGunManager.isFiringOffhand()
                || (!shotStack.isEmpty() && shotStack == shooter.getOffhandItem());
        if (isOffhandShot && DualWieldHelper.isOffhandSinglePistol(shooter)) {
            double offhandSpreadMult = Config.OFFHAND_SINGLE_SPREAD_MULTIPLIER.get();
            if (offhandSpreadMult > 1.0) {
                event.getShotProfile().modifyValue(
                        ShotComponents.SPREAD,
                        new ValueModifier(offhandSpreadMult - 1.0, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.HARMFUL)
                );
            }
        }
    }

    @SubscribeEvent
    public static void onGunShootPost(GunShootEvent.Post event) {
        LivingEntity shooter = event.getEntity();
        if (shooter == null || shooter.level().isClientSide()) {
            return;
        }
        // 副手自身触发的 Post 事件只记录聚焦失稳或直接跳过重入
        if (OffhandGunManager.isFiringOffhand()) {
            return;
        }

        FocusPenaltyTracker.onShotFired(shooter);
    }

    @SubscribeEvent
    public static void onPlayerTickPost(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide()) {
            return;
        }
        boolean dual = DualWieldHelper.isDualWielding(player);
        double recoveryBoost = (DualWieldHelper.hasPlayerDualHolster(player) ? 1.35 : 1.0)
                * FocusEffect.getRecoverySpeedMultiplier(player);
        FocusPenaltyTracker.tickRecovery(player, dual, recoveryBoost);
        OffhandGunManager.tickServerEntity(player);
    }

    @SubscribeEvent
    public static void onEntityTickPost(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof LivingEntity living && !(living instanceof Player) && !living.level().isClientSide()) {
            if (DualWieldHelper.isDualWielding(living)) {
                OffhandGunManager.tickServerEntity(living);
            }
        }
    }

    @SubscribeEvent
    public static void onEquipmentChange(LivingEquipmentChangeEvent event) {
        if (event.getSlot() != EquipmentSlot.OFFHAND) {
            return;
        }
        LivingEntity entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        ItemStack fromStack = event.getFrom();
        ItemStack toStack = event.getTo();
        if (!toStack.isEmpty() && toStack.getItem() instanceof GunItem gunItem
                && (gunItem != fromStack.getItem() || GeoItem.getId(toStack) != GeoItem.getId(fromStack))) {
            if (GunItem.isReloading(toStack)) {
                GunplayManager.playReloadAnimation(entity, toStack);
            } else {
                ClientboundGunAnimationPacket packet = new ClientboundGunAnimationPacket(
                        entity.getId(),
                        GeoItem.getOrAssignId(toStack, serverLevel),
                        InteractionHand.OFF_HAND,
                        GunAnimations.EQUIP,
                        1.0,
                        0.0
                );
                PacketDistributor.sendToPlayersTrackingEntityAndSelf(entity, packet);
                if (gunItem.getGun().equipSound() != null && entity instanceof ServerPlayer serverPlayer) {
                    PacketDistributor.sendToPlayer(serverPlayer, new ClientboundEquipSoundPacket(SoundSource.PLAYERS, gunItem));
                }
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        FocusPenaltyTracker.clear(event.getEntity());
        OffhandGunManager.clear(event.getEntity());
        DualWieldSyncRecoilTracker.clear(event.getEntity());
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        FocusPenaltyTracker.clear(event.getEntity());
        OffhandGunManager.clear(event.getEntity());
        DualWieldSyncRecoilTracker.clear(event.getEntity());
    }

    private DualWieldEvents() {}
}
