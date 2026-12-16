package com.yumi.artificegunfumaids.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import com.yumi.artificegunfumaids.dualwield.FocusPenaltyTracker;
import com.yumi.artificegunfumaids.dualwield.OffhandGunManager;
import com.yumi.artificegunfumaids.effect.FocusEffect;
import com.yumi.artificegunfumaids.luckycoin.LuckyCoinEntity;
import com.yumi.artificegunfumaids.luckycoin.LuckyCoinManager;
import com.yumi.artificegunfumaids.soulcoin.SoulfireCoinTracker;
import io.redspace.irons_artifice.data.FireMode;
import io.redspace.irons_artifice.entity.SoulfireCoin;
import io.redspace.irons_artifice.item.FireOutcome;
import io.redspace.irons_artifice.item.GunItem;
import io.redspace.irons_artifice.item.GunplayManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 巧械女仆核心射击行为：
 * 1. 每发子弹开火前必须通过 ClipContext.Block.COLLIDER 实弹射线校验（resolveClearAimPoint），杜绝隔墙/隔窗打空枪；
 * 2. 目标被半高方块遮挡胸口时自动改打头部等露出部位；完全被墙挡住时立刻停火并放下举枪状态，同时照常推进换弹；
 * 3. 双持手枪时采用「左右交替开火」机制，主副手可同时独立换弹。
 */
public class MaidGunShootBehavior extends Behavior<EntityMaid> {
    private int attackCooldown = -1;
    private int seeTime = 0;
    private boolean nextShotOffhand = false;
    private long nextLuckyCoinTossTick = 0L;

    public MaidGunShootBehavior() {
        super(Map.of(
                MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED,
                MemoryModuleType.ATTACK_TARGET, MemoryStatus.VALUE_PRESENT
        ), 1200);
    }

    @Override
    protected boolean checkExtraStartConditions(ServerLevel level, EntityMaid maid) {
        if (!MaidAmmoUtil.hasUsableGun(maid)) {
            return false;
        }
        return maid.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET)
                .filter(t -> t.isAlive()
                        && !t.isRemoved()
                        && t.level() == maid.level()
                        && MaidLineOfSightUtil.hasClearShotToEntity(maid, t))
                .isPresent();
    }

    @Override
    protected boolean canStillUse(ServerLevel level, EntityMaid maid, long gameTime) {
        return ArtificeGunTask.holdingGun(maid)
                && maid.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET)
                .filter(t -> t.isAlive() && !t.isRemoved() && t.level() == maid.level())
                .isPresent();
    }

    @Override
    protected void start(ServerLevel level, EntityMaid maid, long gameTime) {
        maid.setSwingingArms(true);
    }

    @Override
    protected void tick(ServerLevel level, EntityMaid maid, long gameTime) {
        var targetOpt = maid.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET);
        if (targetOpt.isEmpty()) {
            return;
        }
        LivingEntity target = targetOpt.get();
        if (!target.isAlive() || target.isRemoved() || target.level() != maid.level()) {
            return;
        }

        MaidCombatBonus bonus = MaidCombatBonus.of(maid);
        boolean isDual = DualWieldHelper.isDualWielding(maid);
        double focusRecovery = bonus.focusRecoveryMultiplier() * FocusEffect.getRecoverySpeedMultiplier(maid);
        FocusPenaltyTracker.tickRecovery(maid, isDual, focusRecovery);

        // 即使当前正在绕墙走位，也要持续推进主副手换弹进度；若正用副手进食则暂不干扰副手
        MaidReloadHelper.tickMainHandReload(maid, bonus, false);
        if (!(maid.isUsingItem() && !(maid.getOffhandItem().getItem() instanceof GunItem))) {
            MaidReloadHelper.tickOffhandReload(maid, isDual, false);
        }

        Vec3 clearAim = MaidLineOfSightUtil.resolveClearAimPoint(maid, target, bonus);
        if (clearAim == null) {
            // 实弹射线完全被方块遮挡：立刻放下瞄准、绝不隔墙开枪，也不把头强行锁在墙上
            seeTime = Math.min(0, seeTime) - 1;
            maid.setAiming(false);
            return;
        }

        seeTime = Math.max(0, seeTime) + 1;
        maid.setAiming(true);
        maid.getLookControl().setLookAt(clearAim.x, clearAim.y, clearAim.z, 35.0f, 35.0f);
        maid.yBodyRot = maid.yHeadRot;

        // 若女仆手持幸运硬币改装件且当前有可用储币、有实弹、附近无待补射的己方硬币，则主动朝敌人方向抛币
        tryMaidTossLuckyCoin(level, maid, gameTime, target, clearAim, isDual);

        // 优先尝试补射自己打出的可见未击中硬币（同时兼容魂火硬币与幸运硬币，最多试射 1 枪）
        Entity coinTarget = null;
        Vec3 effectiveAim = clearAim;
        if (attackCooldown <= 1) {
            coinTarget = findShootableOwnCoin(level, maid, bonus);
            if (coinTarget != null) {
                Vec3 coinPos = coinTarget.getBoundingBox().getCenter();
                if (coinTarget instanceof LuckyCoinEntity) {
                    coinPos = coinPos.add(coinTarget.getDeltaMovement().scale(1.1));
                }
                if (MaidLineOfSightUtil.hasClearLine(level, maid.getEyePosition(), coinPos)) {
                    effectiveAim = coinPos;
                    maid.getLookControl().setLookAt(coinPos.x, coinPos.y, coinPos.z, 45.0f, 45.0f);
                } else {
                    coinTarget = null;
                }
            }
        }

        handleCombatFireCycle(level, maid, gameTime, target, effectiveAim, coinTarget, bonus, isDual);
    }

    private void tryMaidTossLuckyCoin(
            ServerLevel level,
            EntityMaid maid,
            long gameTime,
            LivingEntity target,
            Vec3 clearAim,
            boolean isDual
    ) {
        if (gameTime < nextLuckyCoinTossTick || !LuckyCoinManager.hasReadyCoinForLiving(maid)) {
            return;
        }
        // 目标贴脸太近时不抛硬币，直接射击保命
        double distSqr = maid.distanceToSqr(target);
        if (distSqr < 4.0 * 4.0 || distSqr > 32.0 * 32.0) {
            return;
        }
        // 确保当前至少有一把枪已装好实弹且未在换弹，抛完马上能补射
        ItemStack mainStack = maid.getMainHandItem();
        boolean mainLoaded = mainStack.getItem() instanceof GunItem
                && !GunItem.isReloading(mainStack)
                && !GunItem.getMagazine(mainStack).isEmpty();
        ItemStack offStack = maid.getOffhandItem();
        boolean offLoaded = isDual
                && offStack.getItem() instanceof GunItem
                && !GunItem.isReloading(offStack)
                && !GunItem.getMagazine(offStack).isEmpty();
        if (!mainLoaded && !offLoaded) {
            return;
        }
        // 空中已经有该女仆自己抛出的未触发幸运硬币时暂不连抛
        boolean hasActiveOwnLuckyCoin = !level.getEntitiesOfClass(
                LuckyCoinEntity.class,
                maid.getBoundingBox().inflate(24.0),
                c -> c.isAlive() && !c.isRemoved() && !c.isTriggered() && maid.getUUID().equals(c.getOwnerUuid())
        ).isEmpty();
        if (hasActiveOwnLuckyCoin) {
            return;
        }
        Vec3 aimDir = clearAim.subtract(maid.getEyePosition());
        if (LuckyCoinManager.tryTossCoinForLiving(level, maid, aimDir)) {
            nextLuckyCoinTossTick = gameTime + 35L;
            // 稍候 6 tick 待硬币过武装期并飞到最佳弧顶后立刻精准补射
            attackCooldown = Math.max(attackCooldown, 6);
        }
    }

    @Nullable
    private static Entity findShootableOwnCoin(ServerLevel level, EntityMaid maid, MaidCombatBonus bonus) {
        double range = Math.min(32.0, bonus.attackRange());
        List<LuckyCoinEntity> luckyCoins = level.getEntitiesOfClass(
                LuckyCoinEntity.class,
                maid.getBoundingBox().inflate(range),
                c -> c.isAlive()
                        && !c.isRemoved()
                        && !c.isInvulnerable()
                        && !c.isTriggered()
                        && maid.getUUID().equals(c.getOwnerUuid())
                        && !SoulfireCoinTracker.isHitOrAttemptedBy(maid.getUUID(), c.getUUID())
                        && MaidLineOfSightUtil.hasClearLine(level, maid.getEyePosition(), c.getBoundingBox().getCenter())
        );
        if (!luckyCoins.isEmpty()) {
            return luckyCoins.stream().min(Comparator.comparingDouble(maid::distanceToSqr)).orElse(null);
        }

        List<SoulfireCoin> soulCoins = level.getEntitiesOfClass(
                SoulfireCoin.class,
                maid.getBoundingBox().inflate(range),
                c -> c.isAlive()
                        && !c.isRemoved()
                        && !c.isInvulnerable()
                        && SoulfireCoinTracker.isOwnedBy(c.getUUID(), maid.getUUID())
                        && !SoulfireCoinTracker.isHitOrAttemptedBy(maid.getUUID(), c.getUUID())
                        && MaidLineOfSightUtil.hasClearLine(level, maid.getEyePosition(), c.getBoundingBox().getCenter())
        );
        return soulCoins.stream().min(Comparator.comparingDouble(maid::distanceToSqr)).orElse(null);
    }

    @Override
    protected void stop(ServerLevel level, EntityMaid maid, long gameTime) {
        seeTime = 0;
        attackCooldown = -1;
        nextShotOffhand = false;
        maid.setAiming(false);
        maid.setSwingingArms(false);
    }

    private void handleCombatFireCycle(
            ServerLevel level,
            EntityMaid maid,
            long gameTime,
            LivingEntity target,
            Vec3 aimPoint,
            @Nullable Entity coinTarget,
            MaidCombatBonus bonus,
            boolean isDual
    ) {
        ItemStack mainStack = maid.getMainHandItem();
        if (!(mainStack.getItem() instanceof GunItem mainGun)) {
            return;
        }

        if (--attackCooldown > 0) {
            if (attackCooldown <= 5) {
                MaidGunMoveBehavior.markAimSlow(maid, gameTime + 5);
            }
            return;
        }

        Vec3 aimDir = aimPoint.subtract(maid.getEyePosition());
        if (aimDir.lengthSqr() < 1e-6) {
            aimDir = maid.getLookAngle();
        } else {
            aimDir = aimDir.normalize();
        }

        if (!isDual) {
            boolean mainReady = !GunItem.isReloading(mainStack) && !GunItem.getMagazine(mainStack).isEmpty();
            if (!mainReady) {
                attackCooldown = GunItem.isReloading(mainStack) ? 4 : 16;
                if (attackCooldown == 16 && Config.MAID_CONSUME_AMMO.get() && MaidAmmoUtil.countAmmo(maid) <= 0) {
                    maid.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
                    MaidCombatTracker.clear(maid);
                    MaidLineOfSightUtil.resetCombatMotion(maid, target);
                }
                return;
            }
            MaidGunMoveBehavior.markAimSlow(maid, gameTime + 5);
            FireOutcome outcome = GunplayManager.tryFire(maid, aimDir);
            if (outcome == FireOutcome.FIRED) {
                if (coinTarget != null) {
                    // 每枚硬币最多尝试射击 1 次，避免未命中或弹开时陷入死循环
                    SoulfireCoinTracker.markAttempted(maid.getUUID(), coinTarget.getUUID());
                } else {
                    MaidCombatTracker.recordShotFired(maid, target, gameTime);
                }
            }
            attackCooldown = computeCooldown(level, maid, mainGun, outcome, bonus, false);
            return;
        }

        // 双持手枪：左右手轮流开火；若轮到的一手正在换弹或打空，自动切换另一手先打
        ItemStack offStack = maid.getOffhandItem();
        boolean mainReady = !GunItem.isReloading(mainStack) && !GunItem.getMagazine(mainStack).isEmpty();
        boolean offReady = offStack.getItem() instanceof GunItem
                && !GunItem.isReloading(offStack)
                && !GunItem.getMagazine(offStack).isEmpty();

        if (!mainReady && !offReady) {
            boolean eitherReloading = GunItem.isReloading(mainStack) || GunItem.isReloading(offStack);
            if (!eitherReloading && Config.MAID_CONSUME_AMMO.get() && MaidAmmoUtil.countAmmo(maid) <= 0) {
                maid.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
                MaidCombatTracker.clear(maid);
                MaidLineOfSightUtil.resetCombatMotion(maid, target);
                attackCooldown = 20;
            } else {
                attackCooldown = 4;
            }
            return;
        }

        boolean useOffhand = (mainReady && offReady) ? nextShotOffhand : offReady;
        MaidGunMoveBehavior.markAimSlow(maid, gameTime + 5);

        FireOutcome outcome;
        GunItem firedGun;
        if (useOffhand) {
            outcome = OffhandGunManager.tryFireOffhand(maid, aimDir);
            firedGun = (GunItem) offStack.getItem();
        } else {
            outcome = GunplayManager.tryFire(maid, aimDir);
            firedGun = mainGun;
        }

        if (outcome == FireOutcome.FIRED) {
            if (coinTarget != null) {
                SoulfireCoinTracker.markAttempted(maid.getUUID(), coinTarget.getUUID());
            } else {
                MaidCombatTracker.recordShotFired(maid, target, gameTime);
            }
            nextShotOffhand = !useOffhand;
        }
        attackCooldown = computeCooldown(level, maid, firedGun, outcome, bonus, true);
    }

    private static int computeCooldown(
            ServerLevel level,
            EntityMaid maid,
            GunItem firedGun,
            FireOutcome outcome,
            MaidCombatBonus bonus,
            boolean dualAlternating
    ) {
        return switch (outcome) {
            case FIRED -> {
                boolean isAuto = firedGun.getGun().fireMode() == FireMode.AUTO;
                int baseCd = isAuto ? 3 : 10 + level.random.nextInt(4);
                float dualScale = dualAlternating ? 0.65f : 1.0f;
                double focusRateBoost = FocusEffect.getRecoverySpeedMultiplier(maid);
                yield Math.max(2, (int) Math.round((baseCd * bonus.fireIntervalScale() * dualScale) / focusRateBoost));
            }
            case FIRE_DELAY_ACTIVE -> 2;
            case RELOADING -> 4;
            default -> 10;
        };
    }
}
