package com.yumi.artificegunfumaids.deadeye;

import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import com.yumi.artificegunfumaids.luckycoin.CombatTargetFilter;
import com.yumi.artificegunfumaids.luckycoin.LuckyCoinEntity;
import com.yumi.artificegunfumaids.network.S2CDeadEyeSyncPacket;
import com.yumi.artificegunfumaids.soulcoin.SoulfireCoinTracker;
import io.redspace.irons_artifice.data.ShotComponents;
import io.redspace.irons_artifice.entity.Bullet;
import io.redspace.irons_artifice.entity.SoulfireCoin;
import io.redspace.irons_artifice.item.GunItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「死神之眼」服务端核心控制器：
 * 1. 两段式启动流程：
 *    - RAMPING (索敌准备阶段)：渐进灰白滤镜 + 逐步扩圈并累积锁定视野内无遮挡生物/可攻击玩家（不施加定身，此时松手无冷却）；
 *    - ACTIVE (正式激活)：准备完成后才真正触发，对已锁定/视野内目标施加「死眼时滞」效果，
 *      期间无后座、射击间隔减半、所有射出的实弹悬停在枪口前；
 * 2. 解除方式：不会因打空弹匣或目标数变化而提前终止——玩家松开右键/切枪解除瞄准（或到达安全上限）时立刻结束，
 *    同步解除定身并一并释放全部悬停实弹！
 */
public final class DeadEyeManager {
    private static final int STASIS_REFRESH_TICKS = 10;
    private static final Map<UUID, DeadEyeState> PLAYER_STATES = new ConcurrentHashMap<>();

    private DeadEyeManager() {
    }

    public static DeadEyeState getOrCreateState(UUID playerId) {
        return PLAYER_STATES.computeIfAbsent(playerId, k -> new DeadEyeState());
    }

    public static boolean isPlayerActiveDeadEye(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        DeadEyeState st = PLAYER_STATES.get(player.getUUID());
        return st != null && st.isActive();
    }

    public static boolean isCasterActiveInLevel(UUID casterId, ServerLevel level) {
        if (casterId == null || level == null) {
            return false;
        }
        DeadEyeState st = PLAYER_STATES.get(casterId);
        if (st == null || !st.isActive()) {
            return false;
        }
        Entity caster = level.getEntity(casterId);
        return caster instanceof ServerPlayer sp && sp.isAlive() && sp.level() == level;
    }

    public static boolean isAnyActiveNear(ServerLevel level, Vec3 pos, double radius) {
        if (level == null || pos == null) {
            return false;
        }
        double rSqr = radius * radius;
        for (Map.Entry<UUID, DeadEyeState> e : PLAYER_STATES.entrySet()) {
            if (!e.getValue().isActive()) {
                continue;
            }
            Entity caster = level.getEntity(e.getKey());
            if (caster instanceof ServerPlayer sp && sp.isAlive() && sp.level() == level && sp.position().distanceToSqr(pos) <= rSqr) {
                return true;
            }
        }
        return false;
    }

    /**
     * 死神之眼与魂火硬币联动：
     * 激活期间玩家装备「魂火硬币」改装件向被锁定敌人开火时，按配置概率（默认 75%）在目标身上弹出一枚魂火硬币
     * （弹出飘飞一段后悬停半空并同步高亮，供后续补射硬币），同时移除该子弹上的 SOUL_TOKEN 防解除时重复再弹出。
     */
    public static void tryTriggerDeadEyeSoulCoin(ServerPlayer shooter, Bullet bullet, Vec3 origin, Vec3 dir) {
        if (shooter == null || bullet == null || !(shooter.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        DeadEyeState st = PLAYER_STATES.get(shooter.getUUID());
        if (st == null || !st.isActive()) {
            return;
        }
        ItemStack gun = shooter.getMainHandItem();
        if (!SoulfireCoinTracker.hasSoulfireCoinModifier(gun)) {
            return;
        }

        double maxTrace = Math.max(24.0, Config.DEAD_EYE_MAX_RANGE.get() * 1.5);
        Vec3 normDir = dir.lengthSqr() > 1.0e-6 ? dir.normalize() : shooter.getLookAngle();
        Vec3 end = origin.add(normDir.scale(maxTrace));
        HitResult blockHit = serverLevel.clip(new ClipContext(
                origin, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()
        ));
        Vec3 effectiveEnd = blockHit.getType() != HitResult.Type.MISS ? blockHit.getLocation() : end;
        AABB searchBox = new AABB(origin, effectiveEnd).inflate(0.5);

        // 若这一枪是直接瞄着半空中已有的魂火硬币或幸运硬币准备弹射，不额外从背后怪身上再生新币
        EntityHitResult coinHit = ProjectileUtil.getEntityHitResult(
                serverLevel,
                shooter,
                origin,
                effectiveEnd,
                searchBox,
                ent -> (ent instanceof SoulfireCoin || ent instanceof LuckyCoinEntity) && ent.isAlive() && !ent.isRemoved()
        );
        if (coinHit != null) {
            return;
        }

        EntityHitResult targetHit = ProjectileUtil.getEntityHitResult(
                serverLevel,
                shooter,
                origin,
                effectiveEnd,
                searchBox,
                ent -> {
                    LivingEntity resolved = resolveMarkedLiving(ent, st);
                    return resolved != null && resolved.isAlive();
                }
        );
        if (targetHit != null) {
            LivingEntity target = resolveMarkedLiving(targetHit.getEntity(), st);
            if (target != null) {
                bullet.getProfile().components().remove(ShotComponents.SOUL_TOKEN);
                double spawnChance = Config.DEAD_EYE_SOUL_COIN_SPAWN_CHANCE.get();
                if (spawnChance > 0.0 && (spawnChance >= 1.0 || serverLevel.getRandom().nextDouble() < spawnChance)) {
                    SoulfireCoin coin = SoulfireCoin.launchSoul(serverLevel, target, normDir);
                    SoulfireCoinTracker.bindOwner(coin.getUUID(), shooter.getUUID());
                    SoulfireCoinTracker.markDeadEyeSpawned(coin.getUUID(), shooter.getUUID(), coin.getDeltaMovement());
                    st.markedCoinIds.add(coin.getId());
                    sync(shooter, st);
                }
            }
        }
    }

    private static LivingEntity resolveMarkedLiving(Entity ent, DeadEyeState st) {
        LivingEntity resolved = ent instanceof LivingEntity l ? l
                : (ent instanceof PartEntity<?> part && part.getParent() instanceof LivingEntity pl ? pl : null);
        return resolved != null && st.markedEntityIds.contains(resolved.getId()) ? resolved : null;
    }

    /**
     * 公共侧查询（供 ComposeShotEvent / Mixin 同时在服务端与客户端判断当前实体是否处于已激活的死神之眼）。
     */
    public static boolean isEntityInActiveDeadEye(LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        if (entity instanceof ServerPlayer sp) {
            return isPlayerActiveDeadEye(sp);
        }
        if (entity.level().isClientSide()) {
            return DeadEyeClientBridge.isEntityInActiveDeadEyeClient(entity);
        }
        return false;
    }

    public static void onActiveShotFired(ServerPlayer player) {
        if (player == null) {
            return;
        }
        DeadEyeState st = PLAYER_STATES.get(player.getUUID());
        if (st != null && st.isActive()) {
            st.suspendedShotCount++;
            sync(player, st);
        }
    }

    public static void tickPlayer(ServerPlayer player) {
        DeadEyeState st = getOrCreateState(player.getUUID());

        if (st.phase == DeadEyeState.Phase.COOLDOWN) {
            if (st.cooldownBoostRemainingTicks > 0) {
                st.cooldownBoostRemainingTicks--;
                if (st.cooldownBoostRemainingTicks <= 0) {
                    st.resetCooldownBoost();
                }
            }
            float step = Math.max(1.0F, st.cooldownSpeedMultiplier);
            st.cooldownTicksRemaining -= step;
            st.cooldownTicks = Math.max(0, (int) Math.ceil(st.cooldownTicksRemaining));
            if (st.cooldownTicksRemaining <= 0.0F) {
                st.cooldownTicksRemaining = 0.0F;
                st.cooldownTicks = 0;
                st.maxCooldownTicks = 0;
                st.resetCooldownBoost();
                st.phase = DeadEyeState.Phase.IDLE;
            }
            sync(player, st);
            return;
        }

        boolean validOpticAiming = isUsingDeadEyeOptic(player);
        if (!validOpticAiming) {
            if (st.phase == DeadEyeState.Phase.ACTIVE) {
                // 仅在正式激活阶段结束后才放出悬停子弹、解除时滞并进入冷却
                releaseAndEnd(player, st);
            } else if (st.phase != DeadEyeState.Phase.IDLE) {
                // RAMPING 索敌准备阶段尚未正式激活，取消瞄准直接回 IDLE，不罚冷却
                cancelPreparation(player, st);
            }
            return;
        }

        int rampDuration = Math.max(1, Config.DEAD_EYE_RAMP_TICKS.get());
        int activeDuration = Math.max(20, Config.DEAD_EYE_ACTIVE_DURATION_TICKS.get());

        switch (st.phase) {
            case IDLE -> {
                // 举枪瞄准瞬间直接进入“索敌准备”阶段（渐进滤镜 + 逐步锁定目标）
                st.phase = DeadEyeState.Phase.RAMPING;
                st.rampTicks = 1;
                st.activeTicks = 0;
                st.maxActiveTicks = activeDuration;
                st.rampProgress = Mth.clamp(1.0f / (float) rampDuration, 0f, 1f);
                st.markedEntityIds.clear();
                st.suspendedShotCount = 0;
                scanTargetsInView(player, st, true);
                sync(player, st);
            }
            case RAMPING -> {
                st.rampTicks++;
                st.rampProgress = Mth.clamp((float) st.rampTicks / (float) rampDuration, 0f, 1f);

                // 准备阶段：渐进滤镜并实时刷新当前视角内的无遮挡目标
                scanTargetsInView(player, st, true);

                if (st.rampTicks >= rampDuration) {
                    st.phase = DeadEyeState.Phase.ACTIVE;
                    st.rampProgress = 1.0f;
                    st.activeTicks = 0;
                    scanTargetsInView(player, st, false);
                    applyStasisToMarked(player, st);
                    player.level().playSound(null, player.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.55f, 1.55f);
                }
                sync(player, st);
            }
            case ACTIVE -> {
                st.activeTicks++;
                st.rampProgress = 1.0f;

                applyAirSlowFall(player);
                scanTargetsInView(player, st, false);
                applyStasisToMarked(player, st);
                st.suspendedShotCount = SuspendedBulletManager.getSuspendedCount(player.getUUID());

                if (st.activeTicks >= st.maxActiveTicks) {
                    releaseAndEnd(player, st);
                    return;
                }
                sync(player, st);
            }
            default -> {}
        }
    }

    /**
     * 死神之眼激活期间的空中高度缓降：
     * - 仅在空中且未游泳/未鞘翅/未创造飞行时触发；
     * - 叠加短暂缓降效果并把下落速度压制到极低阈值，同步重置摔落高度，实现电影级空中子弹时间手感。
     */
    private static void applyAirSlowFall(ServerPlayer player) {
        if (player.onGround() || player.isInWater() || player.isInLava()
                || player.getAbilities().flying || player.isFallFlying()) {
            return;
        }
        player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 6, 0, true, false, true));
        double maxFall = Math.max(0.005, Config.DEAD_EYE_AIR_SLOW_FALL_SPEED.get());
        Vec3 vel = player.getDeltaMovement();
        if (vel.y < -maxFall) {
            double clampedY = Math.max(vel.y * 0.45, -maxFall);
            player.setDeltaMovement(vel.x, clampedY, vel.z);
        }
        player.resetFallDistance();
    }

    public static Set<Integer> getMarkedEntityIds(UUID playerId) {
        DeadEyeState st = PLAYER_STATES.get(playerId);
        return st != null ? Set.copyOf(st.markedEntityIds) : Set.of();
    }

    public static void addMarkedCoin(ServerPlayer player, int coinEntityId) {
        if (player == null) {
            return;
        }
        DeadEyeState st = PLAYER_STATES.get(player.getUUID());
        if (st != null && st.isActive()) {
            st.markedCoinIds.add(coinEntityId);
            sync(player, st);
        }
    }

    private static boolean isUsingDeadEyeOptic(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || DualWieldHelper.isDualWielding(player)) {
            return false;
        }
        if (!player.isUsingItem() || player.getUsedItemHand() != InteractionHand.MAIN_HAND) {
            return false;
        }
        ItemStack activeItem = player.getUseItem();
        return activeItem.getItem() instanceof GunItem && DualWieldHelper.hasDeadEyeOptic(activeItem);
    }

    /**
     * 按玩家当前视角实时索敌：
     * - 全程使用最大索敌距离，确保远处正对准星的敌人在开镜瞬间就能被优先锁定；
     * - 准备阶段从准星中心小角度平滑向外扩圈，优先锁定靠近准星的目标，同角度环带内远处目标优先；
     * - 对末影龙等超大/多部件 Boss 采样自身及子部件碰撞箱最近点，保证瞄准躯干/翅膀也能稳定锁上；
     * - 离开当前视角或完全躲入墙后的目标立即移出标记池并解除时滞。
     */
    private static void scanTargetsInView(ServerPlayer player, DeadEyeState st, boolean isPreparation) {
        Level level = player.level();
        Vec3 eyePos = player.getEyePosition();
        Vec3 lookVec = player.getLookAngle().normalize();

        double maxRange = Math.max(Config.DEAD_EYE_MIN_RANGE.get(), Config.DEAD_EYE_MAX_RANGE.get());

        double minHalfDeg = Config.DEAD_EYE_MIN_FOV_HALF_ANGLE_DEG.get();
        double maxHalfDeg = Math.max(minHalfDeg, Config.DEAD_EYE_MAX_FOV_HALF_ANGLE_DEG.get());
        double p = Mth.clamp(st.rampProgress, 0.0f, 1.0f);
        double eased = 0.35 * p + 0.65 * p * p;
        double curHalfDeg = isPreparation ? Mth.lerp(eased, minHalfDeg, maxHalfDeg) : maxHalfDeg;
        double minDot = Math.cos(Math.toRadians(curHalfDeg));

        int maxCap = Math.max(1, Config.DEAD_EYE_MAX_TARGETS.get());

        AABB box = player.getBoundingBox().inflate(maxRange);
        List<LivingEntity> candidates = level.getEntitiesOfClass(
                LivingEntity.class,
                box,
                e -> isValidTarget(player, e)
        );

        List<CandidateScore> visibleList = new ArrayList<>();
        for (LivingEntity e : candidates) {
            CrosshairSample sample = sampleCrosshairAlignment(e, eyePos, lookVec, maxRange);
            if (sample == null || sample.dot < minDot) {
                continue;
            }
            if (!hasAnyUnoccludedPoint(level, eyePos, e, sample.point)) {
                continue;
            }
            double angleDeg = Math.toDegrees(Math.acos(Mth.clamp(sample.dot, -1.0, 1.0)));
            int angleBand = (int) Math.floor(angleDeg / 2.5);
            visibleList.add(new CandidateScore(e, angleBand, sample.dot, sample.dist));
        }

        // 靠近准星的同心环带优先；同环带（同样靠近准星）时远处目标优先，最后按更贴近准星微调
        visibleList.sort(
                Comparator.comparingInt(CandidateScore::angleBand)
                        .thenComparingDouble(c -> -c.dist)
                        .thenComparingDouble(c -> -c.dot)
        );

        Set<Integer> prevMarked = new HashSet<>(st.markedEntityIds);
        st.markedEntityIds.clear();
        boolean lockedAnyNew = false;

        int limit = Math.min(maxCap, visibleList.size());
        for (int i = 0; i < limit; i++) {
            int id = visibleList.get(i).entity.getId();
            st.markedEntityIds.add(id);
            if (!prevMarked.contains(id)) {
                lockedAnyNew = true;
            }
        }

        if (isPreparation && lockedAnyNew) {
            player.level().playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.35f, 1.35f);
        }
    }

    private static CrosshairSample sampleCrosshairAlignment(LivingEntity e, Vec3 eyePos, Vec3 lookVec, double maxRange) {
        CrosshairSample best = evaluatePointSample(e.getEyePosition(), eyePos, lookVec, maxRange, null);
        best = evaluateBoxSample(e.getBoundingBox(), eyePos, lookVec, maxRange, best);

        if (e.isMultipartEntity() && e.getParts() != null) {
            for (PartEntity<?> part : e.getParts()) {
                if (part != null && part.isAlive()) {
                    best = evaluateBoxSample(part.getBoundingBox(), eyePos, lookVec, maxRange, best);
                }
            }
        }
        return best;
    }

    private static CrosshairSample evaluateBoxSample(AABB box, Vec3 eyePos, Vec3 lookVec, double maxRange, CrosshairSample currentBest) {
        if (box == null) {
            return currentBest;
        }
        Vec3 center = box.getCenter();
        currentBest = evaluatePointSample(center, eyePos, lookVec, maxRange, currentBest);

        double proj = Mth.clamp(center.subtract(eyePos).dot(lookVec), 0.25, maxRange);
        Vec3 rayPt = eyePos.add(lookVec.scale(proj));
        Vec3 closestOnBox = new Vec3(
                Mth.clamp(rayPt.x, box.minX, box.maxX),
                Mth.clamp(rayPt.y, box.minY, box.maxY),
                Mth.clamp(rayPt.z, box.minZ, box.maxZ)
        );
        return evaluatePointSample(closestOnBox, eyePos, lookVec, maxRange, currentBest);
    }

    private static CrosshairSample evaluatePointSample(Vec3 point, Vec3 eyePos, Vec3 lookVec, double maxRange, CrosshairSample currentBest) {
        Vec3 toTarget = point.subtract(eyePos);
        double dist = toTarget.length();
        if (dist < 0.25 || dist > maxRange) {
            return currentBest;
        }
        double dot = toTarget.scale(1.0 / dist).dot(lookVec);
        if (currentBest == null || dot > currentBest.dot) {
            return new CrosshairSample(dot, dist, point);
        }
        return currentBest;
    }

    private static void applyStasisToMarked(ServerPlayer caster, DeadEyeState st) {
        Level level = caster.level();
        for (int entityId : st.markedEntityIds) {
            Entity ent = level.getEntity(entityId);
            if (ent instanceof LivingEntity target && isValidTarget(caster, target)) {
                DeadEyeStasisTracker.applyStasisFromCaster(caster, target, STASIS_REFRESH_TICKS);
            }
        }
    }

    private record CrosshairSample(double dot, double dist, Vec3 point) {}

    private record CandidateScore(LivingEntity entity, int angleBand, double dot, double dist) {}

    private static boolean isValidTarget(ServerPlayer player, LivingEntity e) {
        if (!CombatTargetFilter.isValidCombatTarget(e, player)) {
            return false;
        }
        // 正在主动仇恨攻击玩家的生物始终允许锁定防身，不受友方/白名单保护限制
        boolean aggroedOnPlayer = e instanceof Mob mob && mob.getTarget() == player;
        if (!aggroedOnPlayer) {
            if (Config.DEAD_EYE_IGNORE_FRIENDLY_ENTITIES.get() && isFriendlyProtectedEntity(player, e)) {
                return false;
            }
            if (isInDeadEyeIgnoreWhitelist(e)) {
                return false;
            }
        }
        return true;
    }

    /**
     * 死神之眼默认友方保护：仅保护驯服宠物、驯服女仆（有主人的 OwnableEntity）与同队玩家；
     * 村民、傀儡及其他中立/普通生物默认均可正常锁定（如需额外保护可填入 ignoreEntityWhitelist）。
     */
    private static boolean isFriendlyProtectedEntity(ServerPlayer player, LivingEntity e) {
        if (e instanceof TamableAnimal tamable && tamable.isTame()) {
            return true;
        }
        if (e instanceof OwnableEntity ownable && ownable.getOwnerUUID() != null) {
            return true;
        }
        return e instanceof Player other && player.isAlliedTo(other);
    }

    private static boolean isInDeadEyeIgnoreWhitelist(LivingEntity e) {
        List<? extends String> whitelist = Config.DEAD_EYE_IGNORE_ENTITY_WHITELIST.get();
        if (whitelist == null || whitelist.isEmpty()) {
            return false;
        }
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
        if (key == null) {
            return false;
        }
        String fullId = key.toString();
        for (String entry : whitelist) {
            if (entry != null && entry.trim().equalsIgnoreCase(fullId)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 对准星最近贴合点、目标眼位、胸口、碰撞箱 9 个内缩顶点以及多部件 Boss 子碰撞箱中心做射线检测；
     * 只要任一点未被实心方块挡住即视为可见，完全隔墙才不锁定。
     */
    private static boolean hasAnyUnoccludedPoint(Level level, Vec3 eyePos, LivingEntity target, Vec3 priorityPoint) {
        if (priorityPoint != null && isPointUnoccluded(level, eyePos, priorityPoint)) {
            return true;
        }
        Vec3 targetEye = target.getEyePosition();
        if (isPointUnoccluded(level, eyePos, targetEye)) {
            return true;
        }
        Vec3 chest = new Vec3(target.getX(), target.getY() + target.getBbHeight() * 0.62, target.getZ());
        if (isPointUnoccluded(level, eyePos, chest)) {
            return true;
        }

        AABB aabb = target.getBoundingBox();
        AABB shrunk = aabb.deflate(
                Math.min(0.08, aabb.getXsize() * 0.15),
                Math.min(0.08, aabb.getYsize() * 0.12),
                Math.min(0.08, aabb.getZsize() * 0.15)
        );
        Vec3[] points = new Vec3[]{
                shrunk.getCenter(),
                new Vec3(shrunk.minX, shrunk.minY, shrunk.minZ),
                new Vec3(shrunk.maxX, shrunk.minY, shrunk.minZ),
                new Vec3(shrunk.minX, shrunk.maxY, shrunk.minZ),
                new Vec3(shrunk.maxX, shrunk.maxY, shrunk.minZ),
                new Vec3(shrunk.minX, shrunk.minY, shrunk.maxZ),
                new Vec3(shrunk.maxX, shrunk.minY, shrunk.maxZ),
                new Vec3(shrunk.minX, shrunk.maxY, shrunk.maxZ),
                new Vec3(shrunk.maxX, shrunk.maxY, shrunk.maxZ)
        };
        for (Vec3 pt : points) {
            if (isPointUnoccluded(level, eyePos, pt)) {
                return true;
            }
        }
        if (target.isMultipartEntity() && target.getParts() != null) {
            for (PartEntity<?> part : target.getParts()) {
                if (part != null && part.isAlive() && isPointUnoccluded(level, eyePos, part.getBoundingBox().getCenter())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isPointUnoccluded(Level level, Vec3 eyePos, Vec3 pt) {
        HitResult hit = level.clip(new ClipContext(
                eyePos,
                pt,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                CollisionContext.empty()
        ));
        return hit.getType() == HitResult.Type.MISS;
    }

    private static void cancelPreparation(ServerPlayer player, DeadEyeState st) {
        st.phase = DeadEyeState.Phase.IDLE;
        st.resetSkillRuntime();
        sync(player, st);
    }

    /**
     * 冷却期间击杀任意生物（含冥火持续灼烧致死或悬停齐发秒杀）加速「冥火凭依」冷却恢复：
     * - 立刻削减少量剩余冷却 + 叠加恢复速率倍率并刷新加速持续时间。
     */
    public static void onPlayerKillEntity(ServerPlayer killer) {
        if (killer == null) {
            return;
        }
        DeadEyeState st = PLAYER_STATES.get(killer.getUUID());
        if (st == null || st.phase != DeadEyeState.Phase.COOLDOWN) {
            return;
        }
        int instantReduce = Math.max(0, Config.DEAD_EYE_KILL_COOLDOWN_INSTANT_REDUCE_TICKS.get());
        float boostStep = Config.DEAD_EYE_KILL_COOLDOWN_BOOST_STEP.get().floatValue();
        float maxSpeed = Math.max(1.0F, Config.DEAD_EYE_KILL_COOLDOWN_MAX_SPEED.get().floatValue());
        int boostDuration = Math.max(10, Config.DEAD_EYE_KILL_COOLDOWN_BOOST_DURATION_TICKS.get());

        if (instantReduce > 0) {
            st.cooldownTicksRemaining = Math.max(0.0F, st.cooldownTicksRemaining - instantReduce);
        }
        if (boostStep > 0.0F) {
            st.cooldownSpeedMultiplier = Math.min(maxSpeed, Math.max(1.0F, st.cooldownSpeedMultiplier) + boostStep);
            st.cooldownBoostRemainingTicks = Math.max(st.cooldownBoostRemainingTicks, boostDuration);
        }

        st.cooldownTicks = Math.max(0, (int) Math.ceil(st.cooldownTicksRemaining));
        if (st.cooldownTicksRemaining <= 0.0F) {
            st.cooldownTicksRemaining = 0.0F;
            st.cooldownTicks = 0;
            st.maxCooldownTicks = 0;
            st.resetCooldownBoost();
            st.phase = DeadEyeState.Phase.IDLE;
        }
        killer.level().playSound(null, killer.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.35f, 0.72f);
        sync(killer, st);
    }

    /**
     * 结束冥火凭依：先解除所有目标凝滞并切换进入冷却（按正式激活时长 * 7），再瞬间一并放飞全部悬停实弹，
     * 确保齐发秒杀敌人时立刻享受击杀冷却加速！
     */
    public static void releaseAndEnd(ServerPlayer player, DeadEyeState st) {
        ServerLevel serverLevel = player.level() instanceof ServerLevel sl ? sl : null;
        DeadEyeStasisTracker.releaseAllForCaster(serverLevel, player.getUUID());

        int activeTicks = Math.max(10, st.activeTicks);
        st.resetSkillRuntime();
        st.resetCooldownBoost();

        int cd = Math.max(40, (int) Math.round(activeTicks * Config.DEAD_EYE_COOLDOWN_MULTIPLIER.get()));
        st.phase = DeadEyeState.Phase.COOLDOWN;
        st.cooldownTicks = cd;
        st.cooldownTicksRemaining = cd;
        st.maxCooldownTicks = cd;

        int released = SuspendedBulletManager.releaseAllFor(serverLevel, player.getUUID());
        if (released > 0) {
            player.level().playSound(null, player.blockPosition(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.35f, 1.85f);
        }

        if (player.isUsingItem()) {
            player.stopUsingItem();
        }
        sync(player, st);
    }

    public static void clearPlayer(Player player) {
        if (player == null) {
            return;
        }
        DeadEyeState st = PLAYER_STATES.remove(player.getUUID());
        if (st != null) {
            st.resetSkillRuntime();
        }
        ServerLevel serverLevel = player.level() instanceof ServerLevel sl ? sl : null;
        DeadEyeStasisTracker.releaseAllForCaster(serverLevel, player.getUUID());
        SuspendedBulletManager.releaseAllFor(serverLevel, player.getUUID());
    }

    private static void sync(ServerPlayer player, DeadEyeState st) {
        if (st.isActive()) {
            // 将视野附近悬浮的幸运硬币也纳入高亮列表，方便死神之眼内清晰瞄准点射
            AABB coinArea = player.getBoundingBox().inflate(48.0);
            for (LuckyCoinEntity coin : player.level().getEntitiesOfClass(
                    LuckyCoinEntity.class, coinArea, c -> c.isAlive() && !c.isRemoved() && !c.isTriggered())) {
                st.markedCoinIds.add(coin.getId());
            }
        }
        st.markedCoinIds.removeIf(id -> {
            Entity e = player.level().getEntity(id);
            boolean validCoin = (e instanceof SoulfireCoin) || (e instanceof LuckyCoinEntity lc && !lc.isTriggered());
            return !validCoin || !e.isAlive() || e.isRemoved();
        });
        List<Integer> markedAll = new ArrayList<>(st.markedEntityIds.size() + st.markedCoinIds.size());
        markedAll.addAll(st.markedEntityIds);
        markedAll.addAll(st.markedCoinIds);

        List<Integer> suspendedIds = SuspendedBulletManager.getSuspendedEntityIds(player.getUUID());
        PacketDistributor.sendToPlayer(
                player,
                new S2CDeadEyeSyncPacket(
                        st.phase.ordinal(),
                        st.rampProgress,
                        st.phase == DeadEyeState.Phase.COOLDOWN ? Math.max(1.0F, st.cooldownSpeedMultiplier) : 1.0F,
                        Math.max(0, st.maxActiveTicks - st.activeTicks),
                        st.maxActiveTicks,
                        st.cooldownTicks,
                        st.maxCooldownTicks,
                        suspendedIds.size(),
                        markedAll,
                        suspendedIds
                )
        );
    }
}
