# NoLoadingScreen 技术细节

[English](TECHNICAL_DETAILS.md) | **简体中文**

## 1. 构建目标与工具链

1.3.1 版本定义了 **18 个构建目标**，覆盖 **24 个游戏与加载器组合**，每个目标都会生成正式包和源码包。`26.1.x` 产物无需重新编译即可同时用于 `26.1`、`26.1.1` 和 `26.1.2`；旧版 Fabric 产物则精确声明 Minecraft 版本，以免波浪号范围放行不兼容的后续补丁版。

| Minecraft | 加载器 | 最低运行 Java | Gradle 项目 | 正式文件名后缀 |
|---|---|---:|---|---|
| 26.1.x | Fabric | 25 | `platforms/fabric-26.1` | `Fabric-26.1.x.jar` |
| 26.1.x | NeoForge | 25 | `platforms/neoforge-26.1` | `NeoForge-26.1.x.jar` |
| 26.1.x | Forge | 25 | `platforms/forge-26.1` | `Forge-26.1.x.jar` |
| 26.2 | Fabric | 25 | `.` | `Fabric-26.2.jar` |
| 26.2 | NeoForge | 25 | `platforms/neoforge-26.2` | `NeoForge-26.2.jar` |
| 26.2 | Forge | 25 | `platforms/forge-26.2` | `Forge-26.2.jar` |
| 26.3 | Fabric | 25 | `platforms/fabric-26.3` | `Fabric-26.3.jar` |
| 26.3 | NeoForge | 25 | `platforms/neoforge-26.3` | `NeoForge-26.3.jar` |
| 26.3 | Forge | 25 | `platforms/forge-26.3` | `Forge-26.3.jar` |
| 1.21.11 | Fabric | 21 | `platforms/fabric-1.21.11` | `Fabric-1.21.11.jar` |
| 1.21.11 | NeoForge | 21 | `platforms/neoforge-1.21.11` | `NeoForge-1.21.11.jar` |
| 1.21.1 | Fabric | 21 | `platforms/fabric-1.21.1` | `Fabric-1.21.1.jar` |
| 1.21.1 | NeoForge | 21 | `platforms/neoforge-1.21.1` | `NeoForge-1.21.1.jar` |
| 1.20.1 | Fabric | 17 | `platforms/fabric-1.20.1` | `Fabric-1.20.1.jar` |
| 1.20.1 | Forge | 17 | `platforms/forge-1.20.1` | `Forge-1.20.1.jar` |
| 1.19.2 | Forge | 17 | `platforms/forge-1.19.2` | `Forge-1.19.2.jar` |
| 1.18.2 | Forge | 17 | `platforms/forge-1.18.2` | `Forge-1.18.2.jar` |
| 1.16.5 | Forge | 8 | `platforms/forge-1.16.5` | `Forge-1.16.5.jar` |

正式文件名统一以 `NoLoadingScreen-1.3.1-` 开头。1.21.11 及以下版本需要混淆映射，26.1 起本体不再混淆。旧版 Fabric 使用 Intermediary，旧版 Forge 使用 SRG 和 Mixin refmap。Forge 1.16.5 的编译和运行均基于原生 Java 8（字节码版本 52）；Java 17、21、25 目标的字节码上限分别为 61、65、69。

Gradle 需使用 **JDK 25** 启动，同时安装各目标对应的最低版本 JDK 供工具链发现。CI 将运行 JDK 与 Gradle JDK 分开安装，因为高版本 Java 能跑通 Gradle 并不代表满足最低运行环境要求。

```bash
./gradlew buildAll       # 编译全部 18 个正式目标并汇总至 build/dist
./gradlew build check
./gradlew -p platforms/fabric-1.20.1 build check
./gradlew -p platforms/forge-1.16.5 build check
```

每次正式打包任务都会把最终 JAR 复制到根目录 `build/dist/`，同时保留各自的 `build/libs/`；`build/dist/` 只收集可直接安装的正式包，不收源码、开发或测试包。`buildAll` 只编译打包不跑测试，单目标 `build` 也只处理当前选中的目标。`build/dist/` 中其他版本的旧文件会保留，直到根目录执行 `clean`。

`check` 涵盖对应加载器的客户端转换与行为测试，以及产物元数据和隔离校验（Java 25 目标跑 `verifyModernArtifact`，旧版目标跑 `verifyReleaseArtifact`）。这些无窗口检查不能替代 GPU 渲染或真实服务器测试。

验证同一系列产物跨补丁版本的兼容性时，需传入 `-PverificationJar` 绝对路径，并在每次运行前后核对 SHA-256：

```bash
./gradlew -p platforms/fabric-26.1 check -PtestMinecraftVersion=26.1.1 -PverificationJar=/absolute/path/NoLoadingScreen-1.3.1-Fabric-26.1.x.jar
```

Forge 26.3 编译基线为 `66.0.0`，NeoForge 26.3 为 `26.3.0.76`。CI 还会通过 `-PtestForgeVersion` 和 `-PtestNeoForgeVersion` 在 Forge `66.1.9` 与 NeoForge `26.3.0.118` 上验证未修改的基线产物。

## 2. 结构与加载机制

正式源码位于 `src/main` 及按版本分层的 `platforms/` 覆盖层中。游戏版本与加载器差异收口在 `core/platform/` 和对应 Mixin 宿主里。`minecraft-1.21.1` 为 Fabric 和 NeoForge 共用原版适配；`minecraft-1.20.1` 服务 Fabric/Forge，并作为 Forge 1.19.2 与 1.18.2 的共用基础层；Forge 1.16.5 保留兼容 Java 8 的宿主实现，不把现代语法限制扩散到新版本源码。

纳入版本管理的测试源码、夹具、Mixin、资源、启动器和验证脚本都在 `tests/` 下，保持共享层和平台层分离（Gradle 脚本在 `tests/gradle`，双端联机代理夹具在 `tests/serverAcceptance`）。生成的类文件、下载的第三方 JAR、日志与隔离存档放在 `build/` 或依赖缓存里，不会打进正式包。

### 场景选择

配置文件包含八项功能开关和六项分场景加载信息浮层开关：

| 字段 | 默认值 | 范围 |
|---|---|---|
| `enabled` | `true` | 总开关 |
| `loadWorld` | `true` | 单人进入已有世界（兼容 `enterWorld` 别名） |
| `createWorld` | `true` | 单人创建新世界 |
| `preloadMode` | `true` | 单人世界预加载（旧存档读盘预取与提前移动；新建世界服务端首区块流式预览与仅环顾），需开启 `loadWorld` 或 `createWorld`（兼容旧 `immersiveMode` 键） |
| `loadNewDimension` | `true` | 单人加载新维度/世界 |
| `saveWorld` | `true` | 单人保存时保留画面 |
| `joinServer` | `false` | 首次多人连接 |
| `loadNewWorld` | `true` | 多人切维度与切子服 |
| `overlayEnterWorld` / `overlayCreateWorld` / `overlayJoinServer` | `true` | 单人进入/创建世界、多人首次进入世界的原版信息浮层 |
| `overlayLoadNewDimension` / `overlaySaveWorld` / `overlayLoadNewWorld` | `false` | 单人切维度/世界、单人保存、多人加载新世界的原版信息浮层 |

旧配置文件里的 `loadingOverlay: true` 在缺少新浮层字段时会自动迁移为全部 6 项开启；`loadWorld: false` 且没有 `createWorld` 时则同步迁移为 `createWorld: false`。设置页分为主界面和两个二级菜单（「加载世界」与「加载信息浮层」，底部均有「返回」按钮）；某场景的功能关闭时，浮层二级菜单里对应的按钮会锁定为不可点击并显示为开，同时保留原有的持久化设置，等重新开启功能后恢复。`/nls`、`/noloadingscreen`、`/noloadscreens` 在全部版本与加载器下都受 `ChatScreen.keyPressed` 保护不会被回车直接关掉，并通过本地 Brigadier 节点把命令补全合并进客户端聊天提示中，不修改服务端命令树。

进入加载流程时会捕获全部八项设置（包括禁用的项目）。启动、登录和占位失败回退沿用同一份快照，直到世界就绪、取消或出现致命错误才释放。在单人世界资源准备阶段取消或断开时，会在服务端启动前中止后续开图流程，并关闭已加载的 `WorldStem` 和存档锁；原版确认弹窗只会释放占位世界，不会误取消后续加载。保存流程使用独立策略快照；Forge 1.16.5 通过私有重定位的 Java 8 MixinExtras 做异常安全清理，防止保存失败后残留策略或世界引用。

`JoinClassTypes` 提供可重映射的通用预热类引用，版本专有类型放进 `EnvironmentWarmup`。这样旧版 Fabric 重映射后类名依然有效，旧版本游戏也不会去加载尚不存在的新类。

`PlaceholderRegistries` 准备私有原版注册表来合成初始加载视图。`OutgoingWorld` 和 `PlaceholderWorld.adopt` 在切服时保留旧世界的渲染器、权限、皮肤/披风以及安全本地输入。`SavingWorldView` 在集成服务端同步保存期间维持画面。渲染准备阶段保持占位世界绑定，让原版渲染钩子与兼容模组都能读到有效的世界对象。

首次连接多人服务器默认不隐藏加载界面（`joinServer: false`）。开启后会重新创建占位世界，真实连接继续负责身份验证、配置、资源包提示、取消与报错。退出的占位监听器维持离线状态，不会用反射去恢复 Fabric API 的私有网络槽位。

### 预加载模式与原地晋升

全部 18 个目标（`26.3` 到 `1.16.5` Forge）均采用三段式流水线预加载与原地晋升：

1. **只读 Anvil 预取与后台解码**：`WorldPreload.begin` 解析玩家存档 NBT（`Pos`、`Rotation`、`Dimension`、`playerGameType`、`abilities.mayfly`/`abilities.flying` 与移动权限），通过 `AnvilRegionReader` 按出生点向外螺旋序只读预取 `.mca`/`.mcc` 压缩数据（每批读完立刻关闭 `FileChannel`）。维度配置与注册表就绪后，后台线程在 `WorldPreloadPlatform` 完成区块段、高度图和光照解包并预构区块数据包，主线程在 `WorldPreload.pump` 中按帧预算限量挂载并批量刷新光照。
2. **飞行权限与姿态锁定**：是否允许飞行严格读取存档 NBT 中的 `abilities.mayfly`（仅当字段缺失时按旁观模式兜底，不直接按创造模式推断），并用 `abilities.flying` 保留浮空状态；加载期间通过 `PlaceholderControls.setFlightToggleLocked(true)` 锁定飞行切换（屏蔽双击空格起飞或取消飞行）。出生区块挂载后按原版速度允许提前行走、疾跑、潜行和跳跃，活动范围限制在已挂载区块内（处于骑乘、睡眠或生命值 `<= 0` 时退回仅允许转头）。
3. **原地晋升与动作交接**：本地服务器发来登录包且元数据校验一致后，`WorldPreload.tryBeginPromotion` 原地分离预加载的 `ClientLevel` / `ClientWorld`（`PromotableClientLevel` / `PromotableClientWorld`），不重建渲染引擎或已编译区块网格。`PlayerListMixin` 在登录包发出前调用 `WorldPreload.applyServerSync`，将预加载期间的位置、视角、疾跑、潜行、着地与速度同步到集成服务端 `ServerPlayer`（受 `MAX_PRELOAD_TRAVEL_DIST` 与世界边界限制）；客户端在登录和初始传送/属性包到达时，除非检测到第三方模组在入服时主动传送了玩家，否则保留当前位置与疾跑状态并正常应用服务端属性和药水效果。`dirtyCommittedPromotionLight` 和 `LevelRendererMixin` 的即时可见性钩子保证已预加载区块在晋升后正确更新光照并直接显示。
4. **新建世界首区块流式预览**：单人新建世界且同时开启 `createWorld` 与 `preloadMode` 时，服务端 `setInitialSpawn` 与 `prepareLevels` 保持原版和第三方模组完整生命周期不变。`MinecraftServerMixin` 与 `NewWorldPreview` 在服务端线程观察出生点与已达到 `FULL` 状态的周边区块（半径上限为 3），将其序列化为不可变 `DecodedChunk` 快照推入 `WorldPreload.readyQueue`；客户端惰性切换到可晋升场景并限制为**仅允许转头环顾**（`movementAllowed = false`，不向服务端回传位移），若预览无法安装则回退保留 `LevelLoadingScreen`，待建图完成发来登录包后原地晋升并应用游戏规则、时间、天气、奖励箱及模组初始逻辑。

在 `1.16.5`–`1.20.1` 上，合成场景会在挂载前初始化区块缓存中心、绑定鼠标转头回调并使用占位时间插值第一人称手部动画。鼠标按键、滚轮和移动回调在执行时绑定占位世界并在 `finally` 中释放（包括同步进入世界过程中的嵌套回调）。保留场景下的挖掘通过离线连接调用原版交互控制器，碎屑进入本地独立推进与渲染的粒子组并保留原版音效，临时方块改动不会写回存档。旧版 Forge 模组图标置于 JAR 根目录以匹配模组列表资源接口。在 Forge `26.1`–`26.3` 上，`ForgeSectionCompilerMixin` 为异步工作线程中的 `SectionCompiler#compile` 提供当前占位世界或晋升中的世界，避免 `Minecraft#level` 暂为 `null` 时抛出空指针并泄漏 `SectionBufferBuilderPack` 缓冲池导致后续区块停止渲染。

加载期间的暂停菜单拦截覆盖整个加速加载流程，而非仅限占位世界存在期。Esc 和直接打开原版 `PauseScreen` 的请求在晋升阶段仍会被拦截，就绪后恢复原版菜单。单人加载菜单只保留“回到游戏”，防止原版“保存并退出”打断尚未完成的加载；如果在更早的单人资源准备阶段取消，则会干净中止后续开图并释放 `WorldStem` 与存档锁。在已经进入预加载/开图之后的中途强行退出路径尚未作为独立退出流程实现，目前仍通过只保留“回到游戏”的暂停菜单拦截来规避。

运行时诊断开关为 JVM 参数 `-Dnls.debug=true`，启用后会在 `latest.log` 输出 `[nls-debug]` 记录，包含晋升视距/位置判定、浮层可见状态以及保存期间的渲染、手部/手臂、输入、挖掘、声音和粒子计数，但不会修改原生或第三方可见性判定。保留场景中的第一人称手部渲染已在 GPU 冒烟测试中由 `NativeFeedbackSmoke` 和 `FeedbackHandsMixin` 验证。

### 调度与连续性

`LoadingWork` 按每帧预算分摊包队列和客户端任务执行，同时保留原版同步等待点。`TransferHud` 与 `TitleAnimation` 延续聊天记录和屏幕标题；皮肤/披风适配层在交接时保持本地外观。保留场景下的输入与清理采用作用域绑定和异常安全退出。

## 3. 兼容与验证

第三方兼容基于 `CompatibilityProbe`、`CompatibilityMixinPlugin` 与公开的 `MethodHandle` 绑定实现。不使用运行时精确版本号白名单，也不修改其他模组的私有调度器、私有字段、篡改返回值或禁用任意一方功能。测试中若退回安全兜底，该兼容场景视为未通过。

回放模组兼容通过 `ReplayCompatibility` 与 `ReplayProbe` 动态探测 **ReplayMod**（含 `reforgedplay` / `reforgedplaymod`）的 `ReplayModReplay.instance.getReplayHandler()` 与 **Flashback** 的 `isInReplay()` / `getReplayServer()`。检测到回放播放、拖动时间轴或视频导出时，NLS 全面退让（包括暂停菜单拦截、视角/玩家钩子、占位场景、保存保留以及 `LoadingWork.PACKETS` 包限流，确保时间轴快进不被限速）；录制阶段则要求预览区块挂载在离线 `PlaceholderConnection` 上，并在安装 Flashback 时由登录流程交接至权威数据包构建的新世界，避免影响录像收尾。

兼容测试按 `Fabric -> NeoForge -> Forge` 顺序排查，为每个目标选取最新受支持版与下载量最高版及其依赖；以 Modrinth 单版本下载量为主，存在依赖差异的 CurseForge 组合单独取样。Forge 社区分支（`Embeddium`/`Rubidium`、`Oculus`、`Radium`/`RoadRunner`）与上游 `Sodium`/`Iris`/`Lithium` 分别记录，闭源且混淆的模组不纳入兼容实现。

**Tweakeroo 与 Fabric Screen API**：在 1.21.1 及以上目标中，`PreloadChunkTarget` 直接挂载离线预览区块并将光照更新入队。只有真实连接才触发收包回调，避免 Tweakeroo 在登录前访问尚未创建或上次登录遗留的 `FakeWorld`。若启动浮层延长了等待时间，`LoadingWaitLoop` 会为 tick 回调初始化隐藏的原版加载界面，在渲染前清除临时绑定，并保留回调中打开的新界面。

回归测试时安装 Tweakeroo、匹配的 MaLiLib 和 Fabric API，开启预加载模式，**启动后第一次进世界就打开已有存档**。检查挂载区块数大于零、原地晋升成功且服务端区块正常到达，再用 `--quickPlaySingleplayer` 复测启动浮层仍在显示的情况。先建图再重进可能因 `FakeWorld` 已初始化而掩盖崩溃。

GPU 验证入口：

- 现代目标：`verifyRepairGpu -PassetsDir=/assets -PassetIndex=<index>`
- Fabric 1.21.11 / 1.21.1 与 NeoForge 1.21.1：`verifyWorldGpu`
- Fabric 1.20.1 与 Forge 1.16.5–1.20.1：`verifyGpuSmoke`
- 根目录 Fabric 冷启动：`verifyFirstJoinGpu -PassetsDir=/assets -PassetIndex=<index>`
- 全部 Fabric 目标：`verifyResourceGpu -PassetsDir=/assets -PassetIndex=<index>`（在不安装完整 Fabric API 时渲染中英文设置页；正式 JAR 内嵌对应版本的官方资源加载模块与所需的 API-base）
- 真实双后端代理切换：`tests/serverAcceptance`（Velocity `3.4.0-SNAPSHOT` + 两台 Fabric 专用服务端，覆盖 `A -> B -> A` 开关切换、踢出、取消与重连）

旧版 Forge 的兼容验证入口为 `tests/platforms/forge-legacy/production/run_prod_matrix.py`，依赖 `build/prod-forge-compat` 下的本地启动清单和模组文件；其 TCP 夹具使用预先捕获的数据包而非真实专用服务端或完整代理，仅代表受控范围内的协议测试。

### 1.3 验收汇总

1.3 版本的已记录验证覆盖如下：

- **18 目标构建与无窗口校验**：全部 18 个 Gradle 目标已在各自最低运行 Java（Forge 1.16.5 为 Java 8，1.18.2–1.20.1 为 Java 17，1.21.1–1.21.11 为 Java 21，26.1–26.3 为 Java 25）通过 `build check`，涵盖 Mixin 转换、行为检查以及产物元数据、字节码上限和测试隔离校验。
- **预加载模式与原地晋升**：共享 Java 8 原语（`AnvilRegionReader`、`PreloadMotionState`、飞行切换锁定的 `PlaceholderControls`）与各版本 `WorldPreloadPlatform` 适配层覆盖全部 18 个目标；世界 GPU 冒烟测试验证设置页渲染、创建与保存世界、预加载重进（提前转头、疾跑、跳跃与锁定飞行切换）、原地晋升及零回拉（其中 Forge 1.16.5 在 Java 8 终跑中于晋升前挂载了 81 个区块）。
- **多人联机与真实代理切换**：NeoForge 1.21.1 与 1.21.11 通过专用服务端及真实 Velocity 双后端 `A -> B -> A` 验证（包含 `loadNewWorld` 开关、踢出、取消、重连及占位期零移动包）；Fabric 1.20.1、1.21.1 与 1.21.11 通过专用服务端必测生命周期；26.3 三个加载器均通过集成服务端单 tick 单位置包回归。
- **第三方兼容与独立资源加载**：Fabric、NeoForge 与 Forge 共 32 组旧版兼容组合在最低 JVM 上全部通过且无 NLS 回退（包括 21 模组 Fabric 1.20.1 + BadOptimizations 保留保存画面，以及 Forge 1.20.1 确定性光标回调验证）；全部 6 个 Fabric 目标在不外装完整 Fabric API 时均能正常渲染中英文设置页。
- **范围说明**：测试未启用光影包；Dynamic FPS 组合在保持模组启用的前提下使用了隔离的后台帧率覆盖值；旧版 Forge 多人验证使用的是预捕获数据包 TCP 夹具而非完整代理。

### 1.3 渲染兼容复验

`SodiumWarmupTargets` 按职责分别探测管理器、构建上下文与缓存，不触发类初始化。预热成功只代表类目标就绪，可见地形、光照和截图另行核对。以下样本用于补充验证，不替代完整兼容矩阵。

以下 Sodium 样本通过了创建、保存和预加载重进，晋升后均未发生全量地形重载：

| Minecraft | Fabric | NeoForge |
|---|---|---|
| 26.1 与 26.1.1 | 0.8.9 | 0.8.9 |
| 26.1.2 | 0.9.4 | 0.9.2 |
| 26.2 | 0.9.4 | 0.9.1 |
| 26.3 | 0.9.4 | 0.9.4；另测 0.9.3 + Iris 1.12.3 |

- **渲染表现**：开图最初几帧可能短暂只见天空，随后呈现地形。测试未加载光影包；Forge 26.x 为无第三方模组的基线验证。
- **旧版 Forge**：1.16.5、1.18.2、1.19.2、1.20.1 的 Embeddium 与 Rubidium 均解析出全部三类预热目标。两款渲染器还分别通过了 1.16.5 搭配 Oculus + RoadRunner 以及 1.18.2 搭配 Oculus + Radium 的测试。运行 `run_prod_matrix.py cohort-mandatory` 前需先用 `build_probes.py` 重建探针，验证 4 区块视距下的预加载光照、地形可见性以及往返 96 格移动（测试 JVM 加 `-Dnls.probe.screenshots=true` 可输出截图）。
- **本地专服**：Fabric 1.20.1、1.21.1、1.21.11 与 NeoForge 1.21.1 搭配 Sodium 完成主世界 -> 下界 -> 主世界往返（Fabric 1.20.1 与 NeoForge 1.21.1 组合分别加载了 21 与 17 个含依赖在内的第三方 JAR）。此项仅验证同协议进服，不覆盖跨版本协议转换、回放与正版在线认证。
- **Forge 专服**：1.16.5 八模组组合（含 ViaForge）通过服务器列表入服，`joinServer` 开关两种状态均通过；1.18.2 使用 Embeddium + Oculus + Radium。两者均通过指令往返下界并完成重连（维度切换由服务端日志确认，未测自然传送门）。
- **移除 NLS 后仍可复现的故障**：Sodium 0.9.4 在 NeoForge 26.1.2.109 与 26.2.0.88 上均于 MixinExtras 转换阶段失败；NeoForge 21.11.45 + Sodium 0.8.14 在开启开发用 B3D 验证层时崩溃于 `ShaderChunkRenderer.begin`，关闭该验证层后与 NLS 一同通过创建、保存与重进。
- **OpenGL 诊断**：Forge 1.18.2 搭配 Embeddium 0.3.18、Oculus 1.6.4、Radium 0.7.10 时，无论是否安装 NLS，切维度均会记录 `glUnmapBuffer GL_INVALID_OPERATION`，但都能正常渲染地形并重连；Forge 1.19.2 搭配 Embeddium 也记录了同一错误（该版本未单独跑无 NLS 对照）。
- **二进制签名不匹配**：Sodium 0.8.9 调用四参数 `SectionRenderingContext` 构造方法，而 NeoForge 26.1.2.109 只提供三参数版本，该组合在区块网格构建阶段失败。

### 26.3 历史环境记录

1.2 基线测试曾使用 `-PsmokeJvmArgs=-XX:-TieredCompilation` 完成 26.3 GPU 与创建/保存/重进验证。在当时的 Windows / AMD RX 580 测试机上，HotSpot 默认分层编译会在带模组和原版对照运行中偶发原生崩溃（`0xC0000005`、`0xC0000374`、`0xC0000409`），调试定位为 C1 编译及运行时解析与 Minecraft SDL3 交互所致；关闭 C1 后连续 42 次运行均未复现。该参数仅用于特定测试环境排查，不是游戏运行要求。

早期 NeoForge 26.3 验证中，Iris `1.11.7` / Sodium `0.9.2` 在不装 NLS 时也会触发提取错误（Sodium `0.9.3` 则直接拒绝 Iris `1.11.7`）；Forge `66.1.9` 会因 `@OnlyIn` 入口拒绝加载 Cubes Without Borders `5.0.0+26.3`。以上上游兼容性问题未作绕过处理，也未列为兼容组合。
