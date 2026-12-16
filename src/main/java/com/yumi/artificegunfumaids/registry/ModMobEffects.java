package com.yumi.artificegunfumaids.registry;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import com.yumi.artificegunfumaids.effect.DeadEyeStasisEffect;
import com.yumi.artificegunfumaids.effect.FocusEffect;
import com.yumi.artificegunfumaids.effect.OpenWoundEffect;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 模组药水状态效果注册表。
 */
public final class ModMobEffects {
    public static final DeferredRegister<MobEffect> MOB_EFFECTS =
            DeferredRegister.create(Registries.MOB_EFFECT, ArtificeGunFuMaids.MOD_ID);

    public static final DeferredHolder<MobEffect, DeadEyeStasisEffect> DEAD_EYE_STASIS =
            MOB_EFFECTS.register("grim_flame_stasis", DeadEyeStasisEffect::new);

    public static final DeferredHolder<MobEffect, FocusEffect> FOCUS =
            MOB_EFFECTS.register("focus", FocusEffect::new);

    public static final DeferredHolder<MobEffect, OpenWoundEffect> OPEN_WOUND =
            MOB_EFFECTS.register("open_wound", OpenWoundEffect::new);

    public static void register(IEventBus modEventBus) {
        MOB_EFFECTS.register(modEventBus);
    }

    private ModMobEffects() {
    }
}
