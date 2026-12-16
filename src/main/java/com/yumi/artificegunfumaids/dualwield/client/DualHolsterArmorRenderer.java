package com.yumi.artificegunfumaids.dualwield.client;

import com.google.common.base.Suppliers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import com.yumi.artificegunfumaids.dualwield.DualHolsterItem;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoArmorRenderer;

import java.util.function.Supplier;

/**
 * 双枪快拔协同挂带 3D GeckoLib 渲染器：
 * 同时显示腰带本体 (armorBody) 与左右腿部枪套/绑带 (armorLeftLeg / armorRightLeg)，
 * 供玩家护腿槽 RenderLayer、盔甲架与 Curios 腰带饰品栏共享调用。
 */
public final class DualHolsterArmorRenderer extends GeoArmorRenderer<DualHolsterItem> {
    private static final Supplier<DualHolsterArmorRenderer> INSTANCE = Suppliers.memoize(DualHolsterArmorRenderer::new);

    private DualHolsterArmorRenderer() {
        super(new DualHolsterGeoModel());
    }

    @Override
    protected void applyBoneVisibilityBySlot(EquipmentSlot currentSlot) {
        // 挂带在 LEGS 槽或 Curios 腰带槽穿戴时，都需要同时展示腰带(body)与两条腿上的枪套(leftLeg/rightLeg)
        this.setAllBonesVisible(false);
        this.setBoneVisible(this.body, true);
        this.setBoneVisible(this.rightLeg, true);
        this.setBoneVisible(this.leftLeg, true);
    }

    public static void renderOnHumanoid(
            LivingEntity entity,
            ItemStack stack,
            HumanoidModel<?> parentModel,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int light,
            float limbSwing,
            float limbSwingAmount,
            float partialTicks,
            float netHeadYaw,
            float headPitch
    ) {
        if (entity == null || parentModel == null || !(stack.getItem() instanceof DualHolsterItem holsterItem)) {
            return;
        }
        try {
            DualHolsterArmorRenderer renderer = INSTANCE.get();
            renderer.prepForRender(
                    entity,
                    stack,
                    EquipmentSlot.LEGS,
                    parentModel,
                    buffer,
                    partialTicks,
                    limbSwing,
                    limbSwingAmount,
                    netHeadYaw,
                    headPitch
            );
            ResourceLocation tex = renderer.getTextureLocation(holsterItem);
            RenderType renderType = renderer.getRenderType(holsterItem, tex, buffer, partialTicks);
            if (renderType != null) {
                VertexConsumer consumer = buffer.getBuffer(renderType);
                renderer.renderToBuffer(poseStack, consumer, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
            }
        } catch (Throwable ignored) {
            // 跳过未知第三方模型兼容异常，防止穿戴模型拖崩客户端
        }
    }

    private static final class DualHolsterGeoModel extends GeoModel<DualHolsterItem> {
        private static final ResourceLocation MODEL = ResourceLocation.fromNamespaceAndPath(
                ArtificeGunFuMaids.MOD_ID, "geo/armor/dual_holster.geo.json"
        );
        private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
                ArtificeGunFuMaids.MOD_ID, "textures/models/armor/dual_holster.png"
        );
        private static final ResourceLocation ANIMATION = ResourceLocation.fromNamespaceAndPath(
                ArtificeGunFuMaids.MOD_ID, "animations/armor/dual_holster.animation.json"
        );

        @Override
        public ResourceLocation getModelResource(DualHolsterItem animatable) {
            return MODEL;
        }

        @Override
        public ResourceLocation getTextureResource(DualHolsterItem animatable) {
            return TEXTURE;
        }

        @Override
        public ResourceLocation getAnimationResource(DualHolsterItem animatable) {
            return ANIMATION;
        }
    }
}
