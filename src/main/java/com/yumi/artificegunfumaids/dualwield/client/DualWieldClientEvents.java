package com.yumi.artificegunfumaids.dualwield.client;

import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import com.yumi.artificegunfumaids.dualwield.DualWieldSyncRecoilTracker;
import com.yumi.artificegunfumaids.modifier.MagazineCapacityHelper;
import com.yumi.artificegunfumaids.network.C2SOffhandActionPacket;
import io.redspace.irons_artifice.client.Keybinds;
import io.redspace.irons_artifice.client.RecoilManager;
import io.redspace.irons_artifice.data.FireMode;
import io.redspace.irons_artifice.gun.ShotProfile;
import io.redspace.irons_artifice.item.GunItem;
import io.redspace.irons_artifice.item.GunplayManager;
import io.redspace.irons_artifice.network.packets.ServerboundFireGunPacket;
import io.redspace.irons_artifice.utils.RecoilHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * 玩家双持手枪专属客户端输入控制（所见即所得）：
 * - 默认右手为主手时：左键发射左手（副手）手枪，右键发射右手（主手）手枪；
 * - 若玩家在游戏设置里把主手切换为左手，则自动保持“左键射屏幕左侧、右键射屏幕右侧”；
 * - R 键：主手已在换弹或满弹时，仍可独立触发副手同时/补充换弹。
 */
public final class DualWieldClientEvents {
    private static boolean attackHeldLastTick = false;
    private static boolean useHeldLastTick = false;
    private static boolean reloadHeldLastTick = false;
    /** 副手单持半自动手枪时，记录本次右键按住是否已触发过开火，阻止原版 4-tick 重复调用 use() 造成伪全自动连射 */
    private static boolean singleOffhandSemiConsumed = false;
    private static long nextClientOffhandFireTick = 0L;
    /** 客户端 0.25 秒同步激发补偿：记录上一只手造成的永久视角上抬，避免 1~5 tick 错手按压时第二枪发包方向被抬偏 */
    private static InteractionHand lastSyncFireHand = null;
    private static long lastSyncFireTick = -100L;
    private static float lastSyncPermPitch = 0f;
    private static float lastSyncPermYaw = 0f;

    /**
     * 副手单持手枪走原生物品 use() 接口时的客户端冷却与后坐力响应。
     */
    public static boolean onSingleOffhandUse(Player player, ItemStack offhand) {
        if (player == null || !(offhand.getItem() instanceof GunItem gunItem) || GunItem.isReloading(offhand)) {
            return false;
        }
        long now = player.level().getGameTime();
        if (now < nextClientOffhandFireTick) {
            return false;
        }
        if (GunItem.getMagazine(offhand).isEmpty()) {
            nextClientOffhandFireTick = now + 6;
            return false;
        }
        ShotProfile offProfile = GunplayManager.compose(player, gunItem.getGun(), offhand);
        RecoilManager.applyRecoil(offProfile);
        nextClientOffhandFireTick = now + Math.max(2, offProfile.fireDelayTicks());
        return true;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onUseInput(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        if (DualWieldHelper.isDualWielding(mc.player)) {
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        // 单持副手手枪时：主手交互未命中而落入 OFF_HAND 时，半自动（非 AUTO）手枪严格按边沿单发，拦截原版长按右键连续触发
        if (event.getHand() == InteractionHand.OFF_HAND && DualWieldHelper.isOffhandSinglePistol(mc.player)) {
            ItemStack offhand = mc.player.getOffhandItem();
            if (offhand.getItem() instanceof GunItem offGun) {
                ShotProfile offProfile = GunplayManager.compose(mc.player, offGun.getGun(), offhand);
                if (offProfile.fireMode() != FireMode.AUTO) {
                    if (singleOffhandSemiConsumed || useHeldLastTick) {
                        event.setSwingHand(false);
                        event.setCanceled(true);
                        return;
                    }
                    singleOffhandSemiConsumed = true;
                }
            }
        }
    }

    /** 右键释放瞬间立刻复位半自动锁，既防长按连发，又不吞掉极快连点的下一发 */
    @SubscribeEvent
    public static void onMouseRelease(InputEvent.MouseButton.Post event) {
        if (event.getAction() != GLFW.GLFW_RELEASE) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.keyUse.matchesMouse(event.getButton())) {
            singleOffhandSemiConsumed = false;
            useHeldLastTick = false;
        }
    }

    @SubscribeEvent
    public static void onKeyRelease(InputEvent.Key event) {
        if (event.getAction() != GLFW.GLFW_RELEASE) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.keyUse.matches(event.getKey(), event.getScanCode())) {
            singleOffhandSemiConsumed = false;
            useHeldLastTick = false;
        }
    }

    @SubscribeEvent
    public static void onClientTickPost(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }

        boolean canInput = mc.screen == null && mc.mouseHandler.isMouseGrabbed() && !mc.player.isSpectator();
        boolean leftKeyDown = canInput && mc.options.keyAttack.isDown();
        boolean rightKeyDown = canInput && mc.options.keyUse.isDown();
        boolean reloadDown = canInput && Keybinds.RELOAD.isDown();
        if (!rightKeyDown) {
            singleOffhandSemiConsumed = false;
        }

        if (!DualWieldHelper.isDualWielding(mc.player)) {
            attackHeldLastTick = leftKeyDown;
            useHeldLastTick = rightKeyDown;
            clearSyncClientWindow();

            // 副手单持手枪且主手未拿枪时，按 R 可触发副手换弹（主手拿枪时仍归主手 R 键处理）
            if (reloadDown && !reloadHeldLastTick
                    && DualWieldHelper.isOffhandSinglePistol(mc.player)
                    && !(mc.player.getMainHandItem().getItem() instanceof GunItem)) {
                ItemStack offSingle = mc.player.getOffhandItem();
                if (offSingle.getItem() instanceof GunItem
                        && !GunItem.isReloading(offSingle)
                        && GunItem.getMagazine(offSingle).missing(MagazineCapacityHelper.getEffectiveCapacity(offSingle)) > 0) {
                    PacketDistributor.sendToServer(new C2SOffhandActionPacket(
                            C2SOffhandActionPacket.ACTION_RELOAD,
                            0.0,
                            0.0,
                            0.0
                    ));
                }
            }
            reloadHeldLastTick = reloadDown;
            return;
        }

        ItemStack mainHand = mc.player.getMainHandItem();
        ItemStack offHand = mc.player.getOffhandItem();
        if (!(mainHand.getItem() instanceof GunItem mainGun) || !(offHand.getItem() instanceof GunItem offGun)) {
            attackHeldLastTick = leftKeyDown;
            useHeldLastTick = rightKeyDown;
            reloadHeldLastTick = reloadDown;
            return;
        }

        // 根据玩家主手偏好（默认右手）将左/右鼠标按键分别映射到屏幕左侧/右侧持握的那一把枪
        boolean mainIsRight = mc.player.getMainArm() == HumanoidArm.RIGHT;
        boolean mainTriggerDown = mainIsRight ? rightKeyDown : leftKeyDown;
        boolean mainWasHeld = mainIsRight ? useHeldLastTick : attackHeldLastTick;
        boolean offTriggerDown = mainIsRight ? leftKeyDown : rightKeyDown;
        boolean offWasHeld = mainIsRight ? attackHeldLastTick : useHeldLastTick;

        attackHeldLastTick = leftKeyDown;
        useHeldLastTick = rightKeyDown;

        Vec3 baseLook = mc.player.getLookAngle();
        long now = mc.level.getGameTime();

        // 1. 屏幕右手枪（常规主手）：沿用原版 ServerboundFireGunPacket 链路
        ShotProfile mainProfile = GunplayManager.compose(mc.player, mainGun.getGun(), mainHand);
        boolean wantMain = mainProfile.fireMode() == FireMode.AUTO ? mainTriggerDown : (mainTriggerDown && !mainWasHeld);
        boolean mainFiredThisTick = false;
        if (wantMain) {
            Vec3 mainAimDir = resolveClientSyncAimDirection(mc.player, baseLook, now, InteractionHand.MAIN_HAND);
            if (GunplayManager.tryFire(mc.player, mainAimDir).fired()) {
                PacketDistributor.sendToServer(new ServerboundFireGunPacket(mainAimDir));
                RecoilManager.applyRecoil(mainProfile);
                recordClientSyncFire(InteractionHand.MAIN_HAND, now, mainProfile);
                mainFiredThisTick = true;
            }
        }

        // 2. 屏幕左手枪（常规副手）：通过独立副手发包链路触发
        ShotProfile offProfile = GunplayManager.compose(mc.player, offGun.getGun(), offHand);
        boolean wantOff = offProfile.fireMode() == FireMode.AUTO ? offTriggerDown : (offTriggerDown && !offWasHeld);
        if (wantOff && !GunItem.isReloading(offHand) && now >= nextClientOffhandFireTick) {
            // 若同 tick 内主手刚刚开火，直接使用本帧主手抬头前的 baseLook，并关闭本轮同步窗口
            Vec3 offAimDir = mainFiredThisTick
                    ? baseLook
                    : resolveClientSyncAimDirection(mc.player, baseLook, now, InteractionHand.OFF_HAND);
            PacketDistributor.sendToServer(new C2SOffhandActionPacket(
                    C2SOffhandActionPacket.ACTION_FIRE,
                    offAimDir.x,
                    offAimDir.y,
                    offAimDir.z
            ));
            if (!GunItem.getMagazine(offHand).isEmpty()) {
                RecoilManager.applyRecoil(offProfile);
                if (mainFiredThisTick) {
                    clearSyncClientWindow();
                } else {
                    recordClientSyncFire(InteractionHand.OFF_HAND, now, offProfile);
                }
                nextClientOffhandFireTick = now + Math.max(2, offProfile.fireDelayTicks());
            } else {
                nextClientOffhandFireTick = now + 6;
            }
        }

        // 3. R 键边缘检测（不用 consumeClick，以免抢走 IAA 原版 InputHandler 对主手换弹的消费）
        if (reloadDown && !reloadHeldLastTick) {
            boolean mainCannotTriggerReload = GunItem.isReloading(mainHand)
                    || GunItem.getMagazine(mainHand).missing(MagazineCapacityHelper.getEffectiveCapacity(mainHand)) <= 0;
            if (mainCannotTriggerReload
                    && !GunItem.isReloading(offHand)
                    && GunItem.getMagazine(offHand).missing(MagazineCapacityHelper.getEffectiveCapacity(offHand)) > 0) {
                PacketDistributor.sendToServer(new C2SOffhandActionPacket(
                        C2SOffhandActionPacket.ACTION_RELOAD,
                        0.0,
                        0.0,
                        0.0
                ));
            }
        }
        reloadHeldLastTick = reloadDown;
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        attackHeldLastTick = false;
        useHeldLastTick = false;
        reloadHeldLastTick = false;
        singleOffhandSemiConsumed = false;
        nextClientOffhandFireTick = 0L;
        clearSyncClientWindow();
    }

    private static Vec3 resolveClientSyncAimDirection(Player player, Vec3 fallbackLook, long now, InteractionHand hand) {
        long dt = now - lastSyncFireTick;
        if (lastSyncFireHand != null && lastSyncFireHand != hand
                && dt > 0L && dt <= DualWieldSyncRecoilTracker.SYNC_WINDOW_TICKS) {
            // 补偿上一只手在 0.25s 内造成的永久视角抬升（仅扣掉该枪后坐，保留玩家自身鼠标移动）
            float compensatedPitch = Mth.clamp(player.getXRot() + lastSyncPermPitch, -90.0f, 90.0f);
            float compensatedYaw = player.getYRot() - lastSyncPermYaw;
            return Vec3.directionFromRotation(compensatedPitch, compensatedYaw);
        }
        return fallbackLook;
    }

    private static void recordClientSyncFire(InteractionHand hand, long now, ShotProfile profile) {
        long dt = now - lastSyncFireTick;
        if (lastSyncFireHand != null && lastSyncFireHand != hand
                && dt >= 0L && dt <= DualWieldSyncRecoilTracker.SYNC_WINDOW_TICKS) {
            clearSyncClientWindow();
            return;
        }
        Vec2 perm = RecoilHelper.calculatePermanentRecoil(profile);
        lastSyncFireHand = hand;
        lastSyncFireTick = now;
        lastSyncPermPitch = perm.x;
        lastSyncPermYaw = perm.y;
    }

    private static void clearSyncClientWindow() {
        lastSyncFireHand = null;
        lastSyncFireTick = -100L;
        lastSyncPermPitch = 0f;
        lastSyncPermYaw = 0f;
    }

    private DualWieldClientEvents() {}
}
