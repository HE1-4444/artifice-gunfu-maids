package com.yumi.artificegunfumaids.compat.curios;

import com.google.common.base.Suppliers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yumi.artificegunfumaids.dualwield.DualHolsterItem;
import com.yumi.artificegunfumaids.dualwield.client.DualHolsterArmorRenderer;
import com.yumi.artificegunfumaids.registry.ModItems;
import io.redspace.irons_artifice.client.armor.GenericArmorModel;
import io.redspace.irons_artifice.item.BaseGeoArmorItem;
import io.redspace.irons_artifice.registry.IronsArtificeItems;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import software.bernie.geckolib.renderer.GeoArmorRenderer;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.client.CuriosRendererRegistry;
import top.theillusivec4.curios.api.client.ICurioRenderer;

import java.util.function.Supplier;

/**
 * Curios 头部饰品栏客户端渲染与说明联动：
 * 复用 Iron's Arms 'n Artifice 自带的 GeckoLib GenericArmorModel，让牛仔帽和三角帽戴在 Curios 头饰栏时也能正常显示在头上。
 */
public final class CuriosHatClientCompat {

    private CuriosHatClientCompat() {
    }

    public static void init(IEventBus modEventBus) {
        modEventBus.addListener(CuriosHatClientCompat::onClientSetup);
    }

    private static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            CuriosRendererRegistry.register(
                    IronsArtificeItems.COWBOY_HAT.get(),
                    () -> new HatCurioRenderer("cowboy_hat")
            );
            CuriosRendererRegistry.register(
                    IronsArtificeItems.TRICORNE_HAT.get(),
                    () -> new HatCurioRenderer("tricorne")
            );
            CuriosRendererRegistry.register(
                    ModItems.DUAL_HOLSTER_BAUBLE.get(),
                    DualHolsterCurioRenderer::new
            );
        });
    }

    private static final class HatCurioRenderer implements ICurioRenderer {
        private final Supplier<GeoArmorRenderer<BaseGeoArmorItem>> renderer;

        private HatCurioRenderer(String modelName) {
            this.renderer = Suppliers.memoize(() -> new GeoArmorRenderer<>(new GenericArmorModel<>(modelName)));
        }

        @Override
        public <T extends LivingEntity, M extends EntityModel<T>> void render(
                ItemStack stack,
                SlotContext slotContext,
                PoseStack poseStack,
                RenderLayerParent<T, M> renderLayerParent,
                MultiBufferSource renderTypeBuffer,
                int light,
                float limbSwing,
                float limbSwingAmount,
                float partialTicks,
                float ageInTicks,
                float netHeadYaw,
                float headPitch
        ) {
            if (!slotContext.visible() || !(stack.getItem() instanceof BaseGeoArmorItem hatItem)) {
                return;
            }
            if (!(renderLayerParent.getModel() instanceof HumanoidModel<?> parentModel)) {
                return;
            }
            try {
                GeoArmorRenderer<BaseGeoArmorItem> armorRenderer = this.renderer.get();
                armorRenderer.prepForRender(
                        slotContext.entity(),
                        stack,
                        EquipmentSlot.HEAD,
                        parentModel,
                        renderTypeBuffer,
                        partialTicks,
                        limbSwing,
                        limbSwingAmount,
                        netHeadYaw,
                        headPitch
                );
                ResourceLocation tex = armorRenderer.getTextureLocation(hatItem);
                RenderType renderType = armorRenderer.getRenderType(hatItem, tex, renderTypeBuffer, partialTicks);
                if (renderType != null) {
                    VertexConsumer consumer = renderTypeBuffer.getBuffer(renderType);
                    armorRenderer.renderToBuffer(poseStack, consumer, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
                }
            } catch (Throwable ignored) {
                // 跳过未知实体模型兼容异常，防止饰品渲染拖崩客户端
            }
        }
    }

    private static final class DualHolsterCurioRenderer implements ICurioRenderer {
        @Override
        public <T extends LivingEntity, M extends EntityModel<T>> void render(
                ItemStack stack,
                SlotContext slotContext,
                PoseStack poseStack,
                RenderLayerParent<T, M> renderLayerParent,
                MultiBufferSource renderTypeBuffer,
                int light,
                float limbSwing,
                float limbSwingAmount,
                float partialTicks,
                float ageInTicks,
                float netHeadYaw,
                float headPitch
        ) {
            if (!slotContext.visible() || !(stack.getItem() instanceof DualHolsterItem)) {
                return;
            }
            if (!(renderLayerParent.getModel() instanceof HumanoidModel<?> parentModel)) {
                return;
            }
            LivingEntity entity = slotContext.entity();
            if (entity.getItemBySlot(EquipmentSlot.LEGS).getItem() instanceof DualHolsterItem) {
                // 若护腿槽与 Curios 腰带槽同时装备挂带，则跳过重复叠渲两层
                return;
            }
            DualHolsterArmorRenderer.renderOnHumanoid(
                    entity,
                    stack,
                    parentModel,
                    poseStack,
                    renderTypeBuffer,
                    light,
                    limbSwing,
                    limbSwingAmount,
                    partialTicks,
                    netHeadYaw,
                    headPitch
            );
        }
    }
}
