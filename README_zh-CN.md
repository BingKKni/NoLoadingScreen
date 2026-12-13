# NoLoadingScreen（NLS，无加载页面）

<p align="center">
  <img src="image/banner.png" alt="NoLoadingScreen Banner" width="850">
</p>

<p align="center">
  <a href="README.md">English</a> | <strong>简体中文</strong>
</p>

<p align="center">
  <a href="https://github.com/BingKKni/NoLoadingScreen/actions/workflows/build.yml"><img src="https://github.com/BingKKni/NoLoadingScreen/actions/workflows/build.yml/badge.svg" alt="build"></a>
  <a href="docs/TECHNICAL_DETAILS.zh-CN.md"><img src="https://img.shields.io/badge/Minecraft-1.16.5%20to%2026.3-brightgreen" alt="Minecraft"></a>
  <a href="docs/TECHNICAL_DETAILS.zh-CN.md"><img src="https://img.shields.io/badge/Loader-Fabric%20%2F%20NeoForge%20%2F%20Forge-dbd0b4" alt="Loaders"></a>
  <img src="https://img.shields.io/badge/Environment-Client-blue" alt="Environment">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Project%20License-orange" alt="License"></a>
</p>

NoLoadingScreen 是一款**纯客户端**模组，支持 Fabric、NeoForge 和 Forge。它会隐藏进入或保存单人世界、进出传送门以及多人切子服时弹出的等待界面，不再突然切到暗屏，而是把世界留在画面里，看着周围地形加载出来。

## 效果对比

### 单人进入与创建世界

默认开启的**预加载模式**会在本地服务端启动前从存档读取周边区块，进图时就能直接转视角、行走、疾跑和跳跃。

<p align="center">
  <img src="image/zh/enter_world.png" alt="单人进入世界对比" width="850">
</p>

创建新世界时，首批出生区块生成好就会立刻显示出来，让你先环顾四周，等服务端准备完毕后再同步时间与游戏规则。

<p align="center">
  <img src="image/zh/create_world.png" alt="单人创建世界对比" width="850">
</p>

### 多人切子服与跨维度

在群组服切换子服或跨维度时，画面会先保留刚刚离开的世界并维持操作，等新世界就绪再切过去；聊天记录、屏幕大标题和底部提示也会一并延续。

<p align="center">
  <img src="image/zh/multiplayer_hop.png" alt="多人切子服对比" width="850">
</p>

### 维度传送门与保存退出

进出下界、末地传送门以及保存退出单人世界时，同样不会切到加载或保存界面。

<p align="center">
  <img src="image/zh/dimension_portal.png" alt="维度传送门对比" width="850">
</p>

<p align="center">
  <img src="image/zh/save_world.png" alt="保存退出世界对比" width="850">
</p>

## 下载与安装

根据你的 Minecraft 版本和加载器挑选对应的文件即可。`26.1.x` 的 JAR 同时适用于 `26.1`、`26.1.1` 和 `26.1.2`。

| Minecraft | 加载器 | 所需加载器版本 | Java |
|---|---|---|---|
| 26.1.x（26.1 / 26.1.1 / 26.1.2） | Fabric | `>= 0.19.3` | 25 |
| 26.1.x（26.1 / 26.1.1 / 26.1.2） | NeoForge | `>= 26.1.0.19-beta` / `>= 26.1.1.15-beta` / `>= 26.1.2.109` | 25 |
| 26.1.x（26.1 / 26.1.1 / 26.1.2） | Forge | `>= 62.0.9` / `>= 63.0.2` / `>= 64.1.3` | 25 |
| 26.2 | Fabric | `>= 0.19.3` | 25 |
| 26.2 | NeoForge | `>= 26.2.0.88` | 25 |
| 26.2 | Forge | `>= 65.1.3` | 25 |
| 26.3 | Fabric | `>= 0.19.5` | 25 |
| 26.3 | NeoForge | `>= 26.3.0.76` | 25 |
| 26.3 | Forge | `>= 66.0.0` | 25 |
| 1.21.11 | Fabric | `>= 0.19.3` | 21 |
| 1.21.11 | NeoForge | `>= 21.11.45` | 21 |
| 1.21.1 | Fabric | `>= 0.19.3` | 21 |
| 1.21.1 | NeoForge | `>= 21.1.268` | 21 |
| 1.20.1 | Fabric | `>= 0.19.3` | 17 |
| 1.20.1 | Forge | `>= 47.4.0` | 17 |
| 1.19.2 | Forge | `>= 43.4.0` | 17 |
| 1.18.2 | Forge | `>= 40.3.0` | 17 |
| 1.16.5 | Forge | `>= 36.2.34` | 8 |

1. 安装达到上表版本要求的 [Fabric Loader](https://fabricmc.net/use/installer)、[NeoForge](https://neoforged.net/) 或 [Forge](https://files.minecraftforge.net/)。
2. 前往 [Releases](https://github.com/BingKKni/NoLoadingScreen/releases) 下载对应版本的 JAR（例如 `NoLoadingScreen-1.3.1-Fabric-1.20.1.jar`）。
3. 将文件放进 `.minecraft/mods/` 目录后启动游戏。

## 游戏内设置

在游戏里输入 `/nls`（也支持 `/noloadingscreen`、`/noloadscreens`，自带 Tab 补全），或者从 [Mod Menu](https://modrinth.com/mod/modmenu)（Fabric）/ Mod 列表（NeoForge、Forge）进入设置页，也可以直接修改 `.minecraft/config/noloadingscreen.json`。

| 选项 | 默认值 | 作用 |
|:--|:--:|:--|
| 启用 Mod | 开 | 所有加载场景的总开关 |
| 信息浮层（二级菜单） | 进入/创建/首次入服开，其余关 | 按场景控制是否显示原版加载信息浮层；对应功能关闭时该项锁定为开 |
| 加载世界（二级菜单） | 进入世界开 / 创建世界开 | 分别控制单人进入已有世界与创建新世界时是否隐藏加载界面 |
| 预加载模式 | 开 | 提前呈现单人世界地形（进旧档可提前移动，建新档可先环顾）；需开启进入或创建世界 |
| 加载新维度/世界 | 开 | 隐藏单人加载新维度或世界时的加载界面 |
| 保存世界 | 开 | 保留当前单人世界画面直到保存完成 |
| 进入服务器 | 关 | 隐藏首次连接多人服务器时的加载界面 |
| 加载新世界 | 开 | 多人切维度或切子服时保留旧世界画面 |

设置分为总开关、单人场景和多人场景三组。正在进行的过渡沿用开始时的设置，修改会在下一次过渡生效。预加载模式会改变单人世界的载入方式，若与其他模组冲突，可在设置中单独关闭而不影响“加载世界”。

## 模组兼容性

兼容支持覆盖以下模组（前提是它们发布了对应 Minecraft 版本与加载器的构建）：

- **画面与渲染**：Sodium、Iris、ImmediatelyFast、Sodium Extra、Reese's Sodium Options、MoreCulling、EntityCulling、Particle Core、WaveyCapes，以及旧版 Forge（1.16.5–1.20.1）上的 Embeddium、Rubidium、Oculus
- **性能优化**：Lithium、FerriteCore、ModernFix、BadOptimizations、Dynamic FPS、Remove Reloading Screen（RRLS），以及旧版 Forge（1.16.5–1.20.1）上的 Radium、RoadRunner
- **回放与录制**：ReplayMod、ReForgedPlay、Flashback（回放播放、拖动时间轴和导出视频时自动退让，录制过程不受影响）
- **游戏辅助**：Tweakeroo（Fabric，需安装对应版本的 MaLiLib）
- **联机与菜单**：ViaFabricPlus（Fabric）、ViaForge（提供对应版本的 Forge / NeoForge）、Mod Menu（Fabric）、Cloth Config

## 使用说明

- 开启预加载模式进入旧档时会提前读盘加载附近区块；刚开图的头几帧、新建世界生成地形期间，或关闭预加载模式时，画面短暂只看到天空属于正常现象。
- 首次连入服务器默认保留原版连接界面，可在设置中通过“进入服务器”开启隐藏；身份验证、资源包提示、报错界面与取消连接都会正常保留。
- 切图过渡期间会暂时拦住发送聊天和指令，防止切服瞬间误发消息。
- 不同服务器的反作弊判定差异较大，若在特定服务器遇到异常，欢迎提交 Issue 说明情况。

## 开发者与技术文档

实现细节、构建指令与完整验证记录见[技术细节](docs/TECHNICAL_DETAILS.zh-CN.md)。

## 许可

[NoLoadingScreen 项目许可证](LICENSE) © 2026 小布丁 ([BingKKni](https://github.com/BingKKni))
