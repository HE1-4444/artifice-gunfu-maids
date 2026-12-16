package com.yumi.artificegunfumaids.effect;

import com.yumi.artificegunfumaids.ArtificeGunFuMaids;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * 「开放创伤」负面战术药水效果（由空尖弹头施加）：
 * - 阻断玩家饱食度自然生命恢复，并将药水/其他回血效果降低至原本的 1/3；
 * - 整合移速降低（I 级 -15%，II 级 -30%）；
 * - 提高目标受到的伤害倍率（I 级 +15%，II 级 +30%）；
 * - 首次命中持续 3 秒（60 tick），重复命中叠加 +2 秒（+40 tick），累计超过 10 秒（> 200 tick）自动升至 II 级。
 */
public class OpenWoundEffect extends MobEffect {
    /** 首次施加基础时长：3 秒 */
    public static final int INITIAL_DURATION_TICKS = 60;
    /** 重复命中叠加工时：+2 秒 */
    public static final int STACK_BONUS_DURATION_TICKS = 40;
    /** 超过该时长（10 秒）升阶为 II 级开放创伤 */
    public static final int TIER2_THRESHOLD_TICKS = 200;
    /** 叠加时长上限（30 秒），防止木桩测试无限堆积 */
    public static final int MAX_DURATION_TICKS = 600;
    /** 每级提高目标受到的伤害倍率：I 级 +15%（1.15x），II 级 +30%（1.30x） */
    public static final float DAMAGE_TAKEN_BONUS_PER_LEVEL = 0.15F;
    /** 非自然治疗（药水/法术等）保留比例：1/3 */
    public static final float HEAL_RETENTION_RATIO = 1.0F / 3.0F;

    public OpenWoundEffect() {
        super(MobEffectCategory.HARMFUL, 0xA81828);
        // 将原先空尖弹的缓慢效果直接整合进开放创伤：每级降低 15% 移速（I 级 -15%，II 级 -30%）
        this.addAttributeModifier(
                Attributes.MOVEMENT_SPEED,
                ResourceLocation.fromNamespaceAndPath(ArtificeGunFuMaids.MOD_ID, "open_wound_slow"),
                -0.15,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
        );
    }
}
