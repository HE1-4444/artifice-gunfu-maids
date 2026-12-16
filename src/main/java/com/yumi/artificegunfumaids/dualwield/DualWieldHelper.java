package com.yumi.artificegunfumaids.dualwield;

import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.compat.curios.CuriosCompatBridge;
import com.yumi.artificegunfumaids.registry.ModDataComponents;
import com.yumi.artificegunfumaids.registry.ModItems;
import com.yumi.artificegunfumaids.registry.ModTags;
import io.redspace.irons_artifice.gun.ArmPoseKind;
import io.redspace.irons_artifice.item.GunItem;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.function.Predicate;

/**
 * 手枪专属双持判定工具：
 * 1. 只允许双持手枪类枪械（白名单标签或 ArmPoseKind.PISTOL 且不在黑名单）。
 * 2. 明确拒绝双持步枪/加特林/火炮等双手重武器。
 */
public final class DualWieldHelper {
    private static volatile Predicate<LivingEntity> extraDualHolsterCheck = entity -> false;

    public static void registerExtraHolsterCheck(Predicate<LivingEntity> check) {
        extraDualHolsterCheck = check != null ? check : entity -> false;
    }

    public static boolean isDualWieldablePistol(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof GunItem gunItem)) {
            return false;
        }
        if (stack.is(ModTags.DUAL_WIELD_BLACKLIST)) {
            return false;
        }
        return stack.is(ModTags.DUAL_WIELDABLE_PISTOLS)
                || gunItem.getGun().armPoseKind() == ArmPoseKind.PISTOL;
    }

    public static boolean isDualWielding(LivingEntity entity) {
        if (entity == null || !Config.ENABLE_DUAL_WIELD.get()) {
            return false;
        }
        return isDualWieldablePistol(entity.getMainHandItem())
                && isDualWieldablePistol(entity.getOffhandItem());
    }

    /**
     * 副手单持手枪判定：未处于双持，且主手未持有禁用副手的双手重武器时，副手可独立走原生 use 开火并保留双手动画。
     */
    public static boolean isOffhandSinglePistol(LivingEntity entity) {
        if (entity == null || isDualWielding(entity)) {
            return false;
        }
        return isDualWieldablePistol(entity.getOffhandItem()) && !GunItem.isOffhandItemUseBlocked(entity);
    }

    public static boolean canFireOffhandPistol(LivingEntity entity) {
        return isDualWielding(entity) || isOffhandSinglePistol(entity);
    }

    public static boolean hasDeadEyeOptic(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.has(ModDataComponents.DEAD_EYE_OPTIC.get());
    }

    /**
     * 检查玩家/女仆等实体是否佩戴了「双枪快拔协同挂带」（护腿栏、Curios 腰带栏或女仆饰品栏均只作单一布尔生效，不叠加）。
     */
    public static boolean hasPlayerDualHolster(LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        if (entity.getItemBySlot(EquipmentSlot.LEGS).is(ModItems.DUAL_HOLSTER_BAUBLE.get())) {
            return true;
        }
        return CuriosCompatBridge.isEquipped(entity, ModItems.DUAL_HOLSTER_BAUBLE.get())
                || extraDualHolsterCheck.test(entity);
    }

    private DualWieldHelper() {}
}
