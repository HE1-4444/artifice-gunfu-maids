package com.yumi.artificegunfumaids.mixin;

import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.deadeye.DeadEyeManager;
import com.yumi.artificegunfumaids.deadeye.SuspendedBulletManager;
import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import com.yumi.artificegunfumaids.dualwield.DualWieldSyncRecoilTracker;
import com.yumi.artificegunfumaids.dualwield.FocusPenaltyTracker;
import com.yumi.artificegunfumaids.dualwield.OffhandGunManager;
import com.yumi.artificegunfumaids.modifier.MagazineCapacityHelper;
import io.redspace.irons_artifice.data.RecoilState;
import io.redspace.irons_artifice.data.ReloadResult;
import io.redspace.irons_artifice.gun.GunProfile;
import io.redspace.irons_artifice.gun.ShotProfile;
import io.redspace.irons_artifice.item.GunItem;
import io.redspace.irons_artifice.item.GunplayManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 1. Dead Eye 激活期间放行 GunplayManager.fireShot 正常生成 Bullet（不取消、不丢后段逻辑），
 *    并用 SuspendedBulletManager 捕获刚射出的实弹悬停在枪口前方，技能结束时再瞬间齐飞；
 * 2. Dead Eye 激活期间压平 getSpreadForEntity 的移动散布惩罚，避免走射时失准；
 * 3. 玩家按 R 换弹主手且双持手枪时，同步开启副手换弹。
 */
@Mixin(GunplayManager.class)
public abstract class GunplayManagerMixin {

    @Inject(method = "fireShot", at = @At("HEAD"))
    private static void artificeGunFuMaids$beginDeadEyeBulletCapture(
            ServerLevel level,
            LivingEntity shooter,
            Vec3 origin,
            Vec3 direction,
            ShotProfile profile,
            CallbackInfo ci
    ) {
        if (shooter instanceof ServerPlayer serverPlayer && DeadEyeManager.isPlayerActiveDeadEye(serverPlayer)) {
            SuspendedBulletManager.beginCapture(serverPlayer);
            DeadEyeManager.onActiveShotFired(serverPlayer);
        }
    }

    @Inject(method = "fireShot", at = @At("RETURN"))
    private static void artificeGunFuMaids$endDeadEyeBulletCapture(
            ServerLevel level,
            LivingEntity shooter,
            Vec3 origin,
            Vec3 direction,
            ShotProfile profile,
            CallbackInfo ci
    ) {
        SuspendedBulletManager.endCapture();
    }

    @Inject(method = "getSpreadForEntity", at = @At("RETURN"), cancellable = true)
    private static void artificeGunFuMaids$flattenSpreadInDeadEye(
            ShotProfile shotProfile,
            Entity entity,
            CallbackInfoReturnable<Float> cir
    ) {
        if (!(entity instanceof LivingEntity living)) {
            return;
        }
        if (DeadEyeManager.isEntityInActiveDeadEye(living)) {
            cir.setReturnValue(Math.min(cir.getReturnValue(), 0.15F));
            return;
        }
        // 死神之眼冷却期间或索敌准备期间，按住右键使用死眼瞄具开镜同样享受光学瞄准扩散收束
        if (!DualWieldHelper.isDualWielding(living)
                && living.isUsingItem()
                && living.getUsedItemHand() == InteractionHand.MAIN_HAND
                && DualWieldHelper.hasDeadEyeOptic(living.getUseItem())) {
            cir.setReturnValue(cir.getReturnValue() * 0.45F);
        }
    }

    @Inject(method = "attemptStartReload", at = @At("TAIL"))
    private static void artificeGunFuMaids$syncOffhandReload(
            LivingEntity entity,
            ItemStack mainStack,
            CallbackInfoReturnable<ReloadResult> cir
    ) {
        if (entity == null || entity.level().isClientSide()) {
            return;
        }
        if (!mainStack.equals(entity.getMainHandItem())) {
            return;
        }
        if (DualWieldHelper.isDualWielding(entity)) {
            boolean consumeAmmo = (entity instanceof Player) || Config.MAID_CONSUME_AMMO.get();
            OffhandGunManager.startOffhandReload(entity, consumeAmmo, null);
        }
    }

    @Redirect(
            method = "attemptFinishReload",
            at = @At(value = "INVOKE", target = "Lio/redspace/irons_artifice/item/GunItem;magazineCapacity()I")
    )
    private static int artificeGunFuMaids$finishReloadCapacity(GunItem gunItem, LivingEntity living, ItemStack gun, int roundsToLoad) {
        return MagazineCapacityHelper.getEffectiveCapacity(gun);
    }

    @Redirect(
            method = "attemptStartReload",
            at = @At(value = "INVOKE", target = "Lio/redspace/irons_artifice/item/GunItem;magazineCapacity()I")
    )
    private static int artificeGunFuMaids$startReloadCapacity(GunItem gunItem, LivingEntity living, ItemStack gun) {
        return MagazineCapacityHelper.getEffectiveCapacity(gun);
    }

    @Redirect(
            method = "tryFire",
            at = @At(
                    value = "INVOKE",
                    target = "Lio/redspace/irons_artifice/data/RecoilState;current(Lnet/minecraft/world/entity/LivingEntity;J)Lio/redspace/irons_artifice/data/RecoilState;"
            )
    )
    private static RecoilState artificeGunFuMaids$resolveMainHandSyncRecoil(LivingEntity shooter, long now) {
        // 双枪 0.25 秒同步激发兼容：若副手刚刚开火，主手不吃副手那一发刚写入的后坐偏移
        return DualWieldSyncRecoilTracker.resolveRecoilForShot(shooter, now, InteractionHand.MAIN_HAND);
    }

    @Redirect(
            method = "tryFire",
            at = @At(
                    value = "INVOKE",
                    target = "Lio/redspace/irons_artifice/data/RecoilState;addImpulse(Lnet/minecraft/world/entity/LivingEntity;JLio/redspace/irons_artifice/gun/ShotProfile;)V"
            )
    )
    private static void artificeGunFuMaids$recordMainHandSyncRecoil(LivingEntity shooter, long now, ShotProfile shotProfile) {
        // 先快照聚焦失稳（此时 GunShootEvent.Post 尚未叠加本发失稳），再写入原版后坐并记录同步窗口
        float preShotInstability = FocusPenaltyTracker.getInstability(shooter);
        RecoilState.addImpulse(shooter, now, shotProfile);
        DualWieldSyncRecoilTracker.recordShotImpulse(shooter, now, InteractionHand.MAIN_HAND, shotProfile, preShotInstability);
    }

    @Redirect(
            method = "fireShot",
            at = @At(value = "INVOKE", target = "Lio/redspace/irons_artifice/gun/GunProfile;magazineCapacity()I")
    )
    private static int artificeGunFuMaids$fireShotFullMagCapacity(
            GunProfile gunProfile,
            ServerLevel level,
            LivingEntity shooter,
            Vec3 origin,
            Vec3 direction,
            ShotProfile profile
    ) {
        return MagazineCapacityHelper.getEffectiveCapacity(profile.itemStack());
    }
}
