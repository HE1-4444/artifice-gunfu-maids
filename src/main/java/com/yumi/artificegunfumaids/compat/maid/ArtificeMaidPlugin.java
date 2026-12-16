package com.yumi.artificegunfumaids.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.api.ILittleMaid;
import com.github.tartaricacid.touhoulittlemaid.api.LittleMaidExtension;
import com.github.tartaricacid.touhoulittlemaid.entity.task.TaskManager;
import com.github.tartaricacid.touhoulittlemaid.item.bauble.BaubleManager;
import com.yumi.artificegunfumaids.registry.ModItems;

/**
 * 车万女仆官方扩展插件入口：
 * 仅当 touhou_little_maid 模组存在时才由车万女仆自动扫描并加载此类。
 * 绑定「双枪快拔协同挂带」到女仆原生饰品系统，并注册「巧械枪手」战斗模式。
 */
@LittleMaidExtension
public class ArtificeMaidPlugin implements ILittleMaid {

    @Override
    public void bindMaidBauble(BaubleManager manager) {
        manager.bind(ModItems.DUAL_HOLSTER_BAUBLE.get(), new DualHolsterBauble());
    }

    @Override
    public void addMaidTask(TaskManager manager) {
        manager.add(new ArtificeGunTask());
    }
}
