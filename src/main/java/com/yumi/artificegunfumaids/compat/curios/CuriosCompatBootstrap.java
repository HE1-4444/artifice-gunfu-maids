package com.yumi.artificegunfumaids.compat.curios;

import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import com.yumi.artificegunfumaids.registry.ModItems;
import io.redspace.irons_artifice.registry.IronsArtificeItems;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurio;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

/**
 * Curios 可选软联动初始化入口（仅当 curios 模组加载时调用）：
 * 1. 为玩家提供 Curios 装备查询桥接，让双枪协调挂带戴在腰带槽（belt）或护腿槽都能减轻双持惩罚；
 * 2. 为铁艺军械官方的牛仔帽（cowboy_hat）与三角帽（tricorne）注册 Curios 头部饰品接口，
 *    戴在饰品栏时返还空属性列表（不应用护甲值），同时完整保留各自的击杀瞬装/首发增伤被动与帽子渲染。
 */
public final class CuriosCompatBootstrap {

    private CuriosCompatBootstrap() {
    }

    public static void init(IEventBus modEventBus) {
        CuriosCompatBridge.registerEquippedCheck((living, item) ->
                CuriosApi.getCuriosInventory(living).map(inv -> inv.isEquipped(item)).orElse(false)
        );
        modEventBus.addListener(CuriosCompatBootstrap::onCommonSetup);
        NeoForge.EVENT_BUS.register(CuriosCompatEvents.class);

        if (FMLEnvironment.dist.isClient()) {
            CuriosHatClientCompat.init(modEventBus);
        }
    }

    private static void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            ICurioItem zeroArmorHatCurio = new ICurioItem() {
                @Override
                public Multimap<Holder<Attribute>, AttributeModifier> getAttributeModifiers(
                        SlotContext slotContext,
                        ResourceLocation id,
                        ItemStack stack
                ) {
                    // 作为 Curios 饰品穿戴时不应用原本头盔槽的护甲/韧性属性
                    return LinkedHashMultimap.create();
                }

                @Override
                public ICurio.SoundInfo getEquipSound(SlotContext slotContext, ItemStack stack) {
                    return new ICurio.SoundInfo(SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.0F, 1.0F);
                }

                @Override
                public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
                    // 保留右键直接戴到原版头盔槽的行为，Curios 槽通过饰品界面拖放佩戴
                    return false;
                }
            };

            CuriosApi.registerCurio(IronsArtificeItems.COWBOY_HAT.get(), zeroArmorHatCurio);
            CuriosApi.registerCurio(IronsArtificeItems.TRICORNE_HAT.get(), zeroArmorHatCurio);

            CuriosApi.registerCurio(ModItems.DUAL_HOLSTER_BAUBLE.get(), new ICurioItem() {
                @Override
                public ICurio.SoundInfo getEquipSound(SlotContext slotContext, ItemStack stack) {
                    return new ICurio.SoundInfo(SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.0F, 1.0F);
                }
            });
        });
    }
}
