package com.yumi.artificegunfumaids;

import com.mojang.logging.LogUtils;
import com.yumi.artificegunfumaids.compat.curios.CuriosCompatBootstrap;
import com.yumi.artificegunfumaids.compat.maid.MaidCompatBootstrap;
import com.yumi.artificegunfumaids.deadeye.DeadEyeEvents;
import com.yumi.artificegunfumaids.deadeye.client.DeadEyeClientEvents;
import com.yumi.artificegunfumaids.dualwield.DualWieldEvents;
import com.yumi.artificegunfumaids.dualwield.client.DualHolsterClientSetup;
import com.yumi.artificegunfumaids.dualwield.client.DualWieldClientEvents;
import com.yumi.artificegunfumaids.dualwield.client.OffhandAmmoHudOverlay;
import com.yumi.artificegunfumaids.dualwield.client.OffhandMuzzleFlashEmitter;
import com.yumi.artificegunfumaids.effect.FocusEffectEvents;
import com.yumi.artificegunfumaids.effect.OpenWoundEvents;
import com.yumi.artificegunfumaids.grimflame.GrimFlameEvents;
import com.yumi.artificegunfumaids.grimflame.client.GrimFlameClientEvents;
import com.yumi.artificegunfumaids.luckycoin.LuckyCoinEvents;
import com.yumi.artificegunfumaids.luckycoin.client.LuckyCoinClientEvents;
import com.yumi.artificegunfumaids.luckycoin.client.LuckyCoinHudOverlay;
import com.yumi.artificegunfumaids.luckycoin.client.LuckyCoinKeybinds;
import com.yumi.artificegunfumaids.modifier.BulletModifierEvents;
import com.yumi.artificegunfumaids.network.ModNetworking;
import com.yumi.artificegunfumaids.registry.ModCreativeTabs;
import com.yumi.artificegunfumaids.registry.ModDataComponents;
import com.yumi.artificegunfumaids.registry.ModEntities;
import com.yumi.artificegunfumaids.registry.ModIngredientTypes;
import com.yumi.artificegunfumaids.registry.ModItems;
import com.yumi.artificegunfumaids.registry.ModMobEffects;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * 「巧械：枪斗术与女仆 (Artifice: Gun-Fu & Maids)」主入口：
 * - 硬依赖 Iron's Arms 'n Artifice：提供手枪专属双持、死神之眼战术瞄具、幸运硬币与连锁弹射、特色弹匣/弹头改装及状态效果。
 * - 软依赖 Touhou Little Maid / Curios：检测到对应模组时自动启用女仆枪手 AI、双持与抛币联动及饰品栏兼容。
 */
@Mod(ArtificeGunFuMaids.MOD_ID)
public class ArtificeGunFuMaids {
    public static final String MOD_ID = "artifice_gunfu_maids";
    public static final Logger LOGGER = LogUtils.getLogger();

    public ArtificeGunFuMaids(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);

        ModDataComponents.register(modEventBus);
        ModIngredientTypes.register(modEventBus);
        ModItems.register(modEventBus);
        ModEntities.register(modEventBus);
        ModMobEffects.register(modEventBus);
        ModCreativeTabs.register(modEventBus);

        modEventBus.addListener(ModNetworking::register);

        // 注册核心系统游戏总线事件
        NeoForge.EVENT_BUS.register(DualWieldEvents.class);
        NeoForge.EVENT_BUS.register(DeadEyeEvents.class);
        NeoForge.EVENT_BUS.register(LuckyCoinEvents.class);
        NeoForge.EVENT_BUS.register(BulletModifierEvents.class);
        NeoForge.EVENT_BUS.register(FocusEffectEvents.class);
        NeoForge.EVENT_BUS.register(OpenWoundEvents.class);
        NeoForge.EVENT_BUS.register(GrimFlameEvents.class);

        if (FMLEnvironment.dist.isClient()) {
            DeadEyeClientEvents.registerClientBridge();
            GrimFlameClientEvents.registerClientBridge();
            DualHolsterClientSetup.init(modEventBus);
            LuckyCoinKeybinds.init(modEventBus);
            NeoForge.EVENT_BUS.register(DeadEyeClientEvents.class);
            NeoForge.EVENT_BUS.register(DualWieldClientEvents.class);
            NeoForge.EVENT_BUS.register(GrimFlameClientEvents.class);
            NeoForge.EVENT_BUS.register(LuckyCoinClientEvents.class);
            NeoForge.EVENT_BUS.register(LuckyCoinHudOverlay.class);
            NeoForge.EVENT_BUS.register(OffhandMuzzleFlashEmitter.class);
            NeoForge.EVENT_BUS.register(OffhandAmmoHudOverlay.class);
        }

        // 软依赖车万女仆：仅在存在 touhou_little_maid 时加载相关监听，避免缺模组崩溃
        if (ModList.get().isLoaded("touhou_little_maid")) {
            MaidCompatBootstrap.init();
            LOGGER.info("[Artifice: Gun-Fu & Maids] 检测到 Touhou Little Maid，已启用女仆枪手精准 AI、双持与抛币联动模块");
        }

        // 软依赖 Curios：仅在存在 curios 时启用腰带挂带与牛仔帽/三角帽头部饰品栏兼容
        if (ModList.get().isLoaded("curios")) {
            CuriosCompatBootstrap.init(modEventBus);
            LOGGER.info("[Artifice: Gun-Fu & Maids] 检测到 Curios，已启用双枪挂带腰带栏及牛仔帽/三角帽无护甲饰品兼容");
        }
    }
}
