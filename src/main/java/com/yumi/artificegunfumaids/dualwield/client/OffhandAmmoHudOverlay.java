package com.yumi.artificegunfumaids.dualwield.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import com.yumi.artificegunfumaids.modifier.MagazineCapacityHelper;
import io.redspace.irons_artifice.IronsArtifice;
import io.redspace.irons_artifice.config.ClientConfig;
import io.redspace.irons_artifice.item.GunItem;
import io.redspace.irons_artifice.item.GunplayManager;
import io.redspace.irons_artifice.item.MagazineContents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec2;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * 副手手枪弹药 HUD 叠加层：
 * 自动复用 Iron's Arms 'n Artifice 客户端外观配置，并将锚点水平镜像到与主手相反的一侧
 * （例如主手在右下角时副手在左下角，主手在左下角时副手在右下角），防止左右弹药 UI 重叠。
 */
public final class OffhandAmmoHudOverlay {
    private static final ResourceLocation BULLET_ICON = IronsArtifice.id("textures/gui/bullet_icon.png");

    private static int previousAmmoCount = -1;
    private static int flashTicksRemaining = 0;
    private static int flashDuration = 1;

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

        ItemStack offhand = player.getOffhandItem();
        if (!DualWieldHelper.isDualWieldablePistol(offhand) || !(offhand.getItem() instanceof GunItem gunItem)) {
            return;
        }

        GuiGraphics graphics = event.getGuiGraphics();
        Font font = mc.font;
        MagazineContents magazine = GunItem.getMagazine(offhand);
        int loaded = magazine.count();
        int capacity = MagazineCapacityHelper.getEffectiveCapacity(offhand);
        int reserve = GunplayManager.countBullets(player);

        float loadedScale = ClientConfig.LOADED_SCALE.get().floatValue();
        float capacityScale = loadedScale * 0.75f;
        float reserveScale = 1.0f;
        boolean showIcon = ClientConfig.SHOW_ICON.get();
        boolean showMagazine = ClientConfig.SHOW_MAGAZINE.get();
        boolean showReserve = ClientConfig.SHOW_RESERVE.get();
        boolean shadow = ClientConfig.TEXT_SHADOW.get();
        int iconSize = ClientConfig.ICON_SIZE.get();
        ClientConfig.Anchor mirroredAnchor = mirrorAnchor(ClientConfig.ANCHOR.get());

        String loadedText = Integer.toString(loaded);
        String capacityText = "/" + capacity;
        String reserveText = Integer.toString(reserve);

        float loadedWidth = font.width(loadedText) * loadedScale;
        float capacityWidth = showMagazine ? font.width(capacityText) * capacityScale : 0.0f;
        float magazineWidth = loadedWidth + capacityWidth;
        float reserveWidth = showReserve ? font.width(reserveText) * reserveScale : 0.0f;
        float textColumnWidth = Math.max(magazineWidth, reserveWidth);

        float iconBlock = showIcon ? iconSize + 4.0f : 0.0f;
        float totalWidth = iconBlock + textColumnWidth;
        float magazineHeight = font.lineHeight * loadedScale;
        float reserveHeight = showReserve ? font.lineHeight * reserveScale : 0.0f;
        float gapBetweenRows = showReserve ? 2.0f : 0.0f;
        float totalHeight = Math.max(showIcon ? iconSize : 0.0f, magazineHeight + gapBetweenRows + reserveHeight);

        Vec2 origin = resolveMirroredOrigin(mc, graphics.guiWidth(), graphics.guiHeight(), totalWidth, totalHeight, mirroredAnchor);
        float left = origin.x;
        float top = origin.y;

        int magColor = magazineTextColor(loaded, capacity);
        int reserveColor = ClientConfig.colorReserve();
        int iconColor = ClientConfig.colorIcon();

        float textLeft = left + iconBlock;
        float magazineTop = top + Math.max(0.0f, (totalHeight - (magazineHeight + gapBetweenRows + reserveHeight)) * 0.5f);
        if (showIcon) {
            float iconY = top + (totalHeight - iconSize) * 0.5f;
            blitTinted(graphics, BULLET_ICON, Math.round(left), Math.round(iconY), iconSize, iconColor);
        }

        float magazineLeft = textLeft + (mirroredAnchor.isLeft() ? 0.0f : (textColumnWidth - magazineWidth));
        drawScaledText(graphics, font, loadedText, magazineLeft, magazineTop, loadedScale, magColor, shadow);

        if (showMagazine) {
            float capacityY = magazineTop + (font.lineHeight * loadedScale - font.lineHeight * capacityScale);
            drawScaledText(graphics, font, capacityText, magazineLeft + loadedWidth, capacityY, capacityScale, magColor, shadow);
        }

        if (showReserve) {
            float reserveTop = magazineTop + magazineHeight + gapBetweenRows;
            float reserveLeft = textLeft;
            if (mirroredAnchor.isRight()) {
                reserveLeft += (textColumnWidth - reserveWidth);
            } else if (mirroredAnchor.isCenter()) {
                reserveLeft += (textColumnWidth - reserveWidth) * 0.5f;
            }
            drawScaledText(graphics, font, reserveText, reserveLeft, reserveTop, reserveScale, reserveColor, shadow);
        }

        if (flashTicksRemaining > 0 && ClientConfig.FLASH_ENABLED.get()) {
            float flashOriginX = left + totalWidth * 0.5f;
            float flashOriginY = magazineTop;
            float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            float endScale = ClientConfig.FLASH_END_SCALE.get().floatValue();
            float travel = ClientConfig.FLASH_TRAVEL.get().floatValue();
            String flashText = "0";
            renderFlash(graphics, flashText, font, partialTick, shadow, flashOriginX, flashOriginY, loadedScale, travel * 0.5f, endScale * 0.33f);
            renderFlash(graphics, flashText, font, partialTick, shadow, flashOriginX, flashOriginY, loadedScale, travel * 0.75f, endScale * 0.66f);
            renderFlash(graphics, flashText, font, partialTick, shadow, flashOriginX, flashOriginY, loadedScale, travel, endScale);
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

    private static Vec2 resolveMirroredOrigin(
            Minecraft mc,
            int guiWidth,
            int guiHeight,
            float width,
            float height,
            ClientConfig.Anchor anchor
    ) {
        int ox = ClientConfig.OFFSET_X.get();
        int oy = ClientConfig.OFFSET_Y.get();
        return switch (anchor) {
            case BOTTOM_RIGHT -> new Vec2(guiWidth - ox - width, guiHeight - oy - height);
            case BOTTOM_LEFT -> new Vec2(ox, guiHeight - oy - height);
            case TOP_RIGHT -> new Vec2(guiWidth - ox - width, oy);
            case TOP_LEFT -> new Vec2(ox, oy);
            case HOTBAR -> new Vec2(
                    guiWidth * 0.5f + ox + 104.0f,
                    guiHeight - oy - height - Math.max(mc.gui.leftHeight, mc.gui.rightHeight)
            );
        };
    }

    private static int magazineTextColor(int loaded, int capacity) {
        if (loaded <= 0) {
            return ClientConfig.colorEmpty();
        }
        int full = ClientConfig.colorFull();
        if (loaded >= capacity || capacity <= 1) {
            return full;
        }
        float t = Mth.clamp((loaded - 1) / (float) (capacity - 1), 0.0f, 1.0f);
        return FastColor.ARGB32.lerp(t, ClientConfig.colorLow(), full);
    }

    private static void blitTinted(GuiGraphics graphics, ResourceLocation texture, int x, int y, int size, int color) {
        RenderSystem.enableBlend();
        graphics.setColor(
                FastColor.ARGB32.red(color) / 255.0f,
                FastColor.ARGB32.green(color) / 255.0f,
                FastColor.ARGB32.blue(color) / 255.0f,
                FastColor.ARGB32.alpha(color) / 255.0f
        );
        graphics.blit(texture, x, y, 0.0f, 0.0f, size, size, size, size);
        graphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.disableBlend();
    }

    private static void renderFlash(
            GuiGraphics graphics,
            String flashText,
            Font font,
            float partialTick,
            boolean shadow,
            float startX,
            float startY,
            float baseScale,
            float travel,
            float endScale
    ) {
        float remaining = flashTicksRemaining - partialTick;
        float progress = 1.0f - Mth.clamp(remaining / Math.max(1, flashDuration), 0.0f, 1.0f);
        float eased = 1.0f - (1.0f - progress) * (1.0f - progress) * (1.0f - progress) * (1.0f - progress);

        float scale = baseScale * Mth.lerp(eased, 1.0f, endScale);
        float alpha = 1.0f - eased;
        if (alpha <= 0.01f) {
            return;
        }

        int color = FastColor.ARGB32.color(FastColor.as8BitChannel(alpha), ClientConfig.colorFlash());
        float textWidth = font.width(flashText) * scale;
        float textHeight = font.lineHeight * scale;
        float targetX = graphics.guiWidth() * 0.5f;
        float targetY = graphics.guiHeight() * 0.5f;
        float amount = eased * travel;
        float x = Mth.lerp(amount, startX, targetX) - textWidth * 0.5f;
        float y = Mth.lerp(amount, startY, targetY) - textHeight * 0.5f;
        drawScaledText(graphics, font, flashText, x, y, scale, color, shadow);
    }

    private static void drawScaledText(GuiGraphics graphics, Font font, String text, float x, float y, float scale, int color, boolean shadow) {
        if (FastColor.ARGB32.alpha(color) < 4) {
            return;
        }
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 0.0f);
        pose.scale(scale, scale, 1.0f);
        graphics.drawString(font, text, 0, 0, color, shadow);
        pose.popPose();
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            previousAmmoCount = -1;
            flashTicksRemaining = 0;
            return;
        }

        ItemStack offhand = player.getOffhandItem();
        if (DualWieldHelper.isDualWieldablePistol(offhand)) {
            int loaded = GunItem.getMagazine(offhand).count();
            if (previousAmmoCount > 0 && loaded == 0 && ClientConfig.FLASH_ENABLED.get()) {
                flashDuration = Math.max(1, ClientConfig.FLASH_DURATION_TICKS.get());
                flashTicksRemaining = flashDuration;
            }
            previousAmmoCount = loaded;
        } else {
            previousAmmoCount = -1;
        }

        if (flashTicksRemaining > 0) {
            flashTicksRemaining--;
        }
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        previousAmmoCount = -1;
        flashTicksRemaining = 0;
    }

    private OffhandAmmoHudOverlay() {}
}
