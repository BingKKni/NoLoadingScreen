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

NoLoadingScreen 是一款**纯客户端**模组，支持 Fabric、NeoForge 和 Forge。本模组的目标是移除加载画面，做到进入世界、切换世界、保存世界均无缝衔接，从而不打断你的游戏节奏。

## 效果对比

动图左侧是原版，右侧是安装了 NoLoadingScreen 的效果。部分场景为了方便演示剪短了部分等待时间，实际加载时间因设备和存档而异。

### 进入单人世界

通过 NoLoadingScreen 的**预加载模式**，在进入已有存档时，你能够很快地看到存档里面的地图并在里面移动跑跳，直到加载完成。

> 生电整合包，及其他部分大型模组整合包请关闭预加载模式，以防出现意外问题。

<p align="center">
  <img src="image/enter_world.gif" alt="打开同一个存档，右侧开启预加载模式后先显示出地形" width="850">
</p>

创建新世界时，NoLoadingScreen 的**预加载模式** 可以让你提前知道创建世界的出生地形是什么样的，你可以提前环绕四周，直到世界加载完毕。

### 切换子服

在服务器内切换子服时，在新世界到达前，你仍能看到原来的世界，直到新世界准备好。聊天记录、屏幕大标题和快捷栏上方的提示也会在加载时保留，做到信息无缝衔接。

<p align="center">
  <img src="image/multiplayer_hop.gif" alt="原版与安装 NoLoadingScreen 后切换子服的画面对比" width="850">
</p>

### 穿过传送门

穿过下界或末地传送门时，NoLoadingScreen 同样也会移除加载画面，在新世界到达前，你仍能在旧世界内走动，直到新世界加载完毕无缝切换。

<p align="center">
  <img src="image/dimension_portal.gif" alt="穿过下界传送门时，只有左侧原版显示加载界面" width="850">
</p>

## 下载与安装

根据你的 Minecraft 版本和加载器挑选对应的文件即可。`26.1.x` 的 JAR 同时适用于 `26.1`、`26.1.1` 和 `26.1.2`。

| Minecraft | 加载器 | 所需加载器版本 | Java |
|:---:|:---:|:---:|:---:|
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

1. 安装达到上表版本要求的 [Fabric Loader](https://fabricmc.net/use/installer)、[NeoForge](https://neoforged.net/) 或 [Forge](https://files.minecraftforge.net/) 加载器或前置。
2. 前往 [Releases](https://github.com/BingKKni/NoLoadingScreen/releases) 下载对应版本的 JAR（例如 `NoLoadingScreen-1.3.1-Fabric-1.20.1.jar`）。
3. 将文件放进 `.minecraft/mods/` 目录后启动游戏即可开玩。

## 游戏内设置

在游戏里输入 `/nls`（也支持 `/noloadingscreen`、`/noloadscreens`）即可打开 Mod 设置页面，或者从 Mod 设置里进入  NoLoadingScreen 设置页来修改设置。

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

## 模组兼容性

NoLoadingScreen 兼容以下 Mod：

- **画面与渲染**：Sodium、Iris、ImmediatelyFast、Sodium Extra、Reese's Sodium Options、MoreCulling、EntityCulling、Particle Core、WaveyCapes，以及旧版 Forge（1.16.5–1.20.1）上的 Embeddium、Rubidium、Oculus
- **性能优化**：Lithium、FerriteCore、ModernFix、BadOptimizations、Dynamic FPS、Remove Reloading Screen（RRLS），以及旧版 Forge（1.16.5–1.20.1）上的 Radium、RoadRunner
- **回放与录制**：ReplayMod、ReForgedPlay、Flashback（回放播放、拖动时间轴和导出视频时自动退让，录制过程不受影响）
- **游戏辅助**：Tweakeroo（Fabric）
- **联机与菜单**：ViaFabricPlus（Fabric）、ViaForge（Forge / NeoForge）、Mod Menu（Fabric）、Cloth Config

## 使用说明

- 预加载模式会改变世界加载的逻辑，故推荐生电整合包及部分大型整合包玩家关闭该功能，或者备份世界后再进入已有存档测试，避免存档受影响。
- 在多人服务器内切图/切子服时，NoLoadingScreen 会暂时拦住发送聊天和指令以防切服瞬间误发消息。
- 虽然我们尽量对多人游戏的大部分服务器做好了兼容检测，但由于不同服务器的反作弊判定差异较大，安装 NoLoadingScreen 的玩家仍有可能在极小部分服务器内出现切服时遇到回弹等异常（尤其是切服时持续按住W键前进），若您遇到了该问题，欢迎向我们提交 Issue 说明情况。

## 开发者与技术文档

实现细节、构建指令与完整验证记录见[技术细节](docs/TECHNICAL_DETAILS.zh-CN.md)。

## 许可

[NoLoadingScreen 项目许可证](LICENSE) © 2026 小布丁 ([BingKKni](https://github.com/BingKKni))
