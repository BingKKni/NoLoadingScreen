# NoLoadingScreen 技术细节

[English](TECHNICAL_DETAILS.md) | **简体中文**

## 1. 目标与工具链

1.3 配置了 **18 个构建目标**，覆盖 **24 个游戏／加载器组合**。每个目标生成正式 JAR 与源码 JAR。`26.1.x` 产物无需重编译即可用于 `26.1`、`26.1.1` 与 `26.1.2`。旧版 Fabric 产物声明精确 Minecraft 版本，避免波浪号范围将不兼容的后续补丁版本一并放行。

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

正式文件名以 `NoLoadingScreen-1.3-` 开头。1.21.11 及以下游戏版本需要映射，26.1 起本体不再混淆。旧版 Fabric 产物使用 Intermediary；旧版 Forge 使用 SRG 与 Mixin refmap。Forge 1.16.5 的编译器和客户端均使用原生 Java 8，字节码版本为 52；Java 17／21／25 目标的字节码上限分别为 61／65／69。

使用 **JDK 25 启动 Gradle**，并安装各目标最低 JDK，供工具链发现。CI 分别安装运行 JDK 与 Gradle JDK。以高版本 Java 启动 Gradle不代表最低运行 Java 验收通过。

```bash
./gradlew buildAll       # 编译全部 18 个正式目标，汇总至 build/dist
./gradlew build check
./gradlew -p platforms/fabric-1.20.1 build check
./gradlew -p platforms/forge-1.16.5 build check
```

每个正式打包任务还会将最终 JAR 复制至仓库根目录的 `build/dist/`，保留原有 `build/libs/` 输出；仅收集可直接安装的正式包，不包含源码、开发或测试包。`buildAll` 编译全部目标但不运行测试，单独执行 `build` 仍只构建所选目标。其他版本的既有文件会保留，根目录 `clean` 会清空汇总目录。

`check` 包含加载器对应的客户端转换／行为检查及产物元数据、隔离校验。现代 Java 25 目标使用 `verifyModernArtifact`，旧版目标使用 `verifyReleaseArtifact`。这些检查不能替代 GPU 或真实服务器场景。

验证同一个系列产物时，使用绝对 `-PverificationJar` 路径，并核对每次运行前后的 SHA-256：

```bash
./gradlew -p platforms/fabric-26.1 check -PtestMinecraftVersion=26.1.1 -PverificationJar=/absolute/path/NoLoadingScreen-1.3-Fabric-26.1.x.jar
```

Forge 26.3 编译基线为 `66.0.0`，NeoForge 26.3 为 `26.3.0.76`。CI 还通过 `-PtestForgeVersion` 或 `-PtestNeoForgeVersion`，在 Forge `66.1.9` 与 NeoForge `26.3.0.118` 上验证未修改的基线产物。

## 2. 结构与加载行为

生产源码保留在 `src/main` 与 `platforms/` 覆盖层中。游戏／加载器差异应进入 `core/platform/` 和对应 Mixin 宿主。`minecraft-1.21.1` 供 Fabric 与 NeoForge 复用原版适配；`minecraft-1.20.1` 服务 Fabric／Forge，并作为 Forge 1.19.2／1.18.2 的回退层。Forge 1.16.5 使用兼容 Java 8 的宿主，不将现代源码全局降级。

所有纳入版本管理的测试源码、夹具、Mixin、资源、启动器与验证脚本统一放在 `tests/`，保留共享层和版本／加载器分层。Gradle 验证脚本位于 `tests/gradle`，专用服务端夹具位于 `tests/serverAcceptance`。生成类、第三方 JAR、日志及隔离存档放在 `build/` 或依赖缓存中，不进入正式产物。

### 场景选择

配置包含九项功能开关与六项分场景加载信息浮层开关：

| 字段 | 默认值 | 范围 |
|---|---|---|
| `enabled` | `true` | 总开关 |
| `loadWorld` | `true` | 单人进入已有世界（兼容 `enterWorld` 别名） |
| `createWorld` | `true` | 单人创建新世界 |
| `preloadMode` | `true` | 单人世界预加载（旧存档读盘预取与提前移动；新建世界服务端首区块流式预览与仅环顾），需要开启 `loadWorld` 或 `createWorld`（兼容旧 `immersiveMode` 键） |
| `loadNewDimension` | `true` | 单人加载新维度/世界 |
| `saveWorld` | `true` | 单人保存时保留画面 |
| `joinServer` | `false` | 首次多人连接 |
| `loadNewWorld` | `true` | 多人切维度与切子服 |
| `overlayEnterWorld` / `overlayCreateWorld` / `overlayJoinServer` | `true` | 单人进入/创建世界、多人首次进入世界的原版信息浮层 |
| `overlayLoadNewDimension` / `overlaySaveWorld` / `overlayLoadNewWorld` | `false` | 单人切维度/世界、单人保存、多人加载新世界的原版信息浮层 |

旧版配置文件中的 `loadingOverlay: true` 会在未定义新浮层字段时自动迁移为全部 6 项开启；`loadWorld: false` 且缺失 `createWorld` 时同步迁移为 `createWorld: false`。设置页分为主菜单与两个二级页面（「加载世界」与「加载信息浮层」，底部均提供「返回」按钮）；当某场景对应的功能被关闭时，浮层二级页内对应按钮会锁定不可点击并显示恒为开，同时保留原有持久化偏好，待功能重新开启后自动恢复。`/nls`、`/noloadingscreen`、`/noloadscreens` 在全版本/加载器均受 `ChatScreen.keyPressed` 保护不被关闭，并通过本地 Brigadier 节点在客户端聊天补全中合并去重，支持 Tab 补全且不污染服务端命令树。

加载入口捕获全部八项设置，包括禁用的场景。启动、登录和占位失败回退沿用同一快照；就绪、取消与终止性错误释放快照。在单人世界资源准备阶段取消或断开时，会在服务端启动前中止后续开图流程，并安全释放已加载的 `WorldStem` 与存档锁；原版确认弹窗只释放占位世界，不会误取消后续加载。保存使用独立策略。Forge 1.16.5 使用私有重定位的 Java 8 MixinExtras 实现异常安全退出，避免保存失败后残留策略或世界引用。

`JoinClassTypes` 使用可重映射的类引用提供通用预热类型，版本专有类型进入 `EnvironmentWarmup`。这样既能适应旧版 Fabric 的重映射，也不会在旧游戏中请求尚不存在的类。

`PlaceholderRegistries` 准备私有原版注册表，用于合成首次加载视图。`OutgoingWorld` 和 `PlaceholderWorld.adopt` 在切换时保留旧世界的渲染器、权限、皮肤／披风及安全本地输入。`SavingWorldView` 在集成服务端同步保存期间保留画面。渲染准备在占位世界已绑定时执行，使原版渲染钩子与协作模组能访问有效世界。

首次多人连接的隐藏由玩家主动开启。占位世界重新创建，真实连接继续处理身份验证、配置、资源包提示、取消与错误。退出使用的占位监听器处于离线状态，不通过反射恢复 Fabric API 的私有网络槽位。

### 预加载模式与原地晋升

全部 18 个目标（`26.3` 下放至 `1.16.5` Forge）已将原有的分阶段加载流程升级为三段式流水线预加载与世界原地晋升架构：

1. **只读 Anvil 预取与后台解码**：`WorldPreload.begin` 解析玩家存档标签（`Pos`、`Rotation`、`Dimension`、`playerGameType`、`abilities.mayfly`/`abilities.flying` 与移动权限），通过 `AnvilRegionReader` 按出生点向外螺旋序只读预取 `.mca`/`.mcc` 压缩载荷（用毕立即关闭 `FileChannel`）。待维度配置与注册表就绪后，后台线程在 `WorldPreloadPlatform` 完成区块段、高度图与光照解包并预构区块数据包，主线程在 `WorldPreload.pump` 中按每帧预算限量挂载并批量刷新光照。
2. **飞行权限与姿态锁定**：是否允许飞行严格读取存档 NBT 中的 `abilities.mayfly`（仅当缺失时才按旁观者模式兜底，不直接推断创造模式可飞），并读取 `abilities.flying` 保留浮空状态；加载期间通过 `PlaceholderControls.setFlightToggleLocked(true)` 锁定飞行姿态切换（屏蔽双击空格起飞／落水或取消飞行）；出生区块挂载后按原版速度允许提前行走、疾跑、潜行与跳跃并限制在已挂载区块内（骑乘、睡眠或生命值 `<= 0` 时退回仅允许转头）。
3. **原地晋升与无缝动作交接**：当本地服务器发来登录包并校验元数据一致后，`WorldPreload.tryBeginPromotion` 原地分离预加载的 `ClientLevel` / `ClientWorld`（`PromotableClientLevel` / `PromotableClientWorld`），不重建渲染引擎或已编译区块网格。`PlayerListMixin` 在登录包发出前调用 `WorldPreload.applyServerSync`，将预加载期间的坐标、视角、疾跑、潜行、着地与速度同步至集成服务端 `ServerPlayer`（受 `MAX_PRELOAD_TRAVEL_DIST` 与世界边界约束）；客户端登录及初始传送／属性包到达时，除非检测到第三方模组在入服时主动传送了玩家，否则不回拉坐标与视角并保留疾跑与速度，同时正常应用服务端属性与药水效果。
4. **新建世界首区块流式预览**：当单人创建新世界且开启 `createWorld` 与 `preloadMode` 时，服务端 `setInitialSpawn` 与 `prepareLevels` 保持原版及第三方模组完整生命周期不变。`MinecraftServerMixin` 与 `NewWorldPreview` 仅在服务端线程观察出生点与已达到 `FULL` 状态的周边区块（上限半径 3），将其序列化为不可变 `DecodedChunk` 快照推入 `WorldPreload.readyQueue`；客户端惰性安装可晋升场景并锁定为**仅允许转头环顾**（`movementAllowed = false`，不向服务端回写位移），待建图完成发来登录包后原地晋升并自然同步游戏规则、时间、天气、奖励箱及模组初始事件。

1.18.2–1.20.1 合成场景在挂载前初始化区块缓存中心，并使用占位时钟插值第一人称手部动画。鼠标按键、滚轮和移动回调在执行时绑定占位场景，在 `finally` 中释放，兼顾同步进入世界时的嵌套回调。保留场景的挖掘通过离线连接复用原版游戏模式接口；本地方块变更是临时操作，不会写回存档。旧版 Forge 图标使用根目录文件名，以兼容模组列表的资源接口。

加载菜单的拦截持续到加速加载流程结束，而非仅持续到占位世界释放。Esc 和直接打开原版暂停界面的请求在晋升期间仍受保护，就绪后恢复原版菜单。单人加载菜单只提供继续，避免原版保存退出路径打断尚未完成的加载。

保留场景挖掘通过离线连接调用原版控制器，版本适配层处理交互距离与完整命中上下文。操作范围内的碎屑进入独立推进和渲染的本地粒子组，并保留原版声音分发。Forge 1.19.2–1.20.1 通过公开浮层事件绘制加载 HUD；晋升期间保持有效视距，服务端认领登录快照后仍在既有 64 格预加载限距内保留客户端后续移动。

手动诊断通过 JVM 参数 `-Dnls.debug=true` 启用。`latest.log` 中的 `[nls-debug]` 行记录晋升视距／位置判定、浮层显示状态，以及每次保存的渲染、手臂、输入、挖掘、声音和粒子计数汇总。钩子只观察原版路径，不改写第三方可见性判定。收集完整加载／保存周期后移除该参数即可关闭。

本轮交接状态：18 个目标均编译通过，最终诊断钩子仍待手动运行验证。优先测试 Forge 1.20.1（47.3.0）和 Forge 26.1（62.0.9），随后回归 26.1.1／26.1.2。报告中的第一人称手模消失仍未确认；未完成预加载时退出导致后续世界持续空白的问题明确暂缓，菜单拦截不代表其根因已修复。GPU 探针保留为可选入口，并已按用户要求停止运行。

### 调度与连续性

`LoadingWork` 按帧预算处理包队列与客户端任务，保留原版同步等待。`TransferHud`／`TitleAnimation` 延续聊天和标题；皮肤／披风适配在交接时保留本地外观。保留世界的输入及资源清理使用有作用域的绑定和异常安全退出。

## 3. 兼容与验证

兼容使用 `CompatibilityProbe`、`CompatibilityMixinPlugin` 和公开 `MethodHandle` 绑定。禁止运行时精确版本白名单、修改私有调度器或字段、篡改返回值，以及禁用任意一方功能。安全回退代表该兼容场景未通过，不能计作验收成功。

回放模组兼容通过 `ReplayCompatibility` 与 `ReplayProbe` 动态探测 **ReplayMod**（含 `reforgedplay` / `reforgedplaymod`）的 `ReplayModReplay.instance.getReplayHandler()` 与 **Flashback** 的 `isInReplay()` / `getReplayServer()`：检测到回放播放、时间轴拖动或视频导出时，NLS 全面退让（含暂停界面、视角控制、占位场景、保存保留及 `LoadingWork.PACKETS` 每帧包限流），确保快进 Seek 不被限流；录制阶段严格要求预览区块挂载在离线 `PlaceholderConnection` 上，并在安装 Flashback 时交接至由权威数据包填充的新世界，不干扰录像收尾保存。

按 Fabric → NeoForge → Forge 调查并测试受支持版本。每个目标包含最新受支持版与下载量最高版及其依赖。以 Modrinth 单版本下载量为主；CurseForge 存在配对差异时单独取样。Forge 社区移植（Embeddium／Rubidium、Oculus、Radium／RoadRunner）与 Sodium／Iris／Lithium 上游保持独立身份。闭源且混淆的模组不进入兼容实现。

每次结果记录样本来源、查询日期、版本、发布时间、适用目标、单版／单文件下载量、依赖、SHA-256、JVM、正式产物身份、命令及断言。不要组合上游依赖互不兼容的样本。

GPU 验证入口：

- 现代目标：`verifyRepairGpu -PassetsDir=/assets -PassetIndex=<index>`。
- Fabric 1.21.11／1.21.1 和 NeoForge 1.21.1：`verifyWorldGpu`。
- Fabric 1.20.1 与 Forge 1.16.5–1.20.1：`verifyGpuSmoke`。
- 根目录 Fabric 冷启动：`verifyFirstJoinGpu -PassetsDir=/assets -PassetIndex=<index>`。
- 全部 Fabric 目标：`verifyResourceGpu -PassetsDir=/assets -PassetIndex=<index>`，在不安装完整 Fabric API 的条件下渲染中英文设置。正式 JAR 内嵌对应版本的官方资源加载模块，以及需要时使用的 API-base 依赖。
- 真实双后端代理切换：`tests/serverAcceptance`（Velocity `3.4.0-SNAPSHOT` + 两台 Fabric 专用服务端，验证 `A -> B -> A` 开关切换、踢出、取消与重连）。

按目标要求提供已有资源目录与索引，GPU 测试使用隔离存档。保留的 Forge 生产环境入口为 `tests/platforms/forge-legacy/production/run_prod_matrix.py`，目前依赖 `build/prod-forge-compat` 中的本地启动清单与依赖。其 TCP 夹具交换预先捕获的数据包，并非真正的 Minecraft 专用服务端或完整后端代理，结果应标为有限范围的协议测试。

### 1.3 验收汇总

本次预加载模式扩展已取得 18/18 构建检查和 18/18 世界 GPU 冒烟结果（沿用上一轮并行测试的 17 项 GPU 结果，重新构建并补跑 Forge 1.16.5）。Java 8 冒烟额外要求晋升前确实挂载存档地形并发生移动。Forge 1.16.5 在启动清理前释放临时占位绑定，并将区块缓存中心设为存档位置；最终运行在晋升前挂载了 81 个区块。下述多人、第三方兼容与独立资源加载结果为既有记录，本次续跑未重新执行。

- **18 目标构建与无窗口矩阵**：全部 18 个 Gradle 目标已在各自最低运行环境（Forge 1.16.5 为 Java 8，1.18.2–1.20.1 为 Java 17，1.21.1–1.21.11 为 Java 21，26.1–26.3 为 Java 25）通过 `build check`，覆盖 Mixin 转换、行为检查以及产物元数据、字节码上限与测试隔离校验。
- **预加载模式与原地晋升**：共享 Java 8 原语（`AnvilRegionReader`、`PreloadMotionState`、飞行切换锁定的 `PlaceholderControls`）与各版本 `WorldPreloadPlatform` 适配层覆盖全部目标；GPU 冒烟测试验证设置页渲染、建图保存、预加载重进（含提前转头／疾跑／跳跃与双击空格锁态）、原地晋升以及零回拉与零 NLS 回退。
- **多人联机与真实代理切换**：NeoForge 1.21.1 与 1.21.11 通过专用服务端及真实 Velocity 双后端 `A -> B -> A` 切换验证（含 `loadNewWorld` 开／关、踢出、取消、重连及占位期零移动包）；Fabric 1.20.1、1.21.1 与 1.21.11 通过专用服务端必测场景；26.3 三个加载器均通过集成服务端单 tick 单位置包回归。
- **第三方兼容与独立资源加载**：Fabric、NeoForge 与 Forge 共 32 组旧版兼容组合在最低 JVM 上全部通过且无 NLS 回退（含 21 模组 Fabric 1.20.1 + BadOptimizations 保留保存画面，以及 Forge 1.20.1 确定性光标回调验证）；全部 6 个 Fabric 目标在不外装完整 Fabric API 时均正确渲染中英文设置页。
- **已记录的范围说明**：未启用光影包渲染验证；Dynamic FPS 组合在保持模组启用的前提下使用了隔离的后台帧率配置；旧版 Forge 多人验证使用预捕获数据包 TCP 夹具而非完整代理。

### 1.3 渲染兼容复验

`SodiumWarmupTargets` 分别探测管理器、构建上下文和缓存，不触发类初始化。预热成功不能证明地形可见，需另查已渲染区段、光照与截图。以下样本不替代历史矩阵，也不保证所有搭配均兼容。

以下 Sodium 样本通过了创建、保存和预加载重开，晋升后均无全量地形重载：

| Minecraft | Fabric | NeoForge |
|---|---|---|
| 26.1 与 26.1.1 | 0.8.9 | 0.8.9 |
| 26.1.2 | 0.9.4 | 0.9.2 |
| 26.2 | 0.9.4 | 0.9.1 |
| 26.3 | 0.9.4 | 0.9.4；另测 0.9.3 + Iris 1.12.3 |

- **渲染**：部分早期画面只有天空，随后可见地形。未启用光影包。Forge 26.x 仅测无第三方模组的基线。
- **旧版 Forge**：1.16.5、1.18.2、1.19.2、1.20.1 的 Embeddium 与 Rubidium 均成功预热三类目标。两款渲染器还分别通过了 1.16.5 的 Oculus + RoadRunner 组合及 1.18.2 的 Oculus + Radium 组合。先用 `build_probes.py` 重建探针，再运行 `run_prod_matrix.py cohort-mandatory`。探针检查预加载光照、地形可见性，以及在 4 区块视距下前进 96 格再折返。测试 JVM 可加 `-Dnls.probe.screenshots=true` 截图。并发测试记录的帧间隔不作为帧率基准。
- **本地专服**：Fabric 1.20.1、1.21.1、1.21.11 及 NeoForge 1.21.1 搭配 Sodium 完成主世界 → 下界 → 主世界往返。Fabric 1.20.1 与 NeoForge 1.21.1 的整组测试分别加载 21 和 17 个第三方 JAR（含依赖）。仅验证同协议进服，不涵盖协议转换、回放与在线认证。
- **Forge 专服**：1.16.5 的八模组组合（含 ViaForge）通过服务器列表连接，`joinServer` 开关两种状态均通过；1.18.2 使用 Embeddium + Oculus + Radium。两版均通过命令往返下界并完成重连。部分下界截图视野受遮挡，维度变化经服务端日志确认。未测试自然传送门。
- **移除 NLS 后仍可复现的故障**：Sodium 0.9.4 在 NeoForge 26.1.2.109、26.2.0.88 上均在 MixinExtras 转换时失败。NeoForge 21.11.45 + Sodium 0.8.14 开启开发用 B3D 验证层时在 `ShaderChunkRenderer.begin` 崩溃；关闭该验证层后，后者与 NLS 一同通过创建、保存和重开。
- **OpenGL 诊断**：Forge 1.18.2 搭配 Embeddium 0.3.18、Oculus 1.6.4、Radium 0.7.10，安装和移除 NLS 后切维度均记录 `glUnmapBuffer GL_INVALID_OPERATION`，两组均能显示地形并重连。Forge 1.19.2 搭配 Embeddium 也出现同类错误，该版本未做对应的无 NLS 对照。
- **二进制不匹配**：Sodium 0.8.9 调用 `SectionRenderingContext` 四参数构造方法，NeoForge 26.1.2.109 仅提供三参数版本。该搭配在构建区块网格时失败。

### 26.3 历史环境记录

1.2 基线使用 `-PsmokeJvmArgs=-XX:-TieredCompilation` 完成 26.3 GPU 与创建／保存／重进验证。在当时的 Windows／AMD RX 580 环境中，默认 HotSpot 分层编译会在带模组和对照运行中偶发原生退出（`0xC0000005`、`0xC0000374`、`0xC0000409`）。调试捕获指向 C1／运行时解析与 Minecraft SDL3 的交互；关闭 C1 后连续 42 次运行未出现这些退出。该可选测试参数不是游戏默认要求，也不能证明 1.3 新场景已通过。

此前 NeoForge 26.3 检查中，Iris `1.11.7`／Sodium `0.9.2` 在不加载 NLS 时也出现提取错误，而 Sodium `0.9.3` 拒绝该 Iris 版本。Forge Cubes Without Borders `5.0.0+26.3` 被 Forge `66.1.9` 因 `@OnlyIn` 入口拒绝。保留了上游检查，这些组合没有被认定为兼容。
