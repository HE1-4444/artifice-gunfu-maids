package com.yumi.artificegunfumaids.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.api.event.MaidAfterEatEvent;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import com.yumi.artificegunfumaids.luckycoin.LuckyCoinManager;
import com.yumi.artificegunfumaids.registry.ModItems;
import io.redspace.irons_artifice.api.ComposeShotEvent;
import io.redspace.irons_artifice.data.ShotComponents;
import io.redspace.irons_artifice.data.ValueModifier;
import io.redspace.irons_artifice.entity.Bullet;
import io.redspace.irons_artifice.item.GunItem;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import javax.annotation.Nullable;

/**
 * 车万女仆软联动安全引导器：
 * 仅在检测到 touhou_little_maid 后由主类调用加载，避免缺失女仆模组时 ClassNotFoundException。
 */
public final class MaidCompatBootstrap {

    public static void init() {
        DualWieldHelper.registerExtraHolsterCheck(living ->
                living instanceof EntityMaid maid
                        && maid.getMaidBauble() != null
                        && maid.getMaidBauble().containsItem(ModItems.DUAL_HOLSTER_BAUBLE.get())
        );
        NeoForge.EVENT_BUS.register(Events.class);
        if (FMLEnvironment.dist.isClient()) {
            ClientInit.init();
        }
    }

    private static final class ClientInit {
        private static void init() {
            com.yumi.artificegunfumaids.compat.maid.client.MaidGunPoseClient.init();
        }
    }

    public static final class Events {
        @SubscribeEvent
        public static void onLivingDamagePost(LivingDamageEvent.Post event) {
            if (!(event.getEntity() instanceof LivingEntity target) || target.level().isClientSide()) {
                return;
            }
            if (event.getSource().getEntity() instanceof Player player) {
                OwnerCombatTracker.recordAttack(player, target, player.level().getGameTime());
            }
            // 记录女仆实弹/弹射命中，用于立即复位「长时间未命中主动靠近」状态
            if (event.getNewDamage() > 0.0f) {
                EntityMaid shooterMaid = null;
                if (event.getSource().getEntity() instanceof EntityMaid maid) {
                    shooterMaid = maid;
                } else if (event.getSource().getDirectEntity() instanceof Bullet bullet
                        && bullet.getOwner() instanceof EntityMaid maid) {
                    shooterMaid = maid;
                }
                if (shooterMaid != null && shooterMaid != target) {
                    MaidCombatTracker.recordHit(shooterMaid, target, target.level().getGameTime());
                }
            }
        }

        @SubscribeEvent
        public static void onMaidAfterEat(MaidAfterEatEvent event) {
            EntityMaid maid = event.getMaid();
            if (maid == null || maid.level().isClientSide() || !maid.isAlive()) {
                return;
            }
            // 仅在巧械枪手模式下优先清理空碗/空瓶，避免误丢厨师等其他任务女仆的工具容器
            if (!ArtificeGunTask.UID.equals(maid.getTask().getUid())) {
                return;
            }
            Item extraContainer = resolveNonEdibleReturnContainer(maid, event.getFoodAfterEat());
            dropDisposableContainersFromBackpack(maid, extraContainer);

            ItemStack offhand = maid.getOffhandItem();
            if (!offhand.isEmpty() && isDisposableEmptyContainer(offhand, extraContainer)) {
                maid.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                maid.spawnAtLocation(offhand.copy());
            }
        }

        @SubscribeEvent
        public static void onEntityTickPost(EntityTickEvent.Post event) {
            if (event.getEntity() instanceof EntityMaid maid && !maid.level().isClientSide() && maid.isAlive()) {
                recoverHiddenOffhandGun(maid);
                LuckyCoinManager.tickLiving(maid);
            }
        }

        /**
         * 保护双持女仆在吃完食物（或进食被打断）后安全把隐藏槽里的副手枪换回副手：
         * - 若副手里是空碗/空瓶，直接优先丢在脚边，不占用背包格子；
         * - 若副手里是剩食，先优先清理背包里的空碗/空瓶腾空位再放回背包，实在塞不下宁可丢剩食，绝不丢枪。
         */
        private static void recoverHiddenOffhandGun(EntityMaid maid) {
            if (maid.isUsingItem()) {
                return;
            }
            ItemStack hidden = maid.getHideInv().getStackInSlot(0);
            if (hidden.isEmpty() || !(hidden.getItem() instanceof GunItem)) {
                return;
            }
            ItemStack gun = maid.getHideInv().extractItem(0, hidden.getCount(), false);
            if (gun.isEmpty()) {
                return;
            }
            ItemStack offhand = maid.getOffhandItem();
            if (!offhand.isEmpty()) {
                if (isDisposableEmptyContainer(offhand, null)) {
                    maid.spawnAtLocation(offhand.copy());
                } else {
                    dropDisposableContainersFromBackpack(maid, null);
                    IItemHandlerModifiable backpack = maid.getAvailableBackpackInv();
                    ItemStack leftover = ItemHandlerHelper.insertItemStacked(backpack, offhand.copy(), false);
                    if (!leftover.isEmpty()) {
                        maid.spawnAtLocation(leftover);
                    }
                }
            }
            maid.setItemInHand(InteractionHand.OFF_HAND, gun);
        }

        @Nullable
        private static Item resolveNonEdibleReturnContainer(EntityMaid maid, ItemStack foodAfterEat) {
            if (foodAfterEat == null || foodAfterEat.isEmpty()) {
                return null;
            }
            FoodProperties props = foodAfterEat.getFoodProperties(maid);
            if (props != null && props.usingConvertsTo().isPresent()) {
                ItemStack converted = props.usingConvertsTo().get();
                if (!converted.isEmpty() && converted.getFoodProperties(maid) == null) {
                    return converted.getItem();
                }
            }
            return null;
        }

        private static boolean isDisposableEmptyContainer(ItemStack stack, @Nullable Item extraContainer) {
            if (stack == null || stack.isEmpty()) {
                return false;
            }
            return stack.is(Items.BOWL)
                    || stack.is(Items.GLASS_BOTTLE)
                    || (extraContainer != null && stack.is(extraContainer));
        }

        private static void dropDisposableContainersFromBackpack(EntityMaid maid, @Nullable Item extraContainer) {
            IItemHandlerModifiable backpack = maid.getAvailableBackpackInv();
            for (int i = 0; i < backpack.getSlots(); i++) {
                ItemStack slotStack = backpack.getStackInSlot(i);
                if (isDisposableEmptyContainer(slotStack, extraContainer)) {
                    ItemStack extracted = backpack.extractItem(i, slotStack.getCount(), false);
                    if (!extracted.isEmpty()) {
                        maid.spawnAtLocation(extracted);
                    }
                }
            }
        }

        /**
         * 将女仆好感度成长加成写入枪械 ShotProfile：
         * - 好感度 1 / 2 / 3 级：按等级降低散布、提升射速（FIRE_RATE 正向加成）并加快装填速度；
         * - 「双枪快拔协同挂带」的双持惩罚减免已统一由 DualWieldEvents.onComposeShot 唯一结算，此处不再叠加；
         * - 女仆食用「左轮/火铳状饼干」获得的「专注」药水效果由 FocusEffectEvents 独立叠加生效。
         */
        @SubscribeEvent(priority = EventPriority.NORMAL)
        public static void onMaidComposeShot(ComposeShotEvent event) {
            if (!(event.getEntity() instanceof EntityMaid maid)) {
                return;
            }
            MaidCombatBonus bonus = MaidCombatBonus.of(maid);

            if (bonus.hasFavorabilityBonus()) {
                double spreadDelta = bonus.spreadMultiplier() - 1.0;
                if (Math.abs(spreadDelta) > 0.01) {
                    event.getShotProfile().modifyValue(
                            ShotComponents.SPREAD,
                            new ValueModifier(spreadDelta, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.BENEFICIAL)
                    );
                }
                double rateBoostDelta = bonus.fireRateBoost() - 1.0;
                if (rateBoostDelta > 0.01) {
                    // FIRE_RATE 位于 fireDelayTicks 分母，正向加成即缩短射击间隔
                    event.getShotProfile().modifyValue(
                            ShotComponents.FIRE_RATE,
                            new ValueModifier(rateBoostDelta, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.BENEFICIAL)
                    );
                }
                double reloadBoostDelta = bonus.reloadSpeedBoost() - 1.0;
                if (reloadBoostDelta > 0.01) {
                    event.getShotProfile().modifyValue(
                            ShotComponents.RELOAD_SPEED_MULTIPLIER,
                            new ValueModifier(reloadBoostDelta, ValueModifier.Operation.MULTIPLY_TOTAL, ValueModifier.Type.BENEFICIAL)
                    );
                }
            }
        }
    }

    private MaidCompatBootstrap() {}
}
