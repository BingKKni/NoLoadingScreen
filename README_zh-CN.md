# NoLoadingScreen（NLS，无加载页面）

<p align="center">
  <img src="src/main/resources/assets/noloadingscreen/icon.png" alt="NoLoadingScreen icon" width="128">
  <img src="image/banner.png" alt="NoLoadingScreen Banner" width="850">
</p>

[English](README.md) | **简体中文**

[![build](https://github.com/BingKKni/NoLoadingScreen/actions/workflows/build.yml/badge.svg)](https://github.com/BingKKni/NoLoadingScreen/actions/workflows/build.yml)
[![Minecraft](https://img.shields.io/badge/Minecraft-26.1.x%20%7C%2026.2%20%7C%2026.3%20%7C%201.21.11-brightgreen)](docs/TECHNICAL_DETAILS.zh-CN.md)
[![Loaders](https://img.shields.io/badge/Loader-Fabric%20%2F%20NeoForge%20%2F%20Forge-dbd0b4)](docs/TECHNICAL_DETAILS.zh-CN.md)
[![Environment](https://img.shields.io/badge/Environment-Client-blue)]()
[![License](https://img.shields.io/badge/License-Project%20License-orange)](LICENSE)

**不需要再盯着加载页面等待进入世界。**

NoLoadingScreen 是一个仅客户端运行的 Fabric / NeoForge / Forge Mod。它会隐藏 Minecraft 在创建或进入单人世界、保存退出、切换维度以及多人跨服切子服时显示的“加载地形中”“正在重新配置”等界面，让你在世界画面中自然等待区块到达。

> NoLoadingScreen 主要改变加载过程的呈现方式并将繁重的加载任务平滑分帧，不会伪造、丢弃或重排任何协议数据包。

## 功能
![](image/not_installed.png)
![](image/installed.png)

- 单人创建/进入世界、切换维度与保存退出期间隐藏加载界面，保持画面与本地操作流畅。
- 多人跨服切子服与切维度时保留刚刚离开的世界，同时平滑延续聊天栏、标题（Title/Subtitle）与 ActionBar 动画。
- 多人首次连接服务器沿用原版流程，入服后的所有切子服与维度切换自动无缝加速。

## 安装

选择对应加载器，**`26.1.x` JAR 可通用于 26.1、26.1.1 与 26.1.2；不同加载器仍需使用对应的 JAR。**

| Minecraft | 加载器 | Java |
|---|---|---|
| 26.1.x（26.1 / 26.1.1 / 26.1.2） | Fabric / NeoForge / Forge | 25 |
| 26.2 | Fabric / NeoForge / Forge | 25 |
| 26.3 | Fabric | 25 |
| 1.21.11 | NeoForge 21.11.45 | 21 |

精确加载器版本与构建矩阵见[技术细节](docs/TECHNICAL_DETAILS.zh-CN.md)。Fabric 要求 Loader >=0.19.3（26.3 要求 >=0.19.5）。

1. 安装对应版本的 [Fabric Loader](https://fabricmc.net/use/installer)、[NeoForge](https://neoforged.net/) 或 [Forge](https://files.minecraftforge.net/)。
2. 从 [Releases](https://github.com/BingKKni/NoLoadingScreen/releases) 下载对应产物，例如 `NoLoadingScreen-1.2-Fabric-26.1.x.jar`。
3. 将文件放入 `.minecraft/mods/`。

本 Mod 只需安装在客户端，服务器无需安装。

## 配置

可通过 [Mod Menu](https://modrinth.com/mod/modmenu)（Fabric）、Mod 列表（NeoForge / Forge）、游戏内 `/nls` 指令（或 `/noloadingscreen`、`/noloadscreens`）打开设置页面，也可直接编辑 `.minecraft/config/noloadingscreen.json`。

| 选项 | 默认值 | 说明 |
|:--|:--:|:--|
| 启用 Mod | 开 | 总开关；关闭后恢复原版行为 |
| 加载信息浮层 | 关 | 隐藏加载屏幕期间保留原版加载状态文字（单人模式下同时保留进度条） |

## 兼容性

NoLoadingScreen 采用版本无关的非侵入式兼容方案，不硬编码第三方 Mod 版本号，也不改动其他 Mod 的原有实现：

- **渲染与裁剪**：Sodium、Iris、ImmediatelyFast、Sodium Extra、Reese's Sodium Options、MoreCulling、EntityCulling、Particle Core、WaveyCapes
- **逻辑、内存与加载**：Lithium、FerriteCore、ModernFix（NeoForge）、BadOptimizations、Dynamic FPS、Remove Reloading Screen（RRLS）
- **协议与配置工具**：ViaFabricPlus（Fabric）、ViaForge（NeoForge 1.21.11）、Mod Menu（Fabric）、Cloth Config

## 已知行为

- 单人模式提前进入世界时，区块到达前画面可能短暂为空，属于预期行为。
- 多人模式首次连接服务器保留原版连接与加载界面；首次入服后的切子服与切维度将启用保留旧世界过渡。
- 处于加载过渡期时，聊天与指令发送会被本地拦截并给出提示，避免误发。
- 虽然本 Mod 严格遵守不伪造、不丢弃、不重排数据包的多人安全约束，但各服务器反作弊策略不同；如在实机多人环境中遇到异常，欢迎反馈。

## 技术细节与从源码构建

架构说明、全矩阵构建命令、兼容性详情与实机测试清单见[技术细节](docs/TECHNICAL_DETAILS.zh-CN.md)。

```bash
./gradlew build
```

## 许可

[NoLoadingScreen 项目许可证](LICENSE) © 2026 小布丁 ([BingKKni](https://github.com/BingKKni))
