package com.yumi.artificegunfumaids.effect;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import com.yumi.artificegunfumaids.deadeye.DeadEyeStasisTracker;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/**
 * 死神之眼时滞状态效果（支持对怪物、中立生物与可攻击玩家生效）：
 * - 属性端将移速、飞行速度、跳跃与攻速全部压零；
 * - 怪物端停掉导航并锚定位置与朝向（配合 MobStasisMixin 跳过 AI 思考）；
 * - 玩家端强制打断当前物品使用、对快捷栏/双手物品施加原生滚存冷却遮罩、拦截位移并配合客户端锁定视角与输入。
 */
public class DeadEyeStasisEffect extends MobEffect {
    private static final double MAX_PLAYER_DRIFT_SQR = 0.35 * 0.35;
    private static final int ROLLING_COOLDOWN_TICKS = 6;

    public DeadEyeStasisEffect() {
        super(MobEffectCategory.HARMFUL, 0x9E1B22);
        this.addAttributeModifier(
                Attributes.MOVEMENT_SPEED,
                ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "dead_eye_stasis_move"),
                -1.0,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
        );
        this.addAttributeModifier(
                Attributes.FLYING_SPEED,
                ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "dead_eye_stasis_fly"),
                -1.0,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
        );
        this.addAttributeModifier(
                Attributes.JUMP_STRENGTH,
                ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "dead_eye_stasis_jump"),
                -1.0,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
        );
        this.addAttributeModifier(
                Attributes.ATTACK_SPEED,
                ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "dead_eye_stasis_attack"),
                -1.0,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
        );
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return true;
    }

    @Override
    public boolean applyEffectTick(LivingEntity entity, int amplifier) {
        if (entity.level().isClientSide()) {
            entity.setDeltaMovement(Vec3.ZERO);
            return true;
        }

        entity.setDeltaMovement(Vec3.ZERO);
        entity.resetFallDistance();
        DeadEyeStasisTracker.Anchor anchor = DeadEyeStasisTracker.getOrCaptureAnchor(entity);

        if (entity instanceof Mob mob) {
            if (!mob.getNavigation().isDone()) {
                mob.getNavigation().stop();
            }
            mob.getMoveControl().strafe(0.0F, 0.0F);
            mob.setZza(0.0F);
            mob.setXxa(0.0F);
            mob.setYya(0.0F);
            mob.setPos(anchor.pos().x, anchor.pos().y, anchor.pos().z);
            mob.setYRot(anchor.yRot());
            mob.setXRot(anchor.xRot());
            mob.setYHeadRot(anchor.yHeadRot());
            mob.yBodyRot = anchor.yBodyRot();
            mob.setOldPosAndRot();
            return true;
        }

        if (entity instanceof ServerPlayer victim) {
            if (victim.isUsingItem()) {
                victim.stopUsingItem();
            }
            applyRollingItemCooldowns(victim);
            if (victim.position().distanceToSqr(anchor.pos()) > MAX_PLAYER_DRIFT_SQR) {
                victim.connection.teleport(
                        anchor.pos().x,
                        anchor.pos().y,
                        anchor.pos().z,
                        anchor.yRot(),
                        anchor.xRot()
                );
            }
            victim.hurtMarked = true;
        }
        return true;
    }

    private static void applyRollingItemCooldowns(ServerPlayer victim) {
        Set<Item> lockedItems = new HashSet<>();
        addSlotCooldownIfFree(victim, victim.getMainHandItem(), lockedItems);
        addSlotCooldownIfFree(victim, victim.getOffhandItem(), lockedItems);
        Inventory inv = victim.getInventory();
        for (int slot = 0; slot < 9; slot++) {
            addSlotCooldownIfFree(victim, inv.getItem(slot), lockedItems);
        }
    }

    private static void addSlotCooldownIfFree(ServerPlayer victim, ItemStack stack, Set<Item> lockedItems) {
        if (stack.isEmpty()) {
            return;
        }
        Item item = stack.getItem();
        if (!lockedItems.add(item)) {
            return;
        }
        // 只在物品当前未处于更长原版冷却时才补短冷却，绝不覆盖或缩短已有冷却（如末影珍珠/盾牌）
        if (!victim.getCooldowns().isOnCooldown(item)) {
            victim.getCooldowns().addCooldown(item, ROLLING_COOLDOWN_TICKS);
        }
    }
}
