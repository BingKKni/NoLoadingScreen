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
./gradlew build check
./gradlew -p platforms/fabric-1.20.1 build check
./gradlew -p platforms/forge-1.16.5 build check
```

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

配置包含八个布尔字段：

| 字段 | 默认值 | 范围 |
|---|---|---|
| `enabled` | `true` | 总开关 |
| `loadingOverlay` | `false` | 仅控制加载信息 |
| `loadWorld` | `true` | 单人进入世界 |
| `immersiveMode` | `false` | 单人分阶段加载，还需要 `loadWorld` |
| `loadNewDimension` | `true` | 单人切维度 |
| `saveWorld` | `true` | 单人保存时保留画面 |
| `joinServer` | `false` | 首次多人连接 |
| `loadNewWorld` | `true` | 多人切维度与切子服 |

1.2 配置缺失的字段沿用上述默认值。`/nls`、`/noloadingscreen`、`/noloadscreens` 与 Mod Menu／加载器 Mod 列表打开同一个双列设置页。信息浮层不会单独启用关闭的场景。

加载入口捕获全部八项设置，包括禁用的场景。启动、登录和占位失败回退沿用同一快照；就绪、取消与终止性错误释放快照。在单人世界资源准备阶段取消或断开时，会在服务端启动前中止后续开图流程，并安全释放已加载的 `WorldStem` 与存档锁；原版确认弹窗只释放占位世界，不会误取消后续加载。保存使用独立策略。Forge 1.16.5 使用私有重定位的 Java 8 MixinExtras 实现异常安全退出，避免保存失败后残留策略或世界引用。

`JoinClassTypes` 使用可重映射的类引用提供通用预热类型，版本专有类型进入 `EnvironmentWarmup`。这样既能适应旧版 Fabric 的重映射，也不会在旧游戏中请求尚不存在的类。

`PlaceholderRegistries` 准备私有原版注册表，用于合成首次加载视图。`OutgoingWorld` 和 `PlaceholderWorld.adopt` 在切换时保留旧世界的渲染器、权限、皮肤／披风及安全本地输入。`SavingWorldView` 在集成服务端同步保存期间保留画面。渲染准备在占位世界已绑定时执行，使原版渲染钩子与协作模组能访问有效世界。

首次多人连接的隐藏由玩家主动开启。占位世界重新创建，真实连接继续处理身份验证、配置、资源包提示、取消与错误。退出使用的占位监听器处于离线状态，不通过反射恢复 Fabric API 的私有网络槽位。

### 沉浸加载约束

目标准备顺序为：黑色占位 → 云 → 天体天空 → 出生群系天空色 → 远处区块 → 近处基础地形 → 装饰／实体／粒子。静态天空几何可能在客户端启动时已存在；第三阶段接入天空，不为此重建缓冲或插入计时动画。

阶段控制依靠区块负载接入、保留真实群系的近处空气壳、网格构建前提取装饰，以及按顺序回放数据包。恢复装饰只使受影响的局部区块段变脏。后续权威位置更新会重新划分待接入区块；已完成真实接入的地形予以保留，避免丢弃再加载。移动在真实落点和地形就绪前受控，必要协议确认保持原版语义。

阶段标签、帧数、装饰所在区块段计数或最终截图本身，均**不能**证明准备顺序正确或没有重复网格工作。验收需要观察实际准备／上传事件、内容接入时机和连接全生命周期的出站包。

`tests/meshMeasurement` 中的测试专用 JVMTI 观察器统计实际编译入口／返回及已核对的上传／安装位置，不重写渲染器类文件，不改变第三方字段。四次 Minecraft 1.21.1／Java 21.0.10 运行使用同一存档、视距 2、相同设置和最终相机位置：

| 渲染器 | 普通模式编译 | 沉浸模式编译 | 普通模式上传／安装 | 沉浸模式上传／安装 |
|---|---:|---:|---:|---:|
| 原版 | 127 | 146 | 120 | 131 |
| Sodium 0.6.13 | 19 | 20 | 36 | 38 |

测量区间内的编译均完成，取消与异常计数为零；每次运行另有区间外的方块编辑阳性对照。这组样本显示局部工作量**增加**，不能宣称优化或稳定开销百分比。总量未呈现接近翻倍的特征，但没有逐区块段身份数据，不能据此完全排除个别区块段的重复工作。原版计数为完成的区块层上传，Sodium 计数为上传后的非空区块段／渲染层顶点网格安装；两者都不是 GPU 栅栏完成计数。JVMTI 会扰动调度，普通模式开始激活时的临时相机位置也与沉浸模式不同，激活前的所有工作均保留计数。不能据此推断 FPS 或整个版本矩阵的性能。

### 调度与连续性

`LoadingWork` 按帧预算处理包队列与客户端任务，保留原版同步等待。`TransferHud`／`TitleAnimation` 延续聊天和标题；皮肤／披风适配在交接时保留本地外观。保留世界的输入及资源清理使用有作用域的绑定和异常安全退出。

## 3. 兼容与验证

兼容使用 `CompatibilityProbe`、`CompatibilityMixinPlugin` 和公开 `MethodHandle` 绑定。禁止运行时精确版本白名单、修改私有调度器或字段、篡改返回值，以及禁用任意一方功能。安全回退代表该兼容场景未通过，不能计作验收成功。

按 Fabric → NeoForge → Forge 调查并测试受支持版本。每个目标包含最新受支持版与下载量最高版及其依赖。以 Modrinth 单版本下载量为主；CurseForge 存在配对差异时单独取样。Forge 社区移植（Embeddium／Rubidium、Oculus、Radium／RoadRunner）与 Sodium／Iris／Lithium 上游保持独立身份。闭源且混淆的模组不进入兼容实现。

每次结果记录样本来源、查询日期、版本、发布时间、适用目标、单版／单文件下载量、依赖、SHA-256、JVM、正式产物身份、命令及断言。不要组合上游依赖互不兼容的样本。

GPU 验证入口：

- 现代目标：`verifyRepairGpu -PassetsDir=/assets -PassetIndex=<index>`。
- Fabric 1.21.11／1.21.1 和 NeoForge 1.21.1：`verifyWorldGpu`。
- Fabric 1.20.1 与 Forge 1.16.5–1.20.1：`verifyGpuSmoke`。
- 根目录 Fabric 冷启动：`verifyFirstJoinGpu -PassetsDir=/assets -PassetIndex=<index>`。
- 全部 Fabric 目标：`verifyResourceGpu -PassetsDir=/assets -PassetIndex=<index>`，在不安装完整 Fabric API 的条件下渲染中英文设置。正式 JAR 内嵌对应版本的官方资源加载模块，以及需要时使用的 API-base 依赖。
- Fabric 1.21.1 批量边界场景：`tests/run_edge_gpu.py`（空世界、慢数据到达、权威出生点迁移、沉浸进行中取消重进、服务端断开错误重进，以及资源准备阶段取消重进）。
- 真实双后端代理切换：`tests/serverAcceptance`（Velocity `3.4.0-SNAPSHOT` + 两台 Fabric 专用服务端，验证 `A -> B -> A` 开关切换、踢出、取消与重连）。

按目标要求提供已有资源目录与索引，GPU 测试使用隔离存档。保留的 Forge 生产环境入口为 `tests/platforms/forge-legacy/production/run_prod_matrix.py`，目前依赖 `build/prod-forge-compat` 中的本地启动清单与依赖。其 TCP 夹具交换预先捕获的数据包，并非真正的 Minecraft 专用服务端或完整后端代理，结果应标为有限范围的协议测试。

### 1.3 验收汇总

- **18 目标构建与无窗口矩阵**：全部 18 个 Gradle 目标已在各自最低运行环境（Forge 1.16.5 为 Java 8，1.18.2–1.20.1 为 Java 17，1.21.1–1.21.11 为 Java 21，26.1–26.3 为 Java 25）通过 `build check`，覆盖 Mixin 转换、行为检查以及产物元数据、字节码上限与测试隔离校验。
- **沉浸分阶段与边界生命周期**：共享 Java 8 分阶段队列通过 149 项回归断言；Fabric 1.21.1 批量边界 GPU 验收在 Java 21 上 6/6 全部通过（空世界、慢加载、出生点迁移、沉浸中取消重进、服务端失败重进、资源准备期取消重进，通道关闭 16/16 且零 NLS 回退）；Forge 1.16.5 通过原生 Java 8 GPU 冒烟（双列 8 项设置、7 阶段沉浸加载、保留画面保存与重进）及开发环境／SRG 正式产物的保存异常注入检查。
- **多人联机与真实代理切换**：NeoForge 1.21.1 与 1.21.11 通过专用服务端及真实 Velocity 双后端 `A -> B -> A` 切换验证（含 `loadNewWorld` 开／关、踢出、取消、重连及占位期零移动包）；Fabric 1.20.1、1.21.1 与 1.21.11 通过专用服务端必测场景；26.3 三个加载器均通过集成服务端单 tick 单位置包回归。
- **第三方兼容与独立资源加载**：Fabric、NeoForge 与 Forge 共 32 组旧版兼容组合在最低 JVM 上全部通过且无 NLS 回退（含 21 模组 Fabric 1.20.1 + BadOptimizations 保留保存画面，以及 Forge 1.20.1 确定性光标回调验证）；全部 6 个 Fabric 目标在不外装完整 Fabric API 时均正确渲染中英文设置页。
- **已记录的范围说明**：未启用光影包渲染验证；Dynamic FPS 组合在保持模组启用的前提下使用了隔离的后台帧率配置；旧版 Forge 多人验证使用预捕获数据包 TCP 夹具而非完整代理。

### 26.3 历史环境记录

1.2 基线使用 `-PsmokeJvmArgs=-XX:-TieredCompilation` 完成 26.3 GPU 与创建／保存／重进验证。在当时的 Windows／AMD RX 580 环境中，默认 HotSpot 分层编译会在带模组和对照运行中偶发原生退出（`0xC0000005`、`0xC0000374`、`0xC0000409`）。调试捕获指向 C1／运行时解析与 Minecraft SDL3 的交互；关闭 C1 后连续 42 次运行未出现这些退出。该可选测试参数不是游戏默认要求，也不能证明 1.3 新场景已通过。

此前 NeoForge 26.3 检查中，Iris `1.11.7`／Sodium `0.9.2` 在不加载 NLS 时也出现提取错误，而 Sodium `0.9.3` 拒绝该 Iris 版本。Forge Cubes Without Borders `5.0.0+26.3` 被 Forge `66.1.9` 因 `@OnlyIn` 入口拒绝。保留了上游检查，这些组合没有被认定为兼容。
