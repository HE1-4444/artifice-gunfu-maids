package com.yumi.artificegunfumaids.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.redspace.irons_artifice.data.ShotComponents;
import io.redspace.irons_artifice.entity.Bullet;
import io.redspace.irons_artifice.item.GunItem;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import javax.annotation.Nullable;

/**
 * 女仆实弹视线与战斗运动收尾工具：
 * 1. 使用与 Iron's Artifice 子弹完全一致的 ClipContext.Block.COLLIDER 进行射线检测，避免女仆隔着方块/玻璃/围栏开火浪费弹药；
 * 2. 多点候选取样（预判胸口 -> 当前胸口 -> 头部 -> 躯干下沿），遇到半高掩体时自动改打露出的部位，若全被遮挡则返回 null 停火；
 * 3. 在切离战斗或目标丢失时统一清零 strafe/运动残留，同时注意不打断车万女仆自带的跟随主人寻路。
 */
public final class MaidLineOfSightUtil {
    private static final double MAX_LEAD_OFFSET = 6.0;

    private MaidLineOfSightUtil() {
    }

    /**
     * 使用与子弹一致的方块碰撞箱规则判断两点之间是否完全无遮挡。
     */
    public static boolean hasClearLine(Level level, Vec3 from, Vec3 to) {
        if (level == null || from == null || to == null) {
            return false;
        }
        if (from.distanceToSqr(to) < 1.0e-4) {
            return true;
        }
        BlockHitResult hit = level.clip(new ClipContext(
                from,
                to,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                CollisionContext.empty()
        ));
        return hit.getType() == HitResult.Type.MISS;
    }

    /**
     * 计算带移动提前量预判的胸口瞄准点；若女仆未装备或无提前量加成则退回当前胸口位置。
     */
    public static Vec3 computeLeadChestPoint(EntityMaid maid, LivingEntity target, MaidCombatBonus bonus) {
        Vec3 baseAim = new Vec3(target.getX(), target.getY() + target.getBbHeight() * 0.62, target.getZ());
        if (bonus == null || bonus.leadPredictionFactor() <= 0.01f) {
            return baseAim;
        }

        ItemStack stack = maid.getMainHandItem();
        double bulletSpeedPerTick = Bullet.BASE_SPEED;
        if (stack.getItem() instanceof GunItem gunItem) {
            bulletSpeedPerTick = Math.max(1.0, gunItem.getGun().baseProfile().getOrDefault(ShotComponents.BULLET_SPEED).compute());
        }
        double dist = maid.getEyePosition().distanceTo(baseAim);
        double travelTicks = Math.min(20.0, dist / Math.max(0.5, bulletSpeedPerTick));

        Vec3 vel = target.getDeltaMovement();
        // 目标站在地面时忽略微小垂直速度抖动，防止预判点上下抽搐
        double vy = target.onGround() ? 0.0 : vel.y * 0.65;
        Vec3 lead = new Vec3(vel.x, vy, vel.z).scale(travelTicks * bonus.leadPredictionFactor());
        if (lead.lengthSqr() > MAX_LEAD_OFFSET * MAX_LEAD_OFFSET) {
            lead = lead.normalize().scale(MAX_LEAD_OFFSET);
        }
        return baseAim.add(lead);
    }

    /**
     * 按优先级寻找当前真正可命中的无遮挡瞄准点：预判胸口 -> 胸口 -> 头部 -> 下半身；全被实心碰撞箱阻挡则返回 null。
     */
    @Nullable
    public static Vec3 resolveClearAimPoint(EntityMaid maid, LivingEntity target, MaidCombatBonus bonus) {
        if (!isValidTargetEntity(maid, target)) {
            return null;
        }
        Level level = maid.level();
        Vec3 eye = maid.getEyePosition();

        if (bonus != null && bonus.leadPredictionFactor() > 0.01f) {
            Vec3 leadChest = computeLeadChestPoint(maid, target, bonus);
            if (hasClearLine(level, eye, leadChest)) {
                return leadChest;
            }
        }

        Vec3 chest = new Vec3(target.getX(), target.getY() + target.getBbHeight() * 0.62, target.getZ());
        if (hasClearLine(level, eye, chest)) {
            return chest;
        }

        Vec3 head = new Vec3(target.getX(), target.getY() + target.getBbHeight() * 0.85, target.getZ());
        if (hasClearLine(level, eye, head)) {
            return head;
        }

        Vec3 lower = new Vec3(target.getX(), target.getY() + target.getBbHeight() * 0.35, target.getZ());
        if (hasClearLine(level, eye, lower)) {
            return lower;
        }

        return null;
    }

    /**
     * 快速判定女仆当前眼位是否至少能直视目标身体（胸口 / 头部 / 下躯干之一）。
     */
    public static boolean hasClearShotToEntity(EntityMaid maid, LivingEntity target) {
        if (!isValidTargetEntity(maid, target)) {
            return false;
        }
        Level level = maid.level();
        Vec3 eye = maid.getEyePosition();

        Vec3 chest = new Vec3(target.getX(), target.getY() + target.getBbHeight() * 0.62, target.getZ());
        if (hasClearLine(level, eye, chest)) {
            return true;
        }

        Vec3 head = new Vec3(target.getX(), target.getY() + target.getBbHeight() * 0.85, target.getZ());
        if (hasClearLine(level, eye, head)) {
            return true;
        }

        Vec3 lower = new Vec3(target.getX(), target.getY() + target.getBbHeight() * 0.35, target.getZ());
        return hasClearLine(level, eye, lower);
    }

    /**
     * 判断女仆当前的 WALK_TARGET 是否正在执行跟随主人的移动。
     */
    public static boolean isWalkingToOwner(EntityMaid maid) {
        if (maid == null || maid.getOwner() == null) {
            return false;
        }
        LivingEntity owner = maid.getOwner();
        return maid.getBrain().getMemory(MemoryModuleType.WALK_TARGET)
                .map(walkTarget -> walkTarget.getTarget() instanceof EntityTracker tracker
                        && tracker.getEntity().equals(owner))
                .orElse(false);
    }

    /**
     * 清理战斗侧移与举枪状态，防止索敌丢失后 MoveControl.strafe 或过期 LOOK_TARGET 导致女仆原地罚站。
     */
    public static void resetCombatMotion(EntityMaid maid, @Nullable LivingEntity droppedTarget) {
        if (maid == null) {
            return;
        }
        maid.getMoveControl().strafe(0.0F, 0.0F);
        maid.setZza(0.0F);
        maid.setXxa(0.0F);
        maid.setAiming(false);
        maid.setSwingingArms(false);

        if (!isWalkingToOwner(maid)) {
            maid.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            if (!maid.getNavigation().isDone()) {
                maid.getNavigation().stop();
            }
        }

        maid.getBrain().getMemory(MemoryModuleType.LOOK_TARGET).ifPresent(tracker -> {
            if (tracker instanceof EntityTracker entityTracker) {
                var tracked = entityTracker.getEntity();
                if (tracked == droppedTarget || !tracked.isAlive() || tracked.isRemoved()) {
                    maid.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
                }
            }
        });
    }

    private static boolean isValidTargetEntity(EntityMaid maid, LivingEntity target) {
        return maid != null
                && target != null
                && target != maid
                && target.isAlive()
                && !target.isRemoved()
                && target.level() == maid.level();
    }
}
