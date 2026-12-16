package com.yumi.artificegunfumaids.mixin;

import net.neoforged.fml.loading.FMLLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Mixin 条件加载插件：
 * 车万女仆（touhou_little_maid）属于软联动依赖，仅在检测到该模组时才应用 compat.maid 下的 Mixin，
 * 避免玩家未安装车万女仆时在启动阶段触发类缺失异常。
 */
public final class ArtificeMixinPlugin implements IMixinConfigPlugin {
    private static final String MAID_MIXIN_PREFIX = "com.yumi.artificegunfumaids.mixin.compat.maid.";
    private boolean maidLoaded;

    @Override
    public void onLoad(String mixinPackage) {
        this.maidLoaded = FMLLoader.getLoadingModList().getModFileById("touhou_little_maid") != null;
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.startsWith(MAID_MIXIN_PREFIX)) {
            return this.maidLoaded;
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
