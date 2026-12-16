package com.yumi.artificegunfumaids.compat.curios;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;

import java.util.function.BiPredicate;

/**
 * Curios 软联动安全桥接器：
 * 本类不导入任何 top.theillusivec4.curios.* 类，确保服务端或未安装 Curios 时也不会触发类加载异常。
 */
public final class CuriosCompatBridge {
    private static volatile BiPredicate<LivingEntity, Item> equippedCheck = (entity, item) -> false;

    private CuriosCompatBridge() {
    }

    public static void registerEquippedCheck(BiPredicate<LivingEntity, Item> check) {
        equippedCheck = check != null ? check : (entity, item) -> false;
    }

    public static boolean isEquipped(LivingEntity entity, Item item) {
        if (entity == null || item == null) {
            return false;
        }
        return equippedCheck.test(entity, item);
    }
}
