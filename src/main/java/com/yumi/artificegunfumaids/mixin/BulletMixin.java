package com.yumi.artificegunfumaids.mixin;

import com.yumi.artificegunfumaids.deadeye.SuspendedBulletManager;
import com.yumi.artificegunfumaids.dualwield.OffhandGunManager;
import com.yumi.artificegunfumaids.luckycoin.BulletRicochetBridge;
import com.yumi.artificegunfumaids.luckycoin.LuckyCoinEvents;
import com.yumi.artificegunfumaids.soulcoin.SoulfireCoinTracker;
import io.redspace.irons_artifice.entity.Bullet;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 镜像副手子弹前几 tick 的弹道拖尾起点偏移：
 * Iron's Artifice 原版 Bullet.tick() 在 tickCount < 5 时固定向右侧偏移 +0.25*right 生成粒子轨迹。
 * 当该发子弹由左手的副手手枪打出时，我们把左右偏移反转成从左手枪口延伸出来再慢慢收敛到准星弹道上。
 */
@Mixin(Bullet.class)
public abstract class BulletMixin implements BulletRicochetBridge {
    private static final ThreadLocal<Boolean> MIRRORING_TRAIL = ThreadLocal.withInitial(() -> Boolean.FALSE);

    @Shadow
    private static EntityDataAccessor<Integer> DATA_RICOCHET;

    @Shadow
    private void emitTrail(ServerLevel level, Vec3 from, Vec3 to) {}

    @Override
    public int artificeGunFuMaids$getRemainingRicochets() {
        Bullet self = (Bullet) (Object) this;
        Integer rem = self.getEntityData().get(DATA_RICOCHET);
        return rem != null ? Math.max(0, rem) : 0;
    }

    @Override
    public boolean artificeGunFuMaids$consumeOneRicochet() {
        Bullet self = (Bullet) (Object) this;
        int rem = artificeGunFuMaids$getRemainingRicochets();
        if (rem <= 0) {
            return false;
        }
        self.getEntityData().set(DATA_RICOCHET, rem - 1);
        return true;
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void artificeGunFuMaids$holdSuspendedBullet(CallbackInfo ci) {
        Bullet self = (Bullet) (Object) this;
        if (SuspendedBulletManager.isSuspended(self)) {
            SuspendedBulletManager.tickSuspendedBullet(self);
            ci.cancel();
            return;
        }
        // 幸运硬币弹射出的子弹维持无重力并向已锁定的合法目标校准弹道
        LuckyCoinEvents.tickGuidedBullet(self);
    }

    /**
     * 1. 死神之眼齐发释放的悬停实弹命中实体前重置目标受击无敌帧（invulnerableTime），
     *    避免同帧或短时间内齐飞命中的多发死眼子弹被原版 10 tick 无敌帧保护吞伤；
     * 2. 命中任何非硬币实体时立即解除幸运硬币的持续弹道引导，彻底防止搭配穿透/弹射子弹时掉头卡在敌人身上反复穿刺。
     */
    @Inject(method = "onHitEntity", at = @At("HEAD"))
    private void artificeGunFuMaids$onBulletHitEntityHead(EntityHitResult hitResult, CallbackInfo ci) {
        Bullet self = (Bullet) (Object) this;
        if (self.level().isClientSide()) {
            return;
        }
        Entity hitEntity = hitResult.getEntity();
        // 命中实际敌人/生物后立刻松开硬币强制引导，让穿透/弹射子弹按正常物理飞出，绝不掉头反复扎同一目标
        LuckyCoinEvents.onGuidedBulletHitEntity(self, hitEntity);

        if (!SuspendedBulletManager.isDeadEyeReleasedBullet(self)) {
            return;
        }
        LivingEntity living = hitEntity instanceof LivingEntity l ? l
                : (hitEntity instanceof PartEntity<?> part && part.getParent() instanceof LivingEntity pl ? pl : null);
        if (living != null && living.isAlive()) {
            living.invulnerableTime = 0;
        }
    }

    @Inject(method = "onHit", at = @At("HEAD"))
    private void artificeGunFuMaids$captureCoinSpawnerOwner(HitResult hitResult, CallbackInfo ci) {
        Bullet self = (Bullet) (Object) this;
        Entity owner = self.getOwner();
        SoulfireCoinTracker.setCurrentHittingOwner(owner != null ? owner.getUUID() : null);
    }

    @Inject(method = "onHit", at = @At("RETURN"))
    private void artificeGunFuMaids$clearCoinSpawnerOwner(HitResult hitResult, CallbackInfo ci) {
        SoulfireCoinTracker.setCurrentHittingOwner(null);
    }

    @Inject(method = "emitTrail", at = @At("HEAD"), cancellable = true)
    private void artificeGunFuMaids$mirrorOffhandTrailOrigin(ServerLevel level, Vec3 from, Vec3 to, CallbackInfo ci) {
        if (MIRRORING_TRAIL.get()) {
            return;
        }
        Bullet self = (Bullet) (Object) this;
        if (!OffhandGunManager.isOffhandBullet(self)) {
            return;
        }

        int tc = self.tickCount;
        if (tc >= Bullet.TRAIL_COMPENSATION_TICKS) {
            OffhandGunManager.unmarkOffhandBullet(self);
            return;
        }

        boolean offhandIsLeft = !(self.getOwner() instanceof LivingEntity living)
                || living.getMainArm() == HumanoidArm.RIGHT;
        if (!offhandIsLeft) {
            return;
        }

        Vec3 motion = self.getDeltaMovement();
        Vec3 flatRight = motion.cross(new Vec3(0.0, 1.0, 0.0));
        if (flatRight.lengthSqr() < 1.0e-6) {
            return;
        }
        flatRight = flatRight.normalize();

        double startWeight = Math.max(0.0, 1.0 - (tc / (double) Bullet.TRAIL_COMPENSATION_TICKS));
        double endWeight = Math.max(0.0, 1.0 - ((tc + 1) / (double) Bullet.TRAIL_COMPENSATION_TICKS));
        Vec3 mirroredFrom = from.subtract(flatRight.scale(0.5 * startWeight));
        Vec3 mirroredTo = to.subtract(flatRight.scale(0.5 * endWeight));

        MIRRORING_TRAIL.set(Boolean.TRUE);
        try {
            emitTrail(level, mirroredFrom, mirroredTo);
        } finally {
            MIRRORING_TRAIL.set(Boolean.FALSE);
        }
        ci.cancel();
    }
}
