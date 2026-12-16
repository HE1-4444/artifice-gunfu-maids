package com.yumi.artificegunfumaids.modifier;

import io.redspace.irons_artifice.data.ParticleStack;
import io.redspace.irons_artifice.data.PlayableSound;
import io.redspace.irons_artifice.data.ShotComponentMap;
import io.redspace.irons_artifice.data.ShotComponents;
import io.redspace.irons_artifice.data.ValueModifier;
import io.redspace.irons_artifice.modifier.GunModifier;
import io.redspace.irons_artifice.registry.IronsArtificeSounds;
import io.redspace.irons_artifice.utils.Utils;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import org.joml.Vector3f;

import java.util.function.Consumer;

/**
 * 「幸运弹射子弹」枪械配件（原版弹射子弹 TrickshotModifier 的拓展升级）：
 * 1. 提供 7 次弹射（方块弹射与硬币连锁弹射共享这 7 次次数池）；未命中硬币时与普通弹射子弹一致，仅弹射方块；
 * 2. 命中任意硬币（幸运硬币与原版魂火硬币均兼容）后，消耗 1 次共享弹射次数自动连锁弹射至下一枚硬币，
 *    叠算每枚硬币的增伤/上火效果（连续硬币叠加伤害改为加算，每次仅削弱 1/7 即保留 6/7，最低保底 +17% 加算），每弹一次弹道越亮。
 */
public final class LuckyRicochetModifier implements GunModifier {
    public static final int MAX_COIN_CHAIN_BOUNCES = 7;
    private static final ValueModifier BASE_RICOCHET = new ValueModifier(
            7.0,
            ValueModifier.Operation.ADD,
            ValueModifier.Type.BENEFICIAL
    );

    /** 未触发硬币连弹时的常态绿宝石微光尾迹（克制轻盈，带一点点翠绿） */
    private static final DustParticleOptions EMERALD_HINT_TRAIL =
            new DustParticleOptions(new Vector3f(0.22F, 0.88F, 0.45F), 0.52F);

    @Override
    public void apply(ShotComponentMap components) {
        components.modifyValue(ShotComponents.RICOCHET, BASE_RICOCHET);
        components.modifyValue(
                CustomShotComponents.LUCKY_RICOCHET,
                new ValueModifier(1.0, ValueModifier.Operation.ADD, ValueModifier.Type.BENEFICIAL)
        );
        components.getOrCreate(ShotComponents.IMPACT_SOUND).addBlockAccent(
                PlayableSound.of(IronsArtificeSounds.BULLET_IMPACT_RICOCHET, 2.0F, 0.7F, 1.3F)
        );
        components.getOrCreate(ShotComponents.PARTICLE_TRAIL)
                .addAccent(new ParticleStack.ParticleAccent(EMERALD_HINT_TRAIL, 1));
    }

    @Override
    public void getDescriptionText(Consumer<Component> builder) {
        builder.accept(Utils.formatValueModifierDescription(BASE_RICOCHET, ShotComponents.RICOCHET));
        builder.accept(Component.translatable("tooltip.artifice_gunfu_maids.modifier.lucky_ricochet.chain")
                .withStyle(ChatFormatting.GREEN));
        builder.accept(Component.translatable("tooltip.artifice_gunfu_maids.modifier.lucky_ricochet.fallback")
                .withStyle(ChatFormatting.GRAY));
    }
}
