package com.yumi.artificegunfumaids.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import io.redspace.irons_artifice.gun.ArmPoseKind;
import io.redspace.irons_artifice.item.GunItem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 巧械女仆战术绕圈走位控制（对齐车万女仆 GunAttackStrafingTask）：
 * - 强制要求 WALK_TARGET 为空（VALUE_ABSENT），绝不与隔墙寻路追击或跟随主人移动冲突；
 * - 仅在已有实弹射线且位于理想交战射程内时启动 MoveControl.strafe 围绕目标横移输出；
 * - 若目标突然躲到墙后或离开射程，立即退出并清零 strafe，让 MaidGunApproachBehavior 接管绕墙寻路；
 * - 保留悬崖跌落检测，并加入主人/据点牵引上限保护，防止拉扯过远后发呆。
 */
public class MaidGunMoveBehavior extends Behavior<EntityMaid> {
    private static final Map<UUID, Long> AIM_SLOW_UNTIL = new ConcurrentHashMap<>();

    private int strafingTime = -1;
    private boolean strafingClockwise = false;
    private boolean strafingBackwards = false;

    public MaidGunMoveBehavior() {
        super(Map.of(
                MemoryModuleType.WALK_TARGET, MemoryStatus.VALUE_ABSENT,
                MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED,
                MemoryModuleType.ATTACK_TARGET, MemoryStatus.VALUE_PRESENT
        ), 1200);
    }

    public static void markAimSlow(EntityMaid maid, long untilTick) {
        if (maid != null) {
            if (AIM_SLOW_UNTIL.size() > 256) {
                AIM_SLOW_UNTIL.clear();
            }
            AIM_SLOW_UNTIL.put(maid.getUUID(), untilTick);
        }
    }

    @Override
    protected boolean checkExtraStartConditions(ServerLevel level, EntityMaid maid) {
        if (maid.isOrderedToSit() || maid.isPassenger() || !ArtificeGunTask.holdingGun(maid)) {
            return false;
        }
        return hasVisibleInRangeTarget(maid);
    }

    @Override
    protected boolean canStillUse(ServerLevel level, EntityMaid maid, long gameTime) {
        if (maid.isOrderedToSit()
                || maid.isPassenger()
                || !ArtificeGunTask.holdingGun(maid)
                || maid.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET)) {
            return false;
        }
        return hasVisibleInRangeTarget(maid);
    }

    private static boolean hasVisibleInRangeTarget(EntityMaid maid) {
        LivingEntity target = maid.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
        if (target == null || !target.isAlive() || target.isRemoved() || target.level() != maid.level()) {
            return false;
        }
        double maxRange = MaidCombatBonus.of(maid).attackRange() * 0.92;
        return maid.distanceTo(target) <= maxRange && MaidLineOfSightUtil.hasClearShotToEntity(maid, target);
    }

    @Override
    protected void start(ServerLevel level, EntityMaid maid, long gameTime) {
        strafingTime = 0;
        strafingClockwise = maid.getRandom().nextBoolean();
        strafingBackwards = false;
        maid.setSwingingArms(true);
    }

    @Override
    protected void stop(ServerLevel level, EntityMaid maid, long gameTime) {
        strafingTime = -1;
        maid.getMoveControl().strafe(0.0F, 0.0F);
        maid.setZza(0.0F);
        maid.setXxa(0.0F);
        maid.setSwingingArms(false);
        AIM_SLOW_UNTIL.remove(maid.getUUID());
    }

    @Override
    protected void tick(ServerLevel level, EntityMaid maid, long gameTime) {
        if (maid.isOrderedToSit() || maid.isPassenger()) {
            maid.getMoveControl().strafe(0.0F, 0.0F);
            return;
        }
        LivingEntity target = maid.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
        if (target == null || !target.isAlive() || target.isRemoved()) {
            maid.getMoveControl().strafe(0.0F, 0.0F);
            return;
        }

        if (!maid.getNavigation().isDone()) {
            maid.getNavigation().stop();
        }

        MaidCombatBonus bonus = MaidCombatBonus.of(maid);
        float maxShootRange = bonus.attackRange();
        boolean isRifle = isRifleWeapon(maid);
        boolean missApproaching = MaidCombatTracker.isMissApproaching(maid, target, gameTime);
        boolean multiPellet = MaidCombatTracker.isMultiPelletWeapon(maid);
        double optimalMin = missApproaching
                ? MaidCombatTracker.getMissApproachSafeFloor(maid, isRifle, target)
                : preferredMinDistance(maid, target);
        double optimalMax;
        if (missApproaching) {
            optimalMax = optimalMin + 2.5;
        } else if (multiPellet) {
            // 多弹丸武器优先压近到安全距离外沿（+3 格内）开火以提升弹丸命中率，但不越过 optimalMin 安全底线
            optimalMax = optimalMin + 3.0;
        } else {
            optimalMax = isRifle
                    ? Math.min(34.0, Math.max(optimalMin + 9.0, maxShootRange * 0.78))
                    : Math.min(26.0, Math.max(optimalMin + 7.5, maxShootRange * 0.65));
        }

        double distance = maid.distanceTo(target);
        maid.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(target, true));

        if (strafingTime < 0) {
            strafingTime = 0;
        } else {
            strafingTime++;
        }

        if (strafingTime >= 20) {
            if (maid.getRandom().nextFloat() < 0.30F) {
                strafingClockwise = !strafingClockwise;
            }
            if (maid.getRandom().nextFloat() < 0.30F) {
                strafingBackwards = !strafingBackwards;
            }
            strafingTime = 0;
        }

        double nearestThreat = nearestHostileDistance(level, maid, target, optimalMin);
        if (distance > optimalMax && nearestThreat >= optimalMin) {
            strafingBackwards = false;
        } else if (distance < optimalMin || nearestThreat < optimalMin - 0.8) {
            strafingBackwards = true;
        }

        float forwardSpeed;
        if (distance < optimalMin || nearestThreat < optimalMin - 0.8) {
            forwardSpeed = -0.78F;
        } else if (distance > optimalMax) {
            forwardSpeed = (missApproaching || multiPellet) ? 0.72F : 0.60F;
        } else {
            forwardSpeed = strafingBackwards ? -0.22F : 0.22F;
        }

        float strafeSpeed = strafingClockwise ? 0.72F : -0.72F;

        if (gameTime < AIM_SLOW_UNTIL.getOrDefault(maid.getUUID(), -1L)) {
            forwardSpeed *= 0.72F;
            strafeSpeed *= 0.72F;
        }

        // 悬崖坠落安全检测：侧翼遇到陡崖则反转绕圈方向，后退遇到陡崖则停步不退
        if (wouldStepOffCliff(level, maid, 0.0F, strafeSpeed, 2.4)) {
            strafingClockwise = !strafingClockwise;
            strafeSpeed = -strafeSpeed;
            if (wouldStepOffCliff(level, maid, 0.0F, strafeSpeed, 2.4)) {
                strafeSpeed = 0.0F;
            }
        }
        if (forwardSpeed < 0.0F && wouldStepOffCliff(level, maid, forwardSpeed, 0.0F, 2.2)) {
            forwardSpeed = 0.0F;
        }

        // 主人/守卫区牵引保护：不背离主人或据点边界继续拉远（统一采用战斗允许远离范围）
        Vec3 anchor = resolveLeashAnchor(maid);
        if (anchor != null) {
            double leashLimit = maid.hasRestriction()
                    ? Math.max(4.0, maid.getRestrictRadius() - 1.5)
                    : Math.max(13.0, MaidCombatTracker.getEffectiveOwnerLeashRange(maid) - 1.5);
            if (maid.position().distanceTo(anchor) >= leashLimit) {
                if (wouldIncreaseDistanceFrom(maid, forwardSpeed, 0.0F, anchor)) {
                    forwardSpeed = 0.0F;
                }
                if (wouldIncreaseDistanceFrom(maid, 0.0F, strafeSpeed, anchor)) {
                    strafeSpeed = 0.0F;
                }
                if (Math.abs(forwardSpeed) < 1e-3F && Math.abs(strafeSpeed) < 1e-3F) {
                    maid.stopInPlace();
                    maid.setYRot(Mth.rotateIfNecessary(maid.getYRot(), maid.yHeadRot, 0.0F));
                    return;
                }
            }
        }

        maid.getMoveControl().strafe(forwardSpeed, strafeSpeed);
        maid.setYRot(Mth.rotateIfNecessary(maid.getYRot(), maid.yHeadRot, 0.0F));
    }

    private static Vec3 resolveLeashAnchor(EntityMaid maid) {
        if (maid.hasRestriction()) {
            return Vec3.atCenterOf(maid.getRestrictCenter());
        }
        if (maid.getOwner() instanceof Player owner && owner.level() == maid.level()) {
            return owner.position();
        }
        return null;
    }

    private static boolean wouldIncreaseDistanceFrom(EntityMaid maid, float forward, float strafe, Vec3 anchor) {
        Vec3 dir = horizontalMoveDir(maid, forward, strafe);
        if (dir == null) {
            return false;
        }
        Vec3 pos = maid.position();
        Vec3 next = pos.add(dir.scale(1.2));
        return next.distanceToSqr(anchor) > pos.distanceToSqr(anchor);
    }

    private static Vec3 horizontalMoveDir(EntityMaid maid, float forward, float strafe) {
        if (Math.abs(forward) < 1e-3F && Math.abs(strafe) < 1e-3F) {
            return null;
        }
        float yawRad = maid.getYRot() * Mth.DEG_TO_RAD;
        float sin = Mth.sin(yawRad);
        float cos = Mth.cos(yawRad);
        // 与原版 LivingEntity.getInputVector 一致的移动方向映射（local X = strafe，local Z = forward）
        double worldX = strafe * cos - forward * sin;
        double worldZ = forward * cos + strafe * sin;
        double len = Math.hypot(worldX, worldZ);
        if (len < 1e-4) {
            return null;
        }
        return new Vec3(worldX / len, 0.0, worldZ / len);
    }

    static boolean isRifleWeapon(EntityMaid maid) {
        if (DualWieldHelper.isDualWielding(maid)) {
            return false;
        }
        ItemStack main = maid.getMainHandItem();
        return main.getItem() instanceof GunItem gunItem && gunItem.getGun().armPoseKind() == ArmPoseKind.RIFLE;
    }

    static double preferredMinDistance(EntityMaid maid, LivingEntity target) {
        double base = isRifleWeapon(maid)
                ? Config.MAID_HEAVY_SAFE_DISTANCE.get()
                : Config.MAID_PISTOL_SAFE_DISTANCE.get();
        return base + MaidCombatTracker.getHighHealthSafeDistanceBonus(target);
    }

    static double nearestHostileDistance(
            ServerLevel level,
            EntityMaid maid,
            LivingEntity primaryTarget,
            double scanRadius
    ) {
        double highHpBonusCap = Config.MAID_HIGH_HEALTH_SAFE_DISTANCE_BONUS.get();
        double primaryBonus = MaidCombatTracker.getHighHealthSafeDistanceBonus(primaryTarget);
        double min = maid.distanceTo(primaryTarget);
        List<LivingEntity> nearby = level.getEntitiesOfClass(
                LivingEntity.class,
                maid.getBoundingBox().inflate(scanRadius + highHpBonusCap),
                ent -> ent != maid && ent.isAlive() && !ent.isRemoved()
                        && !ent.isAlliedTo(maid)
                        && maid.canAttack(ent)
        );
        for (LivingEntity ent : nearby) {
            // 若旁边出现高血量强敌，按其额外安全距离折算等效距离，提前触发女仆后撤拉开
            double extraBonus = Math.max(0.0, MaidCombatTracker.getHighHealthSafeDistanceBonus(ent) - primaryBonus);
            double effectiveDist = maid.distanceTo(ent) - extraBonus;
            if (effectiveDist < min) {
                min = effectiveDist;
            }
        }
        return min;
    }

    private static boolean wouldStepOffCliff(
            ServerLevel level,
            EntityMaid maid,
            float forward,
            float strafe,
            double checkDist
    ) {
        Vec3 dir = horizontalMoveDir(maid, forward, strafe);
        if (dir == null) {
            return false;
        }
        Vec3 pos = maid.position();
        BlockPos check = BlockPos.containing(
                pos.x + dir.x * checkDist,
                pos.y,
                pos.z + dir.z * checkDist
        );
        return groundY(level, check) < maid.getY() - 2.0;
    }

    private static int groundY(ServerLevel level, BlockPos pos) {
        int minY = pos.getY() - 10;
        int maxY = pos.getY() + 3;
        for (int y = maxY; y >= minY; y--) {
            BlockState state = level.getBlockState(new BlockPos(pos.getX(), y, pos.getZ()));
            if (state.blocksMotion()) {
                return y + 1;
            }
        }
        return minY;
    }
}
