package com.yumi.artificegunfumaids.effect;

import io.redspace.irons_artifice.api.ComposeShotEvent;
import io.redspace.irons_artifice.data.ShotComponents;
import io.redspace.irons_artifice.data.ValueModifier;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;

/**
 * 「专注」药水效果的枪械属性事件桥接：
 * 在 Iron's Artifice 合成 ShotProfile 时为任意持枪实体（玩家/女仆）注入：
 * - 每级 -0.2 点子弹散射（沿用铁艺军械官方 Operation.ADD 写法，下限由 GunplayManager 自动钳制至 >= 0）；
 * - 每级 +10% 射速与 +10% 装填速度。
 */
public final class FocusEffectEvents {

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void onComposeShot(ComposeShotEvent event) {
        LivingEntity shooter = event.getEntity();
        int level = FocusEffect.getLevel(shooter);
        if (level <= 0) {
            return;
        }

        double bonus = level * FocusEffect.PER_LEVEL_STEP;
        double spreadReductionAdd = level * FocusEffect.SPREAD_REDUCTION_PER_LEVEL_ADD;

        // 1. 降低子弹散射：沿用铁艺军械官方 ADD 写法，每级 -0.2 点散射
        event.getShotProfile().modifyValue(
                ShotComponents.SPREAD,
                new ValueModifier(-spreadReductionAdd, ValueModifier.Operation.ADD, ValueModifier.Type.BENEFICIAL)
        );

        // 2. 增加射速：FIRE_RATE 位于 fireDelayTicks 的分母，正向加成即缩短射击间隔（每级 +10%）
        event.getShotProfile().modifyValue(
                ShotComponents.FIRE_RATE,
                new ValueModifier(bonus, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.BENEFICIAL)
        );

        // 3. 加快填装速度：RELOAD_SPEED_MULTIPLIER 正向加成即缩短换弹耗时（每级 +10%）
        event.getShotProfile().modifyValue(
                ShotComponents.RELOAD_SPEED_MULTIPLIER,
                new ValueModifier(bonus, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.BENEFICIAL)
        );
    }

    private FocusEffectEvents() {
    }
}
