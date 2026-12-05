# 刀具换模 / GunSkin

用 TACZ 刀包的模型替换手里的刀，支持检视、挥砍与重击动画。

- Minecraft **26.3** / **Fabric**
- 纯客户端模组
- 版本：1.7.0

## 依赖

| 模组 | 是否必须 |
|---|---|
| Fabric Loader ≥ 0.19.5 | 是 |
| Fabric API 0.168.0+26.3 | 是 |
| Mod Menu 21.0.2 | 设置界面需要 |

## 安装

1. 安装 Fabric Loader 与 Fabric API
2. 把 `gunskin-x.y.z.jar` 放进 `.minecraft/mods/`
3. 启动游戏

## 使用

### 放模型

模型放在 `config/gunskin/models/<名字>/`，首次启动会自动生成示例 `example_blade`。

每个文件夹放这几样（文件名随意，按内容识别）：

1. **几何模型**：TACZ 刀包 `assets/<包名>/geo_models/gun/xxx_geo.json`
2. **贴图**：TACZ 刀包 `assets/<包名>/textures/gun/uv/xxx.png`（只放一张）
3. **动画**：TACZ 刀包 `assets/<包名>/animations/xxx.animation.json`
   - 通用动画一起放进来时，文件名里带 `default`，会被专用动画覆盖
4. **可选 `gunskin.json`** 微调：
   ```json
   {"offset":[0,0,0], "scale":1.0, "hide":["要隐藏的骨骼名"]}
   ```
   `offset` 单位是像素：x 向右，y 向上，z 向后

### 绑定

Mod Menu → 刀具换模 → 填物品 id（拿在手上打开会自动填）→ 选模型 → 绑定

### 按键

- `H`：检视（可在 按键绑定 里改）
- 左键：挥砍（按住可连续挥，每第三下是重击）
- 右键：重击

### 音效

1. 把刀包的 `.ogg`（一般在 `assets/<包名>/tacz_sounds/`）放进对应的模型文件夹
2. 重启游戏，或在设置里点「重新加载模型」
3. 游戏 选项 → 资源包 里启用 `gunskin_sounds`（只需一次；换了声音后按 F3+T）

按动画里写的音效名匹配；没有写的按文件名关键词：`draw` 掏刀，`swing`/`slash`/`attack` 挥砍，`heavy`/`stab` 重击，`hit`/`flesh` 命中。

### 自动导入刀包

把刀包 zip / jar 放进 `config/gunskin/import/`，重启或点「导入/重新加载」。

- 版本不对的刀包模组不要放 `mods` 里（游戏会启动前报错），放 `import/`
- `mods/` 里没有被游戏加载的刀包会自动移到 `import/`
- 全部提取成功后删除原包（设置里可关）
- 提取不完整（缺文件、gltf 动画）的包会保留
- `tacz/` 里的包只读不动

## 目前不支持

- `.gltf` 动画
- `poly_mesh` 网格模型
- 第三人称
- 声音之外的其它音频联动

## 构建

```bash
./gradlew build
```

产物：`build/libs/gunskin-x.y.z.jar`（Windows 用 `gradlew.bat`）

## 许可

MIT License，见 [LICENSE](LICENSE)。

## License

MIT — see [LICENSE](LICENSE).
