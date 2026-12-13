# NoLoadingScreen Technical Details

**English** | [简体中文](TECHNICAL_DETAILS.zh-CN.md)

## 1. Targets and toolchains

Version 1.3.1 defines **18 build targets** covering **24 game/loader combinations**. Each target produces a playable JAR and a sources JAR. The `26.1.x` artifact covers `26.1`, `26.1.1`, and `26.1.2` without rebuilding. Legacy Fabric artifacts declare their exact Minecraft version so a tilde range will not admit incompatible later patch releases.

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

Release filenames are prefixed with `NoLoadingScreen-1.3.1-`. Minecraft 1.21.11 and earlier require mappings, while 26.1 onward ships unobfuscated. Legacy Fabric builds map to Intermediary, and legacy Forge builds use SRG with Mixin refmaps. Forge 1.16.5 compiles and runs on native Java 8 (classfile version 52); Java 17, 21, and 25 targets cap classfiles at versions 61, 65, and 69.

Launch Gradle with **JDK 25**, with each target's minimum JDK installed for toolchain discovery. CI provisions the runtime JDK separately from the Gradle JDK because launching Gradle on a newer JDK does not verify minimum-runtime compatibility.

```bash
./gradlew buildAll       # Assemble all 18 release targets into build/dist
./gradlew build check
./gradlew -p platforms/fabric-1.20.1 build check
./gradlew -p platforms/forge-1.16.5 build check
```

Every release packaging task copies its playable JAR to the repository's `build/dist/` while leaving `build/libs/` untouched. Sources, dev, and test archives are excluded. `buildAll` assembles all targets without running tests, whereas `build` only builds the selected target. Existing JARs from other targets remain in `build/dist/` until root `clean` runs.

`check` executes loader-specific client transformation and behavior checks along with release metadata and isolation validation (`verifyModernArtifact` on Java 25 targets, `verifyReleaseArtifact` on legacy targets). Headless checks do not replace real-GPU or real-server tests.

To validate an unchanged family JAR across patch releases, pass an absolute `-PverificationJar` path and compare its SHA-256 before and after each run:

```bash
./gradlew -p platforms/fabric-26.1 check -PtestMinecraftVersion=26.1.1 -PverificationJar=/absolute/path/NoLoadingScreen-1.3.1-Fabric-26.1.x.jar
```

Forge 26.3 compiles against `66.0.0` and NeoForge 26.3 against `26.3.0.76`. CI also runs the unmodified baseline JARs against Forge `66.1.9` (`-PtestForgeVersion`) and NeoForge `26.3.0.118` (`-PtestNeoForgeVersion`).

## 2. Layout and loading behavior

Production code lives under `src/main` and versioned `platforms/` overlays. Version and loader differences are isolated in `core/platform/` and the corresponding Mixin hosts. `minecraft-1.21.1` shares vanilla adapters between Fabric and NeoForge; `minecraft-1.20.1` serves Fabric/Forge and backs the Forge 1.19.2 and 1.18.2 overlays. Forge 1.16.5 keeps Java 8-compatible hosts instead of lowering syntax across newer targets.

Tracked test sources, fixtures, Mixins, resources, launchers, and verification scripts belong under `tests/`, organized into shared and platform layers (`tests/gradle` for Gradle verification scripts; `tests/serverAcceptance` for dedicated-server fixtures). Generated classes, downloaded third-party JARs, logs, and isolated saves stay under `build/` or dependency caches and never enter release artifacts.

### Scene selection

The config file exposes eight scenario/mode switches and six per-scenario loading overlay switches:

| Field | Default | Scope |
|---|---|---|
| `enabled` | `true` | Master switch |
| `loadWorld` | `true` | Singleplayer existing-world entry (accepts `enterWorld` alias) |
| `createWorld` | `true` | Singleplayer new-world creation |
| `preloadMode` | `true` | Singleplayer terrain preload (Anvil prefetch & early motion for existing saves; server-streamed look-only preview for new worlds); requires `loadWorld` or `createWorld` (migrates legacy `immersiveMode`) |
| `loadNewDimension` | `true` | Singleplayer new dimension/world transitions |
| `saveWorld` | `true` | Singleplayer save retention |
| `joinServer` | `false` | Initial multiplayer connection |
| `loadNewWorld` | `true` | Multiplayer dimensions and backend transfers |
| `overlayEnterWorld` / `overlayCreateWorld` / `overlayJoinServer` | `true` | Vanilla info overlay during singleplayer enter/create and multiplayer first join |
| `overlayLoadNewDimension` / `overlaySaveWorld` / `overlayLoadNewWorld` | `false` | Vanilla info overlay during singleplayer dimension/save and multiplayer world changes |

Legacy `loadingOverlay: true` migrates all six overlay flags to `true` when none of the split overlay keys are present; legacy `loadWorld: false` without `createWorld` migrates `createWorld: false`. Settings expose a root screen plus two sub-screens ("Load World" and "Loading Info Overlay", each with a bottom "Back" button). When a scenario toggle is off, its overlay toggle locks inactive showing ON while preserving the stored preference for when the scenario is re-enabled. `/nls`, `/noloadingscreen`, and `/noloadscreens` are protected from `ChatScreen.keyPressed` screen clearing across all loaders and versions, and register local Brigadier completions without altering the server command tree.

Entering a load captures all eight settings, including disabled entries. Boot, login, and placeholder fallback follow that snapshot until readiness, cancellation, or a terminal failure clears it. Cancelling or disconnecting during singleplayer resource preparation aborts the world-open continuation before server startup and closes the loaded `WorldStem` and storage lock; confirmation dialogs dismiss only the placeholder without cancelling continuation. Saving captures its own snapshot; Forge 1.16.5 runs exception-safe teardown with a privately relocated Java 8 MixinExtras runtime so a failed save cannot leave stale state behind.

`JoinClassTypes` holds remappable class literals for common warmup definitions, while version-specific types live in `EnvironmentWarmup`. This keeps legacy Fabric names valid after remapping and avoids resolving newer classes on older game versions.

`PlaceholderRegistries` builds private vanilla registries for synthetic initial views. `OutgoingWorld` and `PlaceholderWorld.adopt` carry over the departing world's renderer, permissions, skin/cape state, and safe local input during server transfers. `SavingWorldView` holds that scene while the integrated server performs its synchronous save. Renderer preparation runs while the placeholder is bound so vanilla render hooks and cooperating mods see a valid world.

Initial multiplayer hiding is opt-in (`joinServer: false`). Its placeholder starts fresh while the real connection retains authentication, configuration, resource-pack prompts, cancellation, and error screens. Retired placeholder listeners remain offline, and no Fabric API private networking slots are restored via reflection.

### Preload mode and in-place promotion

Across all 18 targets (`26.3` down to `1.16.5` Forge), `preloadMode` uses a pipelined preload and in-place promotion path:

1. **Read-only Anvil prefetch & decode**: `WorldPreload.begin` reads saved player state (`Pos`, `Rotation`, `Dimension`, `playerGameType`, `abilities.mayfly`/`abilities.flying`, and movement eligibility) and prefetches compressed `.mca`/`.mcc` payloads in spawn-first spiral order through `AnvilRegionReader`, closing `FileChannel` handles immediately after each batch. Once dimension config and registries are ready, worker threads decode sections, heightmaps, and light layers into chunk packets in `WorldPreloadPlatform`, while `WorldPreload.pump` mounts bounded batches per frame and flushes lighting once per batch.
2. **Flight & input policy**: Flight capability comes strictly from saved NBT (`abilities.mayfly`, falling back to `SPECTATOR` only when absent—never inferred from Creative mode), with `abilities.flying` preserving mid-air state. `PlaceholderControls.setFlightToggleLocked(true)` disables double-tap Space flight toggling until the real server finishes loading. Once the spawn chunk mounts, walking, sprinting, sneaking, and jumping run at vanilla speed within mounted chunks (falling back to look-only if `RootVehicle`, `SleepingX`, or `Health <= 0`).
3. **In-place promotion & motion handoff**: When the integrated server connects and `ClientboundLoginPacket` metadata matches, `WorldPreload.tryBeginPromotion` detaches the preloaded `ClientLevel` / `ClientWorld` without tearing down renderer state or chunk meshes (`PromotableClientLevel` / `PromotableClientWorld`). Before outgoing login packets flush, `PlayerListMixin` invokes `WorldPreload.applyServerSync`, copying preloaded position, look, sprint, crouch, ground state, and velocity onto `ServerPlayer` (clamped to `MAX_PRELOAD_TRAVEL_DIST` and the world border). Across login, initial `handleMovePlayer`, and `ClientboundUpdateAttributesPacket`, `WorldPreload` preserves client position, pose, and sprint unless a third-party mod relocates the player on join, while applying server attributes and effects normally. `dirtyCommittedPromotionLight` and `LevelRendererMixin` instant-visibility hooks keep preloaded sections lit and prevent fade-in stalls on promotion.
4. **New-world creation streaming preview**: When creating a world with `createWorld` and `preloadMode` enabled, `IntegratedServer` runs `setInitialSpawn` and `prepareLevels` unmodified so vanilla and modded startup logic executes normally. `MinecraftServerMixin` and `NewWorldPreview` observe `prepareLevels` on the server thread, snapshotting `FULL` spawn and nearby chunks (radius capped at 3) into immutable `DecodedChunk` entries on `WorldPreload.readyQueue`. The client lazily swaps in a promotable level restricted to **look-around only** (`movementAllowed = false`, no position sync back to the server), keeping a `LevelLoadingScreen` creation fallback if the preview cannot be installed, then promotes in place on login so game rules, time, weather, bonus chests, and mod join hooks apply cleanly.

On `1.16.5`–`1.20.1`, synthetic scenes center chunk storage before mounting, bind cursor look callbacks, and interpolate hands on placeholder time. Mouse button, scroll, and movement callbacks bind the placeholder for execution and release it in `finally`, including nested callbacks during synchronous world entry. Retained-scene mining invokes native game-mode controllers behind an offline connection, capturing debris into local particle groups and preserving native sound dispatch without writing block changes back to disk. Legacy Forge logos sit at the JAR root for the mod-list resource API. On Forge `26.1`–`26.3`, `ForgeSectionCompilerMixin` supplies the active placeholder or promoting level to async `SectionCompiler#compile` worker threads when `Minecraft#level` is temporarily `null`, preventing an NPE that would leak `SectionBufferBuilderPack` buffers and halt chunk meshing.

The loading pause menu tracks the full accelerated loading lifecycle rather than placeholder lifetime alone. Escape and vanilla `PauseScreen` requests stay guarded through promotion and restore the normal pause screen once ready. In singleplayer, the loading pause menu exposes only Resume so vanilla Save & Quit cannot interrupt an unfinished load; cancelling during early resource preparation aborts continuation and closes `WorldStem` and the storage lock cleanly. Cleanly aborting an already-started preload after resource preparation is not implemented as a separate quit path and remains prevented by this pause-menu guard.

Opt-in runtime diagnostics are available with `-Dnls.debug=true`. `[nls-debug]` log entries in `latest.log` record promotion radius/position decisions, overlay visibility, and a per-save summary of render, hand/arm, input, mining, sound, and particle counters without overriding native or third-party visibility. First-person hand rendering during retained scenes is covered by `NativeFeedbackSmoke` and `FeedbackHandsMixin` in the GPU smoke suites.

### Scheduling and continuity

`LoadingWork` budgets packet and client-task drains per frame while keeping vanilla synchronous waits intact. `TransferHud` and `TitleAnimation` preserve chat and title continuity across transfers, and skin/cape adapters carry local appearance across handoff. Retained-world input and cleanup use scoped bindings with exception-safe teardown.

## 3. Compatibility and verification

Compatibility relies on `CompatibilityProbe`, `CompatibilityMixinPlugin`, and public `MethodHandle` bindings. Exact-version allowlists, private scheduler edits, private-field mutation, return-value tampering, and feature disabling are disallowed. Falling back to vanilla behavior in a compatibility test counts as a failure for that scenario.

Replay compatibility uses `ReplayCompatibility` and `ReplayProbe` to detect **ReplayMod** (including `reforgedplay` / `reforgedplaymod`) via `ReplayModReplay.instance.getReplayHandler()` and **Flashback** via `isInReplay()` / `getReplayServer()`. During playback, timeline scrubbing, or export, NLS yields completely (including pause interception, camera/player hooks, placeholders, save retention, and `LoadingWork.PACKETS` throttling so seek bursts run at full speed). During live recording, preview chunk mounts require an offline `PlaceholderConnection`, and with Flashback installed login hands off to a fresh authoritative level so recording finalization completes cleanly.

Third-party compatibility surveys proceed in `Fabric -> NeoForge -> Forge` order, sampling the latest supported release and the most-downloaded release for each target along with required dependencies. Modrinth per-version download counts serve as the primary metric, with conflicting CurseForge pairings tested separately. Forge forks (`Embeddium`/`Rubidium`, `Oculus`, `Radium`/`RoadRunner`) are tracked separately from upstream `Sodium`/`Iris`/`Lithium`. Closed-source obfuscated mods are excluded.

**Tweakeroo and Fabric Screen API.** On 1.21.1 and later targets, `PreloadChunkTarget` installs offline preview chunks and queues their lighting without dispatching a live packet before login. This keeps Tweakeroo from accessing a missing or stale `FakeWorld`. Real connections still receive normal chunk callbacks. If an overlay prolongs the startup wait, `LoadingWaitLoop` initializes the hidden vanilla loading screen for tick callbacks and clears it before rendering unless a callback replaced it.

For regression testing, start a fresh client with Tweakeroo, matching MaLiLib and Fabric API. Open an existing save with Preload Mode enabled **before any other world login**. Check for nonzero mounted chunks, in-place promotion and normal server chunk delivery. Repeat with `--quickPlaySingleplayer` to cover startup overlay timing. Creating a world first can mask the crash by initializing `FakeWorld`.

GPU verification entry points:

- Modern targets: `verifyRepairGpu -PassetsDir=/assets -PassetIndex=<index>`
- Fabric 1.21.11 / 1.21.1 and NeoForge 1.21.1: `verifyWorldGpu`
- Fabric 1.20.1 and Forge 1.16.5–1.20.1: `verifyGpuSmoke`
- Root Fabric cold entry: `verifyFirstJoinGpu -PassetsDir=/assets -PassetIndex=<index>`
- Every Fabric target: `verifyResourceGpu -PassetsDir=/assets -PassetIndex=<index>` (renders English and Chinese settings without the full Fabric API bundle; release JARs embed the official resource-loader module and API-base where needed)
- Dual-backend proxy transfer lifecycle: `tests/serverAcceptance` (Velocity `3.4.0-SNAPSHOT` + two dedicated Fabric Minecraft servers for `A -> B -> A` transfers, kick, cancel, and reconnect)

The Forge legacy production runner lives at `tests/platforms/forge-legacy/production/run_prod_matrix.py` and expects local launch manifests and dependencies in `build/prod-forge-compat`. Its captured-packet TCP fixture checks scoped protocol behavior rather than acting as a full dedicated server or proxy.

### 1.3 acceptance summary

Recorded 1.3 verification coverage spans:

- **18-target build & headless check**: All 18 Gradle targets pass `build check` on their respective minimum JVMs (Java 8 for Forge 1.16.5, Java 17 for 1.18.2–1.20.1, Java 21 for 1.21.1–1.21.11, Java 25 for 26.1–26.3), covering Mixin transformation, behavior tests, metadata, classfile limits, and test isolation.
- **Preload Mode & in-place promotion**: Shared Java 8 primitives (`AnvilRegionReader`, `PreloadMotionState`, locked `PlaceholderControls`) and versioned `WorldPreloadPlatform` adapters execute across all 18 targets. World GPU smoke suites verify settings rendering, world creation and saving, Preload Mode reopen with early look/sprint/jump and locked flight toggle, in-place promotion, and zero snap-back or NLS fallback (with Forge 1.16.5 mounting 81 chunks before promotion in its final Java 8 run).
- **Multiplayer & proxy transfers**: NeoForge 1.21.1 and 1.21.11 pass dedicated-server and Velocity dual-backend `A -> B -> A` suites (with `loadNewWorld` on/off, kick, cancellation, reconnect, and zero placeholder-phase movement packets). Fabric 1.20.1, 1.21.1, and 1.21.11 pass dedicated-server lifecycle checks, and all three 26.3 loaders pass integrated-server single-movement-per-tick checks.
- **Legacy compatibility & standalone resources**: All 32 legacy third-party compatibility cohorts across Fabric, NeoForge, and Forge pass on their minimum JVMs without NLS fallback (including BadOptimizations retained saving on a 21-mod Fabric 1.20.1 stack and cursor-callback checks on Forge 1.20.1). All six Fabric targets render English and Chinese settings screens without an external Fabric API bundle.
- **Scope boundaries**: Shaderpacks were not enabled during verification (no shaderpack selected), Dynamic FPS compatibility runs kept the mod active under an isolated background FPS override, and Forge legacy multiplayer tests used a captured-packet TCP fixture rather than a full proxy.

### 1.3 renderer compatibility follow-up

`SodiumWarmupTargets` probes the manager, build context, and cache by role without initializing optional classes. Passing warmup alone does not confirm visible terrain; rendered sections, lighting, and screenshots are checked separately. These targeted samples complement, rather than replace, the broader compatibility matrix.

Sodium builds that passed world creation, save, and Preload Mode reopen with no full terrain reload after promotion:

| Minecraft | Fabric | NeoForge |
|---|---|---|
| 26.1 and 26.1.1 | 0.8.9 | 0.8.9 |
| 26.1.2 | 0.9.4 | 0.9.2 |
| 26.2 | 0.9.4 | 0.9.1 |
| 26.3 | 0.9.4 | 0.9.4; separately 0.9.3 + Iris 1.12.3 |

- **Rendering**: Early opening frames showed only sky before chunks appeared. No shaderpack was selected, and Forge 26.x was tested without third-party mods.
- **Legacy Forge**: Embeddium and Rubidium resolved all three warmup roles on 1.16.5, 1.18.2, 1.19.2, and 1.20.1. On 1.16.5 and 1.18.2, both renderers also passed with Oculus and RoadRunner or Radium respectively. Probes are rebuilt with `build_probes.py` before running `run_prod_matrix.py cohort-mandatory`, checking preload lighting, visible terrain, and a 96-block round trip at 4-chunk view distance (`-Dnls.probe.screenshots=true` enables screenshots).
- **Local dedicated servers**: Fabric 1.20.1, 1.21.1, and 1.21.11 plus NeoForge 1.21.1 completed Overworld -> Nether -> Overworld transfers with Sodium (21 and 17 third-party JARs including dependencies on Fabric 1.20.1 and NeoForge 1.21.1 respectively). This covers same-protocol joins without protocol translation, replay mods, or online authentication.
- **Forge dedicated servers**: On 1.16.5, an 8-mod stack including ViaForge passed saved-server entry with `joinServer` both off and on; on 1.18.2, Embeddium + Oculus + Radium passed entry. Both transferred to the Nether and back via commands and reconnected (dimension switches confirmed via server logs; natural portals were not exercised).
- **Failures reproduced without NLS**: Sodium 0.9.4 failed during MixinExtras transformation on NeoForge 26.1.2.109 and 26.2.0.88. NeoForge 21.11.45 + Sodium 0.8.14 crashed in `ShaderChunkRenderer.begin` when the development B3D validation layer was enabled, and passed creation, save, and reopen with NLS once that layer was disabled.
- **OpenGL diagnostics**: Forge 1.18.2 with Embeddium 0.3.18, Oculus 1.6.4, and Radium 0.7.10 logged `glUnmapBuffer GL_INVALID_OPERATION` on dimension switches both with and without NLS while still rendering terrain and reconnecting. Forge 1.19.2 with Embeddium logged the same error (no control run without NLS was executed there).
- **Binary mismatch**: Sodium 0.8.9 calls a four-argument `SectionRenderingContext` constructor while NeoForge 26.1.2.109 provides only three arguments, failing during chunk meshing.

### Historical 26.3 environment findings

The 1.2 baseline ran 26.3 GPU and create/save/reopen checks with `-PsmokeJvmArgs=-XX:-TieredCompilation`. On the tested Windows / AMD RX 580 host, default HotSpot tiered compilation intermittently triggered native exits (`0xC0000005`, `0xC0000374`, `0xC0000409`) in both modded and unmodded runs due to C1/runtime resolution interacting with Minecraft's SDL3 runtime; disabling C1 eliminated those exits across 42 consecutive runs. This test-only JVM flag is not a game requirement.

Earlier NeoForge 26.3 checks also saw Iris `1.11.7` / Sodium `0.9.2` fail extraction even without NLS (while Sodium `0.9.3` rejected Iris `1.11.7`), and Forge `66.1.9` rejected Cubes Without Borders `5.0.0+26.3` due to its `@OnlyIn` entrypoint. Those upstream incompatibilities were left as-is and not marked compatible.
