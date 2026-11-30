# NoLoadingScreen（NLS，无加载页面）

<p align="center">
  <img src="image/banner.png" alt="NoLoadingScreen Banner" width="850">
</p>

<p align="center">
  <a href="README.md">English</a> | <strong>简体中文</strong>
</p>

<p align="center">
  <a href="https://github.com/BingKKni/NoLoadingScreen/actions/workflows/build.yml"><img src="https://github.com/BingKKni/NoLoadingScreen/actions/workflows/build.yml/badge.svg" alt="build"></a>
  <a href="docs/TECHNICAL_DETAILS.zh-CN.md"><img src="https://img.shields.io/badge/Minecraft-26.1.x%20%7C%2026.2%20%7C%2026.3%20%7C%201.21.11-brightgreen" alt="Minecraft"></a>
  <a href="docs/TECHNICAL_DETAILS.zh-CN.md"><img src="https://img.shields.io/badge/Loader-Fabric%20%2F%20NeoForge%20%2F%20Forge-dbd0b4" alt="Loaders"></a>
  <img src="https://img.shields.io/badge/Environment-Client-blue" alt="Environment">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Project%20License-orange" alt="License"></a>
</p>

**告别枯燥的“加载地形中”，让切换世界像散步一样自然。**

NoLoadingScreen 是一款**纯客户端**模组，支持 Fabric、NeoForge 和 Forge。它会帮你藏掉进入或保存单人世界、进出传送门以及多人切子服时弹出的等待界面——画面不再突然切黑，你可以直接留在世界里，看着地形在眼前慢慢铺开。

> 本 Mod 只优化加载时的画面与体验，不会破坏原版联机通信规则，日常单人和多人游玩都可以放心使用。

## 效果一览

![](image/not_installed.png)
![](image/installed.png)

- **单人游玩更丝滑**：新建或进入世界、进出下界/末地、甚至保存退出时，都不再被加载界面打断，整个过程自然顺畅。
- **多人切服无缝衔接**：跨服切子服、切维度时，画面会先留住你刚刚离开的世界，直到新世界准备好再自然切入；聊天记录、屏幕大标题和底部提示文字都会平滑衔接，不会突然消失。
- **装上就能用**：只需放在客户端，服务器完全不用装。首次连入服务器时会先走原版界面，进服之后的每次切子服与切维度都会自动开启无缝过渡。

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
| 1.21.11 | NeoForge | `>= 21.11.45` | 21 |

1. 安装符合上表版本要求的 [Fabric Loader](https://fabricmc.net/use/installer)、[NeoForge](https://neoforged.net/) 或 [Forge](https://files.minecraftforge.net/)。
2. 前往 [Releases](https://github.com/BingKKni/NoLoadingScreen/releases) 下载对应版本的 JAR（例如 `NoLoadingScreen-1.2-Fabric-26.1.x.jar`）。
3. 把文件放进 `.minecraft/mods/` 文件夹，启动游戏即可。

## 游戏内设置

在游戏里输入 `/nls`（或 `/noloadingscreen`、`/noloadscreens`），或者通过 [Mod Menu](https://modrinth.com/mod/modmenu)（Fabric）/ Mod 列表（NeoForge、Forge）都可以随时打开设置页，也可以直接编辑 `.minecraft/config/noloadingscreen.json`。

| 选项 | 默认值 | 作用 |
|:--|:--:|:--|
| 启用 Mod | 开 | 总开关；关闭后立即恢复原版加载界面 |
| 加载信息浮层 | 关 | 隐藏加载页面时，在画面上保留轻量的加载状态提示（单人模式下附带进度条） |

## 模组兼容性

可以和常见优化、光影及辅助 Mod 直接搭配使用，无需额外折腾：

- **画面与渲染**：Sodium、Iris、ImmediatelyFast、Sodium Extra、Reese's Sodium Options、MoreCulling、EntityCulling、Particle Core、WaveyCapes
- **性能优化**：Lithium、FerriteCore、ModernFix（NeoForge）、BadOptimizations、Dynamic FPS、Remove Reloading Screen（RRLS）
- **联机与菜单**：ViaFabricPlus（Fabric）、ViaForge（NeoForge 1.21.11）、Mod Menu（Fabric）、Cloth Config

## 使用小贴士

- 刚进单人世界时，周围地形还在陆续生成，眼前短暂空旷属于正常现象，稍等片刻世界就会在面前铺开。
- 首次连入多人服务器时会保留原版连接与加载界面；进入服务器后的切子服和进出传送门都会自动无缝衔接。
- 切图过渡期间会短暂拦住发送聊天和指令，避免你在切服瞬间误发消息。
- 虽然本 Mod 尽量做到温和且不干扰原版联机，但不同服务器的反作弊判定各有差异；如果在某个服务器遇到异常，欢迎提交 Issue 反馈。

## 开发者与技术文档

想了解背后的实现思路、构建方式与完整验证矩阵，可以查看[技术细节](docs/TECHNICAL_DETAILS.zh-CN.md)。

## 许可

[NoLoadingScreen 项目许可证](LICENSE) © 2026 小布丁 ([BingKKni](https://github.com/BingKKni))
