package com.yumi.artificegunfumaids.effect;

import com.yumi.artificegunfumaids.registry.ModMobEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「开放创伤」药水效果事件驱动：
 * 1. 阻断自然生命恢复（配合 FoodDataMixin 标记），并将药水等其他回血效果降低为原本的 1/3；
 * 2. 提高处于开放创伤状态的目标所受伤害倍率（I 级 ×1.15，II 级 ×1.30）；
 * 3. 对免疫药水效果的特殊目标（如凋灵/末影龙/免药水 Boss）提供轻量内部兜底追踪，确保易伤与减疗同样生效。
 */
public final class OpenWoundEvents {
    private static final ThreadLocal<Boolean> NATURAL_REGEN_ACTIVE = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final Map<UUID, ImmuneWoundState> IMMUNE_WOUNDS = new ConcurrentHashMap<>();

    private record ImmuneWoundState(int amplifier, long expireGameTime) {}

    private OpenWoundEvents() {}

    public static void setNaturalRegenActive(boolean active) {
        if (active) {
            NATURAL_REGEN_ACTIVE.set(Boolean.TRUE);
        } else {
            NATURAL_REGEN_ACTIVE.remove();
        }
    }

    /**
     * 空尖弹头命中时施加/叠加「开放创伤」：
     * - 首次命中：I 级，持续 3 秒；
     * - 存在药效时再命中：在剩余时间上 +2 秒（封顶 30 秒），累计时长 > 10 秒时升级为 II 级；
     * - 若目标免疫药水效果，则回落到内部追踪表以相同规则生效受伤倍率与减疗。
     */
    public static void applyFromHollowPoint(@Nullable LivingEntity target) {
        if (target == null || target.level().isClientSide() || !target.isAlive()) {
            return;
        }

        MobEffectInstance existing = target.getEffect(ModMobEffects.OPEN_WOUND);
        int newDuration;
        int newAmplifier;
        if (existing != null) {
            newDuration = Math.min(
                    OpenWoundEffect.MAX_DURATION_TICKS,
                    existing.getDuration() + OpenWoundEffect.STACK_BONUS_DURATION_TICKS
            );
            newAmplifier = Math.max(
                    existing.getAmplifier(),
                    newDuration > OpenWoundEffect.TIER2_THRESHOLD_TICKS ? 1 : 0
            );
        } else {
            newDuration = OpenWoundEffect.INITIAL_DURATION_TICKS;
            newAmplifier = 0;
        }

        target.addEffect(new MobEffectInstance(
                ModMobEffects.OPEN_WOUND,
                newDuration,
                newAmplifier,
                false,
                true,
                true
        ));

        if (target.hasEffect(ModMobEffects.OPEN_WOUND)) {
            IMMUNE_WOUNDS.remove(target.getUUID());
            return;
        }

        // 目标免疫药水效果（如末影龙/凋灵等）：启用同规则内部兜底，保证受伤倍率与 1/3 减疗仍有效
        long now = target.level().getGameTime();
        UUID id = target.getUUID();
        ImmuneWoundState prev = IMMUNE_WOUNDS.get(id);
        int fallbackDuration;
        int fallbackAmp;
        if (prev != null && prev.expireGameTime > now) {
            int remaining = (int) Math.min(OpenWoundEffect.MAX_DURATION_TICKS, prev.expireGameTime - now);
            fallbackDuration = Math.min(
                    OpenWoundEffect.MAX_DURATION_TICKS,
                    remaining + OpenWoundEffect.STACK_BONUS_DURATION_TICKS
            );
            fallbackAmp = Math.max(
                    prev.amplifier,
                    fallbackDuration > OpenWoundEffect.TIER2_THRESHOLD_TICKS ? 1 : 0
            );
        } else {
            fallbackDuration = OpenWoundEffect.INITIAL_DURATION_TICKS;
            fallbackAmp = 0;
        }
        IMMUNE_WOUNDS.put(id, new ImmuneWoundState(fallbackAmp, now + fallbackDuration));
        if (IMMUNE_WOUNDS.size() > 256) {
            IMMUNE_WOUNDS.values().removeIf(st -> now >= st.expireGameTime);
        }
    }

    /**
     * 获取目标当前的开放创伤有效等级（无创伤返回 0，I 级返回 1，II 级返回 2）。
     */
    public static int getEffectiveWoundLevel(@Nullable LivingEntity entity) {
        if (entity == null) {
            return 0;
        }
        MobEffectInstance effect = entity.getEffect(ModMobEffects.OPEN_WOUND);
        if (effect != null) {
            return Math.max(1, effect.getAmplifier() + 1);
        }
        ImmuneWoundState immune = IMMUNE_WOUNDS.get(entity.getUUID());
        if (immune != null) {
            long now = entity.level().getGameTime();
            if (now < immune.expireGameTime) {
                return Math.max(1, immune.amplifier + 1);
            }
            IMMUNE_WOUNDS.remove(entity.getUUID());
        }
        return 0;
    }

    /**
     * 阻断自然生命恢复，并将药水等其他回血效果降低为原本的 1/3。
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingHeal(LivingHealEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide() || event.getAmount() <= 0.0F) {
            return;
        }
        if (getEffectiveWoundLevel(entity) <= 0) {
            return;
        }
        if (Boolean.TRUE.equals(NATURAL_REGEN_ACTIVE.get())) {
            event.setCanceled(true);
            return;
        }
        event.setAmount(event.getAmount() * OpenWoundEffect.HEAL_RETENTION_RATIO);
    }

    /**
     * 目标受伤倍率加成（先于空尖弹施加新一层创伤前结算，确保首发射击先挂创伤、后续任意来源伤害均吃易伤倍率）。
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide() || event.getAmount() <= 0.0F) {
            return;
        }
        int level = getEffectiveWoundLevel(target);
        if (level <= 0) {
            return;
        }
        float multiplier = 1.0F + level * OpenWoundEffect.DAMAGE_TAKEN_BONUS_PER_LEVEL;
        event.setAmount(event.getAmount() * multiplier);
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide()) {
            IMMUNE_WOUNDS.remove(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        IMMUNE_WOUNDS.clear();
    }
}
