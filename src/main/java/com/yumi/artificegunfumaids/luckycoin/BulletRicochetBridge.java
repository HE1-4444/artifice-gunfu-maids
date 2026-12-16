package com.yumi.artificegunfumaids.luckycoin;

/**
 * 暴露给 BulletMixin 的弹射次数共享桥接接口：
 * 让「幸运弹射子弹」的硬币连锁弹射与原版方块弹射（Bullet.DATA_RICOCHET）共享同一份剩余弹射次数池。
 */
public interface BulletRicochetBridge {
    int artificeGunFuMaids$getRemainingRicochets();

    boolean artificeGunFuMaids$consumeOneRicochet();
}
