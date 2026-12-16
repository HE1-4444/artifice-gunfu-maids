package com.yumi.artificegunfumaids.modifier;

import com.yumi.artificegunfumaids.effect.OpenWoundEvents;
import io.redspace.irons_artifice.api.ComposeShotEvent;
import io.redspace.irons_artifice.damage.DamageSources;
import io.redspace.irons_artifice.data.ShotComponents;
import io.redspace.irons_artifice.data.ValueModifier;
import io.redspace.irons_artifice.entity.Bullet;
import io.redspace.irons_artifice.item.GunItem;
import io.redspace.irons_artifice.menu.GunContainer;
import io.redspace.irons_artifice.modifier.ModifierItem;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * 弹头与弹槽配件事件结算：
 * 1. 单发武器安装铜制快装弹槽时，折算为 125% 装填速度与 105% 子弹速度（抵消多发武器专属射速加成）；
 * 2. 空尖弹头（HOLLOW_POINT）：命中对目标施加/叠加「开放创伤」药水效果（3 秒起手、再中 +2 秒、超 10 秒升 II 级，整合减速、减疗与目标受伤倍率）；
 * 3. 空心弹头（HOLLOW_CORE）：对无护甲目标 +25% 伤害、对有护甲目标 -20% 伤害。
 */
public final class BulletModifierEvents {

    private BulletModifierEvents() {
    }

    /**
     * 单发武器（基础弹容 <= 1）安装铜制快装弹槽时的特殊属性折算：
     * - 无法把 1 发弹匣再减容，因此在原有 +40% 装弹加成基础上减 15%（折算为 125% 装填速度）；
     * - 抵消多发武器专属的 +10% 射速加成，改为赋予 +5% 子弹速度（105% 弹速）。
     */
    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void onComposeShot(ComposeShotEvent event) {
        ItemStack gunStack = event.getShotProfile().itemStack();
        if (gunStack == null || gunStack.isEmpty() || !(gunStack.getItem() instanceof GunItem gunItem)) {
            return;
        }
        if (gunItem.magazineCapacity() > 1) {
            return;
        }
        GunContainer container = new GunContainer(gunStack);
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack modStack = container.getItem(i);
            if (modStack.getItem() instanceof ModifierItem modifierItem
                    && modifierItem.getModifier() instanceof ExtendedMagazineModifier ext) {
                if (ext.singleShotReloadPenalty() > 1.0e-6 && ext.reloadSpeedDelta() > 0.0) {
                    double baseFactor = 1.0 + ext.reloadSpeedDelta();
                    double reducedFactor = 1.0 + Math.max(0.0, ext.reloadSpeedDelta() - ext.singleShotReloadPenalty());
                    double adjustDelta = (reducedFactor / baseFactor) - 1.0;
                    if (Math.abs(adjustDelta) > 1.0e-6) {
                        event.getShotProfile().modifyValue(
                                ShotComponents.RELOAD_SPEED_MULTIPLIER,
                                new ValueModifier(adjustDelta, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.HARMFUL)
                        );
                    }
                }
                // 单发武器将射速加成抵消回 100%，并替换为子弹速度加成（如 105%）
                if (Math.abs(ext.fireRateDelta()) > 1.0e-6 && Math.abs(ext.singleShotBulletSpeedDelta()) > 1.0e-6) {
                    double baseFireFactor = 1.0 + ext.fireRateDelta();
                    if (baseFireFactor > 1.0e-6) {
                        double cancelFireDelta = (1.0 / baseFireFactor) - 1.0;
                        event.getShotProfile().modifyValue(
                                ShotComponents.FIRE_RATE,
                                new ValueModifier(cancelFireDelta, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.HARMFUL)
                        );
                    }
                    event.getShotProfile().modifyValue(
                            ShotComponents.BULLET_SPEED,
                            new ValueModifier(ext.singleShotBulletSpeedDelta(), ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.BENEFICIAL)
                    );
                }
            }
        }
    }

    /**
     * 优先级设为 NORMAL（晚于 OpenWoundEvents 的 HIGH 受伤倍率结算），
     * 确保目标先按当前已有的开放创伤等级结算易伤，再由本次空尖弹命中施加/叠加新的开放创伤时长与等级。
     */
    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().is(DamageSources.SOUL_DAMAGE_TYPE)) {
            return;
        }
        if (!(event.getSource().getDirectEntity() instanceof Bullet bullet)) {
            return;
        }

        LivingEntity target = event.getEntity();
        if (target.level().isClientSide() || event.getAmount() <= 0.0F) {
            return;
        }

        // 空尖弹头：命中施加/叠加「开放创伤」（整合移速降低、阻断自然回血、治疗降至 1/3 与目标受伤倍率）
        double hollowPoint = bullet.getProfile().value(CustomShotComponents.HOLLOW_POINT);
        if (hollowPoint > 0.0) {
            OpenWoundEvents.applyFromHollowPoint(target);
        }

        // 空心弹头（原旧版空尖弹效果）：无护甲 +25%，有护甲 -20%
        double hollowCore = bullet.getProfile().value(CustomShotComponents.HOLLOW_CORE);
        if (hollowCore > 0.0) {
            int armor = target.getArmorValue();
            float multiplier = armor <= 0 ? 1.25F : 0.80F;
            event.setAmount(event.getAmount() * multiplier);
        }
    }
}
