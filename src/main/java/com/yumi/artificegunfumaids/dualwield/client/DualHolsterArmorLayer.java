package com.yumi.artificegunfumaids.dualwield.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yumi.artificegunfumaids.dualwield.DualHolsterItem;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * 原版护腿槽与盔甲架渲染层：
 * 因为 DualHolsterItem 未继承 ArmorItem（保持 0 护甲且兼容无耐久模型），
 * 通过该 Layer 主动把双枪挂带渲染在玩家护腿槽与盔甲架身上。
 */
public final class DualHolsterArmorLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {

    public DualHolsterArmorLayer(RenderLayerParent<T, M> renderer) {
        super(renderer);
    }

    @Override
    public void render(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            T entity,
            float limbSwing,
            float limbSwingAmount,
            float partialTicks,
            float ageInTicks,
            float netHeadYaw,
            float headPitch
    ) {
        if (entity.isInvisible()) {
            return;
        }
        ItemStack legs = entity.getItemBySlot(EquipmentSlot.LEGS);
        if (legs.getItem() instanceof DualHolsterItem) {
            DualHolsterArmorRenderer.renderOnHumanoid(
                    entity,
                    legs,
                    this.getParentModel(),
                    poseStack,
                    buffer,
                    packedLight,
                    limbSwing,
                    limbSwingAmount,
                    partialTicks,
                    netHeadYaw,
                    headPitch
            );
        }
    }
}
