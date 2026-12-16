package com.yumi.artificegunfumaids.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import io.redspace.irons_artifice.item.BulletContainerItem;
import io.redspace.irons_artifice.item.GunItem;
import io.redspace.irons_artifice.utils.IronsArtificeTags;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;

import java.util.IdentityHashMap;

/**
 * 女仆背包弹药计数与消耗工具：
 * - 同时统计并消耗女仆背包里的散装弹药与铁艺军械弹药盒（含本模组 512 发重型扩容弹药盒）；
 * - 使用 IdentityHashMap 对同一个 CombinedInvWrapper 视图去重，且每补够 1 颗/足额即立刻递减并终止循环，
 *   彻底杜绝背包里有多个弹药盒时同时扣除多个盒子的 Bug。
 */
public final class MaidAmmoUtil {

    public static int countAmmo(EntityMaid maid) {
        if (maid == null) {
            return 0;
        }
        CombinedInvWrapper inv = maid.getAvailableInv(true);
        IdentityHashMap<ItemStack, Boolean> seenPouches = new IdentityHashMap<>();
        int total = 0;
        for (int i = 0; i < inv.getSlots(); i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (s.isEmpty()) {
                continue;
            }
            if (s.is(IronsArtificeTags.AMMO)) {
                total += s.getCount();
            } else if (s.getItem() instanceof BulletContainerItem && s.getCount() == 1) {
                if (seenPouches.put(s, Boolean.TRUE) == null) {
                    total += BulletContainerItem.count(s);
                }
            }
        }
        return total;
    }

    public static int consumeAmmo(EntityMaid maid, int desired) {
        if (maid == null || desired <= 0) {
            return 0;
        }
        CombinedInvWrapper inv = maid.getAvailableInv(true);
        int remaining = desired;

        // 1. 优先消耗散装弹药
        for (int i = 0; i < inv.getSlots() && remaining > 0; i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (s.is(IronsArtificeTags.AMMO)) {
                int take = Math.min(remaining, s.getCount());
                inv.extractItem(i, take, false);
                remaining -= take;
            }
        }

        // 2. 散装不够时再顺序从单个弹药盒提取，扣足即停，绝不同时扣多个弹药盒
        if (remaining > 0) {
            IdentityHashMap<ItemStack, Boolean> seenPouches = new IdentityHashMap<>();
            for (int i = 0; i < inv.getSlots() && remaining > 0; i++) {
                ItemStack s = inv.getStackInSlot(i);
                if (s.getItem() instanceof BulletContainerItem
                        && s.getCount() == 1
                        && seenPouches.put(s, Boolean.TRUE) == null) {
                    int before = BulletContainerItem.count(s);
                    if (before <= 0) {
                        continue;
                    }
                    int drained = BulletContainerItem.drain(s, remaining);
                    int after = BulletContainerItem.count(s);
                    int actual = Math.max(0, Math.min(remaining, Math.max(drained, before - after)));
                    if (actual > 0) {
                        inv.setStackInSlot(i, s);
                        remaining -= actual;
                        if (remaining <= 0) {
                            break;
                        }
                    }
                }
            }
        }

        return desired - remaining;
    }

    public static boolean hasUsableGun(EntityMaid maid) {
        if (maid == null) {
            return false;
        }
        ItemStack main = maid.getMainHandItem();
        if (!(main.getItem() instanceof GunItem)) {
            return false;
        }
        if (!Config.MAID_CONSUME_AMMO.get()) {
            return true;
        }
        if (!GunItem.getMagazine(main).isEmpty() || GunItem.isReloading(main)) {
            return true;
        }
        if (DualWieldHelper.isDualWielding(maid)) {
            ItemStack off = maid.getOffhandItem();
            if (off.getItem() instanceof GunItem && (!GunItem.getMagazine(off).isEmpty() || GunItem.isReloading(off))) {
                return true;
            }
        }
        return countAmmo(maid) > 0;
    }

    private MaidAmmoUtil() {}
}
