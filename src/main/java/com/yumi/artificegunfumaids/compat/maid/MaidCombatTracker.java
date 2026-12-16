package com.yumi.artificegunfumaids.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import io.redspace.irons_artifice.data.ShotComponents;
import io.redspace.irons_artifice.item.GunItem;
import io.redspace.irons_artifice.item.GunplayManager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 女仆接战状态追踪器：
 * 1. 按 gameTime 去重统计当前目标连续被实心方块遮挡的 tick 数，并在长期隔墙时触发重选目标；
 * 2. 追踪女仆对同一目标连续开枪但未命中的次数与时长，触发「主动靠近压进（保持安全底线）」，一旦实际命中立即复位；
 * 3. 统一计算女仆在战斗中允许远离主人的动态活动半径与瞬移归队半径，避免各行为阈值打架。
 */
public final class MaidCombatTracker {
    private static final Map<UUID, State> STATES = new ConcurrentHashMap<>();
    /** 超过该时间未再开枪则认为上一轮连空窗口已过期（6 秒） */
    private static final long MISS_WINDOW_IDLE_EXPIRE_TICKS = 120L;

    private MaidCombatTracker() {
    }

    /**
     * 更新并返回当前目标连续无实弹射线的 tick 数（同一 gameTime 内多次调用只计 1 次）。
     */
    public static int updateAndGetBlockedTicks(EntityMaid maid, LivingEntity target, boolean clearShot) {
        if (maid == null || target == null) {
            return 0;
        }
        trimIfOversized();
        long gameTime = maid.level().getGameTime();
        State state = STATES.computeIfAbsent(maid.getUUID(), unused -> new State());
        UUID targetUuid = target.getUUID();

        if (!targetUuid.equals(state.targetId)) {
            state.resetForNewTarget(targetUuid, gameTime);
            if (!clearShot) {
                state.blockedTicks = 1;
            }
            return state.blockedTicks;
        }

        if (state.lastTick != gameTime) {
            state.lastTick = gameTime;
            if (clearShot) {
                state.blockedTicks = 0;
            } else {
                state.blockedTicks++;
            }
        }
        return state.blockedTicks;
    }

    /**
     * 记录女仆对当前目标成功开出一枪（不含打硬币的辅助射击），并在满足连续未命中条件时开启主动靠近模式。
     */
    public static void recordShotFired(EntityMaid maid, LivingEntity target, long gameTime) {
        if (maid == null || target == null) {
            return;
        }
        trimIfOversized();
        State state = STATES.computeIfAbsent(maid.getUUID(), unused -> new State());
        UUID targetUuid = target.getUUID();

        if (!targetUuid.equals(state.targetId)) {
            state.resetForNewTarget(targetUuid, gameTime);
        }

        // 若距离上一发已间隔很久，重新开始计时，避免把旧战斗残留误算进来
        if (state.firstMissShotTick == Long.MIN_VALUE
                || (state.lastShotTick != Long.MIN_VALUE && (gameTime - state.lastShotTick) > MISS_WINDOW_IDLE_EXPIRE_TICKS)) {
            state.firstMissShotTick = gameTime;
            state.consecutiveMissShots = 0;
            state.missApproaching = false;
        }

        state.consecutiveMissShots++;
        state.lastShotTick = gameTime;

        int shotThreshold = Math.max(1, Config.MAID_MISS_APPROACH_SHOTS.get());
        int tickThreshold = Math.max(1, Config.MAID_MISS_APPROACH_TICKS.get());
        long elapsed = gameTime - state.firstMissShotTick;

        // 达到「次数 + 时长」门槛，或高射速武器连空 2 倍次数，即判定当前位置命中率过低，开始主动压近
        if ((state.consecutiveMissShots >= shotThreshold && elapsed >= tickThreshold)
                || state.consecutiveMissShots >= shotThreshold * 2) {
            state.missApproaching = true;
        }
    }

    /**
     * 记录女仆的实际伤害命中：只要打中了目标就立即清空连续未命中计数并退出压进状态，防止继续无脑贴脸。
     */
    public static void recordHit(EntityMaid maid, LivingEntity victim, long gameTime) {
        if (maid == null || victim == null) {
            return;
        }
        State state = STATES.get(maid.getUUID());
        if (state == null) {
            return;
        }
        // 命中当前锁定的目标（或顺带打中了敌对生物）都说明射界有效，复位未命中状态
        if (state.targetId == null || state.targetId.equals(victim.getUUID())) {
            state.consecutiveMissShots = 0;
            state.firstMissShotTick = Long.MIN_VALUE;
            state.missApproaching = false;
            state.lastHitTick = gameTime;
        }
    }

    /**
     * 判断女仆当前是否处于「长时间开枪未命中 -> 需要主动靠近目标」状态。
     */
    public static boolean isMissApproaching(EntityMaid maid, LivingEntity target, long gameTime) {
        if (maid == null || target == null) {
            return false;
        }
        State state = STATES.get(maid.getUUID());
        if (state == null || !state.missApproaching || !target.getUUID().equals(state.targetId)) {
            return false;
        }
        // 如果很久没再开枪，自动退出压进状态
        if (state.lastShotTick == Long.MIN_VALUE || (gameTime - state.lastShotTick) > MISS_WINDOW_IDLE_EXPIRE_TICKS) {
            state.missApproaching = false;
            state.consecutiveMissShots = 0;
            state.firstMissShotTick = Long.MIN_VALUE;
            return false;
        }
        return true;
    }

    /**
     * 针对血量超过阈值（默认 100）的强敌/Boss，返回额外增加的安全交战距离（默认 +4.0 格）。
     * 按 max(最大生命值, 当前生命值) 判定，避免 Boss 被打残后女仆突然往前贴脸送死。
     */
    public static double getHighHealthSafeDistanceBonus(LivingEntity target) {
        if (target == null) {
            return 0.0;
        }
        double threshold = Config.MAID_HIGH_HEALTH_THRESHOLD.get();
        double effectiveHp = Math.max(target.getMaxHealth(), target.getHealth());
        return effectiveHp > threshold ? Config.MAID_HIGH_HEALTH_SAFE_DISTANCE_BONUS.get() : 0.0;
    }

    /**
     * 计算长时间未命中而主动靠近时，仍必须严格守住的最小安全距离（格）：
     * - 手枪/双枪下探到 missApproachSafeDistance（且不大于正常手枪安全距离）；
     * - 步枪/重武器额外保留一定距离缓冲，避免重火力贴脸；
     * - 若目标为血量超过阈值的强敌，额外叠加 highHealthSafeDistanceBonus（默认 +4 格）。
     */
    public static double getMissApproachSafeFloor(EntityMaid maid, boolean isRifle, LivingEntity target) {
        double configuredFloor = Config.MAID_MISS_APPROACH_SAFE_DISTANCE.get();
        double highHpBonus = getHighHealthSafeDistanceBonus(target);
        if (isRifle) {
            double heavySafe = Config.MAID_HEAVY_SAFE_DISTANCE.get();
            return Math.min(heavySafe, Math.max(configuredFloor + 2.0, heavySafe * 0.62)) + highHpBonus;
        }
        double pistolSafe = Config.MAID_PISTOL_SAFE_DISTANCE.get();
        return Math.min(pistolSafe, configuredFloor) + highHpBonus;
    }

    /**
     * 计算非居家模式下，战斗期间允许女仆远离主人的最大距离（格）。
     */
    public static double getEffectiveOwnerLeashRange(EntityMaid maid) {
        double restrict = maid != null ? maid.getRestrictRadius() : 16.0;
        if (Config.MAID_OWNER_FOLLOW_SMART.get()) {
            return Math.max(restrict, Config.MAID_COMBAT_OWNER_LEASH_RANGE.get());
        }
        return Math.max(15.0, restrict - 1.0);
    }

    /**
     * 计算非居家模式下，战斗期间超过该距离则强制脱战并瞬移回主人身边的阈值（格）。
     */
    public static double getEffectiveOwnerTeleportRange(EntityMaid maid) {
        double restrict = maid != null ? maid.getRestrictRadius() : 16.0;
        if (Config.MAID_OWNER_FOLLOW_SMART.get()) {
            double leash = getEffectiveOwnerLeashRange(maid);
            return Math.max(leash + 6.0, Config.MAID_COMBAT_OWNER_TELEPORT_RANGE.get());
        }
        return Math.max(18.0, restrict + 2.0);
    }

    /**
     * 判断女仆当前手持武器是否为多弹丸武器（如霰弹枪或安装了多弹丸改装件的枪械，PROJECTILE_COUNT > 1）。
     * 每 10 tick 缓存一次以兼顾性能与换枪/换配件后的实时感知。
     */
    public static boolean isMultiPelletWeapon(EntityMaid maid) {
        if (maid == null) {
            return false;
        }
        trimIfOversized();
        long gameTime = maid.level().getGameTime();
        State state = STATES.computeIfAbsent(maid.getUUID(), unused -> new State());
        if (state.lastMultiPelletCheckTick != Long.MIN_VALUE
                && (gameTime - state.lastMultiPelletCheckTick) < 10L) {
            return state.cachedMultiPellet;
        }
        state.lastMultiPelletCheckTick = gameTime;
        state.cachedMultiPellet = isMultiPelletStack(maid, maid.getMainHandItem())
                || (DualWieldHelper.isDualWielding(maid) && isMultiPelletStack(maid, maid.getOffhandItem()));
        return state.cachedMultiPellet;
    }

    private static boolean isMultiPelletStack(EntityMaid maid, ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof GunItem gunItem)) {
            return false;
        }
        try {
            double pellets = GunplayManager.compose(maid, gunItem.getGun(), stack)
                    .value(ShotComponents.PROJECTILE_COUNT);
            return pellets > 1.5;
        } catch (RuntimeException ignored) {
            return gunItem.getGun().baseProfile().getOrDefault(ShotComponents.PROJECTILE_COUNT).compute() > 1.5;
        }
    }

    /**
     * 节流判断当前是否允许扫描周围其他可见目标（每 10 tick 最多一次）。
     */
    public static boolean shouldCheckRetarget(EntityMaid maid, long gameTime) {
        if (maid == null) {
            return false;
        }
        State state = STATES.computeIfAbsent(maid.getUUID(), unused -> new State());
        if (gameTime - state.lastRetargetCheckTick < 10L) {
            return false;
        }
        state.lastRetargetCheckTick = gameTime;
        return true;
    }

    public static void clear(EntityMaid maid) {
        if (maid != null) {
            STATES.remove(maid.getUUID());
        }
    }

    private static void trimIfOversized() {
        if (STATES.size() > 256) {
            STATES.clear();
        }
    }

    private static final class State {
        UUID targetId;
        long lastTick = Long.MIN_VALUE;
        int blockedTicks = 0;
        long lastRetargetCheckTick = Long.MIN_VALUE;
        int consecutiveMissShots = 0;
        long firstMissShotTick = Long.MIN_VALUE;
        long lastShotTick = Long.MIN_VALUE;
        long lastHitTick = Long.MIN_VALUE;
        boolean missApproaching = false;
        long lastMultiPelletCheckTick = Long.MIN_VALUE;
        boolean cachedMultiPellet = false;

        void resetForNewTarget(UUID newTargetId, long gameTime) {
            this.targetId = newTargetId;
            this.lastTick = gameTime;
            this.blockedTicks = 0;
            this.lastRetargetCheckTick = Long.MIN_VALUE;
            this.consecutiveMissShots = 0;
            this.firstMissShotTick = Long.MIN_VALUE;
            this.lastShotTick = Long.MIN_VALUE;
            this.missApproaching = false;
        }
    }
}
