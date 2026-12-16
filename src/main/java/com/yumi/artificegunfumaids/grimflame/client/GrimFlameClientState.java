package com.yumi.artificegunfumaids.grimflame.client;

import net.minecraft.world.entity.Entity;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客户端红色「冥火」燃烧实体 ID 缓存，供火焰贴图替换 Mixin 与客户端粒子使用。
 */
public final class GrimFlameClientState {
    private static final Set<Integer> BURNING_ENTITY_IDS = ConcurrentHashMap.newKeySet();

    private GrimFlameClientState() {}

    public static void setBurning(int entityId, boolean burning) {
        if (burning) {
            BURNING_ENTITY_IDS.add(entityId);
        } else {
            BURNING_ENTITY_IDS.remove(entityId);
        }
    }

    public static boolean isGrimFlame(Entity entity) {
        // 最高优先级判定：只要实体位于红色冥火燃烧集合且非旁观模式，无视普通火/灵魂火或其他模组火焰状态，强制呈现红色冥火
        return entity != null && !entity.isSpectator() && BURNING_ENTITY_IDS.contains(entity.getId());
    }

    public static boolean isMarkedBurning(int entityId) {
        return BURNING_ENTITY_IDS.contains(entityId);
    }

    public static void remove(int entityId) {
        BURNING_ENTITY_IDS.remove(entityId);
    }

    public static void clear() {
        BURNING_ENTITY_IDS.clear();
    }
}
