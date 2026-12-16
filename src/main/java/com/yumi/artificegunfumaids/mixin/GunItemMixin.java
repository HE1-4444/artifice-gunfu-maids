package com.yumi.artificegunfumaids.mixin;

import com.yumi.artificegunfumaids.dualwield.DualWieldClientBridge;
import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import com.yumi.artificegunfumaids.dualwield.OffhandGunManager;
import com.yumi.artificegunfumaids.modifier.MagazineCapacityHelper;
import io.redspace.irons_artifice.data.HandOccupancy;
import io.redspace.irons_artifice.gun.GunProfile;
import io.redspace.irons_artifice.item.FireOutcome;
import io.redspace.irons_artifice.item.GunItem;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * 1. 禁止双持手枪时触发任何配件瞄准 (use / isScoping)。
 * 2. 单持手枪或步枪且装有「死神之眼战术瞄具」时，允许按住右键进入轻度变焦并激活死神之眼。
 */
@Mixin(GunItem.class)
public abstract class GunItemMixin {

    @Inject(method = "use", at = @At("HEAD"), cancellable = true)
    private void artificeGunFuMaids$handleDualAndDeadEyeUse(
            Level level,
            Player player,
            InteractionHand hand,
            CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir
    ) {
        ItemStack stack = player.getItemInHand(hand);

        // 双持惩罚：全面禁用配件瞄准
        if (DualWieldHelper.isDualWielding(player)) {
            cir.setReturnValue(InteractionResultHolder.pass(stack));
            return;
        }

        // 副手枪械一律禁止开镜瞄准；若是允许的副手单持手枪则直接通过副手接口开火
        if (hand == InteractionHand.OFF_HAND) {
            if (DualWieldHelper.isOffhandSinglePistol(player)) {
                if (GunItem.isReloading(stack)) {
                    cir.setReturnValue(InteractionResultHolder.fail(stack));
                    return;
                }
                if (!level.isClientSide()) {
                    FireOutcome outcome = OffhandGunManager.tryFireOffhand(player, player.getLookAngle());
                    cir.setReturnValue(outcome == FireOutcome.FIRED
                            ? InteractionResultHolder.consume(stack)
                            : InteractionResultHolder.fail(stack));
                } else {
                    boolean firedClient = DualWieldClientBridge.handleSingleOffhandUseClient(player, stack);
                    cir.setReturnValue(firedClient
                            ? InteractionResultHolder.consume(stack)
                            : InteractionResultHolder.fail(stack));
                }
                return;
            }
            cir.setReturnValue(InteractionResultHolder.pass(stack));
            return;
        }

        // 单持（含手枪、步枪与重型长枪）且装有死神之眼：即使没装原版望远镜也可以开始按住瞄准
        if (hand == InteractionHand.MAIN_HAND && DualWieldHelper.hasDeadEyeOptic(stack) && !GunItem.hasGunSpyglass(stack)) {
            if (!GunItem.isReloading(stack)) {
                player.startUsingItem(hand);
                if (level.isClientSide()) {
                    player.playSound(SoundEvents.SPYGLASS_USE, 0.55f, 1.35f);
                }
                cir.setReturnValue(InteractionResultHolder.consume(stack));
            }
        }
    }

    @Inject(method = "getUseDuration", at = @At("HEAD"), cancellable = true)
    private void artificeGunFuMaids$deadEyeUseDuration(
            ItemStack stack,
            LivingEntity entity,
            CallbackInfoReturnable<Integer> cir
    ) {
        if (entity != null && entity.getOffhandItem() == stack) {
            cir.setReturnValue(0);
            return;
        }
        if (DualWieldHelper.hasDeadEyeOptic(stack) && !DualWieldHelper.isDualWielding(entity)) {
            cir.setReturnValue(GunItem.SCOPE_USE_DURATION);
        }
    }

    @Inject(method = "isScoping", at = @At("HEAD"), cancellable = true)
    private static void artificeGunFuMaids$disableScopingWhenDualWielding(
            LivingEntity entity,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (DualWieldHelper.isDualWielding(entity)) {
            cir.setReturnValue(false);
            return;
        }
        if (entity != null
                && entity.isUsingItem()
                && entity.getUsedItemHand() == InteractionHand.OFF_HAND
                && entity.getUseItem().getItem() instanceof GunItem) {
            cir.setReturnValue(false);
        }
    }

    /**
     * 双持手枪时强制返回单手持握（MAINHAND），避免第一人称额外渲染另一侧辅助手臂骨，
     * 同时防止原版双持隐藏逻辑在主手换弹/连射冷却期间误隐藏副手枪械。
     */
    @Inject(
            method = "currentOccupancy(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;)Lio/redspace/irons_artifice/data/HandOccupancy;",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void artificeGunFuMaids$forceSingleHandOccupancyWhenDualWielding(
            LivingEntity entity,
            ItemStack stack,
            CallbackInfoReturnable<HandOccupancy> cir
    ) {
        if (DualWieldHelper.isDualWielding(entity) && DualWieldHelper.isDualWieldablePistol(stack)) {
            cir.setReturnValue(HandOccupancy.MAINHAND);
        }
    }

    @Redirect(
            method = "getBarWidth",
            at = @At(value = "INVOKE", target = "Lio/redspace/irons_artifice/item/GunItem;magazineCapacity()I")
    )
    private int artificeGunFuMaids$barWidthCapacity(GunItem instance, ItemStack stack) {
        return MagazineCapacityHelper.getEffectiveCapacity(stack);
    }

    @Redirect(
            method = "appendHoverText",
            at = @At(value = "INVOKE", target = "Lio/redspace/irons_artifice/gun/GunProfile;magazineCapacity()I")
    )
    private int artificeGunFuMaids$tooltipCapacity(
            GunProfile profile,
            ItemStack itemStack,
            Item.TooltipContext context,
            List<Component> tooltipComponents,
            TooltipFlag tooltipFlag
    ) {
        return MagazineCapacityHelper.getEffectiveCapacity(itemStack);
    }
}
