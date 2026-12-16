package com.yumi.artificegunfumaids.deadeye;

import io.redspace.irons_artifice.entity.Bullet;
import net.minecraft.world.entity.LivingEntity;

import java.util.function.IntPredicate;
import java.util.function.Predicate;

/**
 * 死神之眼公共侧与客户端侧安全桥接器：
 * 避免在公共类或 Mixin 中直接引用 Minecraft/LocalPlayer，确保专用服务端安全加载。
 */
public final class DeadEyeClientBridge {
    private static volatile Predicate<LivingEntity> clientActiveCheck = entity -> false;
    private static volatile Predicate<Bullet> clientSuspendedBulletCheck = bullet -> false;
    private static volatile IntPredicate clientEntityStasisCheck = entityId -> false;
    private static volatile boolean clientAnyDeadEyeActive = false;

    private DeadEyeClientBridge() {
    }

    public static void registerClientHooks(
            Predicate<LivingEntity> activeCheck,
            Predicate<Bullet> suspendedBulletCheck
    ) {
        clientActiveCheck = activeCheck != null ? activeCheck : entity -> false;
        clientSuspendedBulletCheck = suspendedBulletCheck != null ? suspendedBulletCheck : bullet -> false;
    }

    public static void registerStasisCheck(IntPredicate stasisCheck) {
        clientEntityStasisCheck = stasisCheck != null ? stasisCheck : entityId -> false;
    }

    public static void setClientAnyDeadEyeActive(boolean active) {
        clientAnyDeadEyeActive = active;
    }

    public static boolean isAnyDeadEyeActiveClient() {
        return clientAnyDeadEyeActive;
    }

    public static boolean isEntityInActiveDeadEyeClient(LivingEntity entity) {
        return clientActiveCheck.test(entity);
    }

    public static boolean isBulletSuspendedClient(Bullet bullet) {
        return clientSuspendedBulletCheck.test(bullet);
    }

    public static boolean isEntityInStasisClient(int entityId) {
        return clientEntityStasisCheck.test(entityId);
    }
}
