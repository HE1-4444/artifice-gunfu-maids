package com.yumi.artificegunfumaids.compat.curios;

import com.yumi.artificegunfumaids.modifier.MagazineCapacityHelper;
import io.redspace.irons_artifice.advancement.GunCriteria;
import io.redspace.irons_artifice.api.ComposeShotEvent;
import io.redspace.irons_artifice.damage.DamageSources;
import io.redspace.irons_artifice.data.ShotComponents;
import io.redspace.irons_artifice.data.ValueModifier;
import io.redspace.irons_artifice.gun.ShotProfile;
import io.redspace.irons_artifice.item.CowboyHatItem;
import io.redspace.irons_artifice.item.GunItem;
import io.redspace.irons_artifice.item.GunplayManager;
import io.redspace.irons_artifice.item.MagazineContents;
import io.redspace.irons_artifice.item.ReloadState;
import io.redspace.irons_artifice.item.TricorneItem;
import io.redspace.irons_artifice.registry.IronsArtificeItems;
import io.redspace.irons_artifice.registry.IronsArtificeSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import top.theillusivec4.curios.api.CuriosApi;

/**
 * Curios 饰品栏帽子被动联动：
 * - 牛仔帽（Cowboy Hat）：戴在 Curios 头部饰品栏时照常触发“子弹击杀瞬间满弹装填”，不与原版头盔槽重复触发；
 * - 三角帽（Tricorne Hat）：戴在 Curios 头部饰品栏时照常触发“满弹匣第一发伤害 +25%”，并顺便兼容扩容弹仓的新满弹上限；
 * - 戴在 Curios 栏时不提供头盔护甲属性（见 CuriosCompatBootstrap）。
 */
public final class CuriosCompatEvents {

    private CuriosCompatEvents() {
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onBulletKill(LivingDeathEvent event) {
        if (!event.getSource().is(DamageSources.BULLET_DAMAGE_TYPE)
                || !(event.getSource().getEntity() instanceof LivingEntity attacker)) {
            return;
        }
        // 原版头盔槽已经佩戴牛仔帽时交由原生 CowboyHatItem 处理，避免触发两次
        if (attacker.getItemBySlot(EquipmentSlot.HEAD).is(IronsArtificeItems.COWBOY_HAT)) {
            return;
        }

        var curioOpt = CuriosApi.getCuriosInventory(attacker)
                .flatMap(inv -> inv.findFirstCurio(IronsArtificeItems.COWBOY_HAT.get()));
        if (curioOpt.isEmpty()) {
            return;
        }

        ItemStack hat = curioOpt.get().stack();
        ItemStack gun = attacker.getItemBySlot(EquipmentSlot.MAINHAND);
        if (!(gun.getItem() instanceof GunItem) || !MagazineContents.has(gun)) {
            return;
        }
        if (attacker instanceof Player player && player.getCooldowns().isOnCooldown(hat.getItem())) {
            return;
        }

        int cap = MagazineCapacityHelper.getEffectiveCapacity(gun);
        MagazineContents contents = MagazineContents.get(gun);
        if (contents.isFull(cap)) {
            return;
        }

        int missing = contents.missing(cap);
        MagazineContents.set(gun, contents.with(cap));
        attacker.level().playSound(
                null,
                attacker.getX(),
                attacker.getY(),
                attacker.getZ(),
                IronsArtificeSounds.INSTANT_RELOAD.get(),
                SoundSource.NEUTRAL,
                1.0F,
                1.0F
        );
        if (GunItem.isReloading(gun)) {
            ReloadState.remove(gun);
            GunplayManager.cancelGunAnimation(attacker, gun);
        }
        if (attacker instanceof Player player) {
            player.getCooldowns().addCooldown(hat.getItem(), CowboyHatItem.COOLDOWN_TICKS);
            player.displayClientMessage(
                    Component.translatable("item.irons_artifice.cowboy_hat.ability.gain_ammo", missing)
                            .withStyle(ChatFormatting.LIGHT_PURPLE),
                    true
            );
            if (player instanceof ServerPlayer serverPlayer) {
                GunCriteria.markInstaReload(serverPlayer);
            }
        }
    }

    @SubscribeEvent
    public static void onComposeShot(ComposeShotEvent event) {
        LivingEntity shooter = event.getEntity();
        if (shooter == null) {
            return;
        }
        ShotProfile profile = event.getShotProfile();
        ItemStack gunStack = profile.itemStack();
        int effectiveCap = MagazineCapacityHelper.getEffectiveCapacity(gunStack);
        if (effectiveCap <= 0 || profile.magazineContents().count() != effectiveCap) {
            return;
        }

        if (shooter.getItemBySlot(EquipmentSlot.HEAD).is(IronsArtificeItems.TRICORNE_HAT)) {
            // 原版 TricorneItem 只比较基础 gun.magazineCapacity()；若装了扩容弹仓致使新上限不同，由这里补齐首满弹加成
            if (effectiveCap != profile.gun().magazineCapacity()) {
                profile.modifyValue(
                        ShotComponents.DAMAGE,
                        new ValueModifier(TricorneItem.DAMAGE_BUFF_PERCENT, ValueModifier.Operation.MULTIPLY_TOTAL)
                );
            }
            return;
        }

        boolean hasCurioTricorne = CuriosApi.getCuriosInventory(shooter)
                .map(inv -> inv.isEquipped(IronsArtificeItems.TRICORNE_HAT.get()))
                .orElse(false);
        if (hasCurioTricorne) {
            profile.modifyValue(
                    ShotComponents.DAMAGE,
                    new ValueModifier(TricorneItem.DAMAGE_BUFF_PERCENT, ValueModifier.Operation.MULTIPLY_TOTAL)
            );
        }
    }
}
