package com.yumi.artificegunfumaids.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.dualwield.OffhandGunManager;
import com.yumi.artificegunfumaids.modifier.MagazineCapacityHelper;
import io.redspace.irons_artifice.data.ShotComponents;
import io.redspace.irons_artifice.gun.GunProfile;
import io.redspace.irons_artifice.gun.ShotProfile;
import io.redspace.irons_artifice.item.GunItem;
import io.redspace.irons_artifice.item.GunplayManager;
import io.redspace.irons_artifice.item.MagazineContents;
import io.redspace.irons_artifice.item.ReloadState;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 女仆主/副手统一换弹工具：
 * 供战斗射击行为与空闲自动补弹行为共用，确保进战与脱战切换时换弹进度连续不丢失，
 * 同时通过 gameTime 去重保证每 tick 最多推进 1 次。
 */
public final class MaidReloadHelper {
    private static final Map<UUID, Long> LAST_MAIN_RELOAD_TICK = new ConcurrentHashMap<>();

    public static void clear(EntityMaid maid) {
        if (maid != null) {
            LAST_MAIN_RELOAD_TICK.remove(maid.getUUID());
        }
    }

    /**
     * 推进主手换弹进度或在需要时发起主手换弹。
     *
     * @param reloadIfPartial true=脱战空闲时只要不满弹匣就自动补弹；false=战斗中仅当打空弹匣时才换弹
     */
    public static void tickMainHandReload(EntityMaid maid, MaidCombatBonus bonus, boolean reloadIfPartial) {
        if (maid == null || maid.level().isClientSide()) {
            return;
        }
        long gameTime = maid.level().getGameTime();
        Long prevTick = LAST_MAIN_RELOAD_TICK.put(maid.getUUID(), gameTime);
        if (prevTick != null && prevTick == gameTime) {
            return;
        }
        if (LAST_MAIN_RELOAD_TICK.size() > 256) {
            LAST_MAIN_RELOAD_TICK.clear();
        }

        ItemStack mainStack = maid.getMainHandItem();
        if (!(mainStack.getItem() instanceof GunItem gunItem)) {
            return;
        }

        if (GunItem.isReloading(mainStack)) {
            ReloadState finished = ReloadState.tickReload(mainStack, gunItem, maid);
            if (finished != null && finished.isFinished()) {
                int want = finished.roundsToLoad();
                if (Config.MAID_CONSUME_AMMO.get()) {
                    want = MaidAmmoUtil.consumeAmmo(maid, want);
                }
                if (want > 0) {
                    MagazineContents cur = GunItem.getMagazine(mainStack);
                    int cap = MagazineCapacityHelper.getEffectiveCapacity(mainStack);
                    GunItem.setMagazine(mainStack, cur.with(Math.min(cap, cur.count() + want)));
                }
            }
            return;
        }

        MagazineContents mag = GunItem.getMagazine(mainStack);
        int missing = mag.missing(MagazineCapacityHelper.getEffectiveCapacity(mainStack));
        boolean needReload = reloadIfPartial ? (missing > 0) : mag.isEmpty();
        if (!needReload) {
            return;
        }

        boolean consumeAmmo = Config.MAID_CONSUME_AMMO.get();
        int available = consumeAmmo ? MaidAmmoUtil.countAmmo(maid) : missing;
        int toLoad = Math.min(missing, available);
        if (toLoad <= 0) {
            return;
        }

        GunProfile profile = gunItem.getGun();
        ShotProfile composed = GunplayManager.compose(maid, profile, mainStack);
        // 好感度换弹提速与「专注」药水提速均已通过 ComposeShotEvent 统一写入 RELOAD_SPEED_MULTIPLIER
        double reloadSpeed = Math.max(0.25, composed.value(ShotComponents.RELOAD_SPEED_MULTIPLIER));
        int reloadTicks = Math.max(8, profile.reloadTimeTicks());
        ReloadState.start(mainStack, reloadTicks, reloadSpeed, toLoad, profile.topLoadConfig());
        GunplayManager.playReloadAnimation(maid, mainStack);
    }

    /**
     * 推进副手换弹进度（由 OffhandGunManager 统一管理），并在双持需要时发起副手换弹。
     */
    public static void tickOffhandReload(EntityMaid maid, boolean isDual, boolean reloadIfPartial) {
        if (maid == null || maid.level().isClientSide()) {
            return;
        }
        OffhandGunManager.registerAmmoConsumer(
                maid.getUUID(),
                want -> Config.MAID_CONSUME_AMMO.get() ? MaidAmmoUtil.consumeAmmo(maid, want) : want
        );
        OffhandGunManager.tickServerEntity(maid);

        if (!isDual) {
            return;
        }
        ItemStack offhand = maid.getOffhandItem();
        if (!(offhand.getItem() instanceof GunItem gunItem) || GunItem.isReloading(offhand)) {
            return;
        }
        MagazineContents mag = GunItem.getMagazine(offhand);
        boolean needReload = reloadIfPartial
                ? (mag.missing(MagazineCapacityHelper.getEffectiveCapacity(offhand)) > 0)
                : mag.isEmpty();
        if (needReload) {
            OffhandGunManager.startOffhandReload(
                    maid,
                    Config.MAID_CONSUME_AMMO.get(),
                    () -> MaidAmmoUtil.countAmmo(maid)
            );
        }
    }

    private MaidReloadHelper() {}
}
