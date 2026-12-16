package com.yumi.artificegunfumaids.modifier;

import io.redspace.irons_artifice.item.GunItem;
import io.redspace.irons_artifice.item.MagazineContents;
import io.redspace.irons_artifice.menu.GunContainer;
import io.redspace.irons_artifice.modifier.ModifierItem;
import io.redspace.irons_artifice.registry.IronsArtificeItems;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * 枪械实际弹匣容量统一计算与装卸弹槽防溢出工具：
 * 所有装弹上限、HUD 显示、耐久条宽度与满弹校验均通过此工具读取实际有效容量。
 * 支持扩容弹槽（钢铁/下界合金）与减容快装弹槽（铜，80% 弹容且至少保留 1 发，永不归零）。
 */
public final class MagazineCapacityHelper {
    private MagazineCapacityHelper() {
    }

    public static int getEffectiveCapacity(ItemStack gunStack) {
        if (gunStack == null || gunStack.isEmpty() || !(gunStack.getItem() instanceof GunItem gunItem)) {
            return 0;
        }
        int base = Math.max(1, gunItem.magazineCapacity());
        GunContainer container = new GunContainer(gunStack);
        double positivePercent = 0.0;
        int positiveMinBonus = 0;
        double negativeMultiplier = 1.0;
        boolean hasNegative = false;

        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack modStack = container.getItem(i);
            if (modStack.getItem() instanceof ModifierItem modifierItem
                    && modifierItem.getModifier() instanceof ExtendedMagazineModifier ext) {
                double pct = ext.capacityBonusPercent();
                if (pct < 0.0) {
                    hasNegative = true;
                    negativeMultiplier *= Math.max(0.05, 1.0 + pct);
                } else {
                    positivePercent += pct;
                    positiveMinBonus += ext.minBonusRounds();
                }
            }
        }

        int expanded = base;
        if (positivePercent > 0.0 || positiveMinBonus > 0) {
            int scaledBonus = (int) Math.ceil(base * positivePercent - 1.0e-6);
            expanded = base + Math.max(positiveMinBonus, scaledBonus);
        }

        if (!hasNegative) {
            return Math.max(1, expanded);
        }

        // 减容按比例向下取整，但始终至少保留 1 发子弹，1 发单发武器绝不减为 0
        int reduced = (int) Math.floor(expanded * negativeMultiplier + 1.0e-6);
        return Math.max(1, reduced);
    }

    /**
     * 当玩家装上减容弹槽或摘下扩容弹槽导致上限变小时，将超出新上限的子弹安全钳制并退回背包，避免凭空损失。
     */
    public static void clampAndRefundOverflow(ItemStack gunStack, @Nullable Player player) {
        if (gunStack == null || !(gunStack.getItem() instanceof GunItem)) {
            return;
        }
        int effectiveCap = getEffectiveCapacity(gunStack);
        MagazineContents cur = GunItem.getMagazine(gunStack);
        if (cur.count() <= effectiveCap) {
            return;
        }

        int overflow = cur.count() - effectiveCap;
        GunItem.setMagazine(gunStack, cur.with(effectiveCap));

        if (player != null && !player.level().isClientSide() && !player.hasInfiniteMaterials() && overflow > 0) {
            int maxStack = IronsArtificeItems.BULLET.get().getDefaultMaxStackSize();
            int remaining = overflow;
            while (remaining > 0) {
                int chunk = Math.min(remaining, maxStack);
                player.getInventory().placeItemBackInInventory(new ItemStack(IronsArtificeItems.BULLET.get(), chunk));
                remaining -= chunk;
            }
        }
    }
}
