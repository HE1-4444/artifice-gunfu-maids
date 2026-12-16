package com.yumi.artificegunfumaids.compat.maid;

import com.yumi.artificegunfumaids.Config;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 主人集火目标追踪：记录玩家最近攻击的敌对实体，让女仆优先集火支援。
 */
public final class OwnerCombatTracker {
    private record Entry(UUID targetUuid, long expireTick) {}

    private static final Map<UUID, Entry> RECENT_TARGETS = new ConcurrentHashMap<>();

    public static void recordAttack(Player owner, LivingEntity target, long gameTime) {
        if (owner == null || target == null || target == owner || !target.isAlive()) {
            return;
        }
        long ttl = Config.MAID_OWNER_TARGET_TTL_TICKS.get();
        RECENT_TARGETS.put(owner.getUUID(), new Entry(target.getUUID(), gameTime + ttl));
    }

    public static LivingEntity getFollowedTarget(Player owner, net.minecraft.server.level.ServerLevel level) {
        if (owner == null || !Config.MAID_FOLLOW_OWNER_TARGET.get()) {
            return null;
        }
        Entry e = RECENT_TARGETS.get(owner.getUUID());
        if (e == null) {
            return null;
        }
        if (level.getGameTime() > e.expireTick()) {
            RECENT_TARGETS.remove(owner.getUUID());
            return null;
        }
        if (level.getEntity(e.targetUuid()) instanceof LivingEntity living && living.isAlive() && !living.isRemoved()) {
            return living;
        }
        return null;
    }

    private OwnerCombatTracker() {}
}
