package com.yumi.artificegunfumaids.soulcoin;

import com.yumi.artificegunfumaids.deadeye.DeadEyeManager;
import io.redspace.irons_artifice.entity.SoulfireCoin;
import io.redspace.irons_artifice.item.GunItem;
import io.redspace.irons_artifice.menu.GunContainer;
import io.redspace.irons_artifice.modifier.ModifierItem;
import io.redspace.irons_artifice.modifier.modifiers.SoulfireCoinModifier;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 魂火硬币归属、命中防重打与死神之眼悬停联动追踪器：
 * 1. 绑定每枚 SoulfireCoin 的发射者（玩家/女仆），让女仆优先精准补射自己打出的硬币；
 * 2. 一旦硬币被任意子弹击中或曾被该女仆尝试射击过一次，绝不再重复点射，防止未命中或被墙挡住时无限浪费弹药；
 * 3. 死神之眼激活期间，魂火硬币在漂浮 10 tick 后停在半空悬停并暂停下坠与消失倒计时，待死神之眼解除后恢复。
 */
public final class SoulfireCoinTracker {
    public static final int DEAD_EYE_HOVER_DRIFT_TICKS = 10;
    private static final double HOVER_COVERAGE_RADIUS = 48.0;

    private static final ThreadLocal<UUID> CURRENT_HITTING_OWNER = new ThreadLocal<>();

    private static final Map<UUID, UUID> COIN_OWNERS = new ConcurrentHashMap<>();
    private static final Set<UUID> HIT_COINS = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Set<UUID>> MAID_ATTEMPTED_COINS = new ConcurrentHashMap<>();
    private static final Map<UUID, HoverState> HOVER_STATES = new ConcurrentHashMap<>();

    public record HoverState(Vec3 anchorPos, Vec3 storedVelocity, boolean deadEyeSpawned, @Nullable UUID casterId) {}

    private SoulfireCoinTracker() {
    }

    public static void setCurrentHittingOwner(@Nullable UUID ownerUuid) {
        if (ownerUuid == null) {
            CURRENT_HITTING_OWNER.remove();
        } else {
            CURRENT_HITTING_OWNER.set(ownerUuid);
        }
    }

    @Nullable
    public static UUID getCurrentHittingOwner() {
        return CURRENT_HITTING_OWNER.get();
    }

    public static void bindOwner(UUID coinId, UUID ownerId) {
        if (coinId != null && ownerId != null) {
            if (COIN_OWNERS.size() > 512) {
                COIN_OWNERS.clear();
            }
            COIN_OWNERS.put(coinId, ownerId);
        }
    }

    public static boolean isOwnedBy(UUID coinId, UUID entityId) {
        if (coinId == null || entityId == null) {
            return false;
        }
        return entityId.equals(COIN_OWNERS.get(coinId));
    }

    public static void markCoinHit(UUID coinId) {
        if (coinId != null) {
            if (HIT_COINS.size() > 512) {
                HIT_COINS.clear();
            }
            HIT_COINS.add(coinId);
        }
    }

    public static boolean isHitOrAttemptedBy(UUID maidId, UUID coinId) {
        if (coinId == null) {
            return true;
        }
        if (HIT_COINS.contains(coinId)) {
            return true;
        }
        Set<UUID> attempted = MAID_ATTEMPTED_COINS.get(maidId);
        return attempted != null && attempted.contains(coinId);
    }

    public static void markAttempted(UUID maidId, UUID coinId) {
        if (maidId == null || coinId == null) {
            return;
        }
        if (MAID_ATTEMPTED_COINS.size() > 256) {
            MAID_ATTEMPTED_COINS.clear();
        }
        MAID_ATTEMPTED_COINS.computeIfAbsent(maidId, unused -> Collections.synchronizedSet(new HashSet<>())).add(coinId);
    }

    public static boolean hasSoulfireCoinModifier(ItemStack gunStack) {
        if (gunStack == null || gunStack.isEmpty() || !(gunStack.getItem() instanceof GunItem)) {
            return false;
        }
        GunContainer container = new GunContainer(gunStack);
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack mod = container.getItem(i);
            if (mod.getItem() instanceof ModifierItem mi && mi.getModifier() instanceof SoulfireCoinModifier) {
                return true;
            }
        }
        return false;
    }

    public static void markDeadEyeSpawned(UUID coinId, UUID casterId, Vec3 initialVel) {
        if (coinId != null) {
            // 预先占位（等待 drift 到第 10 tick 时锁死在当下高度与速度上）
            HOVER_STATES.putIfAbsent(coinId, new HoverState(null, initialVel, true, casterId));
        }
    }

    /**
     * 判断这枚硬币此刻是否应悬停在空中：
     * - 必须已至少弹出飘动 DEAD_EYE_HOVER_DRIFT_TICKS (10 tick > ARMING_TICKS)；
     * - 且范围内（或对应的死神之眼施法者）当前仍处于 ACTIVE 激活状态。
     */
    public static boolean shouldHoverCoin(SoulfireCoin coin) {
        if (coin == null || coin.isRemoved() || coin.onGround()) {
            return false;
        }
        if (coin.tickCount < DEAD_EYE_HOVER_DRIFT_TICKS) {
            return false;
        }
        if (!(coin.level() instanceof ServerLevel serverLevel)) {
            return false;
        }
        HoverState existing = HOVER_STATES.get(coin.getUUID());
        if (existing != null && existing.casterId() != null) {
            if (DeadEyeManager.isCasterActiveInLevel(existing.casterId(), serverLevel)) {
                return true;
            }
        }
        return DeadEyeManager.isAnyActiveNear(serverLevel, coin.position(), HOVER_COVERAGE_RADIUS);
    }

    public static void tickHoveringCoin(SoulfireCoin coin) {
        UUID id = coin.getUUID();
        HoverState st = HOVER_STATES.get(id);
        if (st == null || st.anchorPos() == null) {
            Vec3 storedVel = (st != null && st.storedVelocity() != null) ? st.storedVelocity() : coin.getDeltaMovement();
            boolean deSpawned = st != null && st.deadEyeSpawned();
            UUID caster = st != null ? st.casterId() : null;
            st = new HoverState(coin.position(), storedVel, deSpawned, caster);
            HOVER_STATES.put(id, st);
        }

        coin.setInvulnerable(false);
        coin.setPos(st.anchorPos());
        coin.setOldPosAndRot();
        coin.setDeltaMovement(Vec3.ZERO);

        if (coin.level() instanceof ServerLevel serverLevel && (serverLevel.getGameTime() + Math.abs(coin.getId())) % 3L == 0L) {
            double y = coin.getY() + coin.getBbHeight() * 0.5;
            serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, coin.getX(), y, coin.getZ(), 1, 0.04, 0.04, 0.04, 0.005);
        }
    }

    /**
     * 当死神之眼解除后，若硬币此前处于悬停冻结态，则归还残留惯性速度并恢复正常重力下落。
     */
    public static void releaseHoverIfEnded(SoulfireCoin coin) {
        if (coin == null) {
            return;
        }
        HoverState st = HOVER_STATES.get(coin.getUUID());
        if (st != null && st.anchorPos() != null) {
            HOVER_STATES.remove(coin.getUUID());
            Vec3 resume = st.storedVelocity();
            if (resume != null) {
                if (resume.lengthSqr() > 0.35 * 0.35) {
                    resume = resume.normalize().scale(0.25);
                }
                coin.setDeltaMovement(resume);
                coin.hurtMarked = true;
            }
        }
    }

    public static void cleanupCoin(UUID coinId) {
        if (coinId != null) {
            COIN_OWNERS.remove(coinId);
            HIT_COINS.remove(coinId);
            HOVER_STATES.remove(coinId);
        }
    }
}
