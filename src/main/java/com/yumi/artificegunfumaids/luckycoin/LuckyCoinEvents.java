package com.yumi.artificegunfumaids.luckycoin;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.modifier.CustomShotComponents;
import com.yumi.artificegunfumaids.modifier.LuckyRicochetModifier;
import com.yumi.artificegunfumaids.registry.ModMobEffects;
import com.yumi.artificegunfumaids.soulcoin.SoulfireCoinTracker;
import io.redspace.irons_artifice.advancement.ShotRecord;
import io.redspace.irons_artifice.api.BulletImpactEvent;
import io.redspace.irons_artifice.data.ParticleStack;
import io.redspace.irons_artifice.data.ShotComponentMap;
import io.redspace.irons_artifice.data.ShotComponents;
import io.redspace.irons_artifice.data.ValueModifier;
import io.redspace.irons_artifice.entity.Bullet;
import io.redspace.irons_artifice.entity.SoulfireCoin;
import io.redspace.irons_artifice.modifier.PostHitEffects;
import io.redspace.irons_artifice.modifier.on_hit_handlers.SoulFirePostHit;
import io.redspace.irons_artifice.registry.IronsArtificeSounds;
import io.redspace.irons_artifice.utils.Utils;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 幸运硬币与「幸运弹射子弹」服务端事件总线：
 * 1. 驱动玩家幸运硬币储币冷却、多币连击恢复加速与登录/切换维度同步；
 * 2. 拦截子弹命中 LuckyCoinEntity：给予射手「专注」效果（同枪连中越多，专注层数与持续时间越高），
 *    精准零重力高速弹射向敌人，附加 180% 伤害与 100% 无视护甲；
 * 3. 若子弹装有「幸运弹射子弹（LUCKY_RICOCHET）」：命中任意硬币（幸运硬币 + 原版魂火硬币）时，
 *    自动连锁弹射至视野内下一枚硬币并完整叠算伤害/灵魂追伤/上火/无视护甲效果（最多 6 次），每弹一次弹道越亮；
 *    没有下一枚硬币或达上限后精准弹射向敌人；
 * 4. 命中任何非硬币实体后立即解除弹道引导，彻底防止搭配穿透/弹射子弹时掉头卡在敌人身上反复穿刺。
 */
public final class LuckyCoinEvents {
    private static final double REDIRECT_MIN_SPEED = 5.5;
    private static final double REDIRECT_MAX_SPEED = 8.0;
    private static final double COIN_CHAIN_SEARCH_RANGE = 36.0;
    private static final int TRIPLE_COIN_TARGET_COUNT = 3;
    private static final int TEN_COIN_TARGET_COUNT = 10;
    private static final int FOCUS_EXTRA_DURATION_PER_COIN = 80; // 每多连中 1 枚硬币额外 +4 秒
    private static final int FOCUS_MAX_AMPLIFIER = 4; // 最高叠加至专注 V (amplifier = 4)
    private static final double SOUL_COIN_DAMAGE_BONUS = 0.5;
    private static final int SOUL_COIN_FIRE_TICKS = 100;
    /** 连续硬币叠加的最低保留加算增幅：+17% */
    private static final double MIN_COIN_STACK_ADD_BONUS = 0.17;
    /** 连续硬币叠加每次仅削弱 1/7（保留上一次加算的 6/7） */
    private static final double COIN_STACK_DECAY_KEEP_RATIO = 6.0 / 7.0;

    private static final ResourceLocation TRIPLE_COIN_ADVANCEMENT_ID = ResourceLocation.fromNamespaceAndPath(
            ArtificeGunFuMaids.MOD_ID, "triple_coin_ricochet"
    );
    private static final ResourceLocation TEN_COIN_ADVANCEMENT_ID = ResourceLocation.fromNamespaceAndPath(
            ArtificeGunFuMaids.MOD_ID, "ten_coin_ricochet"
    );

    /** 6 阶硬币连锁弹射渐亮尾迹色阶（从暖琥珀金一路跃升至极昼耀白） */
    private static final DustParticleOptions[] CHAIN_BRIGHTNESS_DUSTS = new DustParticleOptions[]{
            new DustParticleOptions(new Vector3f(1.00F, 0.72F, 0.18F), 0.72F), // 1 弹：暖琥珀金
            new DustParticleOptions(new Vector3f(1.00F, 0.85F, 0.30F), 0.84F), // 2 弹：明耀黄金
            new DustParticleOptions(new Vector3f(1.00F, 0.93F, 0.52F), 0.96F), // 3 弹：炽亮浅金
            new DustParticleOptions(new Vector3f(1.00F, 0.98F, 0.76F), 1.08F), // 4 弹：炫目白金
            new DustParticleOptions(new Vector3f(0.95F, 1.00F, 1.00F), 1.22F), // 5 弹：电光星白
            new DustParticleOptions(new Vector3f(1.00F, 1.00F, 1.00F), 1.38F)  // 6 弹：极昼纯白
    };

    private record GuidedTarget(int entityId, boolean isCoin) {}

    /**
     * 记录硬币弹射出的子弹与其当前引导目标（硬币或敌人）；
     * 命中任何非硬币实体后立即清除，杜绝穿透/弹射子弹掉头卡在目标体内反复攻击。
     */
    private static final Map<UUID, GuidedTarget> HOMING_BULLET_TARGETS = new ConcurrentHashMap<>();

    /** 记录每发「幸运弹射子弹」当前的硬币连锁弹射次数（与方块弹射共享次数，上限 6 次） */
    private static final Map<UUID, Integer> BULLET_COIN_CHAIN_COUNTS = new ConcurrentHashMap<>();

    /** 记录每发子弹已累计被硬币赋能的次数，用于每次叠加按折半递减直至保底 +10% 加算 */
    private static final Map<UUID, Integer> BULLET_COIN_EMPOWER_STEPS = new ConcurrentHashMap<>();

    /** 记录每发子弹通过幸运硬币累计获得的纯加算伤害总增幅（如 0.8 -> 1.2 -> 1.4 -> 1.5 -> 1.6 -> 1.7） */
    private static final Map<UUID, Double> BULLET_LUCKY_COIN_ADD_BONUS = new ConcurrentHashMap<>();

    /** 记录每发子弹在硬币连锁中已累计的魂火硬币上火时长（用于多次命中魂火硬币叠加燃烧时间） */
    private static final Map<UUID, Integer> BULLET_SOUL_FIRE_TICKS = new ConcurrentHashMap<>();

    /** 防止散弹或多弹丸同帧重复接管同一枚原版魂火硬币 */
    private static final Set<UUID> CONSUMED_SOUL_COINS = ConcurrentHashMap.newKeySet();

    /**
     * 记录单次射击（按 ShotRecord.fireId 归组，兼容霰弹多弹丸与单发穿透/连弹）击中的去重硬币 UUID（幸运硬币 + 魂火硬币）。
     */
    private static final Map<UUID, Set<UUID>> SHOT_HIT_COINS = new ConcurrentHashMap<>();

    /**
     * 记录哪些单次射击至少击中过 1 枚幸运硬币，保证「先打幸运币再打魂火币」也能随总连中数升级专注层数与时长。
     */
    private static final Set<UUID> SHOT_HIT_LUCKY_COIN = ConcurrentHashMap.newKeySet();

    private LuckyCoinEvents() {}

    public static void trackGuidedTarget(Bullet bullet, int targetEntityId, boolean isCoin) {
        if (bullet == null) {
            return;
        }
        if (HOMING_BULLET_TARGETS.size() > 512) {
            HOMING_BULLET_TARGETS.clear();
        }
        HOMING_BULLET_TARGETS.put(bullet.getUUID(), new GuidedTarget(targetEntityId, isCoin));
    }

    /**
     * 当子弹命中任何非硬币实体时立刻解除硬币引导，确保穿透子弹/弹射子弹正常穿出，绝不回头卡在敌人身上反复攻击。
     */
    public static void onGuidedBulletHitEntity(Bullet bullet, @Nullable Entity hitEntity) {
        if (bullet == null) {
            return;
        }
        if (hitEntity instanceof LuckyCoinEntity || hitEntity instanceof SoulfireCoin) {
            return;
        }
        HOMING_BULLET_TARGETS.remove(bullet.getUUID());
    }

    /**
     * 在 Bullet.tick() 头部为硬币弹射子弹维持零重力并校准弹道：
     * - 飞向下一枚硬币时精准导向硬币中心；
     * - 飞向最终敌人时持续校准防下坠，若已越过目标并远离则自动松开引导防回头。
     */
    public static void tickGuidedBullet(Bullet bullet) {
        if (bullet == null || bullet.level().isClientSide()) {
            return;
        }
        GuidedTarget guided = HOMING_BULLET_TARGETS.get(bullet.getUUID());
        if (guided == null) {
            return;
        }
        // 全程保持无重力，避免原版 DATA_GRAVITY 下坠
        if (!bullet.isNoGravity()) {
            bullet.setNoGravity(true);
        }
        Entity ent = bullet.level().getEntity(guided.entityId());
        if (ent == null || !ent.isAlive() || ent.isRemoved()) {
            HOMING_BULLET_TARGETS.remove(bullet.getUUID());
            return;
        }

        Vec3 aimPoint;
        if (guided.isCoin()) {
            if (ent instanceof LuckyCoinEntity lc && lc.isTriggered()) {
                HOMING_BULLET_TARGETS.remove(bullet.getUUID());
                return;
            }
            if (ent instanceof SoulfireCoin && CONSUMED_SOUL_COINS.contains(ent.getUUID())) {
                HOMING_BULLET_TARGETS.remove(bullet.getUUID());
                return;
            }
            aimPoint = ent.getBoundingBox().getCenter();
        } else {
            if (!(ent instanceof LivingEntity target) || !CombatTargetFilter.isValidCombatTarget(target, bullet.getOwner())) {
                HOMING_BULLET_TARGETS.remove(bullet.getUUID());
                return;
            }
            aimPoint = LuckyCoinEntity.resolveAimPointFrom(bullet, target);
            if (aimPoint == null) {
                return;
            }
        }

        Vec3 toTarget = aimPoint.subtract(bullet.position());
        double dist = toTarget.length();
        if (dist < 1.0E-4) {
            return;
        }

        // 双重防穿透掉头保护：若飞向敌人时子弹已从目标身侧/体内穿过并开始远离，立即松开引导
        Vec3 curVel = bullet.getDeltaMovement();
        if (!guided.isCoin() && curVel.lengthSqr() > 1.0E-4 && toTarget.dot(curVel) < 0.0 && dist > 1.2) {
            HOMING_BULLET_TARGETS.remove(bullet.getUUID());
            return;
        }

        double curSpeed = Math.min(REDIRECT_MAX_SPEED, Math.max(REDIRECT_MIN_SPEED, curVel.length()));
        bullet.setDeltaMovement(toTarget.scale(curSpeed / dist));
        bullet.hurtMarked = true;
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (event.getEntity() instanceof Bullet bullet) {
            UUID id = bullet.getUUID();
            HOMING_BULLET_TARGETS.remove(id);
            BULLET_COIN_CHAIN_COUNTS.remove(id);
            BULLET_COIN_EMPOWER_STEPS.remove(id);
            BULLET_LUCKY_COIN_ADD_BONUS.remove(id);
            BULLET_SOUL_FIRE_TICKS.remove(id);
        } else if (event.getEntity() instanceof SoulfireCoin coin) {
            CONSUMED_SOUL_COINS.remove(coin.getUUID());
        } else if (event.getEntity() instanceof LivingEntity living && !(living instanceof ServerPlayer)) {
            LuckyCoinManager.clearPlayer(living.getUUID());
        }
    }

    @SubscribeEvent
    public static void onPlayerTickPost(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            LuckyCoinManager.tickPlayer(serverPlayer);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            LuckyCoinManager.syncPlayer(serverPlayer);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            LuckyCoinManager.savePlayer(serverPlayer);
            LuckyCoinManager.syncPlayer(serverPlayer);
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            LuckyCoinManager.savePlayer(serverPlayer);
            LuckyCoinManager.syncPlayer(serverPlayer);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            LuckyCoinManager.saveAndClearPlayer(serverPlayer);
        } else {
            LuckyCoinManager.clearPlayer(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onBulletImpact(BulletImpactEvent event) {
        if (!(event.getRayTraceResult() instanceof EntityHitResult hit)) {
            return;
        }

        Bullet bullet = event.getBullet();
        Entity hitEntity = hit.getEntity();

        // 1. 命中原版魂火硬币
        if (hitEntity instanceof SoulfireCoin soulCoin) {
            handleSoulfireCoinImpact(event, hit, bullet, soulCoin);
            return;
        }

        // 2. 命中幸运硬币
        if (hitEntity instanceof LuckyCoinEntity coin) {
            handleLuckyCoinImpact(event, hit, bullet, coin);
        }
    }

    /**
     * 处理命中原版魂火硬币：
     * - 未装「幸运弹射子弹」时：仅统计连击与成就，不干预原版 SoulfireCoin 的弹射与强化；
     * - 装有「幸运弹射子弹」且未达 6 次硬币弹射上限时：若周围存在下一枚可连锁硬币，则完整叠算魂火硬币的
     *   灵魂追伤 + 灵魂火上火时长并自动弹射至下一枚硬币（弹道越弹越亮）；若无下一枚硬币则交还原版或正常弹向敌人。
     */
    private static void handleSoulfireCoinImpact(
            BulletImpactEvent event,
            EntityHitResult hit,
            Bullet bullet,
            SoulfireCoin soulCoin
    ) {
        boolean hasLuckyRicochet = hasLuckyRicochet(bullet);
        if (bullet.level().isClientSide()) {
            if (hasLuckyRicochet) {
                event.setHitState(Bullet.HitState.STOP);
            }
            return;
        }
        if (!soulCoin.isAlive() || soulCoin.isRemoved() || soulCoin.tickCount < SoulfireCoin.ARMING_TICKS) {
            return;
        }
        if (CONSUMED_SOUL_COINS.contains(soulCoin.getUUID())) {
            event.setHitState(Bullet.HitState.CONTINUE);
            return;
        }

        int currentChain = BULLET_COIN_CHAIN_COUNTS.getOrDefault(bullet.getUUID(), 0);
        boolean canChainMore = hasLuckyRicochet
                && currentChain < LuckyRicochetModifier.MAX_COIN_CHAIN_BOUNCES
                && getRemainingRicochets(bullet) > 0;
        Entity nextCoin = canChainMore ? findNextChainCoin(soulCoin, bullet) : null;

        // 只有携带幸运弹射子弹且确实要继续连锁（或已经处于连锁中需叠加上火与亮度）时才由本模块接管魂火硬币
        if (!hasLuckyRicochet || (nextCoin == null && currentChain == 0)) {
            recordCoinHit(bullet, soulCoin.getUUID(), false);
            return;
        }

        if (CONSUMED_SOUL_COINS.size() > 512) {
            CONSUMED_SOUL_COINS.clear();
        }
        CONSUMED_SOUL_COINS.add(soulCoin.getUUID());
        SoulfireCoinTracker.markCoinHit(soulCoin.getUUID());
        recordCoinHit(bullet, soulCoin.getUUID(), false);

        Vec3 hitPos = hit.getLocation();
        bullet.setNoGravity(true);

        // 叠算原版魂火硬币的灵魂追伤（随硬币连击次数折半衰减至保底 +10%）与灵魂火上火时长
        empowerBulletFromSoulCoin(bullet);

        boolean chainedToNext = nextCoin != null && consumeOneRicochet(bullet);
        int chainStep = chainedToNext
                ? Math.min(LuckyRicochetModifier.MAX_COIN_CHAIN_BOUNCES, currentChain + 1)
                : currentChain;
        BULLET_COIN_CHAIN_COUNTS.put(bullet.getUUID(), chainStep);
        applyChainTrailBrightness(bullet, Math.max(1, chainStep));

        if (chainedToNext) {
            redirectBulletToCoin(event, bullet, hitPos, nextCoin, chainStep);
        } else {
            LivingEntity target = soulCoin.findRedirectTarget(bullet.getOwner());
            if (target == null) {
                LuckyCoinEntity.RedirectTarget fallback = findBestEnemyFrom(soulCoin, bullet.getOwner());
                if (fallback != null) {
                    redirectBulletToEnemy(event, bullet, hitPos, fallback.entity(), fallback.aimPoint(), chainStep);
                } else {
                    continueForwardHighSpeed(event, bullet);
                }
            } else {
                Vec3 aim = LuckyCoinEntity.resolveAimPointFrom(soulCoin, target);
                redirectBulletToEnemy(event, bullet, hitPos, target, aim != null ? aim : target.getBoundingBox().getCenter(), chainStep);
            }
        }

        playChainCoinSounds(bullet, hitPos, chainStep, true);
        if (bullet.level() instanceof ServerLevel serverLevel) {
            double y = soulCoin.getY() + soulCoin.getBbHeight() * 0.5;
            serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, soulCoin.getX(), y, soulCoin.getZ(), 14, 0.18, 0.18, 0.18, 0.12);
            if (chainStep >= 4) {
                serverLevel.sendParticles(ParticleTypes.END_ROD, soulCoin.getX(), y, soulCoin.getZ(), 8, 0.12, 0.12, 0.12, 0.10);
            }
        }
        // 销毁魂火硬币，防止原版 SoulfireCoin.onBulletImpact 再次重复触发
        soulCoin.discard();
    }

    /**
     * 处理命中幸运硬币：
     * - 正常叠算 180% 伤害 + 100% 无视护甲 + 专注叠层 + 多币恢复加速；
     * - 若装备「幸运弹射子弹」且未达 6 次上限、附近存在下一枚硬币（幸运币或魂火币），自动连锁弹射至下一枚硬币并逐级提亮弹道。
     */
    private static void handleLuckyCoinImpact(
            BulletImpactEvent event,
            EntityHitResult hit,
            Bullet bullet,
            LuckyCoinEntity coin
    ) {
        if (bullet.level().isClientSide()) {
            event.setHitState(Bullet.HitState.STOP);
            return;
        }

        // 防止散弹或多发同帧重复触发同一枚硬币
        if (!coin.consumeIfNotTriggered()) {
            event.setHitState(Bullet.HitState.CONTINUE);
            return;
        }
        recordCoinHit(bullet, coin.getUUID(), true);

        Vec3 hitPos = hit.getLocation();
        bullet.setNoGravity(true);
        empowerBulletFromLuckyCoin(bullet);

        boolean hasLuckyRicochet = hasLuckyRicochet(bullet);
        int currentChain = BULLET_COIN_CHAIN_COUNTS.getOrDefault(bullet.getUUID(), 0);
        boolean canChainMore = hasLuckyRicochet
                && currentChain < LuckyRicochetModifier.MAX_COIN_CHAIN_BOUNCES
                && getRemainingRicochets(bullet) > 0;
        Entity nextCoin = canChainMore ? findNextChainCoin(coin, bullet) : null;
        boolean chainedToNext = nextCoin != null && consumeOneRicochet(bullet);
        int nextChainStep = hasLuckyRicochet
                ? (chainedToNext
                        ? Math.min(LuckyRicochetModifier.MAX_COIN_CHAIN_BOUNCES, currentChain + 1)
                        : currentChain)
                : 0;

        if (hasLuckyRicochet) {
            BULLET_COIN_CHAIN_COUNTS.put(bullet.getUUID(), nextChainStep);
            applyChainTrailBrightness(bullet, Math.max(1, nextChainStep));
        }

        if (chainedToNext) {
            redirectBulletToCoin(event, bullet, hitPos, nextCoin, nextChainStep);
        } else {
            LuckyCoinEntity.RedirectTarget redirectTarget = coin.findRedirectTarget(bullet.getOwner());
            if (redirectTarget == null) {
                continueForwardHighSpeed(event, bullet);
            } else {
                redirectBulletToEnemy(event, bullet, hitPos, redirectTarget.entity(), redirectTarget.aimPoint(), nextChainStep);
            }
        }

        playChainCoinSounds(bullet, hitPos, Math.max(1, nextChainStep), false);

        if (bullet.level() instanceof ServerLevel serverLevel) {
            if (nextChainStep >= 4) {
                double y = coin.getY() + coin.getBbHeight() * 0.5;
                serverLevel.sendParticles(ParticleTypes.END_ROD, coin.getX(), y, coin.getZ(), 8 + nextChainStep, 0.14, 0.14, 0.14, 0.12);
            }
            coin.shatterOnHit(serverLevel);
        }
    }

    private static boolean hasLuckyRicochet(Bullet bullet) {
        return bullet != null && bullet.getProfile().value(CustomShotComponents.LUCKY_RICOCHET) > 0.0;
    }

    private static int getRemainingRicochets(Bullet bullet) {
        return bullet instanceof BulletRicochetBridge bridge
                ? bridge.artificeGunFuMaids$getRemainingRicochets()
                : 0;
    }

    private static boolean consumeOneRicochet(Bullet bullet) {
        return bullet instanceof BulletRicochetBridge bridge
                && bridge.artificeGunFuMaids$consumeOneRicochet();
    }

    /**
     * 计算第 step 次硬币叠加的递减加算增幅：
     * 第 1 次为完整 baseAdd（如幸运币 +0.80 / 魂火币 +0.50），之后每次叠加仅削弱 1/7（保留 6/7），最低保底 +17%（0.17）。
     */
    private static double computeDecayingCoinAddBonus(double baseAdd, int step) {
        if (baseAdd <= 0.0) {
            return 0.0;
        }
        if (step <= 1) {
            return baseAdd;
        }
        double decayed = baseAdd * Math.pow(COIN_STACK_DECAY_KEEP_RATIO, step - 1);
        return Math.max(Math.min(baseAdd, MIN_COIN_STACK_ADD_BONUS), decayed);
    }

    /**
     * 在当前被击中硬币周围寻找下一枚未触发且视线无遮挡的硬币（同时支持幸运硬币与原版魂火硬币，按最近优先）。
     */
    @Nullable
    private static Entity findNextChainCoin(Entity currentCoin, Bullet bullet) {
        AABB searchBox = currentCoin.getBoundingBox().inflate(COIN_CHAIN_SEARCH_RANGE);
        List<Entity> candidates = new ArrayList<>();

        for (LuckyCoinEntity lc : currentCoin.level().getEntitiesOfClass(
                LuckyCoinEntity.class,
                searchBox,
                c -> c != currentCoin
                        && c.isAlive()
                        && !c.isRemoved()
                        && !c.isTriggered()
                        && !c.isInvulnerable()
                        && Utils.hasLineOfSight(currentCoin, c)
        )) {
            candidates.add(lc);
        }

        for (SoulfireCoin sc : currentCoin.level().getEntitiesOfClass(
                SoulfireCoin.class,
                searchBox,
                c -> c != currentCoin
                        && c.isAlive()
                        && !c.isRemoved()
                        && c.tickCount >= SoulfireCoin.ARMING_TICKS
                        && !CONSUMED_SOUL_COINS.contains(c.getUUID())
                        && Utils.hasLineOfSight(currentCoin, c)
        )) {
            candidates.add(sc);
        }

        return candidates.stream()
                .min(Comparator.comparingDouble(currentCoin::distanceToSqr))
                .orElse(null);
    }

    @Nullable
    private static LuckyCoinEntity.RedirectTarget findBestEnemyFrom(Entity origin, @Nullable Entity shooter) {
        AABB searchBox = origin.getBoundingBox().inflate(36.0);
        List<LivingEntity> candidates = origin.level().getEntitiesOfClass(
                LivingEntity.class,
                searchBox,
                c -> CombatTargetFilter.isValidCombatTarget(c, shooter)
                        && origin.distanceToSqr(c) <= 36.0 * 36.0
                        && LuckyCoinEntity.resolveAimPointFrom(origin, c) != null
        );
        LivingEntity best = candidates.stream()
                .min(Comparator
                        .comparingInt((LivingEntity c) -> CombatTargetFilter.getPriorityTier(c, shooter))
                        .thenComparingDouble(origin::distanceToSqr))
                .orElse(null);
        if (best == null) {
            return null;
        }
        Vec3 aim = LuckyCoinEntity.resolveAimPointFrom(origin, best);
        return aim != null ? new LuckyCoinEntity.RedirectTarget(best, aim) : null;
    }

    private static void redirectBulletToCoin(
            BulletImpactEvent event,
            Bullet bullet,
            Vec3 hitPos,
            Entity nextCoin,
            int chainStep
    ) {
        Vec3 dest = nextCoin.getBoundingBox().getCenter();
        double speed = Math.min(REDIRECT_MAX_SPEED, Math.max(REDIRECT_MIN_SPEED, bullet.getDeltaMovement().length()));
        Vec3 aim = dest.subtract(hitPos);
        Vec3 direction = aim.lengthSqr() > 1.0E-6 ? aim.normalize() : bullet.getDeltaMovement().normalize();
        bullet.setPos(hitPos);
        bullet.setDeltaMovement(direction.scale(speed));
        bullet.hurtMarked = true;
        bullet.clearPierced();
        trackGuidedTarget(bullet, nextCoin.getId(), true);
        event.setHitState(Bullet.HitState.STOP);

        if (bullet.level() instanceof ServerLevel serverLevel) {
            emitBrightChainBeam(serverLevel, hitPos, dest, chainStep);
        }
    }

    private static void redirectBulletToEnemy(
            BulletImpactEvent event,
            Bullet bullet,
            Vec3 hitPos,
            LivingEntity target,
            Vec3 aimPoint,
            int chainStep
    ) {
        double speed = Math.min(REDIRECT_MAX_SPEED, Math.max(REDIRECT_MIN_SPEED, bullet.getDeltaMovement().length()));
        Vec3 aim = aimPoint.subtract(hitPos);
        Vec3 direction = aim.lengthSqr() > 1.0E-6 ? aim.normalize() : bullet.getDeltaMovement().normalize();
        bullet.setPos(hitPos);
        bullet.setDeltaMovement(direction.scale(speed));
        bullet.hurtMarked = true;
        bullet.clearPierced();
        trackGuidedTarget(bullet, target.getId(), false);
        event.setHitState(Bullet.HitState.STOP);

        if (chainStep > 0 && bullet.level() instanceof ServerLevel serverLevel) {
            emitBrightChainBeam(serverLevel, hitPos, aimPoint, chainStep);
        }
    }

    private static void continueForwardHighSpeed(BulletImpactEvent event, Bullet bullet) {
        double speed = Math.min(REDIRECT_MAX_SPEED, Math.max(REDIRECT_MIN_SPEED, bullet.getDeltaMovement().length()));
        Vec3 curDir = bullet.getDeltaMovement();
        if (curDir.lengthSqr() > 1.0E-6) {
            bullet.setDeltaMovement(curDir.normalize().scale(speed));
        }
        bullet.hurtMarked = true;
        HOMING_BULLET_TARGETS.remove(bullet.getUUID());
        event.setHitState(Bullet.HitState.CONTINUE);
    }

    private static int resolveBrightnessIndex(int chainStep) {
        if (chainStep <= 1) {
            return 0;
        }
        int maxSteps = Math.max(1, LuckyRicochetModifier.MAX_COIN_CHAIN_BOUNCES);
        double ratio = Math.min(1.0, (double) (chainStep - 1) / (double) (maxSteps - 1));
        return Math.min(CHAIN_BRIGHTNESS_DUSTS.length - 1, (int) Math.round(ratio * (CHAIN_BRIGHTNESS_DUSTS.length - 1)));
    }

    /**
     * 每弹一次，弹道颜色更亮：
     * 1. 升级子弹自身 ShotComponents.PARTICLE_TRAIL（越弹越亮的高亮尘埃 + 高阶电火花/末影烛光）；
     * 2. 在硬币弹射折线段上直接铺设一道清晰可见的发光粒子束，连弹 9 次层次震撼。
     */
    private static void applyChainTrailBrightness(Bullet bullet, int chainStep) {
        int idx = resolveBrightnessIndex(chainStep);
        ShotComponentMap components = bullet.getProfile().components();
        ParticleStack trail = components.getOrCreate(ShotComponents.PARTICLE_TRAIL);
        trail.addAccent(new ParticleStack.ParticleAccent(CHAIN_BRIGHTNESS_DUSTS[idx], Math.min(4, 1 + idx / 2)));
        if (chainStep >= 3) {
            trail.addAccent(new ParticleStack.ParticleAccent(ParticleTypes.WAX_ON, 1));
        }
        if (chainStep >= 5) {
            trail.addAccent(new ParticleStack.ParticleAccent(ParticleTypes.ELECTRIC_SPARK, 1));
        }
        if (chainStep >= 7) {
            trail.addAccent(new ParticleStack.ParticleAccent(ParticleTypes.END_ROD, 1));
        }
    }

    private static void emitBrightChainBeam(ServerLevel level, Vec3 from, Vec3 to, int chainStep) {
        int idx = resolveBrightnessIndex(chainStep);
        ParticleOptions primary = CHAIN_BRIGHTNESS_DUSTS[idx];
        Vec3 delta = to.subtract(from);
        double dist = delta.length();
        if (dist < 0.1) {
            return;
        }
        int steps = Math.min(48, Math.max(4, (int) Math.ceil(dist * 2.5)));
        for (int i = 1; i < steps; i++) {
            double t = (double) i / (double) steps;
            Vec3 p = from.add(delta.scale(t));
            level.sendParticles(primary, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
            if (chainStep >= 5 && (i % 3 == 0)) {
                ParticleOptions glow = chainStep >= 7 ? ParticleTypes.END_ROD : ParticleTypes.ELECTRIC_SPARK;
                level.sendParticles(glow, p.x, p.y, p.z, 1, 0.01, 0.01, 0.01, 0.0);
            }
        }
        if (chainStep >= LuckyRicochetModifier.MAX_COIN_CHAIN_BOUNCES) {
            level.sendParticles(ParticleTypes.FLASH, from.x, from.y, from.z, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    private static void playChainCoinSounds(Bullet bullet, Vec3 hitPos, int chainStep, boolean soulCoin) {
        RandomSource random = bullet.getRandom();
        float pitchStep = Math.max(0, chainStep - 1) * 0.12F;
        bullet.level().playSound(
                null,
                hitPos.x,
                hitPos.y,
                hitPos.z,
                IronsArtificeSounds.BULLET_IMPACT_RICOCHET.get(),
                SoundSource.PLAYERS,
                2.0F,
                Math.min(2.0F, 1.15F + pitchStep + random.nextFloat() * 0.12F)
        );
        bullet.level().playSound(
                null,
                hitPos.x,
                hitPos.y,
                hitPos.z,
                IronsArtificeSounds.SOULFIRE_COIN_HIT.get(),
                SoundSource.PLAYERS,
                1.8F,
                Math.min(2.0F, (soulCoin ? 1.15F : 1.30F) + pitchStep + random.nextFloat() * 0.10F)
        );
        if (!soulCoin) {
            bullet.level().playSound(
                    null,
                    hitPos.x,
                    hitPos.y,
                    hitPos.z,
                    SoundEvents.EXPERIENCE_ORB_PICKUP,
                    SoundSource.PLAYERS,
                    1.1F,
                    Math.min(2.0F, 1.45F + pitchStep)
            );
        }
    }

    private static void empowerBulletFromLuckyCoin(Bullet bullet) {
        ShotComponentMap components = bullet.getProfile().components();

        // 取消组件级重力值，配合 Entity.setNoGravity(true) 彻底消除弹道下坠
        components.modifyValue(
                ShotComponents.GRAVITY,
                new ValueModifier(-1.0, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.BENEFICIAL)
        );

        // 幸运硬币伤害加算递减：首枚 +80%（180%），后续每次叠加密度折半（+40% -> +20% -> +10% -> +10%...），
        // 以差额因子施加于 DAMAGE 乘区，既保证多枚硬币间严格加算不指数爆炸，又保留与死眼等其他乘区的正常乘算
        double baseAdd = Math.max(0.0, Config.LUCKY_COIN_DAMAGE_MULTIPLIER.get() - 1.0);
        if (baseAdd > 0.0) {
            UUID bulletId = bullet.getUUID();
            int step = BULLET_COIN_EMPOWER_STEPS.merge(bulletId, 1, Integer::sum);
            double stepAdd = computeDecayingCoinAddBonus(baseAdd, step);
            double oldTotalAdd = BULLET_LUCKY_COIN_ADD_BONUS.getOrDefault(bulletId, 0.0);
            double newTotalAdd = oldTotalAdd + stepAdd;
            BULLET_LUCKY_COIN_ADD_BONUS.put(bulletId, newTotalAdd);

            double ratioDelta = ((1.0 + newTotalAdd) / (1.0 + oldTotalAdd)) - 1.0;
            if (ratioDelta > 1.0e-6) {
                components.modifyValue(
                        ShotComponents.DAMAGE,
                        new ValueModifier(ratioDelta, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.BENEFICIAL)
                );
            }
        }

        // 100% 无视护甲与护甲韧性
        components.modifyValue(
                CustomShotComponents.TRUE_ARMOR_PIERCE,
                new ValueModifier(1.0, ValueModifier.Operation.ADD, ValueModifier.Type.BENEFICIAL)
        );

        // 金色闪耀强化尾迹
        components.getOrCreate(ShotComponents.PARTICLE_TRAIL)
                .addAccent(new ParticleStack.ParticleAccent(ParticleTypes.CRIT, 2));
        components.getOrCreate(ShotComponents.PARTICLE_TRAIL)
                .addAccent(new ParticleStack.ParticleAccent(ParticleTypes.WAX_ON, 1));
    }

    /**
     * 叠算原版 SoulfireCoin.empower 效果：
     * - 取消重力，灵魂追加伤害（SOUL_DAMAGE）随硬币连击次数折半衰减至保底 +10%（+0.50 -> +0.25 -> +0.125 -> +0.10...）；
     * - 叠加灵魂火上火时长（每多弹 1 枚魂火硬币 +100 ticks = +5 秒燃烧）。
     */
    private static void empowerBulletFromSoulCoin(Bullet bullet) {
        ShotComponentMap components = bullet.getProfile().components();
        UUID bulletId = bullet.getUUID();

        components.modifyValue(
                ShotComponents.GRAVITY,
                new ValueModifier(-1.0, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.BENEFICIAL)
        );

        int step = BULLET_COIN_EMPOWER_STEPS.merge(bulletId, 1, Integer::sum);
        double soulAdd = computeDecayingCoinAddBonus(SOUL_COIN_DAMAGE_BONUS, step);
        components.modifyValue(
                ShotComponents.SOUL_DAMAGE,
                new ValueModifier(soulAdd, ValueModifier.Operation.ADD, ValueModifier.Type.BENEFICIAL)
        );

        int totalFireTicks = BULLET_SOUL_FIRE_TICKS.merge(bulletId, SOUL_COIN_FIRE_TICKS, Integer::sum);
        PostHitEffects postHit = components.getOrDefault(ShotComponents.POST_HIT_EFFECTS).copy();
        postHit.remove(SoulFirePostHit.class);
        postHit.add(new SoulFirePostHit(totalFireTicks));
        components.set(ShotComponents.POST_HIT_EFFECTS, postHit);

        components.getOrCreate(ShotComponents.PARTICLE_TRAIL)
                .addAccent(new ParticleStack.ParticleAccent(ParticleTypes.SOUL_FIRE_FLAME, 2));
    }

    /**
     * 给予射手「专注」效果：单次射击连中硬币越多，层数越高、持续时间越长。
     * - 1 枚：基础等级（默认专注 I）+ 基础时长（默认 6 秒）；
     * - 每多连中 1 枚：等级 +1（封顶专注 V），时长 +4 秒；
     * - 若射手已带有更高等级的专注（如火铳状饼干的专注 III），绝不将其降级覆盖。
     */
    private static void grantFocusToShooter(Bullet bullet, int totalCoinsHit) {
        if (!(bullet.getOwner() instanceof LivingEntity shooter) || !shooter.isAlive()) {
            return;
        }
        int coins = Math.max(1, totalCoinsHit);
        int baseDuration = Math.max(20, Config.LUCKY_COIN_LUCK_DURATION_TICKS.get());
        int baseAmplifier = Math.max(0, Config.LUCKY_COIN_LUCK_AMPLIFIER.get());

        int duration = baseDuration + (coins - 1) * FOCUS_EXTRA_DURATION_PER_COIN;
        int amplifier = Math.min(FOCUS_MAX_AMPLIFIER, baseAmplifier + (coins - 1));

        MobEffectInstance existing = shooter.getEffect(ModMobEffects.FOCUS);
        if (existing != null) {
            if (existing.getAmplifier() > amplifier) {
                return;
            }
            if (existing.getAmplifier() == amplifier && existing.getDuration() >= duration) {
                return;
            }
        }
        shooter.addEffect(new MobEffectInstance(ModMobEffects.FOCUS, duration, amplifier, false, true, true));
    }

    /**
     * 统计同一枪（按 ShotRecord.fireId 归组，支持霰弹枪多弹丸及单发连锁累计）击中的不同硬币数量（魂火硬币 + 幸运硬币均计入）：
     * - 若本次射击包含幸运硬币，按总连中硬币数授予/升级射手的「专注」层数与时长；
     * - 若总连中硬币数 >= 2，提升玩家或女仆的幸运硬币恢复速率；
     * - 若总连中硬币数 >= 3，解锁玩家的「一枪三闪」进度；>= 10 时解锁「一枪十闪」进度。
     */
    private static void recordCoinHit(Bullet bullet, UUID coinUuid, boolean isLuckyCoin) {
        if (bullet == null || coinUuid == null) {
            return;
        }
        if (SHOT_HIT_COINS.size() > 256) {
            SHOT_HIT_COINS.clear();
            SHOT_HIT_LUCKY_COIN.clear();
        }
        ShotRecord record = bullet.getShotRecord();
        UUID shotKey = (record != null && record.fireId() != null) ? record.fireId() : bullet.getUUID();
        Set<UUID> hitCoins = SHOT_HIT_COINS.computeIfAbsent(shotKey, ignored -> ConcurrentHashMap.newKeySet());
        hitCoins.add(coinUuid);
        if (isLuckyCoin) {
            SHOT_HIT_LUCKY_COIN.add(shotKey);
        }

        int totalHit = hitCoins.size();
        if (isLuckyCoin || SHOT_HIT_LUCKY_COIN.contains(shotKey)) {
            grantFocusToShooter(bullet, totalHit);
        }

        if (bullet.getOwner() instanceof LivingEntity livingShooter && totalHit >= 2) {
            LuckyCoinManager.applyRechargeBoost(livingShooter, totalHit);
        }
        if (bullet.getOwner() instanceof ServerPlayer serverPlayer) {
            if (totalHit >= TRIPLE_COIN_TARGET_COUNT) {
                awardAdvancement(serverPlayer, TRIPLE_COIN_ADVANCEMENT_ID);
            }
            if (totalHit >= TEN_COIN_TARGET_COUNT) {
                awardAdvancement(serverPlayer, TEN_COIN_ADVANCEMENT_ID);
            }
        }
    }

    private static void awardAdvancement(ServerPlayer serverPlayer, ResourceLocation advancementId) {
        AdvancementHolder holder = serverPlayer.server.getAdvancements().get(advancementId);
        if (holder != null) {
            AdvancementProgress progress = serverPlayer.getAdvancements().getOrStartProgress(holder);
            if (!progress.isDone()) {
                for (String criterion : progress.getRemainingCriteria()) {
                    serverPlayer.getAdvancements().award(holder, criterion);
                }
            }
        }
    }
}
