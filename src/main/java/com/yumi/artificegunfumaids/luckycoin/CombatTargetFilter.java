package com.yumi.artificegunfumaids.luckycoin;

import io.redspace.irons_artifice.utils.Utils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * 战斗目标过滤器（供幸运硬币与死神之眼共用）：
 * 1. 彻底排除盔甲架、无敌/不可攻击/不可选中实体、极小碰撞箱锚点、无 AI 装饰体、
 *    隐形非敌对辅助实体与绝大多数 MobCategory.MISC 技术性实体；
 * 2. 明确保留试验假人（如 dummmmmmy:target_dummy），方便靶场测试；
 * 3. 提供目标优先级分级：敌对目标 > 试验假人 > 普通中立生物 > 环境生物（蝙蝠等）。
 */
public final class CombatTargetFilter {

    private CombatTargetFilter() {}

    public static boolean isTargetDummy(@Nullable Entity entity) {
        if (entity == null) {
            return false;
        }
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        if (key == null) {
            return false;
        }
        String ns = key.getNamespace().toLowerCase(Locale.ROOT);
        String path = key.getPath().toLowerCase(Locale.ROOT);
        return ns.equals("dummmmmmy") || path.contains("target_dummy") || path.equals("dummy");
    }

    public static boolean isTechnicalEntity(@Nullable LivingEntity candidate) {
        if (candidate == null) {
            return true;
        }
        if (candidate instanceof ArmorStand) {
            return true;
        }
        if (!candidate.isAttackable() || candidate.isInvulnerable() || !candidate.isPickable()) {
            return true;
        }
        if (candidate.getBoundingBox().getSize() < 0.15) {
            return true;
        }

        boolean dummy = isTargetDummy(candidate);
        if (dummy) {
            return false;
        }

        // 铁傀儡、雪傀儡、村民、流浪商人在原版均属于 MobCategory.MISC，必须放行；
        // 仅过滤既非玩家/傀儡/村民/敌怪、又非正常带 AI Mob 的技术性 MISC LivingEntity（如座椅/锚点/特效载体）
        if (candidate.getType().getCategory() == MobCategory.MISC
                && !(candidate instanceof Player)
                && !(candidate instanceof AbstractGolem)
                && !(candidate instanceof AbstractVillager)
                && !(candidate instanceof Enemy)
                && !(candidate instanceof Mob)) {
            return true;
        }

        // 无 AI 的非假人 Mob 通常是雕像、展示架或技术占位体
        if (candidate instanceof Mob mob && mob.isNoAi()) {
            return true;
        }

        // 隐形且既非敌对生物也非玩家的实体通常是辅助/音效/粒子载体
        if (candidate.isInvisible() && !(candidate instanceof Enemy) && !(candidate instanceof Player)) {
            return true;
        }

        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(candidate.getType());
        if (key != null) {
            String path = key.getPath().toLowerCase(Locale.ROOT);
            if (path.contains("marker")
                    || path.contains("hitbox")
                    || path.contains("anchor")
                    || path.contains("camera")
                    || path.contains("hologram")
                    || path.contains("display")
                    || path.contains("seat")
                    || path.contains("chair")
                    || path.contains("effect_entity")
                    || path.contains("beam")) {
                return true;
            }
        }

        return false;
    }

    public static boolean isValidCombatTarget(@Nullable LivingEntity candidate, @Nullable Entity shooter) {
        if (candidate == null || candidate == shooter || !candidate.isAlive() || candidate.isRemoved() || candidate.isSpectator()) {
            return false;
        }
        if (isTechnicalEntity(candidate)) {
            return false;
        }
        if (shooter != null && candidate.skipAttackInteraction(shooter)) {
            return false;
        }
        if (shooter != null && candidate.level() != shooter.level()) {
            return false;
        }
        if (candidate instanceof TamableAnimal tamable && shooter instanceof LivingEntity livingShooter && tamable.isOwnedBy(livingShooter)) {
            return false;
        }
        if (candidate instanceof OwnableEntity ownable && shooter != null && shooter.getUUID().equals(ownable.getOwnerUUID())) {
            return false;
        }
        // 当射手本身是女仆/驯服仆从时，绝不把主人或同主人的其他仆从当成合法目标（防止女仆打硬币误伤主人）
        if (shooter instanceof OwnableEntity ownableShooter && ownableShooter.getOwnerUUID() != null) {
            java.util.UUID ownerId = ownableShooter.getOwnerUUID();
            if (ownerId.equals(candidate.getUUID())) {
                return false;
            }
            if (candidate instanceof OwnableEntity ownableCandidate && ownerId.equals(ownableCandidate.getOwnerUUID())) {
                return false;
            }
        }
        return Utils.canHarm(shooter, candidate);
    }

    /**
     * 目标战斗优先级（数值越小越优先）：
     * 0 = 敌对怪物 / 正在仇恨射手的生物 / 可攻击玩家
     * 1 = 试验假人
     * 2 = 普通非敌对生物
     * 3 = 环境生物（如蝙蝠）
     */
    public static int getPriorityTier(LivingEntity candidate, @Nullable Entity shooter) {
        if (candidate instanceof Enemy || candidate instanceof Player) {
            return 0;
        }
        if (candidate instanceof Mob mob && shooter != null && mob.getTarget() == shooter) {
            return 0;
        }
        if (isTargetDummy(candidate)) {
            return 1;
        }
        if (candidate instanceof AmbientCreature) {
            return 3;
        }
        return 2;
    }
}
