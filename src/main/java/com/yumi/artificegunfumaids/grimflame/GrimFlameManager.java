package com.yumi.artificegunfumaids.grimflame;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import com.yumi.artificegunfumaids.Config;
import com.yumi.artificegunfumaids.network.S2CGrimFlameSyncPacket;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 红色「冥火（Grim Flame）」服务端核心管理器：
 * 1. 点燃后无法随时间被动熄灭，必须依靠水、淋雨、细雪、喷溅水瓶或炼药锅等主动灭火手段才可熄灭；
 * 2. 采用独立自定义伤害类型（artifice_gunfu_maids:grim_flame / grim_flame_burst，不挂 is_fire 标签），
 *    带原版燃烧音效且默认可穿透防火生物（烈焰人、凋灵骷髅、僵尸猪灵、岩浆怪等）与抗火药水；
 * 3. 持续灼烧节奏参考原版灵魂火（默认每 10 tick = 0.5 秒造成 2.0 点冥火伤害，且不抬高无敌帧以防吞掉玩家枪械连发伤害），
 *    同时保留原施法者归属以便正常掉落经验/战利品并触发「冥火凭依」击杀冷却加速；
 * 4. 状态写入实体 PersistentData 实现存盘保留，并通过 S2CGrimFlameSyncPacket 同步给客户端渲染专属红色冥火贴图。
 */
public final class GrimFlameManager {
    private static final String NBT_ACTIVE = "artifice_gunfu_maids_grim_flame";
    private static final String NBT_CASTER = "artifice_gunfu_maids_grim_flame_caster";

    /** 持续燃烧冥火伤害类型：带 burning 音效、无击退、无视普通护甲（对齐原版 on_fire），不带 is_fire 可灼烧防火敌人 */
    public static final ResourceKey<DamageType> GRIM_FLAME_DOT_TYPE = ResourceKey.create(
            Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "grim_flame")
    );

    /** 命中瞬间 +50% 附加冥火伤害类型：带 burning 音效、无击退、受普通护甲正常减免，不带 is_fire 可灼烧防火敌人 */
    public static final ResourceKey<DamageType> GRIM_FLAME_BURST_TYPE = ResourceKey.create(
            Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "grim_flame_burst")
    );

    private static final class FlameEntry {
        @Nullable
        UUID casterUuid;
        int dotCountdownTicks;

        FlameEntry(@Nullable UUID casterUuid, int initialDelayTicks) {
            this.casterUuid = casterUuid;
            this.dotCountdownTicks = Math.max(1, initialDelayTicks);
        }
    }

    private static final Map<UUID, FlameEntry> ACTIVE_FLAMES = new ConcurrentHashMap<>();
    private static final ThreadLocal<Boolean> DEALING_DOT = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final ThreadLocal<Boolean> INTERNAL_CLEAR = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private GrimFlameManager() {}

    public static boolean isDealingGrimFlameDot() {
        return Boolean.TRUE.equals(DEALING_DOT.get());
    }

    public static boolean canBurnTarget(Entity entity) {
        if (entity == null || !entity.isAlive() || entity.isRemoved()) {
            return false;
        }
        if (entity instanceof Player p && (p.isCreative() || p.isSpectator())) {
            return false;
        }
        return Config.GRIM_FLAME_BURN_FIRE_IMMUNE.get() || !entity.fireImmune();
    }

    public static boolean isGrimFlameActive(Entity entity) {
        if (entity == null || entity.level().isClientSide()) {
            return false;
        }
        if (ACTIVE_FLAMES.containsKey(entity.getUUID())) {
            return true;
        }
        return entity.getPersistentData().getBoolean(NBT_ACTIVE);
    }

    /**
     * 对目标实体点燃不可被动熄灭的红色冥火（默认支持灼烧防火生物与抗火目标）。
     */
    public static void ignite(Entity target, @Nullable Entity caster) {
        if (target == null || target.level().isClientSide() || !canBurnTarget(target)) {
            return;
        }
        if (target.isInWaterRainOrBubble() || target.isInPowderSnow) {
            return;
        }

        int interval = Math.max(4, Config.GRIM_FLAME_TICK_INTERVAL_TICKS.get());
        UUID casterUuid = caster != null ? caster.getUUID() : null;
        FlameEntry entry = ACTIVE_FLAMES.computeIfAbsent(target.getUUID(), ignored -> new FlameEntry(casterUuid, interval));
        if (casterUuid != null) {
            entry.casterUuid = casterUuid;
        }

        CompoundTag data = target.getPersistentData();
        data.putBoolean(NBT_ACTIVE, true);
        if (entry.casterUuid != null) {
            data.putUUID(NBT_CASTER, entry.casterUuid);
        }

        // 保持原版着火视觉标志非零；防火生物由 GrimFlameEntityMixin 接管 displayFireAnimation() 呈现红焰
        if (target.getRemainingFireTicks() < 39) {
            target.setRemainingFireTicks(39);
        }
        syncToTracking(target, true);
    }

    /**
     * 服务端每 tick 维持冥火状态并按参考原版灵魂火的节奏独立结算持续冥火灼烧：
     * - 遇到水/雨/气泡柱/细雪/创造模式/死亡（或关闭穿透时的火免目标）时主动熄灭；
     * - 否则持续维持燃烧态，按配置间隔（默认 10 tick = 0.5 秒）造成配置伤害（默认 2.0 点）。
     */
    public static void tickServerEntity(Entity entity) {
        if (entity == null || entity.level().isClientSide()) {
            return;
        }
        FlameEntry entry = ACTIVE_FLAMES.get(entity.getUUID());
        if (entry == null) {
            CompoundTag data = entity.getPersistentData();
            if (!data.getBoolean(NBT_ACTIVE)) {
                return;
            }
            UUID savedCaster = data.hasUUID(NBT_CASTER) ? data.getUUID(NBT_CASTER) : null;
            int interval = Math.max(4, Config.GRIM_FLAME_TICK_INTERVAL_TICKS.get());
            entry = new FlameEntry(savedCaster, interval);
            ACTIVE_FLAMES.put(entity.getUUID(), entry);
            syncToTracking(entity, true);
        }

        // 实体刚死亡正在播放 1 秒倒地动画期间（!isAlive() && !isRemoved()）：
        // 停止继续跳伤但保留红色冥火同步标记直到实体彻底消失，避免尸体倒地时瞬间闪变回原版橘黄火！
        if (!entity.isAlive()) {
            return;
        }

        if (shouldExtinguish(entity)) {
            extinguish(entity, true, entity.isInWaterRainOrBubble() || entity.isInPowderSnow);
            return;
        }

        // 维持原版着火状态不自然归零（原版 1 点无主 onFire 跳伤由 GrimFlameEvents 拦截，避免双重扣血）
        if (entity.getRemainingFireTicks() < 20) {
            entity.setRemainingFireTicks(39);
        }

        // 独立精准计时结算冥火持续灼烧（对普通生物与防火生物同样生效）
        if (entity instanceof LivingEntity living) {
            entry.dotCountdownTicks--;
            if (entry.dotCountdownTicks <= 0) {
                entry.dotCountdownTicks = Math.max(4, Config.GRIM_FLAME_TICK_INTERVAL_TICKS.get());
                dealGrimFlameDot(living);
            }
        }
    }

    private static boolean shouldExtinguish(Entity entity) {
        if (!canBurnTarget(entity)) {
            return true;
        }
        return entity.isInWaterRainOrBubble() || entity.isInPowderSnow;
    }

    /**
     * 当外部机制（喷溅水瓶、炼药锅、灭火指令等）调用 Entity.clearFire() 时同步扑灭冥火。
     */
    public static void onVanillaClearFire(Entity entity) {
        if (entity == null || entity.level().isClientSide() || Boolean.TRUE.equals(INTERNAL_CLEAR.get())) {
            return;
        }
        if (isGrimFlameActive(entity)) {
            extinguish(entity, false, false);
        }
    }

    public static void extinguish(Entity entity, boolean clearVanillaFire, boolean playFizzSound) {
        if (entity == null || entity.level().isClientSide()) {
            return;
        }
        boolean wasActive = ACTIVE_FLAMES.remove(entity.getUUID()) != null;
        CompoundTag data = entity.getPersistentData();
        if (data.getBoolean(NBT_ACTIVE)) {
            wasActive = true;
            data.remove(NBT_ACTIVE);
            data.remove(NBT_CASTER);
        }
        if (!wasActive) {
            return;
        }

        if (clearVanillaFire && entity.getRemainingFireTicks() > 0) {
            INTERNAL_CLEAR.set(Boolean.TRUE);
            try {
                entity.clearFire();
            } finally {
                INTERNAL_CLEAR.set(Boolean.FALSE);
            }
        }
        if (playFizzSound && entity.level() instanceof ServerLevel sl) {
            sl.playSound(null, entity.getX(), entity.getY(), entity.getZ(),
                    SoundEvents.GENERIC_EXTINGUISH_FIRE, SoundSource.NEUTRAL, 0.7F, 1.5F);
        }
        syncToTracking(entity, false);
    }

    /**
     * 实体死亡瞬间：清除服务端持久数据避免异常残留，但暂不向客户端发关闭包，
     * 让尸体倒地化烟的 1 秒内始终保持红色冥火外观（离开世界时由客户端 EntityLeaveLevelEvent 自动清理缓存）。
     */
    public static void onEntityDeath(Entity entity) {
        if (entity == null || entity.level().isClientSide()) {
            return;
        }
        ACTIVE_FLAMES.remove(entity.getUUID());
        CompoundTag data = entity.getPersistentData();
        data.remove(NBT_ACTIVE);
        data.remove(NBT_CASTER);
    }

    public static void clearRuntimeOnly(UUID entityId) {
        if (entityId != null) {
            ACTIVE_FLAMES.remove(entityId);
        }
    }

    /**
     * 构造命中瞬间的 +50% 附加冥火伤害源（开启防火穿透时使用 grim_flame_burst，关闭时退回原版 ON_FIRE）。
     */
    public static DamageSource createGrimFlameBurstSource(ServerLevel level, @Nullable Entity direct, @Nullable Entity caster) {
        ResourceKey<DamageType> key = Config.GRIM_FLAME_BURN_FIRE_IMMUNE.get()
                ? GRIM_FLAME_BURST_TYPE
                : DamageTypes.ON_FIRE;
        var registry = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
        var holder = registry.getHolder(key).orElseGet(() -> registry.getHolderOrThrow(DamageTypes.ON_FIRE));
        return new DamageSource(holder, direct, caster);
    }

    /**
     * 构造持续燃烧的冥火伤害源（开启防火穿透时使用 grim_flame，关闭时退回原版 ON_FIRE）。
     */
    public static DamageSource createGrimFlameDotSource(ServerLevel level, @Nullable Entity direct, @Nullable Entity caster) {
        ResourceKey<DamageType> key = Config.GRIM_FLAME_BURN_FIRE_IMMUNE.get()
                ? GRIM_FLAME_DOT_TYPE
                : DamageTypes.ON_FIRE;
        var registry = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
        var holder = registry.getHolder(key).orElseGet(() -> registry.getHolderOrThrow(DamageTypes.ON_FIRE));
        return new DamageSource(holder, direct, caster);
    }

    /**
     * 执行一次持续冥火灼烧跳伤：
     * - 参考原版灵魂火默认造成 2.0 点伤害并挂载原施法者归属；
     * - 保存并还原 invulnerableTime，确保自身稳定按节拍跳伤，同时绝不干扰或吞掉玩家连发枪械/霰弹枪弹丸伤害。
     */
    public static void dealGrimFlameDot(LivingEntity victim) {
        if (victim == null || !(victim.level() instanceof ServerLevel serverLevel) || !victim.isAlive()) {
            return;
        }
        float dotDamage = Config.GRIM_FLAME_TICK_DAMAGE.get().floatValue();
        if (dotDamage <= 0.01F) {
            return;
        }
        Entity caster = resolveCaster(serverLevel, victim);
        DamageSource source = createGrimFlameDotSource(serverLevel, caster, caster);
        int savedInvuln = victim.invulnerableTime;
        DEALING_DOT.set(Boolean.TRUE);
        try {
            victim.invulnerableTime = 0;
            victim.hurt(source, dotDamage);
        } finally {
            victim.invulnerableTime = savedInvuln;
            DEALING_DOT.set(Boolean.FALSE);
        }
    }

    @Nullable
    private static Entity resolveCaster(ServerLevel level, Entity victim) {
        FlameEntry entry = ACTIVE_FLAMES.get(victim.getUUID());
        UUID casterUuid = entry != null ? entry.casterUuid : null;
        if (casterUuid == null && victim.getPersistentData().hasUUID(NBT_CASTER)) {
            casterUuid = victim.getPersistentData().getUUID(NBT_CASTER);
        }
        if (casterUuid == null) {
            return null;
        }
        Entity found = level.getEntity(casterUuid);
        if (found != null) {
            return found;
        }
        return level.getServer().getPlayerList().getPlayer(casterUuid);
    }

    public static void forceSyncOff(Entity entity) {
        if (entity != null && !entity.level().isClientSide()) {
            syncToTracking(entity, false);
        }
    }

    public static void syncToPlayer(ServerPlayer viewer, Entity target) {
        if (viewer != null && target != null && isGrimFlameActive(target)) {
            PacketDistributor.sendToPlayer(viewer, new S2CGrimFlameSyncPacket(target.getId(), true));
        }
    }

    private static void syncToTracking(Entity entity, boolean burning) {
        if (entity.level() instanceof ServerLevel && !entity.isRemoved()) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(
                    entity,
                    new S2CGrimFlameSyncPacket(entity.getId(), burning)
            );
        }
    }
}
