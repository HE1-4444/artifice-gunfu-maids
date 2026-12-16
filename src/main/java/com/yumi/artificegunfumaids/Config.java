package com.yumi.artificegunfumaids;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

/**
 * 通用配置：涵盖手枪双持平衡惩罚、死神之眼参数以及女仆训练饼干数值。
 */
public final class Config {
    public static final ModConfigSpec SPEC;

    // ==================== 1. 手枪双持与副手配置 ====================
    public static final ModConfigSpec.BooleanValue ENABLE_DUAL_WIELD;
    public static final ModConfigSpec.DoubleValue DUAL_WIELD_SPREAD_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue DUAL_WIELD_FOCUS_RECOVERY_DIVISOR;
    public static final ModConfigSpec.DoubleValue DUAL_WIELD_FOCUS_MAX_PENALTY_DEG;
    public static final ModConfigSpec.DoubleValue DUAL_WIELD_RECOIL_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue DUAL_WIELD_RELOAD_TIME_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue DUAL_WIELD_DAMAGE_PENALTY;
    public static final ModConfigSpec.IntValue DUAL_WIELD_OFFHAND_DELAY_TICKS;
    public static final ModConfigSpec.DoubleValue OFFHAND_SINGLE_SPREAD_MULTIPLIER;

    // ==================== 2. 冥火凭依（原死神之眼）配件配置 ====================
    public static final ModConfigSpec.DoubleValue DEAD_EYE_ZOOM_FOV_MULTIPLIER;
    public static final ModConfigSpec.IntValue DEAD_EYE_RAMP_TICKS;
    public static final ModConfigSpec.IntValue DEAD_EYE_ACTIVE_DURATION_TICKS;
    public static final ModConfigSpec.DoubleValue DEAD_EYE_MIN_ENTITY_SPEED_SCALE;
    public static final ModConfigSpec.DoubleValue DEAD_EYE_MIN_RANGE;
    public static final ModConfigSpec.DoubleValue DEAD_EYE_MAX_RANGE;
    public static final ModConfigSpec.DoubleValue DEAD_EYE_MIN_FOV_HALF_ANGLE_DEG;
    public static final ModConfigSpec.DoubleValue DEAD_EYE_MAX_FOV_HALF_ANGLE_DEG;
    public static final ModConfigSpec.IntValue DEAD_EYE_MAX_TARGETS;
    public static final ModConfigSpec.DoubleValue DEAD_EYE_DAMAGE_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue DEAD_EYE_EXTRA_FIRE_DAMAGE_RATIO;
    public static final ModConfigSpec.BooleanValue GRIM_FLAME_BURN_FIRE_IMMUNE;
    public static final ModConfigSpec.IntValue GRIM_FLAME_TICK_INTERVAL_TICKS;
    public static final ModConfigSpec.DoubleValue GRIM_FLAME_TICK_DAMAGE;
    public static final ModConfigSpec.DoubleValue DEAD_EYE_FOCUS_ACCURACY;
    public static final ModConfigSpec.DoubleValue DEAD_EYE_COOLDOWN_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue DEAD_EYE_KILL_COOLDOWN_BOOST_STEP;
    public static final ModConfigSpec.DoubleValue DEAD_EYE_KILL_COOLDOWN_MAX_SPEED;
    public static final ModConfigSpec.IntValue DEAD_EYE_KILL_COOLDOWN_BOOST_DURATION_TICKS;
    public static final ModConfigSpec.IntValue DEAD_EYE_KILL_COOLDOWN_INSTANT_REDUCE_TICKS;
    public static final ModConfigSpec.DoubleValue DEAD_EYE_SOUL_COIN_SPAWN_CHANCE;
    public static final ModConfigSpec.DoubleValue DEAD_EYE_AIR_SLOW_FALL_SPEED;
    public static final ModConfigSpec.BooleanValue DEAD_EYE_IGNORE_FRIENDLY_ENTITIES;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> DEAD_EYE_IGNORE_ENTITY_WHITELIST;

    // ==================== 2.5 幸运硬币配件配置 ====================
    public static final ModConfigSpec.IntValue LUCKY_COIN_MAX_CHARGES;
    public static final ModConfigSpec.IntValue LUCKY_COIN_RECHARGE_TICKS;
    public static final ModConfigSpec.DoubleValue LUCKY_COIN_DAMAGE_MULTIPLIER;
    public static final ModConfigSpec.IntValue LUCKY_COIN_LUCK_DURATION_TICKS;
    public static final ModConfigSpec.IntValue LUCKY_COIN_LUCK_AMPLIFIER;
    public static final ModConfigSpec.DoubleValue LUCKY_COIN_GRAVITY_MULTIPLIER;

    // ==================== 3. 女仆联动配置 ====================
    public static final ModConfigSpec.DoubleValue MAID_BASE_RANGE;
    public static final ModConfigSpec.DoubleValue MAID_BASE_FAVORABILITY_RANGE_STEP;
    public static final ModConfigSpec.DoubleValue MAID_BISCUIT_RANGE_BONUS;
    public static final ModConfigSpec.DoubleValue MAID_BISCUIT_FAVORABILITY_STEP;
    public static final ModConfigSpec.DoubleValue MAID_BISCUIT_FIRE_RATE_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue MAID_BISCUIT_SPREAD_MULTIPLIER;
    public static final ModConfigSpec.BooleanValue MAID_BISCUIT_LEAD_PREDICTION;
    public static final ModConfigSpec.BooleanValue MAID_FOLLOW_OWNER_TARGET;
    public static final ModConfigSpec.IntValue MAID_OWNER_TARGET_TTL_TICKS;
    public static final ModConfigSpec.BooleanValue MAID_CONSUME_AMMO;
    public static final ModConfigSpec.DoubleValue MAID_PISTOL_SAFE_DISTANCE;
    public static final ModConfigSpec.DoubleValue MAID_HEAVY_SAFE_DISTANCE;
    public static final ModConfigSpec.DoubleValue MAID_HIGH_HEALTH_THRESHOLD;
    public static final ModConfigSpec.DoubleValue MAID_HIGH_HEALTH_SAFE_DISTANCE_BONUS;
    public static final ModConfigSpec.DoubleValue MAID_PROACTIVE_AGGRO_RANGE;
    public static final ModConfigSpec.IntValue MAID_MISS_APPROACH_SHOTS;
    public static final ModConfigSpec.IntValue MAID_MISS_APPROACH_TICKS;
    public static final ModConfigSpec.DoubleValue MAID_MISS_APPROACH_SAFE_DISTANCE;
    public static final ModConfigSpec.BooleanValue MAID_OWNER_FOLLOW_SMART;
    public static final ModConfigSpec.DoubleValue MAID_COMBAT_OWNER_LEASH_RANGE;
    public static final ModConfigSpec.DoubleValue MAID_COMBAT_OWNER_TELEPORT_RANGE;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.comment("手枪专属双持与副手单持设置（两者严格互斥不叠加；副手枪械禁止瞄准）").push("dual_wield");
        ENABLE_DUAL_WIELD = b.define("enableDualWield", true);
        DUAL_WIELD_SPREAD_MULTIPLIER = b.comment("双持基础散射倍率").defineInRange("spreadMultiplier", 1.55, 1.0, 5.0);
        DUAL_WIELD_FOCUS_RECOVERY_DIVISOR = b.comment("双持聚焦回稳耗时倍率（越大代表重新聚准需要更久）").defineInRange("focusRecoveryDivisor", 1.85, 1.0, 6.0);
        DUAL_WIELD_FOCUS_MAX_PENALTY_DEG = b.comment("双持连射失稳附加的最大额外散布角度").defineInRange("focusMaxPenaltyDeg", 4.5, 0.0, 20.0);
        DUAL_WIELD_RECOIL_MULTIPLIER = b.comment("双持镜头后坐力倍率").defineInRange("recoilMultiplier", 1.25, 1.0, 4.0);
        DUAL_WIELD_RELOAD_TIME_MULTIPLIER = b.comment("双持手枪时的换弹时间倍率（1.25 = 换弹时间增加25%）").defineInRange("reloadTimeMultiplier", 1.25, 1.0, 3.0);
        DUAL_WIELD_DAMAGE_PENALTY = b.comment("双持手枪时的伤害减成（0.10 = -10% 伤害；佩戴双枪挂带后减免55%惩罚）").defineInRange("damagePenalty", 0.10, 0.0, 0.75);
        DUAL_WIELD_OFFHAND_DELAY_TICKS = b.comment("主手开火后副手开火延迟（0=同帧齐射，1~3=错峰双连射）").defineInRange("offhandDelayTicks", 0, 0, 10);
        OFFHAND_SINGLE_SPREAD_MULTIPLIER = b.comment("仅副手单持枪械时的散射倍率（1.10 = +10% 扩散，且禁止瞄准，不与双持叠加）").defineInRange("offhandSingleSpreadMultiplier", 1.10, 1.0, 3.0);
        b.pop();

        b.comment("冥火凭依（Grim Flame Possession）配件设置（按住右键瞄准进入索敌准备，激活后凝滞目标、悬停齐发、附加火焰伤害并点燃永不被动熄灭的红色冥火）").push("dead_eye");
        DEAD_EYE_ZOOM_FOV_MULTIPLIER = b.comment("普通右键瞄准时的视野缩放倍率（越小放大越明显）").defineInRange("zoomFovMultiplier", 0.85, 0.4, 1.0);
        DEAD_EYE_RAMP_TICKS = b.comment("索敌准备阶段持续 tick 数（期间渐进滤镜并逐步锁定视野内目标，默认 40 tick = 2 秒）").defineInRange("rampTicks", 40, 10, 200);
        DEAD_EYE_ACTIVE_DURATION_TICKS = b.comment("正式激活后最长可持续 tick 数（松开瞄准可随时提前收束齐射，默认 80 tick = 4 秒）").defineInRange("activeDurationTicks", 80, 20, 300);
        DEAD_EYE_MIN_ENTITY_SPEED_SCALE = b.comment("兼容保留项（当前已改为冥火凝滞效果控制）").defineInRange("minEntitySpeedScale", 0.02, 0.0, 0.25);
        DEAD_EYE_MIN_RANGE = b.comment("兼容保留项（当前已改为全程最大射程起手）").defineInRange("minRange", 12.0, 4.0, 64.0);
        DEAD_EYE_MAX_RANGE = b.comment("全射程索敌距离（格，准星起手即覆盖完整距离）").defineInRange("maxRange", 64.0, 8.0, 96.0);
        DEAD_EYE_MIN_FOV_HALF_ANGLE_DEG = b.comment("准备起始准星半角（度，从准星核心向外渐扩）").defineInRange("minFovHalfAngleDeg", 5.0, 2.0, 60.0);
        DEAD_EYE_MAX_FOV_HALF_ANGLE_DEG = b.comment("扩圈最大视角半角（度，50° 覆盖正常全屏视角）").defineInRange("maxFovHalfAngleDeg", 50.0, 10.0, 85.0);
        DEAD_EYE_MAX_TARGETS = b.comment("单次冥火凭依最多同时高亮锁定的目标数量上限").defineInRange("maxTargets", 10, 1, 24);
        DEAD_EYE_DAMAGE_MULTIPLIER = b.comment("旧版通用伤害倍率保留项（当前已改由 extraFireDamageRatio 结算 +50% 附加火焰伤害）").defineInRange("damageMultiplier", 1.0, 1.0, 5.0);
        DEAD_EYE_EXTRA_FIRE_DAMAGE_RATIO = b.comment("冥火凭依激活期间子弹命中造成的附加冥火伤害比例（默认 0.5 = +50% 附加伤害，同时点燃不可被动熄灭的红色冥火）").defineInRange("extraFireDamageRatio", 0.5, 0.0, 5.0);
        GRIM_FLAME_BURN_FIRE_IMMUNE = b.comment("红色冥火是否采用独立冥火伤害类型穿透防火生物（烈焰人/凋灵骷髅/僵尸猪灵/岩浆怪等）与抗火药水（默认 true）").define("grimFlameBurnFireImmune", true);
        GRIM_FLAME_TICK_INTERVAL_TICKS = b.comment("红色冥火持续灼烧的跳伤间隔（tick，参考原版灵魂火默认 10 tick = 0.5 秒一跳；设为 20 即 1 秒一跳）").defineInRange("grimFlameTickIntervalTicks", 10, 4, 200);
        GRIM_FLAME_TICK_DAMAGE = b.comment("红色冥火持续灼烧每次跳伤数值（参考原版灵魂火默认 2.0 点）").defineInRange("grimFlameTickDamage", 2.0, 0.5, 50.0);
        DEAD_EYE_FOCUS_ACCURACY = b.comment("冥火凭依期间聚焦精度（0.99 = 聚焦99%，剩余1%极微小散布）").defineInRange("focusAccuracy", 0.99, 0.5, 1.0);
        DEAD_EYE_COOLDOWN_MULTIPLIER = b.comment("冷却时间 = 实际技能持续时长 * 该倍率（默认 7.0）").defineInRange("cooldownMultiplier", 7.0, 1.0, 20.0);
        DEAD_EYE_KILL_COOLDOWN_BOOST_STEP = b.comment("冷却期间每次击杀生物增加的冷却恢复速率加成（默认 +1.0，击杀即进入 2.0x 恢复速度）").defineInRange("killCooldownBoostStep", 1.0, 0.0, 10.0);
        DEAD_EYE_KILL_COOLDOWN_MAX_SPEED = b.comment("击杀生物可达到的最高冷却恢复速率上限（默认 2.0x，连杀刷新加速时长不继续叠加倍率）").defineInRange("killCooldownMaxSpeed", 2.0, 1.0, 20.0);
        DEAD_EYE_KILL_COOLDOWN_BOOST_DURATION_TICKS = b.comment("每次击杀生物提供/刷新的冷却加速持续时长（tick，默认 100 = 5 秒）").defineInRange("killCooldownBoostDurationTicks", 100, 10, 600);
        DEAD_EYE_KILL_COOLDOWN_INSTANT_REDUCE_TICKS = b.comment("冷却期间每击杀 1 只生物立刻额外削减的剩余冷却（tick，默认 0 = 纯 2 倍加速）").defineInRange("killCooldownInstantReduceTicks", 0, 0, 200);
        DEAD_EYE_SOUL_COIN_SPAWN_CHANCE = b.comment("冥火凭依激活期间，装备魂火硬币配件向锁定敌人开火时直接弹出硬币的概率（默认 0.75 = 75%）").defineInRange("soulCoinSpawnChance", 0.75, 0.0, 1.0);
        DEAD_EYE_AIR_SLOW_FALL_SPEED = b.comment("冥火凭依激活时在空中的最大下坠速度（格/tick，越小缓降越强，默认 0.035）").defineInRange("airSlowFallSpeed", 0.035, 0.005, 0.25);
        DEAD_EYE_IGNORE_FRIENDLY_ENTITIES = b.comment("冥火凭依是否默认忽略友方单位（仅保护驯服宠物、驯服女仆与同队玩家；主动仇恨攻击玩家的目标仍可锁定）").define("ignoreFriendlyEntities", true);
        DEAD_EYE_IGNORE_ENTITY_WHITELIST = b.comment("冥火凭依额外免锁白名单（默认为空；可手动填入实体注册名如 minecraft:villager，名单内的生物不会被锁定，主动仇恨玩家的除外）")
                .defineListAllowEmpty(
                        "ignoreEntityWhitelist",
                        List.of(),
                        () -> "",
                        obj -> obj instanceof String s && !s.isBlank()
                );
        b.pop();

        b.comment("幸运硬币配件设置（按快捷键抛币，最多储存 2 枚；击中硬币获专注并造成 180% 无视护甲弹射伤害）").push("lucky_coin");
        LUCKY_COIN_MAX_CHARGES = b.comment("幸运硬币最大储币数量（默认 2 枚）").defineInRange("maxCharges", 2, 1, 6);
        LUCKY_COIN_RECHARGE_TICKS = b.comment("单枚幸运硬币冷却恢复耗时（tick，默认 120 = 6 秒）").defineInRange("rechargeTicks", 120, 20, 1200);
        LUCKY_COIN_DAMAGE_MULTIPLIER = b.comment("击中幸运硬币后的弹射伤害倍率（默认 1.8 = 180% 伤害且无视护甲）").defineInRange("damageMultiplier", 1.8, 1.0, 10.0);
        LUCKY_COIN_LUCK_DURATION_TICKS = b.comment("击中 1 枚幸运硬币时给予射手的「专注」基础持续时间（tick，默认 120 = 6 秒；同枪连中每多 1 枚额外 +80 tick）").defineInRange("luckDurationTicks", 120, 20, 2400);
        LUCKY_COIN_LUCK_AMPLIFIER = b.comment("击中 1 枚幸运硬币时给予射手的「专注」基础等级（0 = 专注 I；同枪连中每多 1 枚 +1 级，最高专注 V）").defineInRange("luckAmplifier", 0, 0, 4);
        LUCKY_COIN_GRAVITY_MULTIPLIER = b.comment("幸运硬币相对原版魂火硬币的下落重力倍率（默认 1.5 = 1.5 倍下落速度）").defineInRange("gravityMultiplier", 1.5, 0.5, 4.0);
        b.pop();

        b.comment("车万女仆软联动设置（精确眼高瞄准 + 好感度挂钩射程/射速/精准/换弹/预判）").push("maid_compat");
        MAID_BASE_RANGE = b.comment("好感度 0 级时的基础索敌/射击距离（格）").defineInRange("baseRange", 30.0, 8.0, 96.0);
        MAID_BASE_FAVORABILITY_RANGE_STEP = b.comment("每级女仆好感度提供的额外基础射程（格）").defineInRange("baseFavorabilityRangeStep", 3.0, 0.0, 16.0);
        MAID_BISCUIT_RANGE_BONUS = b.comment("好感度满级/高阶成长时的额外射程基准加成（格，随好感度 1~3 级阶梯生效）").defineInRange("biscuitRangeBonus", 14.0, 0.0, 64.0);
        MAID_BISCUIT_FAVORABILITY_STEP = b.comment("好感度 2~3 级时每级额外提供的远距射程步长（格）").defineInRange("biscuitFavorabilityStep", 3.0, 0.0, 16.0);
        MAID_BISCUIT_FIRE_RATE_MULTIPLIER = b.comment("女仆好感度 2 级时的基准开火速率提升倍率（1/3 级按比例阶梯缩放）").defineInRange("biscuitFireRateMultiplier", 1.35, 1.0, 3.0);
        MAID_BISCUIT_SPREAD_MULTIPLIER = b.comment("女仆好感度 2 级时的基准散射乘数（越小越精准，1/3 级按比例阶梯缩放）").defineInRange("biscuitSpreadMultiplier", 0.55, 0.05, 1.0);
        MAID_BISCUIT_LEAD_PREDICTION = b.comment("女仆好感度达到 1 级及以上时是否启用移动目标提前量预判").define("biscuitLeadPrediction", true);
        MAID_FOLLOW_OWNER_TARGET = b.comment("是否优先集火主人近期攻击的目标").define("followOwnerTarget", true);
        MAID_OWNER_TARGET_TTL_TICKS = b.comment("集火主人目标的记忆有效期（tick）").defineInRange("ownerTargetTtlTicks", 120, 20, 600);
        MAID_CONSUME_AMMO = b.comment("女仆换弹是否消耗自身背包内的弹药").define("consumeAmmo", true);
        MAID_PISTOL_SAFE_DISTANCE = b.comment("女仆使用手枪/双枪时尽量保持的最小安全交战距离").defineInRange("pistolSafeDistance", 11.5, 4.0, 28.0);
        MAID_HEAVY_SAFE_DISTANCE = b.comment("女仆使用重型武器（如步枪/加特林/炮类）时尽量保持的最小安全交战距离").defineInRange("heavySafeDistance", 15.0, 6.0, 32.0);
        MAID_HIGH_HEALTH_THRESHOLD = b.comment("判定为高血量强敌（Boss/精英怪）的生命值阈值（超过该值时女仆会额外拉开安全距离，默认 100）").defineInRange("highHealthThreshold", 100.0, 20.0, 10000.0);
        MAID_HIGH_HEALTH_SAFE_DISTANCE_BONUS = b.comment("面对高血量强敌（生命值超过阈值）时，额外增加的安全交战距离（格，默认 +4.0）").defineInRange("highHealthSafeDistanceBonus", 4.0, 0.0, 24.0);
        MAID_PROACTIVE_AGGRO_RANGE = b.comment("女仆对未产生仇恨散怪的主动索敌警戒半径（格，默认 18.0）；已仇恨主人/女仆或主人集火的目标仍享受完整射程").defineInRange("proactiveAggroRange", 18.0, 4.0, 48.0);
        MAID_MISS_APPROACH_SHOTS = b.comment("女仆对同一目标连续未命中开枪达到此次数（并满足时长，或达到 2 倍次数）后，主动靠近目标以提升命中率").defineInRange("missApproachShots", 4, 1, 30);
        MAID_MISS_APPROACH_TICKS = b.comment("女仆对同一目标连续开枪但未命中持续达到该 tick 数（默认 60 = 3 秒）后触发主动靠近").defineInRange("missApproachTicks", 60, 20, 300);
        MAID_MISS_APPROACH_SAFE_DISTANCE = b.comment("因长时间未命中而主动靠近目标时，仍严格守住的最小安全距离（格；重型武器会在此基础上额外保留缓冲）").defineInRange("missApproachSafeDistance", 7.5, 3.0, 20.0);
        MAID_OWNER_FOLLOW_SMART = b.comment("是否启用看情况跟随主人：接战时允许在战斗活动半径内自由走位/压进，脱战或主人走远后自动跟上").define("smartOwnerFollow", true);
        MAID_COMBAT_OWNER_LEASH_RANGE = b.comment("战斗中允许女仆远离主人的最大距离（格）；超出该范围后优先停止追远并向主人靠拢").defineInRange("combatOwnerLeashRange", 28.0, 10.0, 64.0);
        MAID_COMBAT_OWNER_TELEPORT_RANGE = b.comment("战斗中主人远离超过该距离（格，自动不小于 combatOwnerLeashRange + 6）时放弃当前目标并瞬移归队").defineInRange("combatOwnerTeleportRange", 38.0, 16.0, 96.0);
        b.pop();

        SPEC = b.build();
    }

    private Config() {}
}
