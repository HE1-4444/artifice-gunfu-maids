package com.yumi.artificegunfumaids.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.api.task.IRangedAttackTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.init.InitSounds;
import com.github.tartaricacid.touhoulittlemaid.util.SoundUtil;
import com.mojang.datafixers.util.Pair;
import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.registry.ModItems;
import io.redspace.irons_artifice.item.GunItem;
import io.redspace.irons_artifice.item.GunplayManager;
import io.redspace.irons_artifice.utils.IronsArtificeTags;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.StartAttacking;
import net.minecraft.world.entity.ai.behavior.StopAttackingIfTargetInvalid;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「巧械枪手」车万女仆远程战斗模式（全面对齐官方 TaskGunAttack 架构并加强实弹防隔墙逻辑）：
 * - 重写 searchDimension 与 canSee：基于 ClipContext.Block.COLLIDER 检测实弹视线，禁止隔墙锁敌/开枪；
 * - 所有战斗 Brain 行为统一注册在优先级 5（与官方 TaskGunAttack 一致），不抢占核心 FollowOwner/MoveToTargetSink；
 * - 新增隔墙超时与自动切火重选机制：目标长时间躲在墙后或无法抵达时立刻放弃并清理运动残留，防止索敌丢失后原地罚站。
 */
public class ArtificeGunTask implements IRangedAttackTask {
    public static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(
            ArtificeGunFuMaids.MOD_ID, "artifice_gun_attack"
    );

    private static final int OCCLUDED_DROP_TICKS = 70;
    private static final int OCCLUDED_RETARGET_TICKS = 20;
    private static final long CANT_REACH_DROP_TICKS = 40L;
    private static final Map<UUID, Long> LAST_LONG_SCAN_TICK = new ConcurrentHashMap<>();

    public static boolean holdingGun(EntityMaid maid) {
        if (maid == null) {
            return false;
        }
        ItemStack main = maid.getMainHandItem();
        return !main.isEmpty() && (main.getItem() instanceof GunItem || main.is(IronsArtificeTags.GUNS));
    }

    public static boolean canStartCombat(EntityMaid maid) {
        return holdingGun(maid) && MaidAmmoUtil.hasUsableGun(maid);
    }

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public ItemStack getIcon() {
        return new ItemStack(ModItems.MAID_GUN_MODE_ICON.get());
    }

    @Override
    public SoundEvent getAmbientSound(EntityMaid maid) {
        return SoundUtil.attackSound(maid, InitSounds.MAID_RANGE_ATTACK.get(), 1.0f);
    }

    @Override
    public AABB searchDimension(EntityMaid maid) {
        if (holdingGun(maid)) {
            float searchRange = this.searchRadius(maid);
            if (maid.hasRestriction()) {
                return new AABB(maid.getRestrictCenter()).inflate(searchRange);
            } else {
                return maid.getBoundingBox().inflate(searchRange);
            }
        }
        return IRangedAttackTask.super.searchDimension(maid);
    }

    @Override
    public float searchRadius(EntityMaid maid) {
        return MaidCombatBonus.of(maid).attackRange();
    }

    @Override
    public boolean canSee(EntityMaid maid, LivingEntity target) {
        if (maid == null || target == null || target == maid || !target.isAlive() || target.isRemoved()) {
            return false;
        }
        if (target.level() != maid.level() || maid.distanceTo(target) > this.searchRadius(maid)) {
            return false;
        }
        return MaidLineOfSightUtil.hasClearShotToEntity(maid, target);
    }

    @Override
    public boolean enableLookAndRandomWalk(EntityMaid maid) {
        // 脱战时允许自然张望/随机闲步，接战期间禁止随机漫步以免打断战术绕圈与瞄准
        return maid != null && !maid.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET);
    }

    @Override
    public boolean enableEating(EntityMaid maid) {
        if (maid == null) {
            return true;
        }
        // 双持或副手持枪时，避免在满包/接战/隐藏槽已有缓存物品时借用副手吃饭，防止把副手枪挤出或扔地上
        if (maid.getOffhandItem().getItem() instanceof GunItem) {
            if (maid.isUsingItem()
                    || !maid.getHideInv().getStackInSlot(0).isEmpty()
                    || maid.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                    || !hasEmptyBackpackSlot(maid)) {
                return false;
            }
        }
        return IRangedAttackTask.super.enableEating(maid);
    }

    private static boolean hasEmptyBackpackSlot(EntityMaid maid) {
        IItemHandlerModifiable backpack = maid.getAvailableBackpackInv();
        for (int i = 0; i < backpack.getSlots(); i++) {
            if (backpack.getStackInSlot(i).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public List<Pair<Integer, BehaviorControl<? super EntityMaid>>> createBrainTasks(EntityMaid maid) {
        // 车万女仆 MaidBrain.registerWorkGoals 会直接向返回的 List 调用 add(...)，必须返回可变 ArrayList
        // 且所有任务优先级对齐官方 TaskGunAttack 的 5，确保不压制核心跟随主人与移动行为
        List<Pair<Integer, BehaviorControl<? super EntityMaid>>> list = new ArrayList<>();
        list.add(Pair.of(5, StartAttacking.create(ArtificeGunTask::canStartCombat, this::findTargetFor)));
        list.add(Pair.of(5, MaidGunRetargetBehavior.create(this)));
        list.add(Pair.of(5, StopAttackingIfTargetInvalid.create(
                target -> shouldDropTarget(maid, target),
                (mob, target) -> onTargetDropped(maid, target),
                true
        )));
        list.add(Pair.of(5, MaidGunApproachBehavior.create(0.65F)));
        list.add(Pair.of(5, new MaidGunMoveBehavior()));
        list.add(Pair.of(5, new MaidGunShootBehavior()));
        list.add(Pair.of(5, new MaidGunIdleReloadBehavior()));
        return list;
    }

    @Override
    public List<Pair<Integer, BehaviorControl<? super EntityMaid>>> createRideBrainTasks(EntityMaid maid) {
        List<Pair<Integer, BehaviorControl<? super EntityMaid>>> list = new ArrayList<>();
        list.add(Pair.of(5, StartAttacking.create(ArtificeGunTask::canStartCombat, this::findTargetFor)));
        list.add(Pair.of(5, MaidGunRetargetBehavior.create(this)));
        list.add(Pair.of(5, StopAttackingIfTargetInvalid.create(
                target -> shouldDropTarget(maid, target),
                (mob, target) -> onTargetDropped(maid, target),
                true
        )));
        list.add(Pair.of(5, new MaidGunShootBehavior()));
        list.add(Pair.of(5, new MaidGunIdleReloadBehavior()));
        return list;
    }

    private Optional<? extends LivingEntity> findTargetFor(EntityMaid maid) {
        if (!(maid.level() instanceof ServerLevel serverLevel)) {
            return Optional.empty();
        }
        Player owner = maid.getOwner() instanceof Player p && p.level() == maid.level() ? p : null;
        LivingEntity ownerFollowed = owner != null ? OwnerCombatTracker.getFollowedTarget(owner, serverLevel) : null;

        List<LivingEntity> candidates = collectVisibleCandidates(maid, serverLevel, owner, ownerFollowed, true);
        if (candidates.isEmpty()) {
            return Optional.empty();
        }

        LivingEntity best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (LivingEntity candidate : candidates) {
            double score = scoreTarget(maid, candidate, owner, ownerFollowed);
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * 战斗中动态索敌刷新：扫描当前可见目标，仅当存在威胁分比当前目标高出 hysteresisThreshold 的敌人时返回切火目标。
     * （近点对主人或女仆有仇恨的敌人会获得极高权重，可立刻打断远端输出优先护主/自卫）
     */
    Optional<LivingEntity> findHigherPriorityTarget(
            EntityMaid maid,
            LivingEntity currentTarget,
            double hysteresisThreshold
    ) {
        if (!(maid.level() instanceof ServerLevel serverLevel)) {
            return Optional.empty();
        }
        Player owner = maid.getOwner() instanceof Player p && p.level() == maid.level() ? p : null;
        LivingEntity ownerFollowed = owner != null ? OwnerCombatTracker.getFollowedTarget(owner, serverLevel) : null;

        boolean currentClear = MaidLineOfSightUtil.hasClearShotToEntity(maid, currentTarget);
        double currentScore = scoreTarget(maid, currentTarget, owner, ownerFollowed) - (currentClear ? 0.0 : 40.0);

        List<LivingEntity> candidates = collectVisibleCandidates(maid, serverLevel, owner, ownerFollowed, false);
        LivingEntity best = null;
        double bestScore = currentScore + hysteresisThreshold;
        for (LivingEntity candidate : candidates) {
            if (candidate == currentTarget) {
                continue;
            }
            double score = scoreTarget(maid, candidate, owner, ownerFollowed);
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return Optional.ofNullable(best);
    }

    private List<LivingEntity> collectVisibleCandidates(
            EntityMaid maid,
            ServerLevel serverLevel,
            Player owner,
            LivingEntity ownerFollowed,
            boolean allowFallbackBoxScan
    ) {
        List<LivingEntity> result = new ArrayList<>();
        LivingEntity currentAttackTarget = maid.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);

        addCandidateIfEligible(maid, ownerFollowed, owner, ownerFollowed, currentAttackTarget, result);
        addCandidateIfEligible(maid, maid.getLastHurtByMob(), owner, ownerFollowed, currentAttackTarget, result);
        if (owner != null) {
            addCandidateIfEligible(maid, owner.getLastHurtByMob(), owner, ownerFollowed, currentAttackTarget, result);
        }
        addCandidateIfEligible(maid, maid.getTarget(), owner, ownerFollowed, currentAttackTarget, result);

        // 依托重写后的 searchDimension(maid)，MaidNearestLivingEntitySensor 已按完整射程并按距离排序写入 NEAREST_LIVING_ENTITIES
        Optional<List<LivingEntity>> nearListOpt = maid.getBrain().getMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES);
        if (nearListOpt.isPresent()) {
            for (LivingEntity ent : nearListOpt.get()) {
                addCandidateIfEligible(maid, ent, owner, ownerFollowed, currentAttackTarget, result);
            }
        }

        if (!result.isEmpty() || !allowFallbackBoxScan) {
            return result;
        }

        long now = serverLevel.getGameTime();
        Long lastScan = LAST_LONG_SCAN_TICK.get(maid.getUUID());
        if (lastScan != null && (now - lastScan) < 8L) {
            return result;
        }
        LAST_LONG_SCAN_TICK.put(maid.getUUID(), now);
        if (LAST_LONG_SCAN_TICK.size() > 256) {
            LAST_LONG_SCAN_TICK.clear();
        }

        double radius = searchRadius(maid);
        List<LivingEntity> scanned = serverLevel.getEntitiesOfClass(
                LivingEntity.class,
                maid.getBoundingBox().inflate(radius),
                ent -> isEligibleTarget(maid, ent, owner, ownerFollowed, currentAttackTarget)
        );
        for (LivingEntity ent : scanned) {
            if (!result.contains(ent)) {
                result.add(ent);
            }
        }
        return result;
    }

    private void addCandidateIfEligible(
            EntityMaid maid,
            LivingEntity candidate,
            Player owner,
            LivingEntity ownerFollowed,
            LivingEntity currentAttackTarget,
            List<LivingEntity> out
    ) {
        if (candidate != null && !out.contains(candidate)
                && isEligibleTarget(maid, candidate, owner, ownerFollowed, currentAttackTarget)) {
            out.add(candidate);
        }
    }

    /**
     * 削弱主动索敌距离：
     * - 已经仇恨主人/女仆、伤害过主人/女仆、主人正在集火、或当前已交战的目标：享受完整射程（被动/仇恨索敌不受限）；
     * - 未产生仇恨的普通散怪（主动索敌）：仅当靠近女仆或主人进入 proactiveAggroRange（默认 18 格）内才会主动开火。
     */
    private boolean isEligibleTarget(
            EntityMaid maid,
            LivingEntity candidate,
            Player owner,
            LivingEntity ownerFollowed,
            LivingEntity currentAttackTarget
    ) {
        if (!isHuntable(maid, candidate)) {
            return false;
        }
        if (isProvokedOrPassiveTarget(maid, candidate, owner, ownerFollowed, currentAttackTarget)) {
            return true;
        }
        double proactiveRange = Config.MAID_PROACTIVE_AGGRO_RANGE.get();
        double distToMaid = maid.distanceTo(candidate);
        double distToOwner = owner != null ? owner.distanceTo(candidate) : distToMaid;
        return Math.min(distToMaid, distToOwner) <= proactiveRange;
    }

    private static boolean isProvokedOrPassiveTarget(
            EntityMaid maid,
            LivingEntity candidate,
            Player owner,
            LivingEntity ownerFollowed,
            LivingEntity currentAttackTarget
    ) {
        if (candidate == currentAttackTarget || (ownerFollowed != null && candidate == ownerFollowed)) {
            return true;
        }
        if (candidate == maid.getLastHurtByMob() || (owner != null && candidate == owner.getLastHurtByMob())) {
            return true;
        }
        if (candidate instanceof Mob mob) {
            LivingEntity mobTarget = mob.getTarget();
            if (mobTarget == maid || (owner != null && mobTarget == owner)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 目标优先级评分（分数越高越优先）：
     * 1. 近点（<= 16 格）且正在仇恨主人或女仆的敌人：最高优先级（距离越近权重陡增，且优先护主）；
     * 2. 主人近期主动攻击的集火目标：高优先级；
     * 3. 中远距离正在仇恨主人/女仆的敌人：高于无仇恨散怪；
     * 4. 普通可见敌对生物：按距离由近到远排序。
     */
    private static double scoreTarget(
            EntityMaid maid,
            LivingEntity candidate,
            Player owner,
            LivingEntity ownerFollowed
    ) {
        double distToMaid = maid.distanceTo(candidate);
        double distToOwner = owner != null ? owner.distanceTo(candidate) : distToMaid;
        double threatDist = Math.min(distToMaid, distToOwner);

        // 基础距离分：越近越高
        double score = Math.max(0.0, 120.0 - distToMaid * 2.5);

        boolean aggroOnOwner = owner != null && (
                (candidate instanceof Mob m && m.getTarget() == owner)
                        || candidate == owner.getLastHurtByMob()
        );
        boolean aggroOnMaid = (candidate instanceof Mob m && m.getTarget() == maid)
                || candidate == maid.getLastHurtByMob();

        if (aggroOnOwner || aggroOnMaid) {
            // 对主人/女仆有明确仇恨的基础加权
            score += 140.0;
            if (aggroOnOwner) {
                score += 20.0;
            }
            // 近点威胁陡增：16 格内越贴脸分数越高，确保立刻转火拦截
            if (threatDist <= 16.0) {
                score += (16.0 - threatDist) * 18.0;
            }
        }

        if (ownerFollowed != null && candidate == ownerFollowed) {
            score += 160.0;
        }

        return score;
    }

    private boolean isHuntable(EntityMaid maid, LivingEntity target) {
        if (target == null || target == maid || !target.isAlive() || target.isRemoved()) {
            return false;
        }
        if (target.level() != maid.level() || !this.canSee(maid, target)) {
            return false;
        }
        return IRangedAttackTask.super.canAttack(maid, target);
    }

    private boolean shouldDropTarget(EntityMaid maid, LivingEntity target) {
        if (!holdingGun(maid) || !MaidAmmoUtil.hasUsableGun(maid)) {
            return true;
        }
        if (target == null || !target.isAlive() || target.isRemoved() || target.level() != maid.level()) {
            return true;
        }
        float maxRange = searchRadius(maid);
        if (maid.distanceTo(target) > maxRange + 8.0f) {
            return true;
        }

        // 0. 非居家模式下，若主人已大幅远离超过战斗牵引/瞬移范围，优先脱战跟上主人
        if (!maid.hasRestriction()
                && maid.getOwner() instanceof Player owner
                && owner.level() == maid.level()) {
            double ownerDist = maid.distanceTo(owner);
            double leashRange = MaidCombatTracker.getEffectiveOwnerLeashRange(maid);
            double teleportRange = MaidCombatTracker.getEffectiveOwnerTeleportRange(maid);
            if (ownerDist > teleportRange) {
                return true;
            }
            if (ownerDist > leashRange + 2.0 && target.distanceTo(owner) > leashRange + 4.0) {
                return true;
            }
        }

        boolean clearShot = MaidLineOfSightUtil.hasClearShotToEntity(maid, target);
        int blockedTicks = MaidCombatTracker.updateAndGetBlockedTicks(maid, target, clearShot);
        if (clearShot) {
            return false;
        }

        // 1. 目标长期被实心墙遮挡：果断放弃目标，避免女仆卡在墙角死等
        if (blockedTicks >= OCCLUDED_DROP_TICKS) {
            return true;
        }

        // 2. 巡路系统已连续一段时间无法抵达遮挡目标：立刻放弃以免卡死罚站
        Optional<Long> cantReachSince = maid.getBrain().getMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
        if (cantReachSince.isPresent() && (maid.level().getGameTime() - cantReachSince.get()) >= CANT_REACH_DROP_TICKS) {
            return true;
        }

        // 3. 跟随主人在外且隔墙超过允许的远离主人范围：优先跟主人走
        if (!maid.hasRestriction()
                && maid.getOwner() instanceof Player owner
                && owner.level() == maid.level()
                && maid.distanceTo(owner) > MaidCombatTracker.getEffectiveOwnerLeashRange(maid)
                && blockedTicks >= 10) {
            return true;
        }

        // 4. 居家模式目标超出守卫半径外圈且被遮挡：放弃追击
        if (maid.hasRestriction()
                && target.blockPosition().distSqr(maid.getRestrictCenter()) > Mth.square(maid.getRestrictRadius() + maxRange * 0.5f)
                && blockedTicks >= OCCLUDED_RETARGET_TICKS) {
            return true;
        }

        // 5. 若当前目标持续隔墙且周围有其他直视可见敌人，主动丢弃旧目标以便立刻转火
        if (blockedTicks >= OCCLUDED_RETARGET_TICKS
                && MaidCombatTracker.shouldCheckRetarget(maid, maid.level().getGameTime())) {
            return hasOtherVisibleTarget(maid, target);
        }

        return false;
    }

    private boolean hasOtherVisibleTarget(EntityMaid maid, LivingEntity currentTarget) {
        Optional<List<LivingEntity>> nearListOpt = maid.getBrain().getMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES);
        if (nearListOpt.isEmpty() || !(maid.level() instanceof ServerLevel serverLevel)) {
            return false;
        }
        Player owner = maid.getOwner() instanceof Player p && p.level() == maid.level() ? p : null;
        LivingEntity ownerFollowed = owner != null ? OwnerCombatTracker.getFollowedTarget(owner, serverLevel) : null;
        for (LivingEntity ent : nearListOpt.get()) {
            if (ent != currentTarget && isEligibleTarget(maid, ent, owner, ownerFollowed, currentTarget)) {
                return true;
            }
        }
        return false;
    }

    private static void onTargetDropped(Mob mob, LivingEntity target) {
        if (mob instanceof EntityMaid maid) {
            MaidCombatTracker.clear(maid);
            MaidLineOfSightUtil.resetCombatMotion(maid, target);
        }
    }

    @Override
    public void performRangedAttack(EntityMaid maid, LivingEntity target, float distanceFactor) {
        if (!holdingGun(maid)) {
            return;
        }
        Vec3 aimPoint = MaidLineOfSightUtil.resolveClearAimPoint(maid, target, MaidCombatBonus.of(maid));
        if (aimPoint == null) {
            return;
        }
        Vec3 dir = aimPoint.subtract(maid.getEyePosition()).normalize();
        maid.getLookControl().setLookAt(aimPoint.x, aimPoint.y, aimPoint.z);
        GunplayManager.tryFire(maid, dir);
    }
}
