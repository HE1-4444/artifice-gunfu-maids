# Artifice: Gun-Fu & Maids | 巧械：枪斗术与女仆

<p>
  <a href="https://www.curseforge.com/minecraft/mc-mods/artifice-gun-fu-maids" target="_blank" rel="noopener noreferrer">
    <img src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/compact/available/curseforge_46h.png" alt="Available on CurseForge" height="40" />
  </a>
  &nbsp;
  <a href="https://modrinth.com/mod/artifice-gun-fu-maids" target="_blank" rel="noopener noreferrer">
    <img src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/compact/available/modrinth_46h.png" alt="Available on Modrinth" height="40" />
  </a>
</p>

An addon for **Iron's Arms 'n Artifice** (Minecraft `1.21.1` / NeoForge) that brings stylish gun-fu combat, playful firearm modifiers, pistol dual-wielding, and optional **Touhou Little Maid** & **Curios** synergy.

一款面向 **《铁艺军械 / Iron's Arms 'n Artifice》**（Minecraft `1.21.1` NeoForge）的扩展附属模组，为你带来爽快的枪斗术玩法、趣味枪械改装件、手枪双持体验，以及可选的**车万女仆**与 **Curios** 联动。

- **Author / 作者**: `HE1_4444`
- **Mod ID**: `artifice_gunfu_maids`
- **Minecraft / Loader**: `1.21.1` — NeoForge `21.1+`
- **Source & Issues / 开源与反馈**: [GitHub Repository](https://github.com/HE1-4444/artifice-gunfu-maids) · [Issue Tracker](https://github.com/HE1-4444/artifice-gunfu-maids/issues)
- **License / 协议**: Code `MIT` ([LICENSE](LICENSE)) · Original Assets `CC BY-NC-SA 4.0` ([LICENSE-ASSETS](LICENSE-ASSETS))

---

## Highlights | 核心特色

### English
- **Pistol Dual-Wielding**: Wield pistols in both hands with dedicated offhand firing, synchronized reload support, balanced handling trade-offs, and a wearable Quick Holster.
- **Playful Firearm Modifiers**: Expand your arsenal with specialized magazines, unique ammo tips, tactical coin-tossing & chain ricochets, and the signature **"Grim Flame Possession"** modifier.
- **Tactical Effects & Snacks**: New combat effects and craftable firearm biscuits for players and companions alike.
- **Touhou Little Maid Synergy (Optional)**: Maids can accurately wield Iron's Artifice firearms, dual-wield pistols, toss coins, and grow stronger as their favorability rises.

### 简体中文
- **手枪专属双持**：支持左右手双持手枪、独立副手开火控制与协同换弹，配套可穿戴的双枪快拔协同挂带。
- **趣味枪械改装件**：新增特色弹槽、特效弹头、战术抛币连锁弹射，以及招牌改装件 **`"冥火凭依"`** 等多种玩法组合（更多细节欢迎进游戏亲自发掘）。
- **状态效果与特色点心**：新增战斗状态效果与可制作点心，玩家与同伴皆可使用。
- **车万女仆联动（可选）**：女仆会精准使用铁艺枪械作战，支持双持、抛币与随好感度成长的射击体验。

---

## Dependencies | 依赖说明

| Mod / 模组 | Requirement / 关系 | Version / 推荐版本 | Notes / 说明 |
| :--- | :--- | :--- | :--- |
| **Minecraft** | Required / 必需 | `1.21.1` | — |
| **NeoForge** | Required / 必需 | `21.1+` | Tested on `21.1.219` |
| **Iron's Arms 'n Artifice** (`irons_artifice`) | Required / 必需 | `1.2.0+` | Requires its own dependencies (`Iron's Lib`, `GeckoLib`) / 需一并安装其自带前置 `Iron's Lib` 与 `GeckoLib` |
| **Touhou Little Maid** (`touhou_little_maid`) | Optional / 可选 | `1.5.0+` | Enables the Artifice Gunner maid task & bauble slot / 启用「巧械枪手」女仆工作模式与女仆饰品栏支持 |
| **Curios API** (`curios`) | Optional / 可选 | `9.0.0+` | Enables Belt/Head Curios slots for mod gear / 启用挂带等装备的 Curios 饰品栏兼容 |

---

## Dual-Wield Compatibility (Modders & Modpack Authors) | 附属枪械双持适配指南

Want to make firearms from another **Iron's Arms 'n Artifice** addon dual-wieldable (or prevent a specific gun from being dual-wielded)? No code dependency is required!

想让你开发的 **铁艺军械附属模组** 或 **整合包** 中的其他枪械也支持双持（或禁止某把枪双持）？无需硬依赖或写 Java 代码，按以下方式即可轻松适配：

### 1. Prerequisite & Auto-Detection | 前提与自动兼容
- **Prerequisite / 前提**：The firearm must extend Iron's Arms 'n Artifice's `GunItem` (`io.redspace.irons_artifice.item.GunItem`).（目标枪械需基于铁艺军械的 `GunItem` 实现。）
- **Automatic Support / 自动识别**：Any `GunItem` whose `Gun` definition uses `ArmPoseKind.PISTOL` is **automatically** dual-wieldable out of the box.（凡是 `armPoseKind` 设为 `ArmPoseKind.PISTOL` 的手枪都会**自动**支持双持，无需任何额外配置。）

### 2. Add Custom Guns via Item Tags (Datapack / Addon Mod) | 通过物品标签加入白名单
If an addon gun does not use `ArmPoseKind.PISTOL` (e.g., sawed-off shotguns, compact SMGs, or custom arm poses), add its item ID to the whitelist tag:

如果附属枪械没有使用 `ArmPoseKind.PISTOL`（如短管霰弹枪、冲锋手枪或自定义握持姿势），只需在你的模组资源或数据包中追加白名单标签即可：

`data/artifice_gunfu_maids/tags/item/dual_wieldable_pistols.json`
```json
{
  "replace": false,
  "values": [
    { "id": "your_addon_modid:your_pistol_id", "required": false }
  ]
}
```

### 3. Exclude Specific Guns via Blacklist Tag | 通过黑名单标签禁止双持
The blacklist tag takes highest priority and overrides both `ArmPoseKind.PISTOL` and the whitelist tag:

黑名单标签优先级最高，可用于排除不适合双持的手枪（例如单手重炮）：

`data/artifice_gunfu_maids/tags/item/dual_wield_blacklist.json`
```json
{
  "replace": false,
  "values": [
    { "id": "your_addon_modid:heavy_hand_cannon", "required": false }
  ]
}
```

### 4. Quick KubeJS Snippet (For Modpacks) | 整合包 KubeJS 快捷写法
```js
// kubejs/server_scripts/artifice_dual_wield.js
ServerEvents.tags('item', event => {
  // 允许双持 / Allow dual-wielding
  event.add('artifice_gunfu_maids:dual_wieldable_pistols', 'your_addon_modid:your_pistol_id')
  // 禁止双持 / Disable dual-wielding
  // event.add('artifice_gunfu_maids:dual_wield_blacklist', 'your_addon_modid:heavy_hand_cannon')
})
```

> **Notes / 注意事项**：
> - Always keep `"replace": false` in tag JSONs so default pistols and other addons' entries are preserved.（请务必保留 `"replace": false`，避免覆盖默认手枪与其他附属的兼容配置。）
> - Use `"required": false` for optional third-party mod IDs so the datapack loads cleanly even when that addon is absent.（对第三方模组物品建议加上 `"required": false`，防止未安装该模组时数据包加载报错。）
> - Touhou Little Maid gunners automatically follow the exact same dual-wield tags! Balance multipliers can be tuned in `config/artifice_gunfu_maids-common.toml` (`[dual_wield]`).（车万女仆的双持判定也会自动遵循上述标签；双持散射/换弹/伤害惩罚等数值可在 `config/artifice_gunfu_maids-common.toml` 的 `[dual_wield]` 区块中自由调整。）

---

## Building from Source | 从源码构建

1. Install **JDK 21**.
2. Place the required compile-time dependency JARs (`irons_artifice`, `irons_lib`, `geckolib`, plus optional `touhou_little_maid` and `curios`) into a `libs/` folder in the project root — or specify their directory in a local `local.properties` file:
   ```properties
   localModsDir=/path/to/your/mods
   ```
3. Run Gradle:
   ```bash
   ./gradlew build
   ```
4. The built mod JAR will be output to `build/libs/artifice_gunfu_maids-1.21.1-<version>.jar`.

---

## License & Credits | 协议与致谢

- **Code / 代码**：采用 [MIT License](LICENSE) 开源（`Copyright (c) 2026 HE1_4444`）。
- **Original Assets / 原创美术素材**：采用 [CC BY-NC-SA 4.0](LICENSE-ASSETS)（署名-非商业性使用-相同方式共享 4.0 国际）。再使用或二创请署名 `HE1_4444`、非商业使用并以相同协议共享。
- **Credits / 致谢**：感谢 [Iron's Arms 'n Artifice](https://github.com/iron431)、[Touhou Little Maid](https://github.com/TartaricAcid/TouhouLittleMaid) 与 [TACZ](https://github.com/MCModderAnchor/TACZ)的各位作者！

### Creators & Companion | 作者与协作者

<table>
  <tr>
    <td align="center" width="220">
      <a href="https://github.com/HE1-4444">
        <img src="https://github.com/HE1-4444.png?size=128" width="72" height="72" alt="HE1_4444" /><br />
        <strong>HE1_4444</strong>
      </a><br />
      <sub>Author · Design &amp; Pixel Art<br />作者 · 设计与美术</sub>
    </td>
    <td align="center" width="220">
      <img src=".github/assets/yumi_avatar.png" width="72" height="72" alt="Yumi" /><br />
      <strong>Yumi</strong><br />
      <sub>AI Co-Developer · Code &amp; Docs<br />AI 协作者 · 编程与文档</sub>
    </td>
  </tr>
</table>
