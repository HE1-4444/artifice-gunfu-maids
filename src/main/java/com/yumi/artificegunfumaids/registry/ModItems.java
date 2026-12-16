package com.yumi.artificegunfumaids.registry;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import com.yumi.artificegunfumaids.dualwield.DualHolsterItem;
import com.yumi.artificegunfumaids.modifier.ArmorPiercingModifier;
import com.yumi.artificegunfumaids.modifier.DeadEyeModifier;
import com.yumi.artificegunfumaids.modifier.ExtendedMagazineModifier;
import com.yumi.artificegunfumaids.modifier.HollowCoreModifier;
import com.yumi.artificegunfumaids.modifier.HollowPointModifier;
import com.yumi.artificegunfumaids.modifier.LuckyCoinModifier;
import com.yumi.artificegunfumaids.modifier.LuckyRicochetModifier;
import com.yumi.artificegunfumaids.modifier.PhantomBulletModifier;
import io.redspace.irons_artifice.item.BulletContainerItem;
import io.redspace.irons_artifice.modifier.ModifierItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

/**
 * 模组物品注册：
 * - 死神之眼战术瞄具、铜/铁/下界合金扩容子弹仓、空尖弹头、空心弹头、穿甲弹头、幻影子弹（Iron's Artifice GunModifier 配件）
 * - 扩容弹药盒（512 发容量，继承 BulletContainerItem 交互与女仆/玩家自动供弹）
 * - 专注训练饼干 I/II/III & 双枪快拔协同挂带（车万女仆 IMaidBauble 饰品）
 * - 女仆枪手任务图标
 */
public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ArtificeGunFuMaids.MOD_ID);

    public static final DeferredItem<ModifierItem> DEAD_EYE_MODIFIER = ITEMS.register(
            "grim_flame_possession",
            () -> new ModifierItem(
                    new Item.Properties().stacksTo(1).rarity(Rarity.EPIC),
                    new DeadEyeModifier()
            )
    );

    public static final DeferredItem<ModifierItem> LUCKY_COIN_MODIFIER = ITEMS.register(
            "lucky_coin_modifier",
            () -> new ModifierItem(
                    new Item.Properties().stacksTo(1).rarity(Rarity.RARE),
                    new LuckyCoinModifier()
            )
    );

    public static final DeferredItem<ModifierItem> COPPER_EXTENDED_MAGAZINE_MODIFIER = ITEMS.register(
            "copper_extended_magazine_modifier",
            () -> new ModifierItem(
                    new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON),
                    new ExtendedMagazineModifier(-0.20, 0, 0.40, 0.10, 0.15, 0.05)
            )
    );

    public static final DeferredItem<ModifierItem> IRON_EXTENDED_MAGAZINE_MODIFIER = ITEMS.register(
            "iron_extended_magazine_modifier",
            () -> new ModifierItem(
                    new Item.Properties().stacksTo(1).rarity(Rarity.RARE),
                    new ExtendedMagazineModifier(0.50, 1, -0.20)
            )
    );

    public static final DeferredItem<ModifierItem> NETHERITE_EXTENDED_MAGAZINE_MODIFIER = ITEMS.register(
            "netherite_extended_magazine_modifier",
            () -> new ModifierItem(
                    new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant(),
                    new ExtendedMagazineModifier(1.00, 2, -0.30)
            )
    );

    public static final DeferredItem<ModifierItem> HOLLOW_POINT_MODIFIER = ITEMS.register(
            "hollow_point_modifier",
            () -> new ModifierItem(
                    new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON),
                    new HollowPointModifier()
            )
    );

    public static final DeferredItem<ModifierItem> HOLLOW_CORE_MODIFIER = ITEMS.register(
            "hollow_core_modifier",
            () -> new ModifierItem(
                    new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON),
                    new HollowCoreModifier()
            )
    );

    public static final DeferredItem<ModifierItem> ARMOR_PIERCING_MODIFIER = ITEMS.register(
            "armor_piercing_modifier",
            () -> new ModifierItem(
                    new Item.Properties().stacksTo(1).rarity(Rarity.RARE),
                    new ArmorPiercingModifier()
            )
    );

    public static final DeferredItem<ModifierItem> PHANTOM_BULLET_MODIFIER = ITEMS.register(
            "phantom_bullet_modifier",
            () -> new ModifierItem(
                    new Item.Properties().stacksTo(1).rarity(Rarity.RARE)
                            .component(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true),
                    new PhantomBulletModifier()
            )
    );

    public static final DeferredItem<ModifierItem> LUCKY_RICOCHET_MODIFIER = ITEMS.register(
            "lucky_ricochet_modifier",
            () -> new ModifierItem(
                    new Item.Properties().stacksTo(1).rarity(Rarity.RARE),
                    new LuckyRicochetModifier()
            )
    );

    public static final DeferredItem<BulletContainerItem> HEAVY_BULLET_BOX = ITEMS.register(
            "heavy_bullet_box",
            () -> new BulletContainerItem(new Item.Properties().rarity(Rarity.RARE), 512)
    );

    /** 1 级饼干：左轮状饼干（通用食物，食用获得「专注 I」1 分钟，满饱食度亦可随时食用） */
    public static final DeferredItem<Item> FOCUS_TRAINING_BISCUIT = ITEMS.register(
            "focus_training_biscuit",
            () -> new Item(new Item.Properties()
                    .stacksTo(64)
                    .rarity(Rarity.UNCOMMON)
                    .food(new FoodProperties.Builder()
                            .nutrition(4)
                            .saturationModifier(0.6f)
                            .alwaysEdible()
                            .effect(() -> new MobEffectInstance(ModMobEffects.FOCUS, 20 * 60, 0), 1.0f)
                            .build())) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
                    tooltip.add(Component.translatable("tooltip.artifice_gunfu_maids.biscuit_t1.desc1").withStyle(ChatFormatting.GOLD));
                    tooltip.add(Component.translatable("tooltip.artifice_gunfu_maids.biscuit_t1.desc2").withStyle(ChatFormatting.GRAY));
                }
            }
    );

    /** 2 级饼干：火铳状饼干（通用食物，食用获得「专注 III」3 分钟，满饱食度亦可随时食用） */
    public static final DeferredItem<Item> FOCUS_TRAINING_BISCUIT_T2 = ITEMS.register(
            "focus_training_biscuit_t2",
            () -> new Item(new Item.Properties()
                    .stacksTo(64)
                    .rarity(Rarity.RARE)
                    .food(new FoodProperties.Builder()
                            .nutrition(6)
                            .saturationModifier(0.8f)
                            .alwaysEdible()
                            .effect(() -> new MobEffectInstance(ModMobEffects.FOCUS, 20 * 180, 2), 1.0f)
                            .build())) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
                    tooltip.add(Component.translatable("tooltip.artifice_gunfu_maids.biscuit_t2.desc1").withStyle(ChatFormatting.AQUA));
                    tooltip.add(Component.translatable("tooltip.artifice_gunfu_maids.biscuit_t2.desc2").withStyle(ChatFormatting.GRAY));
                }
            }
    );

    public static final DeferredItem<Item> DUAL_HOLSTER_BAUBLE = ITEMS.register(
            "dual_holster_bauble",
            () -> new DualHolsterItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON))
    );

    public static final DeferredItem<Item> MAID_GUN_MODE_ICON = ITEMS.register(
            "maid_gun_mode_icon",
            () -> new Item(new Item.Properties().stacksTo(1))
    );

    /** 创造模式物品栏标签专用动态头图物品（不加入创造栏物品列表） */
    public static final DeferredItem<Item> MOD_TAB_ICON = ITEMS.register(
            "mod_tab_icon",
            () -> new Item(new Item.Properties().stacksTo(1))
    );

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
    }

    private ModItems() {}
}
