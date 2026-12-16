package com.yumi.artificegunfumaids.dualwield;

import io.redspace.irons_artifice.data.RecoilState;
import io.redspace.irons_artifice.gun.ShotProfile;
import io.redspace.irons_artifice.utils.RecoilHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec2;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 双枪同步激发（0.25 秒 / 5 ticks 窗口）后坐力兼容追踪器：
 * - 问题根源：主/副手共享同一个实体 RecoilState 与聚焦失稳值；同一轮齐射（0~5 ticks 内先后触发左右手）
 *   中先开火那只手会立刻写入后坐偏移与失稳度，导致后开火那只手直接吃满第一枪的后坐力而打偏。
 * - 处理策略：记录第一只手开火注入的 RecoilState 增量与开火前失稳度；若另一只手在 5 ticks（0.25s）内激发，
 *   则本次计算弹道与聚焦时精确扣除“第一只手带来的那份残余后坐/失稳”，只保留齐射前原本存在的累计后坐。
 * - 配对完成后立即关闭本次窗口，两枪的真实后坐力仍会正常累加到后续连射中，防止连续无限免除后坐。
 */
public final class DualWieldSyncRecoilTracker {
    /** 同步激发宽限窗口：0.25 秒 = 5 ticks */
    public static final long SYNC_WINDOW_TICKS = 5L;

    private static final Map<UUID, SyncShotWindow> ACTIVE_WINDOWS = new ConcurrentHashMap<>();

    private DualWieldSyncRecoilTracker() {
    }

    /**
     * 在双持 ComposeShotEvent 读取聚焦失稳度时调用：
     * 若另一只手刚在 0.25 秒内激发过，则本发沿用第一发开火前的聚焦基准，避免同轮齐射第二发平白多吃失稳散射。
     */
    public static float getEffectiveInstability(LivingEntity shooter, InteractionHand hand) {
        if (shooter == null) {
            return 0f;
        }
        float current = FocusPenaltyTracker.getInstability(shooter);
        if (shooter.level().isClientSide() || !DualWieldHelper.isDualWielding(shooter)) {
            return current;
        }
        SyncShotWindow window = ACTIVE_WINDOWS.get(shooter.getUUID());
        long now = shooter.level().getGameTime();
        if (window != null && window.matchesPairedHand(hand, now) && !window.recoilConsumed) {
            return Math.min(current, window.preShotInstability);
        }
        return current;
    }

    /**
     * 服务端在计算本次开火的 RecoilState 偏移前调用：
     * 若处于双持 0.25 秒同步激发窗口内，从当前 RecoilState 中线性扣除另一只手刚注入且经衰减后的残余后坐。
     */
    public static RecoilState resolveRecoilForShot(LivingEntity shooter, long now, InteractionHand hand) {
        RecoilState actual = RecoilState.current(shooter, now);
        if (shooter == null || !DualWieldHelper.isDualWielding(shooter)) {
            return actual;
        }
        SyncShotWindow window = ACTIVE_WINDOWS.get(shooter.getUUID());
        if (window == null || !window.matchesPairedHand(hand, now) || window.recoilConsumed) {
            return actual;
        }

        int elapsedTicks = (int) Math.max(0L, now - window.shotTick);
        float remainingFirstPitch = RecoilHelper.decay(window.addedPitch, elapsedTicks);
        float remainingFirstYaw = RecoilHelper.decay(window.addedYaw, elapsedTicks);

        float adjustedPitch = actual.pitch() - remainingFirstPitch;
        float adjustedYaw = actual.yaw() - remainingFirstYaw;
        if (Math.abs(adjustedPitch) < 1.0e-4f) {
            adjustedPitch = 0f;
        }
        if (Math.abs(adjustedYaw) < 1.0e-4f) {
            adjustedYaw = 0f;
        }

        window.recoilConsumed = true;
        return new RecoilState(adjustedPitch, adjustedYaw, now);
    }

    /**
     * 在某只手向 RecoilState.addImpulse 写入后坐脉冲之后调用：
     * - 若本次正好是配对完成的第二只手，则结束本轮同步窗口；
     * - 否则（第一只手或已超时的新一轮），开启新的 5 tick 同步激发窗口。
     */
    public static void recordShotImpulse(
            LivingEntity shooter,
            long now,
            InteractionHand hand,
            ShotProfile shotProfile,
            float preShotInstability
    ) {
        if (shooter == null || shotProfile == null) {
            return;
        }
        UUID id = shooter.getUUID();
        if (!DualWieldHelper.isDualWielding(shooter)) {
            ACTIVE_WINDOWS.remove(id);
            return;
        }

        SyncShotWindow existing = ACTIVE_WINDOWS.get(id);
        if (existing != null && existing.recoilConsumed && existing.firstHand != hand) {
            // 本轮双枪齐射两发均已结算完毕，清空窗口，让下一轮重新正常配对
            ACTIVE_WINDOWS.remove(id);
            return;
        }

        Vec2 cameraImpulse = RecoilHelper.calculateCameraRecoil(shotProfile);
        ACTIVE_WINDOWS.put(id, new SyncShotWindow(hand, now, cameraImpulse.x, cameraImpulse.y, preShotInstability));
    }

    public static void clear(LivingEntity entity) {
        if (entity != null) {
            ACTIVE_WINDOWS.remove(entity.getUUID());
        }
    }

    private static final class SyncShotWindow {
        final InteractionHand firstHand;
        final long shotTick;
        final float addedPitch;
        final float addedYaw;
        final float preShotInstability;
        boolean recoilConsumed;

        SyncShotWindow(InteractionHand firstHand, long shotTick, float addedPitch, float addedYaw, float preShotInstability) {
            this.firstHand = firstHand;
            this.shotTick = shotTick;
            this.addedPitch = addedPitch;
            this.addedYaw = addedYaw;
            this.preShotInstability = preShotInstability;
            this.recoilConsumed = false;
        }

        boolean matchesPairedHand(InteractionHand currentHand, long now) {
            long dt = now - shotTick;
            return currentHand != firstHand && dt >= 0L && dt <= SYNC_WINDOW_TICKS;
        }
    }
}
