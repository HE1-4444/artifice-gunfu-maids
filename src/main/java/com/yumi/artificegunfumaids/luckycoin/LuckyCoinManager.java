package com.yumi.artificegunfumaids.luckycoin;

import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import com.yumi.artificegunfumaids.modifier.LuckyCoinModifier;
import com.yumi.artificegunfumaids.network.S2CLuckyCoinSyncPacket;
import com.yumi.artificegunfumaids.registry.ModDataComponents;
import com.yumi.artificegunfumaids.registry.ModMobEffects;
import io.redspace.irons_artifice.item.GunItem;
import io.redspace.irons_artifice.menu.GunContainer;
import io.redspace.irons_artifice.modifier.ModifierItem;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 幸运硬币储币与冷却状态服务端管理器（按每把枪械唯一 ID 独立跟踪储币仓）：
 * - 每把安装幸运硬币改装件的枪械拥有唯一 ID（ModDataComponents.LUCKY_COIN_GUN_ID），储币数与冷却进度
 *   始终跟随枪械本身，按 F 左右手切换或收进背包再拿出绝不会重置为满币；
 * - 双持两把各自装有幸运硬币的枪械时，各自保有独立储币仓并左右轮流消耗，互换左右手时进度也会精准跟随对应枪械；
 * - 若在创造模式中键复制同一把枪并同时持于双手，自动为副手分配新 ID 防冲突；
 * - 单把枪安装 N 个幸运硬币改装件提供 N × 基础上限的储币，切走物品或重登游戏均完整保留超过 2 枚的储币；
 * - 单次射击击中 2 枚及以上硬币（幸运硬币 + 魂火硬币均计入）时，短时间内提升所有硬币仓恢复速率。
 */
public final class LuckyCoinManager {
    private static final String NBT_KEY = "artifice_gunfu_maids_lucky_coins";
    private static final int MAX_TRACKED_GUNS = 32;
    private static final Map<UUID, PlayerCoinPools> STATES = new ConcurrentHashMap<>();

    private static final class CoinSlot {
        int charges;
        float rechargeTicksRemaining;
        int maxRechargeTicks;
        int rememberedMaxCharges;

        CoinSlot(int initialCharges, int maxRechargeTicks, int rememberedMaxCharges) {
            this.charges = Math.max(0, initialCharges);
            this.rechargeTicksRemaining = 0.0F;
            this.maxRechargeTicks = Math.max(20, maxRechargeTicks);
            this.rememberedMaxCharges = Math.max(1, rememberedMaxCharges);
        }

        int resolveEffectiveMax(boolean holdingThisGun, int heldMax) {
            if (holdingThisGun && heldMax > 0) {
                this.rememberedMaxCharges = heldMax;
                return heldMax;
            }
            // 未手持该枪时保留原上限与已存硬币，绝不把超过 2 枚的储币截断
            return Math.max(this.rememberedMaxCharges, this.charges);
        }

        boolean tick(int effectiveMax, int rechargeTicks, float speedMultiplier) {
            if (charges > effectiveMax) {
                charges = effectiveMax;
                rechargeTicksRemaining = 0.0F;
                return true;
            }
            if (charges >= effectiveMax) {
                if (rechargeTicksRemaining != 0.0F) {
                    rechargeTicksRemaining = 0.0F;
                    return true;
                }
                return false;
            }
            if (rechargeTicksRemaining <= 0.0F) {
                this.maxRechargeTicks = rechargeTicks;
                this.rechargeTicksRemaining = rechargeTicks;
            }
            float step = Math.max(0.25F, speedMultiplier);
            rechargeTicksRemaining -= step;
            boolean changed = false;
            while (rechargeTicksRemaining <= 0.0F && charges < effectiveMax) {
                float overflow = -rechargeTicksRemaining;
                charges = Math.min(effectiveMax, charges + 1);
                changed = true;
                if (charges < effectiveMax) {
                    this.maxRechargeTicks = rechargeTicks;
                    this.rechargeTicksRemaining = Math.max(0.0F, rechargeTicks - overflow);
                } else {
                    this.rechargeTicksRemaining = 0.0F;
                }
            }
            return changed;
        }

        boolean consumeOne(int effectiveMax, int rechargeTicks) {
            charges = Math.min(charges, effectiveMax);
            if (charges <= 0) {
                return false;
            }
            boolean wasFull = charges >= effectiveMax;
            charges--;
            if (wasFull || rechargeTicksRemaining <= 0.0F) {
                this.maxRechargeTicks = rechargeTicks;
                this.rechargeTicksRemaining = rechargeTicks;
            }
            return true;
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("charges", charges);
            tag.putFloat("rem", rechargeTicksRemaining);
            tag.putInt("maxRecharge", maxRechargeTicks);
            tag.putInt("rememberedMax", rememberedMaxCharges);
            return tag;
        }

        void load(CompoundTag tag, int fallbackMax, int fallbackRecharge) {
            this.rememberedMaxCharges = Math.max(1, tag.contains("rememberedMax") ? tag.getInt("rememberedMax") : fallbackMax);
            this.maxRechargeTicks = Math.max(20, tag.contains("maxRecharge") ? tag.getInt("maxRecharge") : fallbackRecharge);
            this.charges = Math.max(0, Math.min(Math.max(this.rememberedMaxCharges, fallbackMax), tag.getInt("charges")));
            this.rechargeTicksRemaining = Math.max(0.0F, Math.min(this.maxRechargeTicks, tag.getFloat("rem")));
        }
    }

    private static final class PlayerCoinPools {
        /** 按枪械唯一 ID 映射各自的硬币储币仓（使用访问顺序 LinkedHashMap 便于清理最久未用条目） */
        final Map<String, CoinSlot> gunSlots = new LinkedHashMap<>(8, 0.75F, true);
        boolean nextUseOffhand = false;
        String lastSyncedMainGunId = "";
        String lastSyncedOffGunId = "";
        int lastSyncedMainMax = 0;
        int lastSyncedOffMax = 0;
        float rechargeSpeedMultiplier = 1.0F;
        int boostRemainingTicks = 0;

        CoinSlot getOrCreateGunSlot(String gunId, int initialMax, int maxRechargeTicks) {
            return gunSlots.computeIfAbsent(gunId, ignored -> new CoinSlot(initialMax, maxRechargeTicks, initialMax));
        }

        void pruneIfOversized(String keepMainId, String keepOffId) {
            if (gunSlots.size() <= MAX_TRACKED_GUNS) {
                return;
            }
            Iterator<Map.Entry<String, CoinSlot>> it = gunSlots.entrySet().iterator();
            while (it.hasNext() && gunSlots.size() > MAX_TRACKED_GUNS) {
                Map.Entry<String, CoinSlot> entry = it.next();
                String id = entry.getKey();
                if (id.equals(keepMainId) || id.equals(keepOffId)) {
                    continue;
                }
                CoinSlot slot = entry.getValue();
                if (slot.charges >= slot.rememberedMaxCharges) {
                    it.remove();
                }
            }
        }

        boolean tickBoost() {
            if (boostRemainingTicks > 0) {
                boostRemainingTicks--;
                if (boostRemainingTicks <= 0) {
                    boostRemainingTicks = 0;
                    rechargeSpeedMultiplier = 1.0F;
                    return true;
                }
            }
            return false;
        }

        void applyBoost(int comboCoins) {
            if (comboCoins < 2) {
                return;
            }
            float targetMult;
            int targetTicks;
            if (comboCoins >= 4) {
                targetMult = 3.25F;
                targetTicks = 200;
            } else if (comboCoins == 3) {
                targetMult = 2.50F;
                targetTicks = 160;
            } else {
                targetMult = 1.75F;
                targetTicks = 120;
            }
            if (targetMult >= this.rechargeSpeedMultiplier) {
                this.rechargeSpeedMultiplier = targetMult;
                this.boostRemainingTicks = Math.max(this.boostRemainingTicks, targetTicks);
            } else {
                this.boostRemainingTicks = Math.max(this.boostRemainingTicks, targetTicks / 2);
            }
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            CompoundTag gunsTag = new CompoundTag();
            for (Map.Entry<String, CoinSlot> entry : gunSlots.entrySet()) {
                gunsTag.put(entry.getKey(), entry.getValue().save());
            }
            tag.put("guns", gunsTag);
            tag.putBoolean("nextUseOffhand", nextUseOffhand);
            return tag;
        }

        void load(CompoundTag tag, int fallbackMax, int fallbackRecharge) {
            if (tag.contains("guns", 10)) {
                CompoundTag gunsTag = tag.getCompound("guns");
                for (String key : gunsTag.getAllKeys()) {
                    if (key.isEmpty() || !gunsTag.contains(key, 10)) {
                        continue;
                    }
                    CoinSlot slot = new CoinSlot(fallbackMax, fallbackRecharge, fallbackMax);
                    slot.load(gunsTag.getCompound(key), fallbackMax, fallbackRecharge);
                    gunSlots.put(key, slot);
                }
            }
            this.nextUseOffhand = tag.getBoolean("nextUseOffhand");
        }
    }

    private record HeldGuns(
            boolean mainHas,
            String mainId,
            int mainMax,
            boolean offHas,
            String offId,
            int offMax
    ) {}

    private LuckyCoinManager() {}

    /**
     * 统计枪械上安装的幸运硬币改装件数量（兜底兼容直接写入数据组件的测试枪）。
     */
    public static int getLuckyCoinModifierCount(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof GunItem)) {
            return 0;
        }
        int count = 0;
        GunContainer container = new GunContainer(stack);
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack modStack = container.getItem(i);
            if (modStack.getItem() instanceof ModifierItem modifierItem
                    && modifierItem.getModifier() instanceof LuckyCoinModifier) {
                count++;
            }
        }
        if (count == 0 && stack.has(ModDataComponents.LUCKY_COIN_MODIFIER.get())) {
            return 1;
        }
        return count;
    }

    public static boolean hasLuckyCoinModifier(ItemStack stack) {
        return getLuckyCoinModifierCount(stack) > 0;
    }

    public static boolean hasMainHandCoinGun(LivingEntity entity) {
        return entity != null && hasLuckyCoinModifier(entity.getMainHandItem());
    }

    public static boolean hasOffhandCoinGun(LivingEntity entity) {
        return entity != null
                && hasLuckyCoinModifier(entity.getOffhandItem())
                && DualWieldHelper.canFireOffhandPistol(entity);
    }

    public static boolean hasUsableLuckyCoinGun(LivingEntity entity) {
        return hasMainHandCoinGun(entity) || hasOffhandCoinGun(entity);
    }

    public static int getMainHandMaxCharges(LivingEntity entity) {
        int perModifier = Math.max(1, Config.LUCKY_COIN_MAX_CHARGES.get());
        if (entity == null) {
            return perModifier;
        }
        int count = getLuckyCoinModifierCount(entity.getMainHandItem());
        return Math.max(1, count) * perModifier;
    }

    public static int getOffhandMaxCharges(LivingEntity entity) {
        int perModifier = Math.max(1, Config.LUCKY_COIN_MAX_CHARGES.get());
        if (entity == null || !DualWieldHelper.canFireOffhandPistol(entity)) {
            return perModifier;
        }
        int count = getLuckyCoinModifierCount(entity.getOffhandItem());
        return Math.max(1, count) * perModifier;
    }

    /**
     * 读取或惰性分配这把幸运硬币枪的唯一标识（仅首次写入一次，之后永不修改 ItemStack 组件，避免抬手动画）。
     */
    private static String ensureGunId(ItemStack stack) {
        String existing = stack.get(ModDataComponents.LUCKY_COIN_GUN_ID.get());
        if (existing != null && !existing.isEmpty()) {
            return existing;
        }
        String created = UUID.randomUUID().toString();
        stack.set(ModDataComponents.LUCKY_COIN_GUN_ID.get(), created);
        return created;
    }

    /**
     * 统一解析当前主手与副手所持幸运硬币枪的唯一 ID 与上限；
     * 若检测到双手拿着创造中键复制出的同 ID 双枪，自动给副手重新分配独立 ID，避免两把枪串仓。
     */
    private static HeldGuns resolveHeldGuns(LivingEntity entity) {
        boolean mainHas = hasMainHandCoinGun(entity);
        boolean offHas = hasOffhandCoinGun(entity);
        String mainId = "";
        int mainMax = 0;
        if (mainHas) {
            mainId = ensureGunId(entity.getMainHandItem());
            mainMax = getMainHandMaxCharges(entity);
        }
        String offId = "";
        int offMax = 0;
        if (offHas) {
            ItemStack offStack = entity.getOffhandItem();
            offId = ensureGunId(offStack);
            if (mainHas && mainId.equals(offId)) {
                offId = UUID.randomUUID().toString();
                offStack.set(ModDataComponents.LUCKY_COIN_GUN_ID.get(), offId);
            }
            offMax = getOffhandMaxCharges(entity);
        }
        return new HeldGuns(mainHas, mainId, mainMax, offHas, offId, offMax);
    }

    private static PlayerCoinPools getOrCreate(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), ignored -> {
            int fallbackMax = Math.max(1, Config.LUCKY_COIN_MAX_CHARGES.get());
            int recharge = Math.max(20, Config.LUCKY_COIN_RECHARGE_TICKS.get());
            PlayerCoinPools pools = new PlayerCoinPools();
            CompoundTag persistent = player.getPersistentData();
            if (persistent.contains(NBT_KEY, 10)) {
                pools.load(persistent.getCompound(NBT_KEY), fallbackMax, recharge);
            }
            return pools;
        });
    }

    private static void saveToPersistentData(ServerPlayer player, PlayerCoinPools pools) {
        if (player != null && pools != null) {
            player.getPersistentData().put(NBT_KEY, pools.save());
        }
    }

    private static PlayerCoinPools getOrCreateLiving(LivingEntity entity) {
        return STATES.computeIfAbsent(entity.getUUID(), ignored -> new PlayerCoinPools());
    }

    /**
     * 当玩家或女仆单次射击击中 2 枚及以上硬币（包含幸运硬币与魂火硬币）时触发硬币恢复速率加成。
     */
    public static void applyRechargeBoost(LivingEntity entity, int comboCoins) {
        if (entity == null || comboCoins < 2) {
            return;
        }
        if (entity instanceof ServerPlayer serverPlayer) {
            PlayerCoinPools pools = getOrCreate(serverPlayer);
            pools.applyBoost(comboCoins);
            syncPlayer(serverPlayer);
        } else {
            PlayerCoinPools pools = getOrCreateLiving(entity);
            pools.applyBoost(comboCoins);
        }
    }

    /**
     * 推进非玩家持枪生物（如车万女仆）的幸运硬币储币冷却与连击加速衰减。
     */
    public static void tickLiving(LivingEntity entity) {
        if (entity == null || entity instanceof ServerPlayer || entity.level().isClientSide()) {
            return;
        }
        boolean mainHas = hasMainHandCoinGun(entity);
        boolean offHas = hasOffhandCoinGun(entity);
        if (!mainHas && !offHas && !STATES.containsKey(entity.getUUID())) {
            return;
        }
        int rechargeTicks = Math.max(20, Config.LUCKY_COIN_RECHARGE_TICKS.get());
        PlayerCoinPools pools = getOrCreateLiving(entity);
        HeldGuns held = resolveHeldGuns(entity);
        if (held.mainHas) {
            pools.getOrCreateGunSlot(held.mainId, held.mainMax, rechargeTicks);
        }
        if (held.offHas) {
            pools.getOrCreateGunSlot(held.offId, held.offMax, rechargeTicks);
        }

        float speedMult = pools.rechargeSpeedMultiplier;
        pools.tickBoost();
        for (Map.Entry<String, CoinSlot> entry : pools.gunSlots.entrySet()) {
            String gunId = entry.getKey();
            CoinSlot slot = entry.getValue();
            int effMax = resolveSlotMaxForHeld(gunId, slot, held);
            slot.tick(effMax, rechargeTicks, speedMult);
        }
        pools.pruneIfOversized(held.mainId, held.offId);
    }

    public static boolean hasReadyCoinForLiving(LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity.hasEffect(ModMobEffects.DEAD_EYE_STASIS)) {
            return false;
        }
        HeldGuns held = resolveHeldGuns(entity);
        if (!held.mainHas && !held.offHas) {
            return false;
        }
        int rechargeTicks = Math.max(20, Config.LUCKY_COIN_RECHARGE_TICKS.get());
        PlayerCoinPools pools = getOrCreateLiving(entity);
        boolean mainReady = held.mainHas && pools.getOrCreateGunSlot(held.mainId, held.mainMax, rechargeTicks).charges > 0;
        boolean offReady = held.offHas && pools.getOrCreateGunSlot(held.offId, held.offMax, rechargeTicks).charges > 0;
        return mainReady || offReady;
    }

    /**
     * 让非玩家持枪生物（如车万女仆）消耗 1 枚储币并朝指定目标方向抛出幸运硬币。
     */
    public static boolean tryTossCoinForLiving(ServerLevel serverLevel, LivingEntity thrower, @Nullable Vec3 aimOverride) {
        if (serverLevel == null || thrower == null || !thrower.isAlive() || thrower.hasEffect(ModMobEffects.DEAD_EYE_STASIS)) {
            return false;
        }
        HeldGuns held = resolveHeldGuns(thrower);
        if (!held.mainHas && !held.offHas) {
            return false;
        }
        int rechargeTicks = Math.max(20, Config.LUCKY_COIN_RECHARGE_TICKS.get());
        PlayerCoinPools pools = getOrCreateLiving(thrower);

        Boolean usedOffhand = consumeCoinFromHeldGuns(pools, held, rechargeTicks);
        if (usedOffhand == null) {
            return false;
        }
        LuckyCoinEntity.launchFromLiving(serverLevel, thrower, usedOffhand, aimOverride);
        return true;
    }

    private static int resolveSlotMaxForHeld(String gunId, CoinSlot slot, HeldGuns held) {
        if (held.mainHas && gunId.equals(held.mainId)) {
            return slot.resolveEffectiveMax(true, held.mainMax);
        }
        if (held.offHas && gunId.equals(held.offId)) {
            return slot.resolveEffectiveMax(true, held.offMax);
        }
        return slot.resolveEffectiveMax(false, 0);
    }

    /**
     * 从当前手持的一把或两把幸运硬币枪中消耗 1 枚储币：
     * - 双持两把幸运硬币枪时左右轮流消耗，若轮到的一侧空仓则自动借用另一侧；
     * - 返回 true 表示消耗副手枪、false 表示消耗主手枪、null 表示双侧均无余币。
     */
    @Nullable
    private static Boolean consumeCoinFromHeldGuns(PlayerCoinPools pools, HeldGuns held, int rechargeTicks) {
        if (held.mainHas && held.offHas) {
            CoinSlot mainSlot = pools.getOrCreateGunSlot(held.mainId, held.mainMax, rechargeTicks);
            CoinSlot offSlot = pools.getOrCreateGunSlot(held.offId, held.offMax, rechargeTicks);
            int mainEffMax = mainSlot.resolveEffectiveMax(true, held.mainMax);
            int offEffMax = offSlot.resolveEffectiveMax(true, held.offMax);
            if (!pools.nextUseOffhand) {
                if (mainSlot.consumeOne(mainEffMax, rechargeTicks)) {
                    pools.nextUseOffhand = true;
                    return false;
                }
                if (offSlot.consumeOne(offEffMax, rechargeTicks)) {
                    pools.nextUseOffhand = false;
                    return true;
                }
                return null;
            } else {
                if (offSlot.consumeOne(offEffMax, rechargeTicks)) {
                    pools.nextUseOffhand = false;
                    return true;
                }
                if (mainSlot.consumeOne(mainEffMax, rechargeTicks)) {
                    pools.nextUseOffhand = true;
                    return false;
                }
                return null;
            }
        }
        if (held.mainHas) {
            CoinSlot mainSlot = pools.getOrCreateGunSlot(held.mainId, held.mainMax, rechargeTicks);
            int mainEffMax = mainSlot.resolveEffectiveMax(true, held.mainMax);
            return mainSlot.consumeOne(mainEffMax, rechargeTicks) ? false : null;
        }
        if (held.offHas) {
            CoinSlot offSlot = pools.getOrCreateGunSlot(held.offId, held.offMax, rechargeTicks);
            int offEffMax = offSlot.resolveEffectiveMax(true, held.offMax);
            return offSlot.consumeOne(offEffMax, rechargeTicks) ? true : null;
        }
        return null;
    }

    public static void syncPlayer(ServerPlayer player) {
        if (player == null) {
            return;
        }
        int defaultMax = Math.max(1, Config.LUCKY_COIN_MAX_CHARGES.get());
        int defaultRecharge = Math.max(20, Config.LUCKY_COIN_RECHARGE_TICKS.get());
        PlayerCoinPools pools = getOrCreate(player);
        HeldGuns held = resolveHeldGuns(player);

        int mainMax = defaultMax;
        int mainCharges = defaultMax;
        float mainRem = 0.0F;
        int mainMaxRecharge = defaultRecharge;
        if (held.mainHas) {
            CoinSlot mainSlot = pools.getOrCreateGunSlot(held.mainId, held.mainMax, defaultRecharge);
            mainMax = mainSlot.resolveEffectiveMax(true, held.mainMax);
            if (mainSlot.charges > mainMax) {
                mainSlot.charges = mainMax;
            }
            mainCharges = mainSlot.charges;
            mainRem = mainSlot.rechargeTicksRemaining;
            mainMaxRecharge = mainSlot.maxRechargeTicks;
        }

        int offMax = defaultMax;
        int offCharges = defaultMax;
        float offRem = 0.0F;
        int offMaxRecharge = defaultRecharge;
        if (held.offHas) {
            CoinSlot offSlot = pools.getOrCreateGunSlot(held.offId, held.offMax, defaultRecharge);
            offMax = offSlot.resolveEffectiveMax(true, held.offMax);
            if (offSlot.charges > offMax) {
                offSlot.charges = offMax;
            }
            offCharges = offSlot.charges;
            offRem = offSlot.rechargeTicksRemaining;
            offMaxRecharge = offSlot.maxRechargeTicks;
        }

        pools.lastSyncedMainGunId = held.mainId;
        pools.lastSyncedOffGunId = held.offId;
        pools.lastSyncedMainMax = held.mainHas ? mainMax : 0;
        pools.lastSyncedOffMax = held.offHas ? offMax : 0;

        PacketDistributor.sendToPlayer(
                player,
                new S2CLuckyCoinSyncPacket(
                        held.mainId,
                        mainMax,
                        mainCharges,
                        mainRem,
                        mainMaxRecharge,
                        held.offId,
                        offMax,
                        offCharges,
                        offRem,
                        offMaxRecharge,
                        pools.rechargeSpeedMultiplier
                )
        );
    }

    public static void tickPlayer(ServerPlayer player) {
        if (player == null) {
            return;
        }
        int rechargeTicks = Math.max(20, Config.LUCKY_COIN_RECHARGE_TICKS.get());
        PlayerCoinPools pools = getOrCreate(player);
        HeldGuns held = resolveHeldGuns(player);

        CoinSlot mainSlot = held.mainHas ? pools.getOrCreateGunSlot(held.mainId, held.mainMax, rechargeTicks) : null;
        CoinSlot offSlot = held.offHas ? pools.getOrCreateGunSlot(held.offId, held.offMax, rechargeTicks) : null;

        int mainEffMax = mainSlot != null ? mainSlot.resolveEffectiveMax(true, held.mainMax) : 0;
        int offEffMax = offSlot != null ? offSlot.resolveEffectiveMax(true, held.offMax) : 0;

        float speedMult = pools.rechargeSpeedMultiplier;
        boolean boostEnded = pools.tickBoost();
        boolean handGunChanged = !held.mainId.equals(pools.lastSyncedMainGunId)
                || !held.offId.equals(pools.lastSyncedOffGunId);
        boolean maxChanged = mainEffMax != pools.lastSyncedMainMax || offEffMax != pools.lastSyncedOffMax;

        // 推进所有已登记枪械的后台恢复进度（无论当前握在左手、右手还是暂存背包）
        boolean anySlotChanged = false;
        for (Map.Entry<String, CoinSlot> entry : pools.gunSlots.entrySet()) {
            String gunId = entry.getKey();
            CoinSlot slot = entry.getValue();
            int effMax = resolveSlotMaxForHeld(gunId, slot, held);
            if (slot.tick(effMax, rechargeTicks, speedMult)) {
                anySlotChanged = true;
            }
        }
        pools.pruneIfOversized(held.mainId, held.offId);

        boolean anyHeldRecharging = (mainSlot != null && mainSlot.charges < mainEffMax)
                || (offSlot != null && offSlot.charges < offEffMax);

        if (handGunChanged || maxChanged || anySlotChanged) {
            saveToPersistentData(player, pools);
        }

        // 切手/换枪、上限变化、充能完成或手持枪恢复期间实时同步，保证左右手无缝承接且零跳帧
        if (boostEnded || handGunChanged || maxChanged || anySlotChanged || anyHeldRecharging) {
            syncPlayer(player);
        }
    }

    public static boolean tryTossCoin(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator()) {
            return false;
        }
        if (player.hasEffect(ModMobEffects.DEAD_EYE_STASIS)) {
            return false;
        }
        if (!(player.level() instanceof ServerLevel serverLevel)) {
            return false;
        }

        HeldGuns held = resolveHeldGuns(player);
        if (!held.mainHas && !held.offHas) {
            return false;
        }

        int rechargeTicks = Math.max(20, Config.LUCKY_COIN_RECHARGE_TICKS.get());
        PlayerCoinPools pools = getOrCreate(player);

        Boolean usedOffhand = consumeCoinFromHeldGuns(pools, held, rechargeTicks);
        if (usedOffhand == null) {
            syncPlayer(player);
            return false;
        }

        saveToPersistentData(player, pools);
        LuckyCoinEntity.launchFromPlayer(serverLevel, player, usedOffhand);
        syncPlayer(player);
        return true;
    }

    public static void savePlayer(ServerPlayer player) {
        if (player == null) {
            return;
        }
        PlayerCoinPools pools = STATES.get(player.getUUID());
        if (pools != null) {
            saveToPersistentData(player, pools);
        }
    }

    public static void saveAndClearPlayer(ServerPlayer player) {
        if (player == null) {
            return;
        }
        savePlayer(player);
        STATES.remove(player.getUUID());
    }

    public static void clearPlayer(UUID playerId) {
        if (playerId != null) {
            STATES.remove(playerId);
        }
    }
}
