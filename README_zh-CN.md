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

**告别枯燥的“加载地形中”，让切换世界像散步一样自然。**

NoLoadingScreen 是一款**纯客户端**模组，支持 Fabric、NeoForge 和 Forge。它会帮你藏掉进入或保存单人世界、进出传送门以及多人切子服时弹出的等待界面——画面不再突然切黑，你可以直接留在世界里，看着地形在眼前慢慢铺开。

## 效果一览

![](image/not_installed.png)
![](image/installed.png)

- **单人游玩更丝滑**：新建或进入世界、进出下界/末地、甚至保存退出时，都不再被加载界面打断，整个过程自然顺畅。
- **多人切服无缝衔接**：跨服切子服、切维度时，画面会先留住你刚刚离开的世界，直到新世界准备好再自然切入；聊天记录、屏幕大标题和底部提示文字都会平滑衔接，不会突然消失。
- **分场景选择**：单人进入世界、创建世界、加载新维度/世界、保存世界，以及多人首次入服与加载新世界均可独立开关；各场景是否显示原版加载信息浮层也可在二级菜单中单独定制。
- **预加载模式（默认开启）**：进入已有单人世界时，在本地服务器启动完成前提前预加载周围区块，让你进图时就能自由转头、行走、疾跑和跳跃并无缝衔接状态；创建新世界时，首个出生区块生成后也会第一时间呈现新世界供自由环顾，并在服务端准备完毕后自然同步规则与时间。

## 下载与安装

根据你的 Minecraft 版本和加载器挑选对应的文件即可。
**小提示：** `26.1.x` 的 JAR 同时适用于 `26.1`、`26.1.1` 和 `26.1.2`，只需注意不要选错加载器。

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

1. 安装符合上表版本要求的 [Fabric Loader](https://fabricmc.net/use/installer)、[NeoForge](https://neoforged.net/) 或 [Forge](https://files.minecraftforge.net/)。
2. 前往 [Releases](https://github.com/BingKKni/NoLoadingScreen/releases) 下载对应版本的 JAR（例如 `NoLoadingScreen-1.3-Fabric-1.20.1.jar`）。
3. 把文件放进 `.minecraft/mods/` 文件夹，启动游戏即可。

## 游戏内设置

在游戏里输入 `/nls`（或 `/noloadingscreen`、`/noloadscreens`，支持 Tab 自动补全），或者通过 [Mod Menu](https://modrinth.com/mod/modmenu)（Fabric）/ Mod 列表（NeoForge、Forge）都可以随时打开设置页，也可以直接编辑 `.minecraft/config/noloadingscreen.json`。

| 选项 | 默认值 | 作用 |
|:--|:--:|:--|
| 启用 Mod | 开 | 所有加载场景的总开关 |
| 信息浮层（二级菜单） | 进入/创建/首次入服开，其余关 | 按场景单独控制是否显示原版加载信息浮层；对应功能关闭时该项自动锁定为开 |
| 加载世界（二级菜单） | 进入世界开 / 创建世界开 | 分别控制单人进入已有世界与创建新世界时是否隐藏加载界面 |
| 预加载模式 | 开 | 提前呈现单人世界地形（进旧档可提前移动，建新档可先环顾）；需要开启进入或创建世界 |
| 加载新维度/世界 | 开 | 隐藏单人加载新维度或世界时的加载界面 |
| 保存世界 | 开 | 保留当前单人世界画面，直到保存完成 |
| 进入服务器 | 关 | 隐藏首次连接多人服务器时的加载界面 |
| 加载新世界 | 开 | 多人切维度或切子服时保留旧世界画面 |

设置分为总开关、单人场景和多人场景三组。正在进行的过渡会按原设置完成，改动用于下一次过渡。预加载模式会改变单人世界的载入方式，若与其他模组发生冲突，可在设置中单独关闭。

## 模组兼容性

兼容工作覆盖以下模组，具体取决于它们是否提供对应 Minecraft 版本与加载器的版本：

- **画面与渲染**：Sodium、Iris、ImmediatelyFast、Sodium Extra、Reese's Sodium Options、MoreCulling、EntityCulling、Particle Core、WaveyCapes
- **性能优化**：Lithium、FerriteCore、ModernFix、BadOptimizations、Dynamic FPS、Remove Reloading Screen（RRLS）
- **回放与录制**：ReplayMod、ReForgedPlay、Flashback（回放播放与拖动时间轴时自动退让，录制过程互不干扰）
- **联机与菜单**：ViaFabricPlus（Fabric）、ViaForge（提供对应版本的 Forge / NeoForge）、Mod Menu（Fabric）、Cloth Config

## 使用小贴士

- 刚进单人世界时，周围地形还在陆续生成，眼前短暂空旷属于正常现象，稍等片刻世界就会在面前铺开。
- 首次入服默认保留原版界面，可通过“进入服务器”开启隐藏。身份验证、资源包提示、错误提示和取消连接仍然可用。
- 切图过渡期间会短暂拦住发送聊天和指令，避免你在切服瞬间误发消息。
- 虽然本 Mod 尽量做到温和且不干扰原版联机，但不同服务器的反作弊判定各有差异；如果在某个服务器遇到异常，欢迎提交 Issue 反馈。

## 开发者与技术文档

想了解背后的实现思路、构建方式与完整验证矩阵，可以查看[技术细节](docs/TECHNICAL_DETAILS.zh-CN.md)。

## 许可

[NoLoadingScreen 项目许可证](LICENSE) © 2026 小布丁 ([BingKKni](https://github.com/BingKKni))
