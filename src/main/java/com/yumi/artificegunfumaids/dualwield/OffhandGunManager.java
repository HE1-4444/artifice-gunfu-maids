package com.yumi.artificegunfumaids.dualwield;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.modifier.MagazineCapacityHelper;
import io.redspace.irons_artifice.advancement.ShotRecord;
import io.redspace.irons_artifice.api.AmmoEvent;
import io.redspace.irons_artifice.api.GunAboutToShootEvent;
import io.redspace.irons_artifice.api.GunShootEvent;
import io.redspace.irons_artifice.data.GunShotSoundStack;
import io.redspace.irons_artifice.data.MuzzleFlashSettings;
import io.redspace.irons_artifice.data.MuzzleFlashType;
import io.redspace.irons_artifice.data.ParticleBurst;
import io.redspace.irons_artifice.data.RecoilState;
import io.redspace.irons_artifice.data.ShotComponents;
import io.redspace.irons_artifice.entity.Bullet;
import io.redspace.irons_artifice.gun.GunProfile;
import io.redspace.irons_artifice.gun.ShotProfile;
import io.redspace.irons_artifice.item.BulletContainerItem;
import io.redspace.irons_artifice.item.FireOutcome;
import io.redspace.irons_artifice.item.GunItem;
import io.redspace.irons_artifice.item.GunplayManager;
import io.redspace.irons_artifice.item.MagazineContents;
import io.redspace.irons_artifice.item.ReloadState;
import com.yumi.artificegunfumaids.network.S2COffhandMuzzleFlashPacket;
import io.redspace.irons_artifice.modifier.OnShotEffect;
import io.redspace.irons_artifice.network.packets.ClientboundGunAnimationPacket;
import io.redspace.irons_artifice.network.packets.MuzzleFlashVisuals;
import io.redspace.irons_artifice.registry.IronsArtificeEntities;
import io.redspace.irons_artifice.utils.IronsArtificeTags;
import io.redspace.irons_artifice.utils.Utils;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoItem;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;

/**
 * 副手独立手枪开火与换弹管理器：
 * 由于 Iron's Arms 'n Artifice 原版 GunplayManager.tryFire 写死了只操作 MAIN_HAND，
 * 本类在服务端接管副手手枪的独立冷却、装填状态机、弹匣消耗、Bullet 发射、枪口特效与左手镜像动画同步。
 */
public final class OffhandGunManager {
    private static final ThreadLocal<Boolean> FIRING_OFFHAND = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static final Map<UUID, Long> OFFHAND_NEXT_FIRE_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, DelayedShot> DELAYED_OFFHAND_SHOTS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_RELOAD_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, IntUnaryOperator> CUSTOM_AMMO_CONSUMERS = new ConcurrentHashMap<>();
    private static final Set<UUID> OFFHAND_BULLETS = ConcurrentHashMap.newKeySet();

    private record DelayedShot(long fireAtTick, Vec3 direction) {}

    public static void markOffhandBullet(Bullet bullet) {
        if (bullet == null) {
            return;
        }
        if (OFFHAND_BULLETS.size() > 512) {
            OFFHAND_BULLETS.clear();
        }
        OFFHAND_BULLETS.add(bullet.getUUID());
    }

    public static boolean isOffhandBullet(Bullet bullet) {
        return bullet != null && OFFHAND_BULLETS.contains(bullet.getUUID());
    }

    public static void unmarkOffhandBullet(Bullet bullet) {
        if (bullet != null) {
            OFFHAND_BULLETS.remove(bullet.getUUID());
        }
    }

    public static boolean isFiringOffhand() {
        return FIRING_OFFHAND.get();
    }

    /**
     * 为非玩家实体（如车万女仆）注册副手装弹结束时的弹药扣除回调。
     */
    public static void registerAmmoConsumer(UUID entityId, @Nullable IntUnaryOperator consumer) {
        if (entityId == null) {
            return;
        }
        if (consumer == null) {
            CUSTOM_AMMO_CONSUMERS.remove(entityId);
        } else {
            CUSTOM_AMMO_CONSUMERS.put(entityId, consumer);
        }
    }

    public static void queueOffhandSyncShot(LivingEntity shooter, Vec3 aimDirection) {
        if (shooter == null || shooter.level().isClientSide()) {
            return;
        }
        int delay = Config.DUAL_WIELD_OFFHAND_DELAY_TICKS.get();
        if (delay <= 0) {
            tryFireOffhand(shooter, aimDirection);
        } else {
            DELAYED_OFFHAND_SHOTS.put(
                    shooter.getUUID(),
                    new DelayedShot(shooter.level().getGameTime() + delay, aimDirection)
            );
        }
    }

    public static void tickServerEntity(LivingEntity entity) {
        if (entity == null || entity.level().isClientSide()) {
            return;
        }
        tickOffhandReload(entity, CUSTOM_AMMO_CONSUMERS.get(entity.getUUID()));

        DelayedShot pending = DELAYED_OFFHAND_SHOTS.get(entity.getUUID());
        if (pending != null && entity.level().getGameTime() >= pending.fireAtTick()) {
            DELAYED_OFFHAND_SHOTS.remove(entity.getUUID());
            if (DualWieldHelper.isDualWielding(entity)) {
                tryFireOffhand(entity, pending.direction());
            }
        }
    }

    public static void tickOffhandReload(LivingEntity entity) {
        tickOffhandReload(entity, CUSTOM_AMMO_CONSUMERS.get(entity.getUUID()));
    }

    /**
     * 服务端推进副手枪械的 ReloadState 进度，并在倒计时结束时从背包消耗弹药完成填装。
     * 通过 LAST_RELOAD_TICK 防止同一 gameTime 在事件和 AI 行为中被重复推进两次。
     */
    public static void tickOffhandReload(LivingEntity entity, @Nullable IntUnaryOperator nonPlayerAmmoConsumer) {
        if (entity == null || entity.level().isClientSide()) {
            return;
        }
        long gameTime = entity.level().getGameTime();
        Long lastTick = LAST_RELOAD_TICK.put(entity.getUUID(), gameTime);
        if (lastTick != null && lastTick == gameTime) {
            return;
        }

        ItemStack offhand = entity.getOffhandItem();
        if (!(offhand.getItem() instanceof GunItem gunItem) || !GunItem.isReloading(offhand)) {
            return;
        }
        ReloadState finished = ReloadState.tickReload(offhand, gunItem, entity);
        if (finished != null && finished.isFinished()) {
            int toLoad = finished.roundsToLoad();
            if (entity instanceof Player player) {
                if (!player.isCreative()) {
                    int available = GunplayManager.countBullets(player);
                    toLoad = Math.min(toLoad, available);
                    if (toLoad > 0) {
                        consumePlayerBullets(player, toLoad);
                    }
                }
            } else if (nonPlayerAmmoConsumer != null) {
                toLoad = Math.max(0, nonPlayerAmmoConsumer.applyAsInt(toLoad));
            }

            if (toLoad > 0) {
                MagazineContents cur = GunItem.getMagazine(offhand);
                int maxCap = MagazineCapacityHelper.getEffectiveCapacity(offhand);
                GunItem.setMagazine(offhand, cur.with(Math.min(maxCap, cur.count() + toLoad)));
            }
            if (entity instanceof Player p) {
                entity.level().playSound(null, p.blockPosition(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.PLAYERS, 0.7f, 1.15f);
            }
        }
    }

    /**
     * 启动副手换弹：支持主副手同时装填，并通过 ComposeShotEvent 自动套用双持 +25% 换弹耗时惩罚。
     */
    public static boolean startOffhandReload(LivingEntity entity, boolean consumeAmmo, @Nullable IntSupplier nonPlayerAvailableAmmo) {
        if (entity == null || entity.level().isClientSide()) {
            return false;
        }
        ItemStack offhand = entity.getOffhandItem();
        if (!DualWieldHelper.isDualWieldablePistol(offhand) || !(offhand.getItem() instanceof GunItem gunItem)) {
            return false;
        }
        if (GunItem.isReloading(offhand)) {
            return false;
        }
        MagazineContents mag = GunItem.getMagazine(offhand);
        int missing = mag.missing(MagazineCapacityHelper.getEffectiveCapacity(offhand));
        if (missing <= 0) {
            return false;
        }

        int rounds = missing;
        if (consumeAmmo) {
            if (entity instanceof Player player) {
                if (!player.isCreative()) {
                    int available = GunplayManager.countBullets(player);
                    if (available <= 0) {
                        return false;
                    }
                    rounds = Math.min(missing, available);
                }
            } else if (nonPlayerAvailableAmmo != null) {
                int available = nonPlayerAvailableAmmo.getAsInt();
                if (available <= 0) {
                    return false;
                }
                rounds = Math.min(missing, available);
            }
        }

        GunProfile profile = gunItem.getGun();
        ShotProfile composed = GunplayManager.compose(entity, profile, offhand);
        double speedMult = Math.max(0.25, composed.value(ShotComponents.RELOAD_SPEED_MULTIPLIER));
        int reloadTicks = Math.max(6, profile.reloadTimeTicks());
        // ReloadState.start 参数顺序: (stack, durationTicks, reloadSpeedMultiplier, roundsToLoad, topLoadConfig)
        ReloadState.start(offhand, reloadTicks, speedMult, rounds, profile.topLoadConfig());
        if (entity.level() instanceof ServerLevel) {
            GunplayManager.playReloadAnimation(entity, offhand);
        }
        return true;
    }

    public static FireOutcome tryFireOffhand(LivingEntity shooter, Vec3 aimDirection) {
        if (shooter == null || !shooter.isAlive() || shooter.isSpectator()) {
            return FireOutcome.INVALID_SHOOTER;
        }
        if (!(shooter.level() instanceof ServerLevel level)) {
            return FireOutcome.FIRED;
        }
        if (!DualWieldHelper.canFireOffhandPistol(shooter)) {
            return FireOutcome.NO_GUN;
        }

        ItemStack offhand = shooter.getOffhandItem();
        if (!(offhand.getItem() instanceof GunItem gunItem)) {
            return FireOutcome.NO_GUN;
        }
        if (GunItem.isReloading(offhand)) {
            return FireOutcome.RELOADING;
        }

        long now = level.getGameTime();
        Long nextAllowed = OFFHAND_NEXT_FIRE_TICK.get(shooter.getUUID());
        if (nextAllowed != null && now < nextAllowed) {
            return FireOutcome.FIRE_DELAY_ACTIVE;
        }

        GunProfile gunProfile = gunItem.getGun();
        MagazineContents mag = GunItem.getMagazine(offhand);
        if (mag.isEmpty()) {
            ShotProfile dryProfile = GunplayManager.compose(shooter, gunProfile, offhand);
            GunShotSoundStack sound = dryProfile.peek(ShotComponents.GUNSHOT_SOUND);
            if (sound != null) {
                sound.playDryFireSound(level, shooter.position());
            }
            OFFHAND_NEXT_FIRE_TICK.put(shooter.getUUID(), now + 8);
            return FireOutcome.EMPTY_MAGAZINE;
        }

        // 标记线程局部变量，防止主/副手开火事件重入死循环
        FIRING_OFFHAND.set(Boolean.TRUE);
        try {
            ShotProfile shotProfile = GunplayManager.compose(shooter, gunProfile, offhand);

            GunAboutToShootEvent aboutToShoot = new GunAboutToShootEvent(shooter, shotProfile);
            NeoForge.EVENT_BUS.post(aboutToShoot);
            if (aboutToShoot.isCanceled()) {
                return FireOutcome.EVENT_CANCELLED;
            }

            Vec3 eyePos = shooter.getEyePosition();
            Vec3 normalizedDir = aimDirection.lengthSqr() > 1e-6 ? aimDirection.normalize() : shooter.getLookAngle();
            // 对齐原版 GunplayManager.tryFire 顺序，并接入双枪 0.25 秒同步激发后坐力兼容
            RecoilState recoilOffset = DualWieldSyncRecoilTracker.resolveRecoilForShot(shooter, now, InteractionHand.OFF_HAND);
            Vec2 rot = Utils.rotationFromDirection(normalizedDir);
            Vec3 recoiledDir = Vec3.directionFromRotation(rot.x - recoilOffset.pitch(), rot.y + recoilOffset.yaw());

            GunShootEvent.Pre pre = new GunShootEvent.Pre(shooter, shotProfile, eyePos, recoiledDir);
            NeoForge.EVENT_BUS.post(pre);
            Vec3 finalOrigin = pre.getOrigin();
            Vec3 finalDir = pre.getDirection();

            // 消耗副手弹匣（同时走 AmmoEvent.Consume，兼容幻影子弹 / 无限附魔配件）
            int ammoToConsume = NeoForge.EVENT_BUS.post(new AmmoEvent.Amount(shooter, shotProfile, 1)).getAmmoToConsume();
            if (ammoToConsume > 0) {
                AmmoEvent.Consume consumeEvent = new AmmoEvent.Consume(shooter, shotProfile, ammoToConsume);
                if (!NeoForge.EVENT_BUS.post(consumeEvent).isCanceled() && consumeEvent.getAmmoToConsume() > 0) {
                    int nextCount = Math.max(0, mag.count() - consumeEvent.getAmmoToConsume());
                    GunItem.setMagazine(offhand, new MagazineContents(nextCount));
                }
            }

            // 播放枪声 & 触发开火特效回调
            GunShotSoundStack sound = shotProfile.peek(ShotComponents.GUNSHOT_SOUND);
            if (sound != null) {
                sound.playGunShotSound(level, shooter.position());
            }
            float preShotInstability = FocusPenaltyTracker.getInstability(shooter);
            RecoilState.addImpulse(shooter, now, shotProfile);
            DualWieldSyncRecoilTracker.recordShotImpulse(shooter, now, InteractionHand.OFF_HAND, shotProfile, preShotInstability);

            for (OnShotEffect effect : shotProfile.peek(ShotComponents.ON_SHOT).all()) {
                effect.onShot(level, shooter, shotProfile);
            }

            int projectileCount = Math.max(1, (int) Math.round(shotProfile.value(ShotComponents.PROJECTILE_COUNT)));
            // ShotComponents.BULLET_SPEED 本身已经是 tick/格速度，绝不能再乘以 Bullet.BASE_SPEED
            float velocity = (float) Math.max(0.1, shotProfile.value(ShotComponents.BULLET_SPEED));
            float spread = Math.max(0f, GunplayManager.getSpreadForEntity(shotProfile, shooter));

            UUID fireId = UUID.randomUUID();
            boolean fullMag = mag.count() == MagazineCapacityHelper.getEffectiveCapacity(offhand);
            ShotRecord record = ShotRecord.of(fireId, fullMag);

            for (int i = 0; i < projectileCount; i++) {
                Bullet bullet = new Bullet(IronsArtificeEntities.BULLET.get(), level);
                bullet.setOwner(shooter);
                bullet.applyProfile(shotProfile.copy());
                bullet.setShotRecord(record);
                bullet.setPos(finalOrigin);
                bullet.shoot(finalDir.x, finalDir.y, finalDir.z, velocity, spread);
                markOffhandBullet(bullet);
                level.addFreshEntity(bullet);
            }

            applyOffhandBlowback(shooter, shotProfile);
            spawnOffhandMuzzleFlash(level, shooter, finalOrigin, finalDir, shotProfile);
            sendOffhandFireAnimation(level, shooter, offhand, shotProfile);

            int cooldown = Math.max(2, shotProfile.fireDelayTicks());
            OFFHAND_NEXT_FIRE_TICK.put(shooter.getUUID(), now + cooldown);

            FocusPenaltyTracker.onShotFired(shooter);
            NeoForge.EVENT_BUS.post(new GunShootEvent.Post(shooter, shotProfile));
            return FireOutcome.FIRED;
        } catch (Throwable t) {
            ArtificeGunFuMaids.LOGGER.error("[DualWield] 副手开火时出现异常", t);
            return FireOutcome.EVENT_CANCELLED;
        } finally {
            FIRING_OFFHAND.set(Boolean.FALSE);
        }
    }

    private static void applyOffhandBlowback(LivingEntity living, ShotProfile profile) {
        float strength = (float) profile.value(ShotComponents.CHARACTER_BLOWBACK);
        if (strength <= 0.0F) {
            return;
        }
        Vec3 look = living.getForward();
        living.push(-look.x * strength, -look.y * strength * 0.5 + 0.05, -look.z * strength);
        if (living instanceof Player) {
            double fallDistanceMultiplier = Utils.mapClamped(living.getDeltaMovement().y, -0.5, -0.1, 1.0, 0.0);
            living.fallDistance *= (float) fallDistanceMultiplier;
        }
        living.hurtMarked = true;
    }

    /**
     * 向追踪该实体的客户端推送副手 GeckoLib "fire" 动画包：
     * GunInHandRenderer.preRender 会自动按 isLeftHandPerspective 做 X 轴镜像渲染。
     */
    private static void sendOffhandFireAnimation(ServerLevel level, LivingEntity shooter, ItemStack offhand, ShotProfile profile) {
        try {
            double baseDelay = profile.peek(ShotComponents.FIRE_DELAY).base();
            int delayTicks = Math.max(1, profile.fireDelayTicks());
            double animSpeed = ((baseDelay / (double) delayTicks) + 1.0) / 2.0;
            long instanceId = GeoItem.getOrAssignId(offhand, level);
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(
                    shooter,
                    new ClientboundGunAnimationPacket(
                            shooter.getId(),
                            instanceId,
                            InteractionHand.OFF_HAND,
                            "fire",
                            animSpeed,
                            0.0
                    )
            );
        } catch (Throwable ignored) {
            // 动画包发送失败不影响核心射击判定
        }
    }

    private static void spawnOffhandMuzzleFlash(ServerLevel level, LivingEntity shooter, Vec3 origin, Vec3 dir, ShotProfile profile) {
        try {
            MuzzleFlashSettings settings = profile.peek(ShotComponents.MUZZLE_FLASH);
            if (settings == null || !settings.hasVisuals()) {
                return;
            }
            Optional<ParticleOptions> flashParticle = Optional.empty();
            if (!settings.types().isEmpty()) {
                MuzzleFlashType type = settings.pick(level.getRandom());
                flashParticle = Optional.of(type.particle(settings.pickTint(level.getRandom())));
            }
            List<ParticleBurst> airBursts = List.copyOf(settings.airBursts());
            List<ParticleBurst> waterBursts = List.copyOf(settings.underwaterBursts());
            float muzzleOffset = (float) profile.value(ShotComponents.MUZZLE_OFFSET);
            float offhandSideSign = shooter.getMainArm() == HumanoidArm.LEFT ? 1.0F : -1.0F;
            Vec3 backupPos = shooter.getEyePosition()
                    .add(dir.normalize().scale(1.25 + muzzleOffset))
                    .add(shooter.getForward().cross(new Vec3(0, 1, 0)).scale(0.5 * offhandSideSign));
            MuzzleFlashVisuals visuals = new MuzzleFlashVisuals(flashParticle, airBursts, waterBursts);
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(
                    shooter,
                    new S2COffhandMuzzleFlashPacket(visuals, shooter.getId(), shooter.getDeltaMovement(), muzzleOffset, backupPos)
            );
        } catch (Throwable ignored) {
            // 粒子封包非关键路径，忽略异常以免打断正常开火
        }
    }

    private static void consumePlayerBullets(Player player, int amount) {
        Inventory inv = player.getInventory();
        int remaining = amount;
        for (int i = 0; i < inv.getContainerSize() && remaining > 0; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.is(IronsArtificeTags.AMMO)) {
                int take = Math.min(remaining, stack.getCount());
                stack.shrink(take);
                remaining -= take;
            }
        }
        IdentityHashMap<ItemStack, Boolean> seenPouches = new IdentityHashMap<>();
        for (int i = 0; i < inv.getContainerSize() && remaining > 0; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.getItem() instanceof BulletContainerItem
                    && stack.getCount() == 1
                    && seenPouches.put(stack, Boolean.TRUE) == null) {
                int before = BulletContainerItem.count(stack);
                if (before <= 0) {
                    continue;
                }
                int drained = BulletContainerItem.drain(stack, remaining);
                int after = BulletContainerItem.count(stack);
                int actual = Math.max(0, Math.min(remaining, Math.max(drained, before - after)));
                if (actual > 0) {
                    remaining -= actual;
                    if (remaining <= 0) {
                        break;
                    }
                }
            }
        }
    }

    public static void clear(LivingEntity entity) {
        if (entity != null) {
            UUID id = entity.getUUID();
            OFFHAND_NEXT_FIRE_TICK.remove(id);
            DELAYED_OFFHAND_SHOTS.remove(id);
            LAST_RELOAD_TICK.remove(id);
            CUSTOM_AMMO_CONSUMERS.remove(id);
        }
    }

    private OffhandGunManager() {}
}
