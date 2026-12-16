package com.yumi.artificegunfumaids.luckycoin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yumi.artificegunfumaids.luckycoin.LuckyCoinEntity;
import com.yumi.artificegunfumaids.registry.ModItems;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * 幸运硬币 3D 渲染器：
 * 复用奇异硬币物品模型渲染，附加高速抛币翻转与轻微摆动效果，且满亮度便于中远距离瞄准点射。
 */
public class LuckyCoinRenderer extends EntityRenderer<LuckyCoinEntity> {
    private final ItemRenderer itemRenderer;
    private final ItemStack renderStack;

    public LuckyCoinRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.itemRenderer = context.getItemRenderer();
        this.renderStack = new ItemStack(ModItems.LUCKY_COIN_MODIFIER.get());
    }

    @Override
    protected int getBlockLightLevel(LuckyCoinEntity entity, BlockPos blockPos) {
        return 15;
    }

    @Override
    public void render(
            LuckyCoinEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        float age = entity.tickCount + partialTick;
        poseStack.pushPose();
        poseStack.translate(0.0F, entity.getBbHeight() * 0.5F, 0.0F);
        poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
        poseStack.mulPose(Axis.XP.rotationDegrees(flipDegrees(age, 14) + flipDegrees(age, 36)));
        float wobble = Mth.sin(age * 0.30F) * 22.0F;
        poseStack.mulPose(Axis.YP.rotationDegrees(wobble));
        // 略小于原版魂火硬币（1.0F），视觉精致且与 0.38F 受击箱一致
        poseStack.scale(0.78F, 0.78F, 0.78F);
        this.itemRenderer.renderStatic(
                this.renderStack,
                ItemDisplayContext.GROUND,
                packedLight,
                OverlayTexture.NO_OVERLAY,
                poseStack,
                bufferSource,
                entity.level(),
                entity.getId()
        );
        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    private static float flipDegrees(float ageInTicks, int duration) {
        float t = Mth.clamp(ageInTicks / duration, 0.0F, 1.0F);
        float eased = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
        return 360.0F * eased;
    }

    @Override
    public ResourceLocation getTextureLocation(LuckyCoinEntity entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
