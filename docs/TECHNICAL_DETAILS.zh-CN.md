# NoLoadingScreen 技术细节

[English](TECHNICAL_DETAILS.md) | **简体中文**

## 1. 版本支持与构建验证矩阵

NoLoadingScreen v1.2 配置 **10 个构建目标**，覆盖 **16 个运行时组合**（含 `-sources.jar` 共 20 个构建产物）。

| Minecraft | 加载器 | Java | Gradle 项目路径 | 发布主产物文件名 |
|---|---|---|---|---|
| 26.1 / 26.1.1 / 26.1.2 | Fabric（≥0.19.3） | 25 | `platforms/fabric-26.1` | `NoLoadingScreen-1.2-Fabric-26.1.x.jar` |
| 26.1 / 26.1.1 / 26.1.2 | NeoForge | 25 | `platforms/neoforge-26.1` | `NoLoadingScreen-1.2-NeoForge-26.1.x.jar` |
| 26.1 / 26.1.1 / 26.1.2 | Forge | 25 | `platforms/forge-26.1` | `NoLoadingScreen-1.2-Forge-26.1.x.jar` |
| 26.2 | Fabric（≥0.19.3） | 25 | `.`（根项目） | `NoLoadingScreen-1.2-Fabric-26.2.jar` |
| 26.2 | NeoForge | 25 | `platforms/neoforge-26.2` | `NoLoadingScreen-1.2-NeoForge-26.2.jar` |
| 26.2 | Forge | 25 | `platforms/forge-26.2` | `NoLoadingScreen-1.2-Forge-26.2.jar` |
| 26.3 | Fabric（≥0.19.5） | 25 | `platforms/fabric-26.3` | `NoLoadingScreen-1.2-Fabric-26.3.jar` |
| 26.3 | NeoForge（≥26.3.0.76） | 25 | `platforms/neoforge-26.3` | `NoLoadingScreen-1.2-NeoForge-26.3.jar` |
| 26.3 | Forge（≥66.0.0） | 25 | `platforms/forge-26.3` | `NoLoadingScreen-1.2-Forge-26.3.jar` |
| 1.21.11 | NeoForge 21.11.45 | 21 | `platforms/neoforge-1.21.11` | `NoLoadingScreen-1.2-NeoForge-1.21.11.jar` |

### 构建与无窗口验证命令

- 根目录（Fabric 26.2）：`./gradlew build check`
- 独立平台目标：`./gradlew -p platforms/<target> build check`
- `26.1.x` 单 JAR 跨版本验证（确认 `26.1` / `26.1.1` / `26.1.2` 通过校验且 SHA-256 不变）：
  ```bash
  ./gradlew -p platforms/fabric-26.1 check -PtestMinecraftVersion=26.1.1 -PverificationJar=platforms/fabric-26.1/build/libs/NoLoadingScreen-1.2-Fabric-26.1.x.jar
  ```
- 第三方 Mod 兼容验证：
  - Fabric 26.2：`./gradlew verifyOptimizationCompatibility -PoptimizationModJars=/path/to/mods`
  - Fabric 26.1 / 26.3 与 NeoForge 目标：`./gradlew -p platforms/<target> verifyCompatibility -PcompatibilityJars=/path/to/mods`

### Minecraft 26.3 基线与验证

- Forge 使用[首个 26.3 发布版](https://files.minecraftforge.net/net/minecraftforge/forge/index_26.3.html) **66.0.0** 编译，而非较新的推荐版；依赖范围为 `[66.0.0,67)`。
- NeoForge 使用首个非 beta 版本 **26.3.0.76**。[官方变更记录](https://maven.neoforged.net/releases/net/neoforged/neoforge/26.3.0.76/neoforge-26.3.0.76-changelog.txt) 明确列出了 beta 期间的破坏性修改（包括 `.65-beta`）；依赖范围为 `[26.3.0.76,26.4)`。
- CI 使用**未经重编译的基线 JAR**验证 Forge `66.1.9` 和 NeoForge `26.3.0.118`，检查 SHA-256 与运行时类来源。本地使用 `check -PtestForgeVersion=66.1.9` 或 `check -PtestNeoForgeVersion=26.3.0.118`，同时传入 `-PverificationJar=/基线产物的绝对路径.jar`。
- NeoForge 26.3 复用其 26.2 区块几何与方块实体提取适配。26.3 离线监听器使用保留的 `.invalid` 服务端身份，使新版加载器的会话附件不会指向真实世界存储；不会向该地址发起连接。
- GPU 回归命令：`./gradlew -p platforms/<target> verifyRepairGpu -PassetsDir=/资源目录 -PassetIndex=<对应索引>`（可选 `-PsmokeJvmArgs="..."` 用于追加额外 JVM 参数，不影响默认启动行为）。测试与日志隔离在目标的 `build/` 下，不使用玩家存档。Forge 无窗口测试另按 Mod 版本隔离，避免加载陈旧测试 JAR。

**本地验收状态（2026-12-01）：通过。** 全部 10 个构建目标与 16 个游戏/加载器无窗口组合均已通过。NeoForge 26.3（`26.3.0.76` 及未重编译基线 JAR 于 `26.3.0.118`）与 Forge 26.3（`66.0.0` 及未重编译基线 JAR 于 `66.1.9`）在传入 `-PsmokeJvmArgs=-XX:-TieredCompilation` 时均完成 3/3 交互 GPU 断言（`verifyRepairGpu`）与 3/3 真实单人世界创建/保存/重进闭环测试（共 24/24 次干净退出），同时 `fabric-26.3` 完成 2/2 GPU 回归。此前默认 HotSpot 分层编译下偶发的 Windows 原生退出（`0xC0000005`、`0xC0000374`、`0xC0000409`）在 Fabric 26.3、NeoForge 26.3 及不加载 NoLoadingScreen 的对照组中均可复现（Win32 调试捕获指向 Windows 上 JDK 25 C1 栈探测/运行时解析与 Minecraft 26.3 SDL3 原生运行时的异常交互），禁用 C1（`-XX:-TieredCompilation`）后连续 42/42 次 GPU 与真实世界测试零崩溃。

### 分层源码结构

共享引擎按 `src/main/java/io/github/bingkkni/noloadingscreen/core` 与 `compat` 分层；版本差异（26.1 / 26.2 / 26.3 / 1.21.11）与加载器差异（Fabric / NeoForge / Forge）收口在 `core/platform/` 适配层及对应 Mixin 宿主中，通过 `platforms/modern-common.gradle`（Java 25 非混淆）与 `platforms/neoforge-common.gradle`（Java 21 混淆映射）按相对路径编译期隔离。

---

## 2. 核心架构与引擎机制

### 2.1 单人全阶段与多人跨服

- **单人模式**：
  - *准备资源中*：`PlaceholderRegistries` 异步准备独立原版注册表，在不修改全局注册表的前提下于 `WorldOpenFlows` 阶段提前进入合成虚空占位（`PlaceholderWorld.synthesise`）。
  - *创建/进入世界与切维度*：隐藏 `LevelLoadingScreen`，提前放行客户端就绪闸门并在玩家所在区块到达前保持物理悬停保护，同时跳过强制空白帧。
  - *保存并退出*：`SavingWorldView` 与 `LoadingWaitLoop` 在集成服务器保存期间保留当前旧世界画面与安全本地操作。
- **多人模式**：
  - *首次远程入服*：保持原版连接界面与原版地形就绪检查（`initialRemoteJoin = true`）；完成首次进入后标记 `remoteWorldJoined = true`，直至真正断开连接时重置。
  - *后续切子服 / 重配置 / 切维度*：`OutgoingWorld` 在原版清理前捕获旧世界、玩家与权限；`PlaceholderWorld.adopt` 保留已构建的渲染区块网格，将旧监听器替换为离线 `PlaceholderConnection`，并严格按 `PlaceholderPermissions` 继承离开前的游戏模式与飞行能力（仅原版旁观模式允许 `noPhysics`）。

### 2.2 动态帧率感知调度引擎（`LoadingWork`）

- 在加载过程及入服后 5 秒平稳窗口内，通过 `Drain` 抽象分帧调度两个主线程队列：
  - `PACKETS`（`PacketProcessor`）：基础预算 8 ms，结合 `FramerateLimitTracker.getFramerateLimit()` 将限帧空闲时间动态补给收包排空，并扣除实际非排空帧耗时 `restOfFrame`（避免 VSync 场景下过度放大）。
  - `CLIENT_TASKS`（`Minecraft.runAllTasks`）：每帧预算 4 ms，不影响同步等待（`managedBlock`）。
- 每帧独立统计当帧 `PACKET_DRAIN` / `TASK_DRAIN` 耗时并在帧边界清零，防止跨帧串帧；加载结束后输出一行 `[loading-work]` 汇总日志，慢阶段警告（≥100 ms）上限 12 条。

### 2.3 跨服 HUD、文字动画、外观与输入连续性

- **`TransferHud` 与 `TitleAnimation`**：跨服重配置期间保留聊天记录与滚动位置（跳过新 `ClientPacketListener` 构造时的 `ChatComponent.restoreState` 倒带）、BossBar、TabList、ActionBar、Title 与 Subtitle。新世界到达后清理旧服 BossBar/TabList，将沿用的 Title/Subtitle 动画裁剪至原版上限 `10 / 70 / 20` tick 并以小数 tick 保持透明度无跳变，ActionBar 裁剪至 `60` tick，并在 `RECEIVING_CHUNKS` 阶段忽略代理/后端补发的一次性样板 `resetTitles`。
- **视距、皮肤、披风与朝向**：在 `ClientPacketListener.handleLogin` 调用 `setLevel` 前提前应用 `serverChunkRadius`；`LocalSkinContinuity` 仅针对本地玩家（前置 `player != minecraft.player` 守卫）在皮肤查询未就绪时桥接已记住皮肤并保留当前披风/鞘翅；`CapeContinuity` 与首帧前朝向同步避免切服后披风或模型朝向跳变。
- **输入与资源收尾**：`ScreenTransitions.keepsTransferInput()` 在 `ServerReconfigScreen` 闪过时不释放鼠标与已按住移动键；`MatrixStackSnapshot` 使用零分配可重入对象池；`CleanupTasks` 逐项隔离并汇总清理异常。
- **极简设置与命令**：`.minecraft/config/noloadingscreen.json` 仅保存 `enabled`（默认 `true`）与 `loadingOverlay`（默认 `false`），读取旧配置时自动忽略废弃字段。`/nls`（`/noloadingscreen`、`/noloadscreens`）直接打开单列原版 `OptionsSubScreen`，不污染服务端命令树。

---

## 3. 非侵入式第三方 Mod 兼容机制

### 兼容原则

1. **严格退让**：不修改任何第三方 Mod 的原有实现、私有字段、私有调度器或篡改其方法返回值。
2. **版本无关动态探测**：全部兼容 Mixin（`noloadingscreen.compat.mixins.json`）仅注入 Minecraft 原版类，通过 `CompatibilityMixinPlugin` 与 `LoaderServices.modVersion(modId)` 动态启用；第三方公共 API 按候选路径动态探测并绑定为 `MethodHandle`，若未来上游变更仅记录一次警告并安全回退。

### 核心协调实现

- **Sodium**：`RendererWorldHandoffMixin` 包装 `LevelExtractor#setLevel`（26.2/26.3）或 `LevelRenderer#setLevel`（26.1/1.21.11），在非空旧世界切换至不同非空新世界前先执行原版 `null` 解绑，避免旧渲染器多余重建；`SodiumCompatibility.prepareClasses()` 在启动阶段容错预解析常用类。
- **EntityCulling**：`RetainedEntityVisibilityMixin` 与 `RetainedBlockEntityVisibilityMixin`（`priority = 900`，按加载器/版本精确锚定单次提取入口）在占位相机离开接管视点（`PlaceholderWorld.viewMoved()`）时，通过缓存的 `MethodHandle` 调用 `Cullable#setTimeout()`（依次探测 `dev.tr7zw.entityculling.access.Cullable` 与 `versionless.access.Cullable`）。
- **WaveyCapes**：`WaveyCapesCompatibility` 动态绑定 `CapeHolder#getSimulation()` / `setSimulation()` 的 `MethodHandle`，仅在玩家交接时将旧模拟状态移交给尚未初始化模拟的新玩家。

### 实测兼容生态

覆盖各目标对应可用版本：Sodium、Iris、ImmediatelyFast、Sodium Extra、Reese's Sodium Options、MoreCulling、EntityCulling、Particle Core、WaveyCapes、Lithium、FerriteCore、ModernFix（NeoForge）、BadOptimizations、Dynamic FPS、RRLS、ViaFabricPlus（Fabric）、ViaForge（NeoForge 1.21.11）、Mod Menu（Fabric）、Cloth Config。

---

### 26.3 组合检查

NeoForge `26.3.0.118` 已有以下组合的无窗口/GPU 成功记录：Sodium `0.9.3`、EntityCulling `1.12.2`、WaveyCapes `1.11.3`、Lithium `0.26.4`、FerriteCore `9.0.0`、ImmediatelyFast `1.17.1`、MoreCulling `1.9.2`、BadOptimizations `3.0.1`、Dynamic FPS `3.11.10`、RRLS `5.3.0`、Cloth Config `26.3.161`。这些仅是测试输入，不是运行时版本白名单。

Iris `1.11.7` 要求的旧 Sodium `0.9.2` 在不加载 NoLoadingScreen 时也会因 NeoForge 提取钩子不匹配而失败，而 Sodium `0.9.3` 明确拒绝该 Iris 版本，故**未验证该组合兼容**。Forge 的 Cubes Without Borders `5.0.0+26.3` 也被 Forge `66.1.9` 以不支持的 `@OnlyIn` 模组入口拒绝加载。没有绕过这些上游检查，也没有禁用第三方功能。

## 4. 精简实机测试清单

1. **单人模式**：创建/进入世界、进入下界/末地、保存并退出——确认过渡无黑屏、本地移动与界面正常、退出后干净回到标题页。
2. **多人模式**：首次入服走原版界面，随后连续切换子服与维度——确认保留旧世界、按住移动键不中断、聊天滚动位置保留、Title/ActionBar 平滑淡出、真正断线后完整重置。
3. **设置与浮层**：通过 `/nls` 与 Mod 列表打开设置页，验证 2 个开关与旧配置兼容；开启 `loadingOverlay` 后验证单人显示状态文字+进度条、多人切服仅显示居中状态文字、保存退出显示保存文字；关闭 `enabled` 后完全恢复原版行为。
4. **组合兼容**：搭配 Sodium + EntityCulling + WaveyCapes（及其他常用优化 Mod）启动并切服，确认无 Mixin 报错、占位转视角无实体/方块实体异常裁切、披风动画自然衔接。
