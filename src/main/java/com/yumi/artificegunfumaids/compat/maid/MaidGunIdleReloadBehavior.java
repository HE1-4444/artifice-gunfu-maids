package com.yumi.artificegunfumaids.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import com.yumi.artificegunfumaids.modifier.MagazineCapacityHelper;
import io.redspace.irons_artifice.item.GunItem;
import io.redspace.irons_artifice.item.MagazineContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.item.ItemStack;

import java.util.Map;

/**
 * 女仆脱战空闲自动补弹行为：
 * 当女仆停止攻击（无 ATTACK_TARGET）时，检查主手与双持副手枪械，
 * 若正在换弹或弹匣未满且背包仍有弹药，则自动完成装填，随时以满弹姿态迎接下一波敌人。
 */
public class MaidGunIdleReloadBehavior extends Behavior<EntityMaid> {

    public MaidGunIdleReloadBehavior() {
        super(Map.of(MemoryModuleType.ATTACK_TARGET, MemoryStatus.VALUE_ABSENT), 600);
    }

    @Override
    protected boolean checkExtraStartConditions(ServerLevel level, EntityMaid maid) {
        return needsOrOngoingReload(maid);
    }

    @Override
    protected boolean canStillUse(ServerLevel level, EntityMaid maid, long gameTime) {
        return !maid.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                && needsOrOngoingReload(maid);
    }

    @Override
    protected void tick(ServerLevel level, EntityMaid maid, long gameTime) {
        maid.setAiming(false);
        MaidCombatBonus bonus = MaidCombatBonus.of(maid);
        boolean isDual = DualWieldHelper.isDualWielding(maid);
        MaidReloadHelper.tickMainHandReload(maid, bonus, true);
        if (!(maid.isUsingItem() && !(maid.getOffhandItem().getItem() instanceof GunItem))) {
            MaidReloadHelper.tickOffhandReload(maid, isDual, true);
        }
    }

    private static boolean needsOrOngoingReload(EntityMaid maid) {
        if (!ArtificeGunTask.holdingGun(maid)) {
            return false;
        }
        ItemStack main = maid.getMainHandItem();
        if (GunItem.isReloading(main)) {
            return true;
        }
        boolean isDual = DualWieldHelper.isDualWielding(maid);
        ItemStack off = maid.getOffhandItem();
        if (isDual && GunItem.isReloading(off)) {
            return true;
        }

        boolean hasAmmo = !Config.MAID_CONSUME_AMMO.get() || MaidAmmoUtil.countAmmo(maid) > 0;
        if (!hasAmmo) {
            return false;
        }
        if (main.getItem() instanceof GunItem) {
            MagazineContents mag = GunItem.getMagazine(main);
            if (mag.missing(MagazineCapacityHelper.getEffectiveCapacity(main)) > 0) {
                return true;
            }
        }
        if (isDual && off.getItem() instanceof GunItem) {
            return GunItem.getMagazine(off).missing(MagazineCapacityHelper.getEffectiveCapacity(off)) > 0;
        }
        return false;
    }
}
