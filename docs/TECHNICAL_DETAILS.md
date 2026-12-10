# NoLoadingScreen Technical Details

**English** | [简体中文](TECHNICAL_DETAILS.zh-CN.md)

## 1. Targets and toolchains

Version 1.3 defines **18 build targets** covering **24 game/loader combinations**. Each target produces a playable JAR and a sources JAR. The `26.1.x` artifact covers `26.1`, `26.1.1`, and `26.1.2` without rebuilding. Legacy Fabric artifacts declare their exact Minecraft version; a tilde range would also admit incompatible later patch releases.

| Minecraft | Loader | Minimum runtime Java | Gradle project | Release filename suffix |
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

Prefix release filenames with `NoLoadingScreen-1.3-`. Minecraft 1.21.11 and earlier require mappings; Minecraft 26.1 onward ships unobfuscated. Fabric legacy artifacts use Intermediary; Forge legacy artifacts use SRG and Mixin refmaps. The Forge 1.16.5 compiler and client run on native Java 8, with classfile version 52. Java 17/21/25 targets have maximum classfile versions 61/65/69.

Launch Gradle with **JDK 25** and install each target's minimum JDK for toolchain discovery. CI installs the runtime JDK separately from the Gradle JDK. A higher Java version running Gradle is not evidence of minimum-runtime acceptance.

```bash
./gradlew build check
./gradlew -p platforms/fabric-1.20.1 build check
./gradlew -p platforms/forge-1.16.5 build check
```

`check` runs loader-specific client transformation/behavior checks and release metadata/isolation validation. Modern Java 25 targets use `verifyModernArtifact`; legacy targets use `verifyReleaseArtifact`. These checks do not replace GPU or real-server scenarios.

For an unchanged family artifact, pass an absolute `-PverificationJar` path and verify its SHA-256 before and after each runtime:

```bash
./gradlew -p platforms/fabric-26.1 check -PtestMinecraftVersion=26.1.1 -PverificationJar=/absolute/path/NoLoadingScreen-1.3-Fabric-26.1.x.jar
```

Forge 26.3 compiles against `66.0.0`; NeoForge 26.3 against `26.3.0.76`. CI also runs the unchanged baseline artifacts on Forge `66.1.9` and NeoForge `26.3.0.118`, using `-PtestForgeVersion` or `-PtestNeoForgeVersion` respectively.

## 2. Layout and loading behavior

Production sources remain in `src/main` and layered `platforms/` overlays. Game/loader adaptation belongs in `core/platform/` and the corresponding Mixin hosts. `minecraft-1.21.1` shares vanilla adapters between Fabric and NeoForge; `minecraft-1.20.1` serves Fabric/Forge and the Forge 1.19.2/1.18.2 overlays. Forge 1.16.5 retains Java 8-compatible hosts without lowering modern source syntax globally.

All tracked test sources, fixtures, Mixins, resources, launchers, and verification scripts belong under `tests/`, preserving shared and version/loader layers. Gradle verification scripts live in `tests/gradle`; dedicated-server fixtures live in `tests/serverAcceptance`. Generated classes, downloaded third-party JARs, logs, and isolated saves belong under `build/` or dependency caches. They must not enter release artifacts.

### Scene selection

The configuration contains eight booleans:

| Field | Default | Scope |
|---|---|---|
| `enabled` | `true` | Master switch |
| `loadingOverlay` | `false` | Loading status only |
| `loadWorld` | `true` | Singleplayer entry |
| `immersiveMode` | `false` | Singleplayer staged arrival; also requires `loadWorld` |
| `loadNewDimension` | `true` | Singleplayer dimension changes |
| `saveWorld` | `true` | Singleplayer save retention |
| `joinServer` | `false` | Initial multiplayer connection |
| `loadNewWorld` | `true` | Multiplayer dimensions and backend transfers |

Missing fields in 1.2 configurations retain these defaults. `/nls`, `/noloadingscreen`, and `/noloadscreens` open the same two-column settings page as Mod Menu or the loader's Mods screen. Overlay state cannot enable a disabled scenario.

Loading entry captures all eight settings, including disabled entries. Boot, login, and placeholder fallback retain that snapshot; readiness, cancellation, and terminal failures release it. Cancelling or disconnecting during singleplayer resource preparation aborts the world-open continuation before server startup and closes the loaded `WorldStem` and world storage lock cleanly; confirmation dialogs release the placeholder without cancelling continuation. Saving captures a separate policy. Forge 1.16.5 uses exception-safe teardown with a privately relocated Java 8 MixinExtras runtime, so a failed save cannot leave stale policy or retained references.

`JoinClassTypes` supplies remappable class literals for common warmup definitions; version-specific types belong in `EnvironmentWarmup`. This keeps legacy Fabric names valid after remapping and avoids requesting newer classes on older games.

`PlaceholderRegistries` prepares private vanilla registries for a synthetic initial view. `OutgoingWorld` and `PlaceholderWorld.adopt` preserve the departing world's renderer, permissions, skin/cape, and safe local input during transfers. `SavingWorldView` retains that view during the integrated server's synchronous save wait. Renderer preparation runs while the placeholder is bound, so vanilla render hooks and cooperating mods see a valid world.

Initial multiplayer hiding is opt-in. The placeholder is fresh, while the real connection keeps authentication, configuration, resource-pack prompts, cancellation, and failure handling. Retired placeholder listeners are offline; no Fabric API private networking slot is restored by reflection.

### Immersive loading contract

The intended preparation order is black placeholder → clouds → celestial sky → spawn-biome sky color → far chunks → near terrain → decorations/entities/particles. Static sky geometry may already exist from client startup; stage 3 binds the sky without rebuilding those buffers or inserting a timed animation.

Chunk payload admission, near air shells retaining real biomes, pre-compilation decoration extraction, and ordered packet replay implement the stages. Restoring decorations dirties only affected local sections. Late authoritative positions reclassify pending chunks; already-admitted real terrain is retained instead of being discarded and rebuilt. Movement remains gated until the actual spawn and terrain are ready; protocol control acknowledgements keep vanilla semantics.

Stage labels, frame counts, dirty-section counts, or a successful final screenshot alone do **not** prove ordering or absence of duplicate mesh work. Acceptance must observe preparation/upload events, attachment timing, and outgoing packets throughout the connection lifetime.

The test-only JVMTI observer in `tests/meshMeasurement` counts actual compiler entry/return and reviewed upload/installation points without rewriting renderer classfiles or changing third-party fields. Four Minecraft 1.21.1 / Java 21.0.10 runs used the same saved world, view distance 2, settings, and final camera:

| Renderer | Normal compiles | Immersive compiles | Normal uploads/installations | Immersive uploads/installations |
|---|---:|---:|---:|---:|
| Vanilla | 127 | 146 | 120 | 131 |
| Sodium 0.6.13 | 19 | 20 | 36 | 38 |

All measured compiles completed; cancellation and exception counts were zero. Each run passed a separate block-edit positive control. This sample shows **increased** local work, not an optimization or a stable overhead percentage. It did not show an approximately doubled aggregate workload, but lacks per-section identities and cannot categorically rule out duplicate work for individual sections. Vanilla counts completed section-layer uploads; Sodium counts post-upload nonempty section/pass vertex installations. Neither counts GPU-fence completion. JVMTI perturbs scheduling, and the normal mode's provisional activation camera differed from immersive mode; all preactivation work remained counted. No FPS or broader-matrix conclusion follows.

### Scheduling and continuity

`LoadingWork` applies frame-aware budgets to packet and client-task drains and retains vanilla synchronous waits. `TransferHud`/`TitleAnimation` preserve chat and title continuity; skin/cape adapters carry local appearance across handoff. Retained-world input and cleanup use scoped bindings and exception-safe teardown.

## 3. Compatibility and verification

Compatibility uses `CompatibilityProbe`, `CompatibilityMixinPlugin`, and public `MethodHandle` bindings. No exact-version runtime allowlists, private scheduler changes, private-field mutation, return-value replacement, or feature disabling are permitted. Safe fallback is a failure of that compatibility scenario, not a successful acceptance result.

Survey and test supported releases in Fabric → NeoForge → Forge order. Samples include the latest supported version and the most-downloaded version for each target, with required dependencies. Modrinth per-version download counts are the primary measure; conflicting CurseForge pairings are separate samples. Forge community ports (Embeddium/Rubidium, Oculus, Radium/RoadRunner) remain distinct from upstream Sodium/Iris/Lithium identities. Closed-source obfuscated mods are excluded from compatibility implementation.

Keep sample source, query date, version, release date, target, per-version/file downloads, dependencies, SHA-256, JVM, release-artifact identity, command, and assertions with each result. Do not combine incompatible upstream dependency generations.

GPU entry points:

- Modern targets: `verifyRepairGpu -PassetsDir=/assets -PassetIndex=<index>`.
- Fabric 1.21.11 / 1.21.1 and NeoForge 1.21.1: `verifyWorldGpu`.
- Fabric 1.20.1 and Forge 1.16.5–1.20.1: `verifyGpuSmoke`.
- Root Fabric cold entry: `verifyFirstJoinGpu -PassetsDir=/assets -PassetIndex=<index>`.
- Every Fabric target: `verifyResourceGpu -PassetsDir=/assets -PassetIndex=<index>` renders both settings languages without the full Fabric API bundle. Release JARs embed the target's official resource-loader module and its API-base dependency where needed.
- Batched Fabric 1.21.1 edge lifecycle: `tests/run_edge_gpu.py` (void world, slow incoming data, authoritative spawn shift, active-immersive cancel + reopen, server failure + reopen, and resource-preparation cancel + reopen).
- Real dual-backend proxy transfer lifecycle: `tests/serverAcceptance` (Velocity `3.4.0-SNAPSHOT` + two dedicated Fabric Minecraft servers for `A -> B -> A` toggles, kick, cancel, and reconnect).

Use the target's existing assets arguments where required. GPU checks use isolated saves. The retained Forge production runner is `tests/platforms/forge-legacy/production/run_prod_matrix.py`; it currently requires local launch manifests and dependencies in `build/prod-forge-compat`. Its captured-packet TCP fixture is not a dedicated Minecraft server or a full backend proxy, so its results must be described as scoped protocol tests.

### 1.3 acceptance summary

- **Full 18-target build & headless matrix**: all 18 Gradle targets pass `build check` on their respective minimum runtimes (Java 8 for Forge 1.16.5, Java 17 for 1.18.2–1.20.1, Java 21 for 1.21.1–1.21.11, Java 25 for 26.1–26.3), including Mixin transformation, behavior checks, and release metadata/bytecode/isolation verification.
- **Immersive staging & edge lifecycles**: the shared Java 8 queue passes 149 regression assertions; Fabric 1.21.1 batched GPU edge acceptance passes all 6 scenarios (`void`, `slow`, `spawn-shift`, `cancel-active`, `failure-reentry`, and `cancel-preparing`) on Java 21 with 16/16 channel closures and zero NLS fallbacks; Forge 1.16.5 passes native Java 8 GPU smoke (2-column 8-toggle settings, 7-stage immersive arrival, retained saving, and reentry) plus exceptional save-cleanup fault injection in development and SRG production artifacts.
- **Multiplayer & proxy transfers**: NeoForge 1.21.1 and 1.21.11 pass dedicated-server and real Velocity dual-backend `A -> B -> A` transfer suites (with `loadNewWorld` on/off, kick, cancellation, reconnect, and zero placeholder-phase movement packets); Fabric 1.20.1, 1.21.1, and 1.21.11 pass dedicated-server mandatory lifecycles; all three 26.3 loaders pass integrated-server single-movement-per-tick regression.
- **Compatibility & resources**: all 32 legacy third-party compatibility cohorts across Fabric, NeoForge, and Forge pass on their minimum JVMs without NLS fallback (including BadOptimizations retained saving on a 21-mod Fabric 1.20.1 stack and deterministic cursor-callback verification on Forge 1.20.1); all six Fabric targets pass standalone English/Chinese settings GPU rendering without an external Fabric API bundle.
- **Recorded scope boundaries**: shaderpack rendering correctness was not exercised (no shaderpack selected), Dynamic FPS compatibility runs kept the mod enabled with an isolated background FPS override, and Forge legacy multiplayer checks use a captured-packet TCP fixture rather than a full proxy.

### Historical 26.3 environment findings

The 1.2 baseline completed 26.3 GPU and create/save/reopen checks with `-PsmokeJvmArgs=-XX:-TieredCompilation`. On the tested Windows/AMD RX 580 system, default HotSpot tiered compilation intermittently produced native exits (`0xC0000005`, `0xC0000374`, `0xC0000409`) in both modded and control runs. Debugger captures implicated C1/runtime resolution interacting with Minecraft's SDL3 runtime; disabling C1 removed those exits in 42 consecutive runs. This opt-in test flag is not a default game requirement or proof that new 1.3 scenarios passed.

Earlier NeoForge 26.3 checks found Iris `1.11.7`/Sodium `0.9.2` extraction failure even without NLS, while Sodium `0.9.3` rejected that Iris version. Forge Cubes Without Borders `5.0.0+26.3` was rejected by Forge `66.1.9` for its `@OnlyIn` entrypoint. Upstream checks were preserved; those combinations were not accepted as compatible.
