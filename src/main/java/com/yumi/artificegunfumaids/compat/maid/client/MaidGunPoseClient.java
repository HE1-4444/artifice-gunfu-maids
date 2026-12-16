package com.yumi.artificegunfumaids.compat.maid.client;

import com.github.tartaricacid.touhoulittlemaid.api.entity.IMaid;
import com.github.tartaricacid.touhoulittlemaid.client.animation.gecko.AnimationManager;
import com.github.tartaricacid.touhoulittlemaid.client.animation.gecko.AnimationState;
import com.github.tartaricacid.touhoulittlemaid.client.animation.gecko.condition.ConditionManager;
import com.github.tartaricacid.touhoulittlemaid.client.animation.gecko.condition.ConditionalHold;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.builder.Animation;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.builder.ILoopType;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.keyframe.BoneAnimation;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.keyframe.bone.BoneKeyFrame;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.keyframe.bone.Vector3v;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.molang.value.IValue;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.file.AnimationFile;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.resource.GeckoLibCache;
import com.yumi.artificegunfumaids.compat.maid.ArtificeGunTask;
import com.yumi.artificegunfumaids.dualwield.DualWieldHelper;
import io.redspace.irons_artifice.gun.ArmPoseKind;
import io.redspace.irons_artifice.item.GunItem;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 车万女仆巧械枪械持握与换弹姿态控制（仅客户端在检测到 TouhouLittleMaid 时加载）：
 * 1. 单持手枪/步枪/重炮：沿用车万女仆内置 tac:hold / aim / run / reload 对应枪械骨骼动画；
 * 2. 双持手枪：基于女仆标准手枪动作（tac:hold:pistol / tac:aim:pistol），剥离扭腰骨骼并微调右手朝向直指前方，
 *    再将右手臂及手部锚点完全镜像到左手（rotation y/z 取反、position x 取反），合成对称的双持手枪姿态。
 */
public final class MaidGunPoseClient {
    private static final Map<ResourceLocation, MainhandPoseHold> MAIN_WRAPPERS = new HashMap<>();
    private static final Map<ResourceLocation, OffhandPoseHold> OFF_WRAPPERS = new HashMap<>();
    private static long clientTick = 0L;

    public static void init() {
        NeoForge.EVENT_BUS.addListener(MaidGunPoseClient::onClientTick);
        install();
        registerReloadAnimations();
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        clientTick++;
        if (clientTick % 20 == 0) {
            install();
        }
    }

    private static void install() {
        if (!(ConditionManager.HOLD_MAINHAND instanceof MainhandPoseMap)) {
            MainhandPoseMap map = new MainhandPoseMap();
            map.putAll(ConditionManager.HOLD_MAINHAND);
            ConditionManager.HOLD_MAINHAND = map;
            MAIN_WRAPPERS.clear();
        }
        if (!(ConditionManager.HOLD_OFFHAND instanceof OffhandPoseMap)) {
            OffhandPoseMap map = new OffhandPoseMap();
            map.putAll(ConditionManager.HOLD_OFFHAND);
            ConditionManager.HOLD_OFFHAND = map;
            OFF_WRAPPERS.clear();
        }
    }

    private static void registerReloadAnimations() {
        AnimationManager manager = AnimationManager.getInstance();
        manager.register(new AnimationState(
                "tac:reload:rifle",
                ILoopType.EDefaultLoopTypes.HOLD_ON_LAST_FRAME,
                0,
                (maid, event) -> shouldPlayReload(maid, ArmPoseKind.RIFLE)
        ));
        manager.register(new AnimationState(
                "tac:reload:pistol",
                ILoopType.EDefaultLoopTypes.HOLD_ON_LAST_FRAME,
                0,
                (maid, event) -> shouldPlayReload(maid, ArmPoseKind.PISTOL)
        ));
    }

    private static boolean shouldPlayReload(IMaid maid, ArmPoseKind kind) {
        if (!(maid.asEntity() instanceof EntityMaid entity) || !isGunTaskActive(entity)) {
            return false;
        }
        ItemStack main = entity.getMainHandItem();
        if (!(main.getItem() instanceof GunItem gun) || gun.getGun().armPoseKind() != kind) {
            return false;
        }
        if (DualWieldHelper.isDualWielding(entity)) {
            return GunItem.isReloading(main) && GunItem.isReloading(entity.getOffhandItem());
        }
        return GunItem.isReloading(main);
    }

    private static boolean isGunTaskActive(EntityMaid entity) {
        return ArtificeGunTask.UID.equals(entity.getTask().getUid())
                && ArtificeGunTask.holdingGun(entity);
    }

    private static String pickCombatPrefix(EntityMaid entity) {
        if (entity.isAiming()) {
            return "aim";
        }
        if (entity.isSprinting() && entity.onGround()) {
            return "run";
        }
        return "hold";
    }

    private static final class MainhandPoseMap extends HashMap<ResourceLocation, ConditionalHold> {
        ConditionalHold original(ResourceLocation location) {
            return super.get(location);
        }

        @Override
        public ConditionalHold get(Object key) {
            if (key instanceof ResourceLocation location) {
                return MAIN_WRAPPERS.computeIfAbsent(location, MainhandPoseHold::new);
            }
            return super.get(key);
        }
    }

    private static final class OffhandPoseMap extends HashMap<ResourceLocation, ConditionalHold> {
        ConditionalHold original(ResourceLocation location) {
            return super.get(location);
        }

        @Override
        public ConditionalHold get(Object key) {
            if (key instanceof ResourceLocation location) {
                return OFF_WRAPPERS.computeIfAbsent(location, OffhandPoseHold::new);
            }
            return super.get(key);
        }
    }

    private static final class MainhandPoseHold extends ConditionalHold {
        private final ResourceLocation location;

        MainhandPoseHold(ResourceLocation location) {
            super(InteractionHand.MAIN_HAND);
            this.location = location;
        }

        @Override
        public String doTest(IMaid maid, InteractionHand hand) {
            if (hand == InteractionHand.MAIN_HAND && maid.asEntity() instanceof EntityMaid entity && isGunTaskActive(entity)) {
                ItemStack main = entity.getMainHandItem();
                if (main.getItem() instanceof GunItem gun) {
                    AnimationFile file = GeckoLibCache.getInstance().getAnimations().get(location);
                    boolean isDual = DualWieldHelper.isDualWielding(entity);
                    if (isDual) {
                        if (!(GunItem.isReloading(main) && GunItem.isReloading(entity.getOffhandItem()))) {
                            String prefix = entity.isAiming() ? "aim" : "hold";
                            String dualAnim = ensureSymmetricDualAnimation(file, prefix);
                            if (dualAnim != null) {
                                return dualAnim;
                            }
                            if (file != null && file.getAnimation("hold_mainhand:crossbow") != null) {
                                return "hold_mainhand:crossbow";
                            }
                        }
                    } else if (!GunItem.isReloading(main)) {
                        String type = gun.getGun().armPoseKind() == ArmPoseKind.PISTOL ? "pistol" : "rifle";
                        String name = "tac:" + pickCombatPrefix(entity) + ":" + type;
                        if (file != null && file.getAnimation(name) != null) {
                            return name;
                        }
                        if (file != null && file.getAnimation("tac:hold:" + type) != null) {
                            return "tac:hold:" + type;
                        }
                        if (file != null && file.getAnimation("hold_mainhand:crossbow") != null) {
                            return "hold_mainhand:crossbow";
                        }
                    }
                }
            }

            if (ConditionManager.HOLD_MAINHAND instanceof MainhandPoseMap map) {
                ConditionalHold original = map.original(location);
                return original == null ? null : original.doTest(maid, hand);
            }
            return null;
        }
    }

    private static final class OffhandPoseHold extends ConditionalHold {
        private final ResourceLocation location;

        OffhandPoseHold(ResourceLocation location) {
            super(InteractionHand.OFF_HAND);
            this.location = location;
        }

        @Override
        public String doTest(IMaid maid, InteractionHand hand) {
            if (hand == InteractionHand.OFF_HAND && maid.asEntity() instanceof EntityMaid entity
                    && isGunTaskActive(entity) && DualWieldHelper.isDualWielding(entity)) {
                ItemStack main = entity.getMainHandItem();
                ItemStack off = entity.getOffhandItem();
                if (!(GunItem.isReloading(main) && GunItem.isReloading(off))) {
                    AnimationFile file = GeckoLibCache.getInstance().getAnimations().get(location);
                    String prefix = entity.isAiming() ? "aim" : "hold";
                    // 优先使用已包含镜像左手骨骼的统一双持动画，避免 HOLD_OFFHAND 重复覆盖冲突
                    if (ensureSymmetricDualAnimation(file, prefix) != null) {
                        return null;
                    }
                    if (file != null && file.getAnimation("hold_offhand:crossbow") != null) {
                        return "hold_offhand:crossbow";
                    }
                }
            }

            if (ConditionManager.HOLD_OFFHAND instanceof OffhandPoseMap map) {
                ConditionalHold original = map.original(location);
                return original == null ? null : original.doTest(maid, hand);
            }
            return null;
        }
    }

    /**
     * 基于黑火药手枪标准姿态（tac:hold:pistol / tac:aim:pistol）合成对称双持手枪姿态：
     * - 去掉单持动作中的侧身/歪头骨骼（UpBody / Head / AllHead / Arm），保持正对目标双枪齐举；
     * - 提取并轻微修正右手臂偏航角度（TLM 内部存储为弧度，且 X/Y 在解析时已取反），然后完整镜像到左手手臂与手部锚点。
     */
    private static String ensureSymmetricDualAnimation(AnimationFile file, String prefix) {
        if (file == null) {
            return null;
        }
        String customName = "artifice_gunfu_maids:dual_" + prefix + "_pistol";
        if (file.getAnimation(customName) != null) {
            return customName;
        }

        Animation src = file.getAnimation("tac:" + prefix + ":pistol");
        if (src == null) {
            src = file.getAnimation("tac:hold:pistol");
        }
        if (src == null) {
            return null;
        }

        try {
            // 非攻击空闲状态（hold）：大臂贴近躯干微外张、小臂紧收折起、枪口顺手腕上扬至约 75°~80° 斜向前上方；
            // 瞄准攻击状态（aim）：保持双手微张向前聚焦瞄准。
            boolean isAim = "aim".equals(prefix);

            ReferenceArrayList<BoneAnimation> bones = new ReferenceArrayList<>();
            for (BoneAnimation ba : src.boneAnimations) {
                String leftBoneName = switch (ba.boneName) {
                    case "RightArm" -> "LeftArm";
                    case "RightForeArm" -> "LeftForeArm";
                    case "RightHandLocator" -> "LeftHandLocator";
                    case "RightHand" -> "LeftHand";
                    default -> null;
                };
                if (leftBoneName == null) {
                    continue;
                }

                float addX = 0.0f;
                float addY = 0.0f;
                float addZ = 0.0f;
                if (isAim) {
                    if ("RightArm".equals(ba.boneName)) {
                        addY = (float) -Math.toRadians(16.0);
                        addZ = (float) Math.toRadians(-6.0);
                    }
                } else {
                    switch (ba.boneName) {
                        case "RightArm" -> {
                            addX = (float) -Math.toRadians(11.0);
                            addY = (float) -Math.toRadians(14.0);
                            addZ = (float) Math.toRadians(-20.0);
                        }
                        case "RightForeArm" -> {
                            addX = (float) Math.toRadians(26.0);
                            addY = (float) -Math.toRadians(15.14);
                            addZ = (float) Math.toRadians(-13.19);
                        }
                        case "RightHandLocator" -> addX = (float) Math.toRadians(20.0);
                        default -> {}
                    }
                }

                List<BoneKeyFrame> rightRot = (addX != 0.0f || addY != 0.0f || addZ != 0.0f)
                        ? offsetKeyFrames(ba.rotationKeyFrames, addX, addY, addZ, false, false, false)
                        : ba.rotationKeyFrames;

                // 右手骨骼
                bones.add(new BoneAnimation(
                        ba.boneName,
                        rightRot,
                        ba.positionKeyFrames,
                        ba.scaleKeyFrames
                ));

                // 左手镜像骨骼：基于同一份收紧上扬后的右手姿态镜像（旋转 Y/Z 取反，位置 X 取反）
                bones.add(new BoneAnimation(
                        leftBoneName,
                        offsetKeyFrames(ba.rotationKeyFrames, addX, addY, addZ, false, true, true),
                        offsetKeyFrames(ba.positionKeyFrames, 0.0f, 0.0f, 0.0f, true, false, false),
                        ba.scaleKeyFrames
                ));
            }

            if (bones.isEmpty()) {
                return null;
            }
            Animation derived = new Animation(
                    customName,
                    src.animationLength,
                    src.loop,
                    bones,
                    new ReferenceArrayList<>(src.customInstructionKeyframes)
            );
            file.putAnimation(customName, derived);
            return customName;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static List<BoneKeyFrame> offsetKeyFrames(
            List<BoneKeyFrame> source,
            float addX,
            float addY,
            float addZ,
            boolean invertX,
            boolean invertY,
            boolean invertZ
    ) {
        List<BoneKeyFrame> out = new ArrayList<>(source.size());
        for (BoneKeyFrame frame : source) {
            out.add(new TransformedBoneKeyFrame(frame, addX, addY, addZ, invertX, invertY, invertZ));
        }
        return out;
    }

    private static final class TransformedBoneKeyFrame extends BoneKeyFrame {
        private static final IValue ZERO = evaluator -> 0.0;

        private final BoneKeyFrame delegate;
        private final float addX;
        private final float addY;
        private final float addZ;
        private final boolean invertX;
        private final boolean invertY;
        private final boolean invertZ;

        TransformedBoneKeyFrame(
                BoneKeyFrame delegate,
                float addX,
                float addY,
                float addZ,
                boolean invertX,
                boolean invertY,
                boolean invertZ
        ) {
            super(delegate.getStartTick(), delegate.getTotalTick(), new Vector3v(ZERO, ZERO, ZERO));
            this.delegate = delegate;
            this.addX = addX;
            this.addY = addY;
            this.addZ = addZ;
            this.invertX = invertX;
            this.invertY = invertY;
            this.invertZ = invertZ;
        }

        private Vector3f forwardTransform(Vector3f v) {
            float x = v.x + addX;
            float y = v.y + addY;
            float z = v.z + addZ;
            return new Vector3f(
                    invertX ? -x : x,
                    invertY ? -y : y,
                    invertZ ? -z : z
            );
        }

        private Vector3f inverseTransform(Vector3f v) {
            float x = invertX ? -v.x : v.x;
            float y = invertY ? -v.y : v.y;
            float z = invertZ ? -v.z : v.z;
            return new Vector3f(x - addX, y - addY, z - addZ);
        }

        @Override
        public Vector3f getLerpPoint(
                com.github.tartaricacid.touhoulittlemaid.molang.runtime.ExpressionEvaluator<?> evaluator,
                double tickOffset
        ) {
            return forwardTransform(delegate.getLerpPoint(evaluator, tickOffset));
        }

        @Override
        public Vector3f getTransitionPoint(
                com.github.tartaricacid.touhoulittlemaid.molang.runtime.ExpressionEvaluator<?> evaluator,
                Vector3f target,
                double percentage
        ) {
            Vector3f origTarget = inverseTransform(target);
            return forwardTransform(delegate.getTransitionPoint(evaluator, origTarget, percentage));
        }
    }

    private MaidGunPoseClient() {}
}
