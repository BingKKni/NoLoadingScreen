# NoLoadingScreen 技术细节

[English](TECHNICAL_DETAILS.md) | **简体中文**

## 1. 版本支持与构建验证矩阵

NoLoadingScreen v1.2 发布 **8 个构建目标**，覆盖 **14 个运行时组合**（含 `-sources.jar` 共 16 个发布文件）。

| Minecraft | 加载器 | Java | Gradle 项目路径 | 发布主产物文件名 |
|---|---|---|---|---|
| 26.1 / 26.1.1 / 26.1.2 | Fabric（≥0.19.3） | 25 | `platforms/fabric-26.1` | `NoLoadingScreen-1.2-Fabric-26.1.x.jar` |
| 26.1 / 26.1.1 / 26.1.2 | NeoForge | 25 | `platforms/neoforge-26.1` | `NoLoadingScreen-1.2-NeoForge-26.1.x.jar` |
| 26.1 / 26.1.1 / 26.1.2 | Forge | 25 | `platforms/forge-26.1` | `NoLoadingScreen-1.2-Forge-26.1.x.jar` |
| 26.2 | Fabric（≥0.19.3） | 25 | `.`（根项目） | `NoLoadingScreen-1.2-Fabric-26.2.jar` |
| 26.2 | NeoForge | 25 | `platforms/neoforge-26.2` | `NoLoadingScreen-1.2-NeoForge-26.2.jar` |
| 26.2 | Forge | 25 | `platforms/forge-26.2` | `NoLoadingScreen-1.2-Forge-26.2.jar` |
| 26.3 | Fabric（≥0.19.5） | 25 | `platforms/fabric-26.3` | `NoLoadingScreen-1.2-Fabric-26.3.jar` |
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

## 4. 精简实机测试清单

1. **单人模式**：创建/进入世界、进入下界/末地、保存并退出——确认过渡无黑屏、本地移动与界面正常、退出后干净回到标题页。
2. **多人模式**：首次入服走原版界面，随后连续切换子服与维度——确认保留旧世界、按住移动键不中断、聊天滚动位置保留、Title/ActionBar 平滑淡出、真正断线后完整重置。
3. **设置与浮层**：通过 `/nls` 与 Mod 列表打开设置页，验证 2 个开关与旧配置兼容；开启 `loadingOverlay` 后验证单人显示状态文字+进度条、多人切服仅显示居中状态文字、保存退出显示保存文字；关闭 `enabled` 后完全恢复原版行为。
4. **组合兼容**：搭配 Sodium + EntityCulling + WaveyCapes（及其他常用优化 Mod）启动并切服，确认无 Mixin 报错、占位转视角无实体/方块实体异常裁切、披风动画自然衔接。
