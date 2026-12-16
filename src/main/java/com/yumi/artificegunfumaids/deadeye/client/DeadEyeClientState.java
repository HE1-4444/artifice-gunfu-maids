package com.yumi.artificegunfumaids.deadeye.client;

import com.yumi.artificegunfumaids.deadeye.DeadEyeClientBridge;
import com.yumi.artificegunfumaids.deadeye.DeadEyeState;
import com.yumi.artificegunfumaids.network.S2CDeadEyeSyncPacket;
import net.minecraft.Util;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.Set;

/**
 * 客户端「冥火凭依」同步态缓存，驱动准备滤镜、红色高光轮廓、轻度变焦、悬停实弹渲染，
 * 以及准星下方火苗 HUD 的四阶段进度与阶段切换过渡动画（激活爆燃 / 冷却完成烧大熄灭）。
 */
public final class DeadEyeClientState {
    /** 激活瞬间（RAMPING -> ACTIVE）24x24 爆燃烧大过渡动画总时长（毫秒） */
    public static final long ACTIVATE_FLARE_DURATION_MS = 350L;
    /** 冷却完成瞬间（COOLDOWN -> IDLE）24x24 烧大提示 -> 闪烁熄灭消失动画总时长（毫秒） */
    public static final long COOLDOWN_DONE_DURATION_MS = 550L;

    public enum HudAnimType {
        NONE,
        ACTIVATE_FLARE,
        COOLDOWN_DONE_EXTINGUISH
    }

    public record HudAnimSnapshot(HudAnimType type, float progress) {}

    private static volatile DeadEyeState.Phase phase = DeadEyeState.Phase.IDLE;
    private static volatile float rampProgress = 0f;
    private static volatile int activeRemainingTicks = 0;
    private static volatile int maxActiveTicks = 80;
    private static volatile int cooldownRemainingTicks = 0;
    private static volatile int maxCooldownTicks = 0;
    private static volatile float cooldownSpeedMultiplier = 1.0F;
    private static volatile int suspendedShots = 0;
    private static volatile Set<Integer> markedIds = Collections.emptySet();
    private static volatile Set<Integer> suspendedBulletIds = Collections.emptySet();

    private static volatile HudAnimType hudAnimType = HudAnimType.NONE;
    private static volatile long hudAnimStartMs = 0L;

    private DeadEyeClientState() {
    }

    public static void applySync(S2CDeadEyeSyncPacket pkt) {
        DeadEyeState.Phase prevPhase = phase;
        DeadEyeState.Phase[] vals = DeadEyeState.Phase.values();
        int idx = Math.max(0, Math.min(vals.length - 1, pkt.phaseOrdinal()));
        DeadEyeState.Phase nextPhase = vals[idx];
        phase = nextPhase;

        // 捕捉关键阶段跃迁以驱动 24x24 火苗过渡帧动画
        if (prevPhase != DeadEyeState.Phase.ACTIVE && nextPhase == DeadEyeState.Phase.ACTIVE) {
            hudAnimType = HudAnimType.ACTIVATE_FLARE;
            hudAnimStartMs = Util.getMillis();
        } else if (prevPhase == DeadEyeState.Phase.COOLDOWN && nextPhase == DeadEyeState.Phase.IDLE) {
            hudAnimType = HudAnimType.COOLDOWN_DONE_EXTINGUISH;
            hudAnimStartMs = Util.getMillis();
        } else if (nextPhase == DeadEyeState.Phase.RAMPING || nextPhase == DeadEyeState.Phase.COOLDOWN) {
            // 玩家立刻重新进入蓄力或再次进入冷却时中断残余动画，避免叠影
            hudAnimType = HudAnimType.NONE;
            hudAnimStartMs = 0L;
        } else if (nextPhase != DeadEyeState.Phase.ACTIVE && hudAnimType == HudAnimType.ACTIVATE_FLARE) {
            hudAnimType = HudAnimType.NONE;
            hudAnimStartMs = 0L;
        }

        rampProgress = pkt.rampProgress();
        activeRemainingTicks = pkt.activeRemainingTicks();
        maxActiveTicks = pkt.maxActiveTicks();
        cooldownRemainingTicks = pkt.cooldownRemainingTicks();
        maxCooldownTicks = pkt.maxCooldownTicks();
        cooldownSpeedMultiplier = Math.max(1.0F, pkt.entitySpeedScale());
        suspendedShots = pkt.queuedShots();
        markedIds = pkt.markedEntityIds().isEmpty()
                ? Collections.emptySet()
                : Set.copyOf(pkt.markedEntityIds());
        suspendedBulletIds = pkt.slowedEntityIds().isEmpty()
                ? Collections.emptySet()
                : Set.copyOf(pkt.slowedEntityIds());
        DeadEyeClientBridge.setClientAnyDeadEyeActive(phase == DeadEyeState.Phase.ACTIVE);
    }

    /**
     * 轮询当前正在播放的 HUD 过渡动画快照；播放完毕后自动归位返回 null。
     */
    @Nullable
    public static HudAnimSnapshot pollHudAnimation() {
        HudAnimType type = hudAnimType;
        if (type == HudAnimType.NONE) {
            return null;
        }
        long duration = type == HudAnimType.ACTIVATE_FLARE
                ? ACTIVATE_FLARE_DURATION_MS
                : COOLDOWN_DONE_DURATION_MS;
        long elapsed = Util.getMillis() - hudAnimStartMs;
        if (elapsed < 0L || elapsed >= duration) {
            hudAnimType = HudAnimType.NONE;
            hudAnimStartMs = 0L;
            return null;
        }
        return new HudAnimSnapshot(type, (float) elapsed / (float) duration);
    }

    public static DeadEyeState.Phase getPhase() {
        return phase;
    }

    public static float getRampProgress() {
        return rampProgress;
    }

    public static int getActiveRemainingTicks() {
        return activeRemainingTicks;
    }

    public static int getMaxActiveTicks() {
        return maxActiveTicks;
    }

    public static int getCooldownRemainingTicks() {
        return cooldownRemainingTicks;
    }

    public static int getMaxCooldownTicks() {
        return maxCooldownTicks;
    }

    public static float getCooldownSpeedMultiplier() {
        return cooldownSpeedMultiplier;
    }

    public static int getSuspendedShots() {
        return suspendedShots;
    }

    public static int getMarkedCount() {
        return markedIds.size();
    }

    public static boolean isMarked(int entityId) {
        return (phase == DeadEyeState.Phase.RAMPING || phase == DeadEyeState.Phase.ACTIVE)
                && markedIds.contains(entityId);
    }

    public static boolean isSuspendedBullet(int bulletEntityId) {
        return phase == DeadEyeState.Phase.ACTIVE && suspendedBulletIds.contains(bulletEntityId);
    }

    public static boolean isActiveOrRamping() {
        return phase == DeadEyeState.Phase.RAMPING || phase == DeadEyeState.Phase.ACTIVE;
    }

    public static boolean isActive() {
        return phase == DeadEyeState.Phase.ACTIVE;
    }

    public static void reset() {
        phase = DeadEyeState.Phase.IDLE;
        rampProgress = 0f;
        activeRemainingTicks = 0;
        cooldownRemainingTicks = 0;
        cooldownSpeedMultiplier = 1.0F;
        suspendedShots = 0;
        markedIds = Collections.emptySet();
        suspendedBulletIds = Collections.emptySet();
        hudAnimType = HudAnimType.NONE;
        hudAnimStartMs = 0L;
        DeadEyeClientBridge.setClientAnyDeadEyeActive(false);
    }
}
