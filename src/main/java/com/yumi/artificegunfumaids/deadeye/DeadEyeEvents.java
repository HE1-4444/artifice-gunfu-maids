package com.yumi.artificegunfumaids.deadeye;

import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import com.yumi.artificegunfumaids.grimflame.GrimFlamePostHit;
import com.yumi.artificegunfumaids.registry.ModMobEffects;
import com.yumi.artificegunfumaids.soulcoin.SoulfireCoinTracker;
import io.redspace.irons_artifice.api.BulletImpactEvent;
import io.redspace.irons_artifice.api.ComposeShotEvent;
import io.redspace.irons_artifice.api.GunAboutToShootEvent;
import io.redspace.irons_artifice.client.particle.ColorTransitionParticleOption;
import io.redspace.irons_artifice.data.ShotComponents;
import io.redspace.irons_artifice.data.ValueModifier;
import io.redspace.irons_artifice.entity.Bullet;
import io.redspace.irons_artifice.entity.SoulfireCoin;
import io.redspace.irons_artifice.registry.IronsArtificeParticles;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * 死神之眼公共事件监听：
 * - 服务端推进玩家两段式死神之眼状态机；
 * - 捕获 ACTIVE 阶段射出的实弹并悬停定格，等待解除瞄准时一并爆发；
 * - 双端 ComposeShotEvent 期间赋予：零后座力、射击间隔减半（冷却减半）、99% 聚焦精准度与 x1.5 伤害；
 * - 拦截中「死眼时滞」效果目标的任何攻击、开枪与道具交互；掉线/死亡/失效时彻底清理时滞。
 */
public final class DeadEyeEvents {

    private DeadEyeEvents() {
    }

    @SubscribeEvent
    public static void onPlayerTickPost(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            DeadEyeManager.tickPlayer(serverPlayer);
        }
    }

    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (event.getEntity() instanceof Bullet bullet && SuspendedBulletManager.isCapturingFor(bullet.getOwner())) {
            if (bullet.getOwner() instanceof ServerPlayer shooter) {
                SuspendedBulletManager.suspendBullet(serverLevel, shooter, bullet);
            }
        } else if (event.getEntity() instanceof SoulfireCoin coin) {
            var owner = SoulfireCoinTracker.getCurrentHittingOwner();
            if (owner != null) {
                SoulfireCoinTracker.bindOwner(coin.getUUID(), owner);
            }
        }
    }

    @SubscribeEvent
    public static void onBulletImpact(BulletImpactEvent event) {
        if (event.getRayTraceResult() instanceof EntityHitResult hit && hit.getEntity() instanceof SoulfireCoin coin) {
            if (!event.getBullet().level().isClientSide()) {
                SoulfireCoinTracker.markCoinHit(coin.getUUID());
            }
        }
    }

    @SubscribeEvent
    public static void onEntityTickPost(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof LivingEntity living
                && !(living instanceof Player)
                && DeadEyeStasisTracker.isInStasis(living)) {
            DeadEyeStasisTracker.enforceNonPlayerStasis(living);
        }
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (event.getEntity() instanceof Bullet bullet) {
            SuspendedBulletManager.cleanupReleasedBullet(bullet.getUUID());
        } else if (event.getEntity() instanceof SoulfireCoin coin) {
            SoulfireCoinTracker.cleanupCoin(coin.getUUID());
        } else if (event.getEntity() instanceof LivingEntity living) {
            DeadEyeStasisTracker.clearEntity(living.getUUID());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onComposeShot(ComposeShotEvent event) {
        LivingEntity shooter = event.getEntity();
        if (!(shooter instanceof Player player)) {
            return;
        }
        if (!DeadEyeManager.isEntityInActiveDeadEye(player) || DualWieldHelper.isDualWielding(player)) {
            return;
        }
        if (!DualWieldHelper.hasDeadEyeOptic(event.getShotProfile().itemStack())) {
            return;
        }

        // 1. 聚焦 99%（将基础散布与空中惩罚一并压缩，避免连射或滞空飘弹）
        double spreadFactor = Math.max(0.005, 1.0 - Config.DEAD_EYE_FOCUS_ACCURACY.get());
        event.getShotProfile().modifyValue(
                ShotComponents.SPREAD,
                new ValueModifier(spreadFactor - 1.0, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.BENEFICIAL)
        );
        event.getShotProfile().modifyValue(
                ShotComponents.IN_AIR_PENALTY,
                new ValueModifier(-1.0, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.BENEFICIAL)
        );

        // 2. 无后座射击（镜头后座与角色反冲同时清零，保证客户端预测与服务端一致）
        event.getShotProfile().modifyValue(
                ShotComponents.CAMERA_RECOIL_MULTIPLIER,
                new ValueModifier(-1.0, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.BENEFICIAL)
        );
        event.getShotProfile().modifyValue(
                ShotComponents.CHARACTER_BLOWBACK,
                new ValueModifier(-1.0, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.BENEFICIAL)
        );

        // 3. 射击间隔减半（FIRE_DELAY * 0.5）
        event.getShotProfile().modifyValue(
                ShotComponents.FIRE_DELAY,
                new ValueModifier(-0.5, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.BENEFICIAL)
        );

        // 4. 冥火凭依：取消原本 1.5 倍通用伤害，改为 +50% 附加火焰伤害 + 点燃不可被动熄灭的红色冥火 + 绯红冥火曳光
        double extraFireRatio = Config.DEAD_EYE_EXTRA_FIRE_DAMAGE_RATIO.get();
        var postHit = event.getShotProfile().components().getOrDefault(ShotComponents.POST_HIT_EFFECTS).copy();
        postHit.remove(GrimFlamePostHit.class);
        postHit.add(new GrimFlamePostHit(extraFireRatio));
        event.getShotProfile().components().set(ShotComponents.POST_HIT_EFFECTS, postHit);
        event.getShotProfile().components().getOrCreate(ShotComponents.PARTICLE_TRAIL).add(
                new ColorTransitionParticleOption(
                        IronsArtificeParticles.BULLET_TRAIL.get(),
                        0xFFEECE, 0xD21030,
                        1.0F, 0.55F,
                        1.0F, 1.0F,
                        0.45F, 0.0F,
                        0.0F
                )
        );
    }

    @SubscribeEvent
    public static void onGunAboutToShoot(GunAboutToShootEvent event) {
        if (event.getEntity() != null && DeadEyeStasisTracker.isInStasis(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onAttackEntity(AttackEntityEvent event) {
        if (event.getEntity().hasEffect(ModMobEffects.DEAD_EYE_STASIS)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
        Entity rawAttacker = event.getSource().getEntity();
        if (rawAttacker instanceof PartEntity<?> part) {
            rawAttacker = part.getParent();
        }
        if (rawAttacker instanceof LivingEntity attacker && DeadEyeStasisTracker.isInStasis(attacker)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getEntity().hasEffect(ModMobEffects.DEAD_EYE_STASIS)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity().hasEffect(ModMobEffects.DEAD_EYE_STASIS)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getEntity().hasEffect(ModMobEffects.DEAD_EYE_STASIS)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getEntity().hasEffect(ModMobEffects.DEAD_EYE_STASIS)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getEntity().hasEffect(ModMobEffects.DEAD_EYE_STASIS)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onEffectRemoved(MobEffectEvent.Remove event) {
        if (event.getEffect() != null && event.getEffect().is(ModMobEffects.DEAD_EYE_STASIS)) {
            DeadEyeStasisTracker.clearEntity(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onEffectExpired(MobEffectEvent.Expired event) {
        var inst = event.getEffectInstance();
        if (inst != null && inst.getEffect().is(ModMobEffects.DEAD_EYE_STASIS)) {
            DeadEyeStasisTracker.clearEntity(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        DeadEyeManager.clearPlayer(event.getEntity());
        DeadEyeStasisTracker.clearEntity(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        DeadEyeManager.clearPlayer(event.getEntity());
        DeadEyeStasisTracker.clearEntity(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        DeadEyeStasisTracker.clearEntity(victim.getUUID());
        if (victim instanceof ServerPlayer player) {
            DeadEyeManager.clearPlayer(player);
        }
        // 冷却期间击杀任意其他生物（含被冥火灼烧致死）加速恢复冥火凭依冷却
        if (!victim.level().isClientSide()) {
            Entity killer = event.getSource().getEntity();
            if (killer instanceof ServerPlayer sp && killer != victim) {
                DeadEyeManager.onPlayerKillEntity(sp);
            }
        }
    }
}
