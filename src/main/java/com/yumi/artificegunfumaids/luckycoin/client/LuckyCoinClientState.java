package com.yumi.artificegunfumaids.luckycoin.client;

import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.registry.ModDataComponents;
import net.minecraft.Util;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * 幸运硬币客户端同步状态与 HUD 动效状态机（按枪械唯一 ID 绑定，左右手切换零闪烁、零误播）：
 * - 基于服务端同步包 + 本地时间平滑外推当前充能进度，确保 60/144Hz 下逐像素由下至上恢复顺滑无卡顿；
 * - 按每把枪的 LUCKY_COIN_GUN_ID 独立维护充能与动画状态，按 F 切手瞬间零帧延迟无缝跟随；
 * - 为每次充能完成排队播放三段式像素动效：
 *   1) WIPE_WHITE：硬币自下而上变白；
 *   2) BURST：全白闪耀 + 光束聚拢后向外散开；
 *   3) SHEEN：斜向发光泽（单侧上限 <= 4 时每枚均播放；上限 > 4 时仅充能好的最后一枚播放，其余直接跳过）。
 */
public final class LuckyCoinClientState {
    public static final long WIPE_WHITE_MS = 115L;
    public static final long BURST_MS = 185L;
    public static final long SHEEN_MS = 185L;
    private static final int COMPACT_THRESHOLD = 4;

    public enum AnimStage {
        WIPE_WHITE,
        BURST,
        SHEEN
    }

    public record AnimSnapshot(int slotIndex, AnimStage stage, float stageProgress) {}

    private static final class QueuedAnim {
        final int slotIndex;
        final boolean playSheen;

        QueuedAnim(int slotIndex, boolean playSheen) {
            this.slotIndex = slotIndex;
            this.playSheen = playSheen;
        }
    }

    private static final class HandState {
        String activeGunId = "";
        int maxCharges = 2;
        int charges = 2;
        float rechargeRemaining = 0.0F;
        int maxRecharge = 120;
        long lastSyncMs = 0L;
        boolean initialized = false;

        final Deque<QueuedAnim> queue = new ArrayDeque<>();
        @Nullable
        QueuedAnim activeAnim = null;
        long activeStartMs = 0L;
        float activeTimeScale = 1.0F;

        void reset(int defMax, int defRecharge) {
            activeGunId = "";
            maxCharges = defMax;
            charges = defMax;
            rechargeRemaining = 0.0F;
            maxRecharge = defRecharge;
            lastSyncMs = Util.getMillis();
            initialized = false;
            queue.clear();
            activeAnim = null;
        }

        void update(String newGunId, int newMax, int newCharges, float newRem, int newMaxRecharge, long nowMs) {
            String safeGunId = newGunId == null ? "" : newGunId;
            int clampedMax = Math.max(1, newMax);
            int clampedCharges = Math.max(0, Math.min(clampedMax, newCharges));
            int clampedMaxRecharge = Math.max(1, newMaxRecharge);
            float clampedRem = Mth.clamp(newRem, 0.0F, (float) clampedMaxRecharge);

            if (!initialized || !safeGunId.equals(activeGunId)) {
                // 首次同步或切换了另一把枪时静默切换状态，绝不误播充能完成光效
                initialized = true;
                activeGunId = safeGunId;
                maxCharges = clampedMax;
                charges = clampedCharges;
                rechargeRemaining = clampedRem;
                maxRecharge = clampedMaxRecharge;
                lastSyncMs = nowMs;
                queue.clear();
                activeAnim = null;
                return;
            }

            if (clampedMax != maxCharges) {
                queue.clear();
                activeAnim = null;
            } else if (!safeGunId.isEmpty() && clampedCharges > charges) {
                for (int idx = charges; idx < clampedCharges; idx++) {
                    boolean isFinalCoin = (idx + 1) >= clampedMax;
                    boolean playSheen = (clampedMax <= COMPACT_THRESHOLD) || isFinalCoin;
                    queue.addLast(new QueuedAnim(idx, playSheen));
                }
            } else if (clampedCharges < charges) {
                if (activeAnim != null && activeAnim.slotIndex >= clampedCharges) {
                    activeAnim = null;
                }
                queue.removeIf(item -> item.slotIndex >= clampedCharges);
            }

            maxCharges = clampedMax;
            charges = clampedCharges;
            rechargeRemaining = clampedRem;
            maxRecharge = clampedMaxRecharge;
            lastSyncMs = nowMs;
        }

        float getSmoothedProgress(long nowMs, float speedMultiplier) {
            if (charges >= maxCharges || maxRecharge <= 0) {
                return 1.0F;
            }
            float elapsedTicks = Math.max(0.0F, Math.min(2.5F, (nowMs - lastSyncMs) / 50.0F));
            float estRem = Math.max(0.0F, rechargeRemaining - elapsedTicks * Math.max(0.5F, speedMultiplier));
            return 1.0F - Mth.clamp(estRem / (float) maxRecharge, 0.0F, 1.0F);
        }

        @Nullable
        AnimSnapshot pollAnimation(long nowMs) {
            while (true) {
                if (activeAnim == null) {
                    if (queue.isEmpty()) {
                        return null;
                    }
                    activeAnim = queue.removeFirst();
                    activeStartMs = nowMs;
                    int backlog = queue.size();
                    activeTimeScale = backlog >= 2 ? 2.0F : (backlog == 1 ? 1.45F : 1.0F);
                }

                long totalMs = WIPE_WHITE_MS + BURST_MS + (activeAnim.playSheen ? SHEEN_MS : 0L);
                long scaledElapsed = (long) ((nowMs - activeStartMs) * activeTimeScale);
                if (scaledElapsed >= totalMs) {
                    activeAnim = null;
                    continue;
                }

                if (scaledElapsed < WIPE_WHITE_MS) {
                    float t = Mth.clamp((float) scaledElapsed / (float) WIPE_WHITE_MS, 0.0F, 1.0F);
                    return new AnimSnapshot(activeAnim.slotIndex, AnimStage.WIPE_WHITE, t);
                }
                long burstElapsed = scaledElapsed - WIPE_WHITE_MS;
                if (burstElapsed < BURST_MS) {
                    float t = Mth.clamp((float) burstElapsed / (float) BURST_MS, 0.0F, 1.0F);
                    return new AnimSnapshot(activeAnim.slotIndex, AnimStage.BURST, t);
                }
                long sheenElapsed = burstElapsed - BURST_MS;
                float t = Mth.clamp((float) sheenElapsed / (float) SHEEN_MS, 0.0F, 1.0F);
                return new AnimSnapshot(activeAnim.slotIndex, AnimStage.SHEEN, t);
            }
        }
    }

    private static final HandState MAIN = new HandState();
    private static final HandState OFF = new HandState();
    /** 按枪械唯一 ID 缓存状态，使按 F 切手时第 0 毫秒即可无缝显示真实储量与进度，无 1 帧闪烁 */
    private static final Map<String, HandState> GUN_STATES = new HashMap<>();
    private static float rechargeSpeedMultiplier = 1.0F;

    private LuckyCoinClientState() {}

    public static void update(
            String newMainGunId,
            int newMainMaxCharges,
            int newMainCharges,
            float newMainRechargeRemaining,
            int newMainMaxRecharge,
            String newOffGunId,
            int newOffMaxCharges,
            int newOffCharges,
            float newOffRechargeRemaining,
            int newOffMaxRecharge,
            float newSpeedMultiplier
    ) {
        long nowMs = Util.getMillis();
        rechargeSpeedMultiplier = Math.max(1.0F, newSpeedMultiplier);
        MAIN.update(newMainGunId, newMainMaxCharges, newMainCharges, newMainRechargeRemaining, newMainMaxRecharge, nowMs);
        OFF.update(newOffGunId, newOffMaxCharges, newOffCharges, newOffRechargeRemaining, newOffMaxRecharge, nowMs);

        if (GUN_STATES.size() > 48) {
            GUN_STATES.clear();
        }
        if (newMainGunId != null && !newMainGunId.isEmpty()) {
            GUN_STATES.computeIfAbsent(newMainGunId, ignored -> new HandState())
                    .update(newMainGunId, newMainMaxCharges, newMainCharges, newMainRechargeRemaining, newMainMaxRecharge, nowMs);
        }
        if (newOffGunId != null && !newOffGunId.isEmpty()) {
            GUN_STATES.computeIfAbsent(newOffGunId, ignored -> new HandState())
                    .update(newOffGunId, newOffMaxCharges, newOffCharges, newOffRechargeRemaining, newOffMaxRecharge, nowMs);
        }
    }

    public static void reset() {
        int defMax = 2;
        int defRecharge = 120;
        try {
            defMax = Math.max(1, Config.LUCKY_COIN_MAX_CHARGES.get());
            defRecharge = Math.max(20, Config.LUCKY_COIN_RECHARGE_TICKS.get());
        } catch (Throwable ignored) {
            // 配置尚未加载时保持默认安全值
        }
        rechargeSpeedMultiplier = 1.0F;
        MAIN.reset(defMax, defRecharge);
        OFF.reset(defMax, defRecharge);
        GUN_STATES.clear();
    }

    private static HandState resolveStateForStack(ItemStack stack, boolean isOffhand) {
        if (stack != null && !stack.isEmpty()) {
            String gunId = stack.get(ModDataComponents.LUCKY_COIN_GUN_ID.get());
            if (gunId != null && !gunId.isEmpty()) {
                HandState byGun = GUN_STATES.get(gunId);
                if (byGun != null && byGun.initialized) {
                    return byGun;
                }
            }
        }
        return isOffhand ? OFF : MAIN;
    }

    public static int getMaxChargesFor(ItemStack stack, boolean isOffhand) {
        return resolveStateForStack(stack, isOffhand).maxCharges;
    }

    public static int getChargesFor(ItemStack stack, boolean isOffhand) {
        return resolveStateForStack(stack, isOffhand).charges;
    }

    public static float getRechargeProgressFor(ItemStack stack, boolean isOffhand) {
        return resolveStateForStack(stack, isOffhand).getSmoothedProgress(Util.getMillis(), rechargeSpeedMultiplier);
    }

    @Nullable
    public static AnimSnapshot pollAnimationFor(ItemStack stack, boolean isOffhand) {
        return resolveStateForStack(stack, isOffhand).pollAnimation(Util.getMillis());
    }

    public static int getMainMaxCharges() {
        return MAIN.maxCharges;
    }

    public static int getOffMaxCharges() {
        return OFF.maxCharges;
    }

    public static int getMainCharges() {
        return MAIN.charges;
    }

    public static int getOffCharges() {
        return OFF.charges;
    }

    public static float getRechargeSpeedMultiplier() {
        return rechargeSpeedMultiplier;
    }

    public static float getMainRechargeProgress() {
        return MAIN.getSmoothedProgress(Util.getMillis(), rechargeSpeedMultiplier);
    }

    public static float getOffRechargeProgress() {
        return OFF.getSmoothedProgress(Util.getMillis(), rechargeSpeedMultiplier);
    }

    @Nullable
    public static AnimSnapshot pollMainAnimation() {
        return MAIN.pollAnimation(Util.getMillis());
    }

    @Nullable
    public static AnimSnapshot pollOffAnimation() {
        return OFF.pollAnimation(Util.getMillis());
    }
}
