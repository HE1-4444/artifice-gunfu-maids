package com.yumi.artificegunfumaids.grimflame;

import io.redspace.irons_artifice.entity.Bullet;
import io.redspace.irons_artifice.modifier.PostHitEffect;
import io.redspace.irons_artifice.utils.Utils;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * 「冥火凭依」激活期间赋予子弹的命中后效果：
 * 1. 按配置比例（默认 +50%）基于本发子弹伤害施加额外冥火伤害（独立伤害类型默认可穿透防火/抗火目标，临时绕开子弹本体无敌帧防吞伤）；
 * 2. 点燃不可被动熄灭的红色「冥火（Grim Flame）」并爆发绯红冥火粒子。
 */
public final class GrimFlamePostHit implements PostHitEffect {
    private static final DustParticleOptions GRIM_BRIGHT =
            new DustParticleOptions(new Vector3f(0.992F, 0.329F, 0.286F), 1.05F); // #FD5449
    private static final DustParticleOptions GRIM_DEEP =
            new DustParticleOptions(new Vector3f(0.561F, 0.059F, 0.212F), 1.15F); // #8F0F36

    private final double extraFireRatio;

    public GrimFlamePostHit(double extraFireRatio) {
        this.extraFireRatio = Math.max(0.0, extraFireRatio);
    }

    @Override
    public void postHit(ServerLevel level, Bullet bullet, HitResult hitResult, Entity entity) {
        if (entity == null || !entity.isAlive() || !Utils.canHarm(bullet.getOwner(), entity)) {
            return;
        }

        // 1. 结算 +50% 附加冥火伤害（默认可灼烧防火目标，临时清零无敌帧避免被本发子弹伤害吞掉）
        if (extraFireRatio > 0.0 && GrimFlameManager.canBurnTarget(entity)) {
            float extraFireDamage = bullet.resolveDamage() * (float) extraFireRatio;
            if (extraFireDamage > 0.01F) {
                DamageSource fireSource = GrimFlameManager.createGrimFlameBurstSource(level, bullet, bullet.getOwner());
                int savedInvuln = entity.invulnerableTime;
                entity.invulnerableTime = 0;
                try {
                    entity.hurt(fireSource, extraFireDamage);
                } finally {
                    entity.invulnerableTime = Math.max(savedInvuln, entity.invulnerableTime);
                }
            }
        }

        // 2. 点燃不可被动熄灭的红色冥火（目标若在附加伤害后仍存活则持续燃烧）
        if (entity.isAlive()) {
            GrimFlameManager.ignite(entity, bullet.getOwner());
        }

        // 3. 命中点绯红冥火火星特效
        Vec3 pos = hitResult.getLocation();
        level.sendParticles(GRIM_BRIGHT, pos.x, pos.y, pos.z, 8, 0.20, 0.20, 0.20, 0.05);
        level.sendParticles(GRIM_DEEP, pos.x, pos.y, pos.z, 6, 0.24, 0.24, 0.24, 0.04);
    }
}
