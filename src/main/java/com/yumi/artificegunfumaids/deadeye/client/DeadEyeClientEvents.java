package com.yumi.artificegunfumaids.deadeye.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.deadeye.DeadEyeClientBridge;
import com.yumi.artificegunfumaids.deadeye.DeadEyeState;
import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import com.yumi.artificegunfumaids.registry.ModMobEffects;
import io.redspace.irons_artifice.item.GunItem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.Input;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import java.util.Locale;

/**
 * 死神之眼客户端视觉与操作体验：
 * 1. 按住死神之眼瞄具开镜时平滑缩近 FOV（双持禁用）。
 * 2. 施法者：RAMPING 准备阶段渐进开启灰白电影滤镜 + 逐个高亮锁定生物，ACTIVE 阶段保持完全滤镜并显示悬停实弹数。
 * 3. 受「死眼时滞」影响的受害玩家：禁用全部移动、禁用视角转动、禁用物品使用与攻击交互，并叠加时滞凝滞滤镜与提示条。
 */
public final class DeadEyeClientEvents {
    private static final ResourceLocation FLAME_EMPTY_TEX = ResourceLocation.fromNamespaceAndPath(
            ArtificeGunFuMaids.MOD_ID, "textures/gui/grim_flame_hud_empty.png"
    );
    private static final ResourceLocation FLAME_FULL_TEX = ResourceLocation.fromNamespaceAndPath(
            ArtificeGunFuMaids.MOD_ID, "textures/gui/grim_flame_hud_full.png"
    );
    private static final ResourceLocation FLAME_FLARE_TEX = ResourceLocation.fromNamespaceAndPath(
            ArtificeGunFuMaids.MOD_ID, "textures/gui/grim_flame_hud_flare.png"
    );
    private static final ResourceLocation FLAME_EXTINGUISH_TEX = ResourceLocation.fromNamespaceAndPath(
            ArtificeGunFuMaids.MOD_ID, "textures/gui/grim_flame_hud_ready_extinguish.png"
    );

    private static final int FLAME_SIZE = 16;
    private static final int FLAME_SWAY_FRAMES = 8;
    private static final int FLAME_SHEET_H = FLAME_SIZE * FLAME_SWAY_FRAMES;
    /** 16x16 火苗有效像素分布在 y=0..14（共 15 行，随扭动蹿高至 y=0），裁剪映射至此区间避免底部空行停顿 */
    private static final int FLAME_ACTIVE_ROWS = 15;
    private static final int FLAME_BOTTOM_EDGE = 15;

    private static final int FX_SIZE = 24;
    private static final int FLARE_FRAMES = 7;
    private static final int FLARE_SHEET_H = FX_SIZE * FLARE_FRAMES;
    private static final int EXTINGUISH_FRAMES = 10;
    private static final int EXTINGUISH_SHEET_H = FX_SIZE * EXTINGUISH_FRAMES;

    private static float smoothedFovMultiplier = 1.0f;
    private static float smoothedDesaturateAlpha = 0.0f;
    private static float smoothedVictimStasisAlpha = 0.0f;

    private DeadEyeClientEvents() {
    }

    public static void registerClientBridge() {
        DeadEyeClientBridge.registerClientHooks(
                living -> {
                    Player local = Minecraft.getInstance().player;
                    return local != null && living == local && DeadEyeClientState.isActive();
                },
                bullet -> bullet.isNoGravity()
                        && bullet.getDeltaMovement().lengthSqr() < 1.0e-5
                        && DeadEyeClientState.isSuspendedBullet(bullet.getId())
        );
        DeadEyeClientBridge.registerStasisCheck(id -> DeadEyeClientState.isActive() && DeadEyeClientState.isMarked(id));
    }

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (event.getEntity().hasEffect(ModMobEffects.DEAD_EYE_STASIS)) {
            Input input = event.getInput();
            input.forwardImpulse = 0.0F;
            input.leftImpulse = 0.0F;
            input.up = false;
            input.down = false;
            input.left = false;
            input.right = false;
            input.jumping = false;
            input.shiftKeyDown = false;
        }
    }

    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.hasEffect(ModMobEffects.DEAD_EYE_STASIS)) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    @SubscribeEvent
    public static void onClientTickPost(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || !DeadEyeClientState.isActive()) {
            return;
        }
        // 与服务端保持完全一致的空中高度缓降夹紧，避免客户端本地预测与服务端产生垂直回弹
        if (!player.onGround() && !player.isInWater() && !player.isInLava()
                && !player.getAbilities().flying && !player.isFallFlying()) {
            double maxFall = Math.max(0.005, Config.DEAD_EYE_AIR_SLOW_FALL_SPEED.get());
            Vec3 vel = player.getDeltaMovement();
            if (vel.y < -maxFall) {
                double clampedY = Math.max(vel.y * 0.45, -maxFall);
                player.setDeltaMovement(vel.x, clampedY, vel.z);
            }
            player.resetFallDistance();
        }
    }

    @SubscribeEvent
    public static void onComputeFov(ComputeFovModifierEvent event) {
        Player player = event.getPlayer();
        boolean aimingOptic = player != null
                && !player.hasEffect(ModMobEffects.DEAD_EYE_STASIS)
                && !DualWieldHelper.isDualWielding(player)
                && player.isUsingItem()
                && player.getUsedItemHand() == InteractionHand.MAIN_HAND
                && player.getUseItem().getItem() instanceof GunItem
                && DualWieldHelper.hasDeadEyeOptic(player.getUseItem())
                && !GunItem.hasGunSpyglass(player.getUseItem());

        float target = 1.0f;
        if (aimingOptic) {
            float baseZoom = Config.DEAD_EYE_ZOOM_FOV_MULTIPLIER.get().floatValue();
            if (DeadEyeClientState.isActiveOrRamping()) {
                target = Math.max(0.55f, baseZoom - 0.08f * DeadEyeClientState.getRampProgress());
            } else {
                target = baseZoom;
            }
        }
        smoothedFovMultiplier = Mth.lerp(0.22f, smoothedFovMultiplier, target);
        if (Math.abs(smoothedFovMultiplier - 1.0f) > 0.002f) {
            event.setNewFovModifier(event.getNewFovModifier() * smoothedFovMultiplier);
        }
    }

    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) {
            return;
        }

        GuiGraphics gg = event.getGuiGraphics();
        int width = gg.guiWidth();
        int height = gg.guiHeight();

        // 1. 施法者死神之眼渐进灰白电影滤镜
        float targetAlpha = DeadEyeClientState.isActiveOrRamping() ? DeadEyeClientState.getRampProgress() : 0f;
        smoothedDesaturateAlpha = Mth.lerp(targetAlpha > smoothedDesaturateAlpha ? 0.18f : 0.28f, smoothedDesaturateAlpha, targetAlpha);
        if (smoothedDesaturateAlpha > 0.01f) {
            renderGrayscaleOverlay(gg, width, height, smoothedDesaturateAlpha, 0x3A3D42, 95f);
        }

        // 2. 受害玩家被施加「死眼时滞」效果时的凝滞暗红滤镜与提示
        boolean isVictimStasis = mc.player.hasEffect(ModMobEffects.DEAD_EYE_STASIS);
        float targetVictim = isVictimStasis ? 1.0f : 0.0f;
        smoothedVictimStasisAlpha = Mth.lerp(isVictimStasis ? 0.25f : 0.30f, smoothedVictimStasisAlpha, targetVictim);
        if (smoothedVictimStasisAlpha > 0.01f) {
            renderGrayscaleOverlay(gg, width, height, smoothedVictimStasisAlpha, 0x2A1418, 125f);
        }

        if (isVictimStasis) {
            renderVictimStasisHud(gg, mc.font, width, height);
            return;
        }

        // 3. 施法者准星下方紧凑 HUD 状态显示
        renderStatusHud(gg, mc.font, width, height);
    }

    /**
     * 使用安全的 Color Blend 混合管线模拟高对比灰白/凝滞去色滤镜，完全兼容 Iris 光影与 Sodium。
     */
    private static void renderGrayscaleOverlay(GuiGraphics gg, int width, int height, float strength, int rgb, float maxAlpha) {
        RenderSystem.enableBlend();
        int veilAlpha = (int) (Mth.clamp(strength, 0f, 1f) * maxAlpha);
        int veilColor = (veilAlpha << 24) | (rgb & 0x00FFFFFF);
        gg.fill(0, 0, width, height, veilColor);

        int barH = Math.max(6, (int) (height * 0.045f * strength));
        int barColor = ((int) (185f * strength) << 24) | 0x09080A;
        gg.fill(0, 0, width, barH, barColor);
        gg.fill(0, height - barH, width, height, barColor);

        RenderSystem.defaultBlendFunc();
    }

    private static void renderVictimStasisHud(GuiGraphics gg, Font font, int width, int height) {
        Component text = Component.translatable("hud.artifice_gunfu_maids.dead_eye.stasis_victim");
        int cx = width / 2;
        int cy = height / 2 + 30;
        gg.drawCenteredString(font, text, cx, cy, 0xFFFF6B6B);
    }

    /**
     * 准星下方紧凑「猩红炽火火苗」冥火凭依 HUD 指示器：
     * - 位置在准星下方（height/2 + 24），完全错开原版武器冷却条；
     * - 准备蓄力（RAMPING）：16x16 暗灰火苗由下往上逐像素燃满猩红火苗（带 4 帧轻摇曳）；
     * - 完全激活瞬间（RAMPING -> ACTIVE）：居中叠播 24x24 猛然烧大一圈爆燃帧动画（约 0.35s），再落回 16x16；
     * - 凭依持续中（ACTIVE）：满火随剩余时长由上往下消耗露灰，消耗前沿留 1px 亮红白灼痕；
     * - 冷却恢复（COOLDOWN）：暗灰火苗由下往上重新燃起（普通态偏暗余烬红，击杀加速时亮成炽红并显示倍率）；
     * - 冷却完成瞬间（COOLDOWN -> IDLE）：多留约 0.55s 播放 24x24“烧大提示 -> 闪烁熄灭成暗红火星/轻烟消失”。
     */
    private static void renderStatusHud(GuiGraphics gg, Font font, int width, int height) {
        DeadEyeState.Phase phase = DeadEyeClientState.getPhase();
        DeadEyeClientState.HudAnimSnapshot anim = DeadEyeClientState.pollHudAnimation();

        int cx = width / 2;
        int iconX = cx - FLAME_SIZE / 2;
        int iconY = height / 2 + 24;
        int fxX = iconX - (FX_SIZE - FLAME_SIZE) / 2;
        int fxY = iconY - (FX_SIZE - FLAME_SIZE) / 2;

        // 冷却归零收尾动画：烧大一圈提示就绪 -> 闪烁熄灭成暗红火星与轻烟淡出
        if (phase == DeadEyeState.Phase.IDLE) {
            if (anim != null && anim.type() == DeadEyeClientState.HudAnimType.COOLDOWN_DONE_EXTINGUISH && isHoldingDeadEyeGun()) {
                int frame = Mth.clamp((int) (anim.progress() * EXTINGUISH_FRAMES), 0, EXTINGUISH_FRAMES - 1);
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                gg.setColor(1.0F, 1.0F, 1.0F, 1.0F);
                gg.blit(FLAME_EXTINGUISH_TEX, fxX, fxY, 0.0F, (float) (frame * FX_SIZE), FX_SIZE, FX_SIZE, FX_SIZE, EXTINGUISH_SHEET_H);
                RenderSystem.defaultBlendFunc();
            }
            return;
        }

        float ratio;
        int prefixColor;
        String staticPrefix = "";
        String monoTail;
        String tailTemplate;
        boolean showBurnEdge;
        boolean boostedCooldown = false;
        long swayIntervalMs = 95L;

        switch (phase) {
            case RAMPING -> {
                ratio = Mth.clamp(DeadEyeClientState.getRampProgress(), 0f, 1f);
                prefixColor = 0xFFFD5449;
                int marked = DeadEyeClientState.getMarkedCount();
                monoTail = marked > 0 ? String.format(Locale.ROOT, "x%d", marked) : "";
                tailTemplate = "x88";
                showBurnEdge = true;
            }
            case ACTIVE -> {
                int maxAct = Math.max(1, DeadEyeClientState.getMaxActiveTicks());
                ratio = Mth.clamp((float) DeadEyeClientState.getActiveRemainingTicks() / maxAct, 0f, 1f);
                prefixColor = 0xFFFF4646;
                float sec = DeadEyeClientState.getActiveRemainingTicks() / 20.0f;
                int shots = DeadEyeClientState.getSuspendedShots();
                if (shots > 0) {
                    staticPrefix = String.format(Locale.ROOT, "x%d ", shots);
                }
                monoTail = String.format(Locale.ROOT, "%.1fs", sec);
                tailTemplate = "8.8s";
                showBurnEdge = true;
            }
            case COOLDOWN -> {
                if (!isHoldingDeadEyeGun()) {
                    return;
                }
                int maxCd = Math.max(1, DeadEyeClientState.getMaxCooldownTicks());
                float rem = Mth.clamp((float) DeadEyeClientState.getCooldownRemainingTicks() / maxCd, 0f, 1f);
                ratio = 1.0f - rem;
                float cdSpeed = DeadEyeClientState.getCooldownSpeedMultiplier();
                boostedCooldown = cdSpeed > 1.01F;
                prefixColor = boostedCooldown ? 0xFFFD5449 : 0xFFB07882;
                swayIntervalMs = boostedCooldown ? 80L : 175L;
                float sec = DeadEyeClientState.getCooldownRemainingTicks() / 20.0f;
                if (boostedCooldown) {
                    staticPrefix = String.format(Locale.ROOT, "x%.1f ", cdSpeed);
                }
                monoTail = String.format(Locale.ROOT, "%4.1fs", sec);
                tailTemplate = "88.8s";
                showBurnEdge = boostedCooldown;
            }
            default -> {
                return;
            }
        }

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        // 激活瞬间（约 0.35s）：居中播 24x24 猛然烧大一圈爆燃动画，播完后无缝切回 16x16 消耗火苗
        boolean playingActivateFlare = phase == DeadEyeState.Phase.ACTIVE
                && anim != null
                && anim.type() == DeadEyeClientState.HudAnimType.ACTIVATE_FLARE;

        if (playingActivateFlare) {
            int frame = Mth.clamp((int) (anim.progress() * FLARE_FRAMES), 0, FLARE_FRAMES - 1);
            gg.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            gg.blit(FLAME_FLARE_TEX, fxX, fxY, 0.0F, (float) (frame * FX_SIZE), FX_SIZE, FX_SIZE, FX_SIZE, FLARE_SHEET_H);
        } else {
            int swayFrame = (int) ((Util.getMillis() / swayIntervalMs) % FLAME_SWAY_FRAMES);
            float frameV = (float) (swayFrame * FLAME_SIZE);

            // 1. 暗灰未点燃火苗轮廓（与满火苗逐帧同轮廓，零错位）
            gg.setColor(1.0F, 1.0F, 1.0F, 0.92F);
            gg.blit(FLAME_EMPTY_TEX, iconX, iconY, 0.0F, frameV, FLAME_SIZE, FLAME_SIZE, FLAME_SIZE, FLAME_SHEET_H);

            // 2. 竖向逐像素裁剪满火苗（RAMPING/COOLDOWN 由下往上燃满，ACTIVE 由上往下消耗露灰）
            int visibleRows = ratio <= 0.001F ? 0 : Mth.clamp(Math.round(FLAME_ACTIVE_ROWS * ratio), 1, FLAME_ACTIVE_ROWS);
            if (visibleRows > 0) {
                int cutY = FLAME_BOTTOM_EDGE - visibleRows;
                int drawH = FLAME_SIZE - cutY;

                // 冷却未加速态使用偏暗余烬红；击杀加速态、准备态、激活态均为明亮猩红炽火
                if (phase == DeadEyeState.Phase.COOLDOWN && !boostedCooldown) {
                    gg.setColor(0.68F, 0.40F, 0.45F, 0.95F);
                } else {
                    gg.setColor(1.0F, 1.0F, 1.0F, 1.0F);
                }
                gg.blit(FLAME_FULL_TEX, iconX, iconY + cutY, 0.0F, frameV + cutY, FLAME_SIZE, drawH, FLAME_SIZE, FLAME_SHEET_H);

                // 燃烧/消耗前沿 1px 亮红白灼痕（借助灰度同轮廓底图 + 加法混合点亮，严格裁在火苗轮廓内绝不溢出）
                if (showBurnEdge && visibleRows < FLAME_ACTIVE_ROWS) {
                    RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
                    gg.setColor(1.0F, 0.62F, 0.55F, 0.88F);
                    gg.blit(FLAME_EMPTY_TEX, iconX, iconY + cutY, 0.0F, frameV + cutY, FLAME_SIZE, 1, FLAME_SIZE, FLAME_SHEET_H);
                    RenderSystem.defaultBlendFunc();
                }
            }
        }

        gg.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.defaultBlendFunc();

        // 3. 紧凑等宽数字读数（紧贴火苗正下方）
        if (!monoTail.isEmpty()) {
            int textY = iconY + FLAME_SIZE + 2;
            int prefixW = staticPrefix.isEmpty() ? 0 : font.width(staticPrefix);
            int maxTailW = measureMonospaceWidth(font, tailTemplate);
            int startX = cx - (prefixW + maxTailW) / 2;
            if (!staticPrefix.isEmpty()) {
                gg.drawString(font, staticPrefix, startX, textY, prefixColor, true);
            }
            drawMonospaceTail(gg, font, monoTail, startX + prefixW, textY, 0xFFEAEFF5);
        }
    }

    private static boolean isHoldingDeadEyeGun() {
        Player p = Minecraft.getInstance().player;
        return p != null && (DualWieldHelper.hasDeadEyeOptic(p.getMainHandItem())
                || DualWieldHelper.hasDeadEyeOptic(p.getOffhandItem()));
    }

    private static int measureMonospaceWidth(Font font, String text) {
        int digitW = font.width("0");
        int w = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            w += (ch >= '0' && ch <= '9') || ch == ' ' ? digitW : font.width(String.valueOf(ch));
        }
        return w;
    }

    private static void drawMonospaceTail(GuiGraphics gg, Font font, String text, int x, int y, int color) {
        int digitW = font.width("0");
        int cursorX = x;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            String s = String.valueOf(ch);
            if (ch == ' ') {
                cursorX += digitW;
            } else if (ch >= '0' && ch <= '9') {
                int cw = font.width(s);
                gg.drawString(font, s, cursorX + (digitW - cw) / 2, y, color, true);
                cursorX += digitW;
            } else {
                int cw = font.width(s);
                gg.drawString(font, s, cursorX, y, color, true);
                cursorX += cw;
            }
        }
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        DeadEyeClientState.reset();
        smoothedFovMultiplier = 1.0f;
        smoothedDesaturateAlpha = 0f;
        smoothedVictimStasisAlpha = 0f;
    }
}
