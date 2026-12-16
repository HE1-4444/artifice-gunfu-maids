package com.yumi.artificegunfumaids.luckycoin.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import com.yumi.artificegunfumaids.luckycoin.LuckyCoinManager;
import com.yumi.artificegunfumaids.modifier.MagazineCapacityHelper;
import io.redspace.irons_artifice.config.ClientConfig;
import io.redspace.irons_artifice.item.GunItem;
import io.redspace.irons_artifice.item.GunplayManager;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec2;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import javax.annotation.Nullable;

/**
 * 幸运硬币 HUD 叠加层（硬币本身即恢复进度条 + 三段充能完成像素动效）：
 * 1. 恢复中：灰色硬币底图由下至上一层一层变成满色硬币（1:1 16x16 锐利像素裁剪），取消多余底条；
 * 2. 充能完成瞬间依次播放：
 *    - 自下而上变白（仅裁剪硬币轮廓不溢出）；
 *    - 全白闪耀 + 24x24 光束聚拢再散开；
 *    - 斜向发光泽（正好充好能），随后再进入下一枚的恢复或下一步；
 * 3. 单侧上限 > 4 时切换紧凑模式「硬币图标 x当前数」，除充能好的最后一枚外其余均跳过发光泽步骤。
 */
public final class LuckyCoinHudOverlay {
    private static final ResourceLocation COIN_COLOR_TEX = ResourceLocation.fromNamespaceAndPath(
            ArtificeGunFuMaids.MOD_ID, "textures/gui/lucky_coin_icon.png"
    );
    private static final ResourceLocation COIN_GRAY_TEX = ResourceLocation.fromNamespaceAndPath(
            ArtificeGunFuMaids.MOD_ID, "textures/gui/lucky_coin_gray.png"
    );
    private static final ResourceLocation COIN_WHITE_TEX = ResourceLocation.fromNamespaceAndPath(
            ArtificeGunFuMaids.MOD_ID, "textures/gui/lucky_coin_white.png"
    );
    private static final ResourceLocation COIN_SHEEN_STRIP = ResourceLocation.fromNamespaceAndPath(
            ArtificeGunFuMaids.MOD_ID, "textures/gui/lucky_coin_sheen_strip.png"
    );
    private static final ResourceLocation COIN_BURST_STRIP = ResourceLocation.fromNamespaceAndPath(
            ArtificeGunFuMaids.MOD_ID, "textures/gui/lucky_coin_burst_strip.png"
    );

    private static final int COIN_SIZE = 16;
    private static final int BURST_SIZE = 24;
    private static final int BURST_FRAMES = 6;
    private static final int SHEEN_FRAMES = 6;
    /** 单面板超过该数量后切换为「图标 x数字」紧凑显示，且中间枚跳过发光泽 */
    private static final int COMPACT_THRESHOLD = 4;

    private LuckyCoinHudOverlay() {}

    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        if (!ClientConfig.ENABLED.get()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui) {
            return;
        }
        LocalPlayer player = mc.player;
        if (player == null || player.isSpectator()) {
            return;
        }

        GuiGraphics graphics = event.getGuiGraphics();
        float speedMult = LuckyCoinClientState.getRechargeSpeedMultiplier();

        if (LuckyCoinManager.hasMainHandCoinGun(player)) {
            ItemStack mainStack = player.getMainHandItem();
            int mainMax = Math.max(1, LuckyCoinClientState.getMaxChargesFor(mainStack, false));
            renderCoinRowForHand(
                    mc,
                    graphics,
                    player,
                    mainStack,
                    false,
                    LuckyCoinClientState.getChargesFor(mainStack, false),
                    mainMax,
                    LuckyCoinClientState.getRechargeProgressFor(mainStack, false),
                    LuckyCoinClientState.pollAnimationFor(mainStack, false),
                    speedMult
            );
        }

        if (LuckyCoinManager.hasOffhandCoinGun(player)) {
            ItemStack offStack = player.getOffhandItem();
            int offMax = Math.max(1, LuckyCoinClientState.getMaxChargesFor(offStack, true));
            renderCoinRowForHand(
                    mc,
                    graphics,
                    player,
                    offStack,
                    true,
                    LuckyCoinClientState.getChargesFor(offStack, true),
                    offMax,
                    LuckyCoinClientState.getRechargeProgressFor(offStack, true),
                    LuckyCoinClientState.pollAnimationFor(offStack, true),
                    speedMult
            );
        }
    }

    private static void renderCoinRowForHand(
            Minecraft mc,
            GuiGraphics graphics,
            LocalPlayer player,
            ItemStack gunStack,
            boolean isOffhand,
            int charges,
            int maxCharges,
            float rechargeProgress,
            @Nullable LuckyCoinClientState.AnimSnapshot anim,
            float speedMultiplier
    ) {
        if (!(gunStack.getItem() instanceof GunItem)) {
            return;
        }

        Font font = mc.font;
        int loaded = GunItem.getMagazine(gunStack).count();
        int capacity = MagazineCapacityHelper.getEffectiveCapacity(gunStack);
        int reserve = GunplayManager.countBullets(player);

        float loadedScale = ClientConfig.LOADED_SCALE.get().floatValue();
        float capacityScale = loadedScale * 0.75F;
        float reserveScale = 1.0F;
        boolean showIcon = ClientConfig.SHOW_ICON.get();
        boolean showMagazine = ClientConfig.SHOW_MAGAZINE.get();
        boolean showReserve = ClientConfig.SHOW_RESERVE.get();
        int bulletIconSize = ClientConfig.ICON_SIZE.get();

        float loadedWidth = font.width(Integer.toString(loaded)) * loadedScale;
        float capacityWidth = showMagazine ? font.width("/" + capacity) * capacityScale : 0.0F;
        float magazineWidth = loadedWidth + capacityWidth;
        float reserveWidth = showReserve ? font.width(Integer.toString(reserve)) * reserveScale : 0.0F;
        float textColumnWidth = Math.max(magazineWidth, reserveWidth);

        float iconBlock = showIcon ? bulletIconSize + 4.0F : 0.0F;
        float totalWidth = iconBlock + textColumnWidth;
        float magazineHeight = font.lineHeight * loadedScale;
        float reserveHeight = showReserve ? font.lineHeight * reserveScale : 0.0F;
        float gapBetweenRows = showReserve ? 2.0F : 0.0F;
        float totalHeight = Math.max(showIcon ? bulletIconSize : 0.0F, magazineHeight + gapBetweenRows + reserveHeight);

        ClientConfig.Anchor anchor = isOffhand
                ? mirrorAnchor(ClientConfig.ANCHOR.get())
                : ClientConfig.ANCHOR.get();
        Vec2 ammoOrigin = resolveOrigin(mc, graphics.guiWidth(), graphics.guiHeight(), totalWidth, totalHeight, anchor, isOffhand);

        int coinGap = 3;
        boolean compactMode = maxCharges > COMPACT_THRESHOLD;
        boolean boosted = speedMultiplier > 1.01F;
        String compactText = compactMode ? ("x" + charges) : "";
        int rowWidth = compactMode
                ? (COIN_SIZE + 3 + font.width(compactText))
                : (maxCharges * COIN_SIZE + (maxCharges - 1) * coinGap);

        float rowX;
        if (anchor.isRight()) {
            rowX = ammoOrigin.x + totalWidth - rowWidth;
        } else if (anchor.isLeft()) {
            rowX = ammoOrigin.x;
        } else {
            rowX = ammoOrigin.x + (totalWidth - rowWidth) * 0.5F;
        }
        rowX = Math.max(4.0F, Math.min(graphics.guiWidth() - rowWidth - 4.0F, rowX));

        // 位于对应侧子弹 UI 正上方 5 像素；若贴近屏幕顶边放不下，则自动落到下方防出屏
        float rowY = ammoOrigin.y - COIN_SIZE - 5.0F;
        if (rowY < 4.0F) {
            rowY = ammoOrigin.y + totalHeight + 5.0F;
        }

        int baseX = Math.round(rowX);
        int baseY = Math.round(rowY);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        if (compactMode) {
            if (anim != null) {
                renderAnimatedCoin(graphics, baseX, baseY, anim);
            } else if (charges < maxCharges) {
                // 紧凑模式下恢复中：这枚硬币本身由下至上从灰变满色展示当前充能进度
                renderFillingCoin(graphics, baseX, baseY, rechargeProgress, boosted);
            } else {
                renderFullCoin(graphics, baseX, baseY);
            }

            int textX = baseX + COIN_SIZE + 3;
            int textY = baseY + Math.max(0, (COIN_SIZE - font.lineHeight) / 2) + 1;
            int textColor;
            if (charges <= 0) {
                textColor = 0xFF8C8C8C;
            } else if (boosted && charges < maxCharges) {
                textColor = 0xFFFFF2A6;
            } else {
                textColor = 0xFFFFDF6B;
            }
            graphics.drawString(font, compactText, textX, textY, textColor, true);
        } else {
            // 平铺模式（<= 4 枚）：
            // - 刚充好的那枚播三段完成光效；
            // - 若前一枚正在播最后一段光泽（或已无动画），下一枚（i == charges）立刻展示由下至上灰变彩，
            //   确保第 2/3/4 枚在常规或加速恢复时都不会漏掉灰变彩阶段。
            for (int i = 0; i < maxCharges; i++) {
                int cx = baseX + i * (COIN_SIZE + coinGap);
                int cy = baseY;

                if (anim != null) {
                    if (i < anim.slotIndex()) {
                        renderFullCoin(graphics, cx, cy);
                    } else if (i == anim.slotIndex()) {
                        renderAnimatedCoin(graphics, cx, cy, anim);
                    } else if (i == charges && charges < maxCharges
                            && anim.stage() == LuckyCoinClientState.AnimStage.SHEEN) {
                        renderFillingCoin(graphics, cx, cy, rechargeProgress, boosted);
                    } else {
                        renderGrayCoin(graphics, cx, cy);
                    }
                } else {
                    if (i < charges) {
                        renderFullCoin(graphics, cx, cy);
                    } else if (i == charges) {
                        renderFillingCoin(graphics, cx, cy, rechargeProgress, boosted);
                    } else {
                        renderGrayCoin(graphics, cx, cy);
                    }
                }
            }
        }

        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
    }

    private static void renderFullCoin(GuiGraphics graphics, int x, int y) {
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        graphics.blit(COIN_COLOR_TEX, x, y, 0.0F, 0.0F, COIN_SIZE, COIN_SIZE, COIN_SIZE, COIN_SIZE);
    }

    private static void renderGrayCoin(GuiGraphics graphics, int x, int y) {
        graphics.setColor(1.0F, 1.0F, 1.0F, 0.90F);
        graphics.blit(COIN_GRAY_TEX, x, y, 0.0F, 0.0F, COIN_SIZE, COIN_SIZE, COIN_SIZE, COIN_SIZE);
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /**
     * 硬币本身作为恢复进度条（上下双段严格裁剪不重叠）：
     * - 上半未充能区域 [0, yOffset) 绘制灰色硬币；
     * - 下半已充能区域 [yOffset, COIN_SIZE) 绘制满色硬币；
     * - 交界处附加 1px 暖白微光增强层进质感（多币连击加速恢复时更明亮且带轻呼吸）。
     */
    private static void renderFillingCoin(GuiGraphics graphics, int x, int y, float progress, boolean boosted) {
        float clamped = Mth.clamp(progress, 0.0F, 1.0F);
        int filledH = Math.min(COIN_SIZE, Math.round(clamped * COIN_SIZE));
        if (clamped > 0.02F && filledH == 0) {
            filledH = 1;
        }
        int grayH = COIN_SIZE - filledH;

        if (grayH > 0) {
            graphics.setColor(1.0F, 1.0F, 1.0F, 0.90F);
            graphics.blit(COIN_GRAY_TEX, x, y, 0.0F, 0.0F, COIN_SIZE, grayH, COIN_SIZE, COIN_SIZE);
        }
        if (filledH > 0) {
            int yOffset = grayH;
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            graphics.blit(COIN_COLOR_TEX, x, y + yOffset, 0.0F, (float) yOffset, COIN_SIZE, filledH, COIN_SIZE, COIN_SIZE);

            if (filledH < COIN_SIZE) {
                float pulse = boosted
                        ? (0.58F + 0.35F * Mth.sin(Util.getMillis() * 0.018F))
                        : 0.28F;
                graphics.setColor(1.0F, 0.96F, 0.80F, pulse);
                graphics.blit(COIN_WHITE_TEX, x, y + yOffset, 0.0F, (float) yOffset, COIN_SIZE, 1, COIN_SIZE, COIN_SIZE);
            }
        }
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /**
     * 充能完成后的三段连贯像素动效：
     * 1) WIPE_WHITE：满色硬币自下而上逐像素刷满纯白剪影；
     * 2) BURST：整枚硬币全白闪耀，同步播放 24x24 光束聚拢 -> 星芒爆发 -> 散开，白幕随之褪去露出满色金币；
     * 3) SHEEN：满色硬币表面斜向扫过一道高光光泽（表示正好充好能）。
     */
    private static void renderAnimatedCoin(GuiGraphics graphics, int x, int y, LuckyCoinClientState.AnimSnapshot anim) {
        float t = anim.stageProgress();
        switch (anim.stage()) {
            case WIPE_WHITE -> {
                renderFullCoin(graphics, x, y);
                int whiteH = Math.max(1, Math.min(COIN_SIZE, Math.round(COIN_SIZE * t)));
                int yOffset = COIN_SIZE - whiteH;
                graphics.setColor(1.0F, 1.0F, 1.0F, 0.95F);
                graphics.blit(COIN_WHITE_TEX, x, y + yOffset, 0.0F, (float) yOffset, COIN_SIZE, whiteH, COIN_SIZE, COIN_SIZE);
                graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            }
            case BURST -> {
                renderFullCoin(graphics, x, y);

                // 前 35% 保持全白聚能，后 65% 白光散开褪回饱满金色
                float whiteAlpha;
                if (t < 0.35F) {
                    whiteAlpha = 1.0F;
                } else {
                    float fade = 1.0F - (t - 0.35F) / 0.65F;
                    whiteAlpha = Mth.clamp(fade * fade, 0.0F, 1.0F);
                }
                if (whiteAlpha > 0.01F) {
                    graphics.setColor(1.0F, 1.0F, 1.0F, whiteAlpha);
                    graphics.blit(COIN_WHITE_TEX, x, y, 0.0F, 0.0F, COIN_SIZE, COIN_SIZE, COIN_SIZE, COIN_SIZE);
                }

                // 24x24 居中叠放光束聚拢->散开像素帧
                int frame = Math.min(BURST_FRAMES - 1, (int) Math.floor(t * BURST_FRAMES));
                int bx = x - (BURST_SIZE - COIN_SIZE) / 2;
                int by = y - (BURST_SIZE - COIN_SIZE) / 2;
                graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
                graphics.blit(
                        COIN_BURST_STRIP,
                        bx,
                        by,
                        0.0F,
                        (float) (frame * BURST_SIZE),
                        BURST_SIZE,
                        BURST_SIZE,
                        BURST_SIZE,
                        BURST_SIZE * BURST_FRAMES
                );
            }
            case SHEEN -> {
                renderFullCoin(graphics, x, y);
                int frame = Math.min(SHEEN_FRAMES - 1, (int) Math.floor(t * SHEEN_FRAMES));
                graphics.setColor(1.0F, 1.0F, 1.0F, 0.96F);
                graphics.blit(
                        COIN_SHEEN_STRIP,
                        x,
                        y,
                        0.0F,
                        (float) (frame * COIN_SIZE),
                        COIN_SIZE,
                        COIN_SIZE,
                        COIN_SIZE,
                        COIN_SIZE * SHEEN_FRAMES
                );
                graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            }
        }
    }

    private static ClientConfig.Anchor mirrorAnchor(ClientConfig.Anchor mainAnchor) {
        return switch (mainAnchor) {
            case BOTTOM_RIGHT -> ClientConfig.Anchor.BOTTOM_LEFT;
            case BOTTOM_LEFT -> ClientConfig.Anchor.BOTTOM_RIGHT;
            case TOP_RIGHT -> ClientConfig.Anchor.TOP_LEFT;
            case TOP_LEFT -> ClientConfig.Anchor.TOP_RIGHT;
            case HOTBAR -> ClientConfig.Anchor.HOTBAR;
        };
    }

    private static Vec2 resolveOrigin(
            Minecraft mc,
            int guiWidth,
            int guiHeight,
            float width,
            float height,
            ClientConfig.Anchor anchor,
            boolean isOffhand
    ) {
        int ox = ClientConfig.OFFSET_X.get();
        int oy = ClientConfig.OFFSET_Y.get();
        return switch (anchor) {
            case BOTTOM_RIGHT -> new Vec2(guiWidth - ox - width, guiHeight - oy - height);
            case BOTTOM_LEFT -> new Vec2(ox, guiHeight - oy - height);
            case TOP_RIGHT -> new Vec2(guiWidth - ox - width, oy);
            case TOP_LEFT -> new Vec2(ox, oy);
            case HOTBAR -> isOffhand
                    ? new Vec2(guiWidth * 0.5F + ox + 104.0F, guiHeight - oy - height - Math.max(mc.gui.leftHeight, mc.gui.rightHeight))
                    : new Vec2(ox + guiWidth * 0.5F - width, guiHeight - oy - height - Math.max(mc.gui.leftHeight, mc.gui.rightHeight));
        };
    }
}
