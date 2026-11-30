# NoLoadingScreen Technical Details

**English** | [简体中文](TECHNICAL_DETAILS.zh-CN.md)

## 1. Support & Build Verification Matrix

NoLoadingScreen v1.2 defines **10 build targets** covering **16 runtime combinations** (20 build artifacts including `-sources.jar`).

| Minecraft | Loader | Java | Project Path | Release Artifact |
|---|---|---|---|---|
| 26.1 / 26.1.1 / 26.1.2 | Fabric (>=0.19.3) | 25 | `platforms/fabric-26.1` | `NoLoadingScreen-1.2-Fabric-26.1.x.jar` |
| 26.1 / 26.1.1 / 26.1.2 | NeoForge | 25 | `platforms/neoforge-26.1` | `NoLoadingScreen-1.2-NeoForge-26.1.x.jar` |
| 26.1 / 26.1.1 / 26.1.2 | Forge | 25 | `platforms/forge-26.1` | `NoLoadingScreen-1.2-Forge-26.1.x.jar` |
| 26.2 | Fabric (>=0.19.3) | 25 | `.` (root) | `NoLoadingScreen-1.2-Fabric-26.2.jar` |
| 26.2 | NeoForge | 25 | `platforms/neoforge-26.2` | `NoLoadingScreen-1.2-NeoForge-26.2.jar` |
| 26.2 | Forge | 25 | `platforms/forge-26.2` | `NoLoadingScreen-1.2-Forge-26.2.jar` |
| 26.3 | Fabric (>=0.19.5) | 25 | `platforms/fabric-26.3` | `NoLoadingScreen-1.2-Fabric-26.3.jar` |
| 26.3 | NeoForge (>=26.3.0.76) | 25 | `platforms/neoforge-26.3` | `NoLoadingScreen-1.2-NeoForge-26.3.jar` |
| 26.3 | Forge (>=66.0.0) | 25 | `platforms/forge-26.3` | `NoLoadingScreen-1.2-Forge-26.3.jar` |
| 1.21.11 | NeoForge 21.11.45 | 21 | `platforms/neoforge-1.21.11` | `NoLoadingScreen-1.2-NeoForge-1.21.11.jar` |

### Build & Headless Verification Commands

- Root (Fabric 26.2): `./gradlew build check`
- Standalone targets: `./gradlew -p platforms/<target> build check`
- `26.1.x` cross-runtime verification (unchanged JAR + SHA-256 check across `26.1`, `26.1.1`, `26.1.2`):
  ```bash
  ./gradlew -p platforms/fabric-26.1 check -PtestMinecraftVersion=26.1.1 -PverificationJar=platforms/fabric-26.1/build/libs/NoLoadingScreen-1.2-Fabric-26.1.x.jar
  ```
- Optional third-party compatibility verification:
  - Fabric 26.2: `./gradlew verifyOptimizationCompatibility -PoptimizationModJars=/path/to/mods`
  - Fabric 26.1 / 26.3 & NeoForge targets: `./gradlew -p platforms/<target> verifyCompatibility -PcompatibilityJars=/path/to/mods`

### Minecraft 26.3 Baselines and Validation

- Forge compiles against **66.0.0**, the [first 26.3 release](https://files.minecraftforge.net/net/minecraftforge/forge/index_26.3.html), not the newer recommended build. Its dependency range is `[66.0.0,67)`.
- NeoForge compiles against **26.3.0.76**, the first non-beta release. The [official changelog](https://maven.neoforged.net/releases/net/neoforged/neoforge/26.3.0.76/neoforge-26.3.0.76-changelog.txt) records breaking changes during beta (including `.65-beta`); the dependency range is `[26.3.0.76,26.4)`.
- CI checks the **unchanged baseline JAR**, including its SHA-256 and runtime code source, on Forge `66.1.9` and NeoForge `26.3.0.118`. Locally use `check -PtestForgeVersion=66.1.9` or `check -PtestNeoForgeVersion=26.3.0.118` together with `-PverificationJar=/absolute/path/to/baseline.jar`.
- NeoForge 26.3 reuses its 26.2 section-geometry and block-entity extraction adapters. The 26.3 offline listener has a reserved `.invalid` server identity so newer loader session attachments cannot resolve to the real world's storage; no connection to that address is made.
- GPU regression: `./gradlew -p platforms/<target> verifyRepairGpu -PassetsDir=/path/to/assets -PassetIndex=<matching-index>` (optional `-PsmokeJvmArgs="..."` appends extra JVM flags without altering default launch behavior). Fixtures and logs stay under the target's `build/` directory, outside user saves. Forge headless fixtures are additionally isolated by mod version to prevent loading stale verification JARs.

**Local acceptance status (2026-12-01): passed.** All 10 build targets and 16 game/loader headless combinations passed. NeoForge 26.3 (`26.3.0.76` and unchanged baseline JAR on `26.3.0.118`) and Forge 26.3 (`66.0.0` and unchanged baseline JAR on `66.1.9`) each completed 3/3 interactive GPU (`verifyRepairGpu`) and 3/3 real singleplayer create/save/reopen round-trip runs (24/24 clean exits), alongside Fabric 26.3 (`verifyRepairGpu` 2/2), using `-PsmokeJvmArgs=-XX:-TieredCompilation`. Earlier intermittent Windows native exits (`0xC0000005`, `0xC0000374`, `0xC0000409`) under default HotSpot TieredCompilation reproduced across Fabric 26.3, NeoForge 26.3, and control runs without NoLoadingScreen (Win32 debugger captures showed C1 stack-bang / runtime-resolution access violations interacting with Minecraft 26.3's SDL3 native runtime on Windows); disabling C1 (`-XX:-TieredCompilation`) eliminated the crashes across 42/42 consecutive GPU and world runs.

### Source Layering

Shared engine logic lives under `src/main/java/io/github/bingkkni/noloadingscreen/core` and `compat`. Game-version differences (`26.1` vs `26.2` vs `26.3` vs `1.21.11`) and loader differences (`Fabric`, `NeoForge`, `Forge`) are isolated in `core/platform/` adapters and version-specific Mixin overlays selected at compile time (`platforms/modern-common.gradle` for unobfuscated Java 25 builds and `platforms/neoforge-common.gradle` for mapped Java 21 builds).

---

## 2. Core Architecture & Engine Mechanisms

### 2.1 Singleplayer Full Lifecycle & Multiplayer Server Transfers

- **Singleplayer**:
  - *Preparing resources*: `PlaceholderRegistries` asynchronously builds private vanilla registries so `WorldOpenFlows` can install a lightweight synthetic void placeholder (`PlaceholderWorld.synthesise`) without mutating global registries.
  - *World entry & dimension change*: Suppresses `LevelLoadingScreen`, releases client readiness early while holding local physics until the player's chunk arrives, and skips forced blank frames.
  - *Saving & quitting*: `SavingWorldView` and `LoadingWaitLoop` retain the outgoing world and safe local input while the integrated server flushes chunks.
- **Multiplayer**:
  - *First remote join*: Preserves vanilla's `ConnectScreen` and initial terrain readiness checks (`initialRemoteJoin = true`). Once the player finishes loading (`remoteWorldJoined = true`), subsequent transitions are accelerated until a real disconnect resets state.
  - *Server reconfiguration & dimension changes*: `OutgoingWorld` captures the departing level, player, and permissions before vanilla clears client fields; `PlaceholderWorld.adopt` keeps built render sections intact, replaces the outgoing listener's network channel with a no-op `PlaceholderConnection`, and strictly inherits server game mode and flight abilities (`PlaceholderPermissions`).

### 2.2 Frame-Rate-Aware Loading Scheduler (`LoadingWork`)

- Manages two budgeted main-thread drains during loading and a 5-second post-entry settle window:
  - `PACKETS` (`PacketProcessor`): 8 ms base budget, dynamically expanded using idle headroom from `FramerateLimitTracker.getFramerateLimit()` minus measured `restOfFrame` (so VSync waits never over-allocate).
  - `CLIENT_TASKS` (`Minecraft.runAllTasks`): 4 ms per-frame budget while leaving synchronous `managedBlock` waits unaffected.
- Per-frame packet and task drain totals reset at each frame boundary so idle drains never bleed across frames.
- Logs a single concise `[loading-work]` summary line after each loading burst, with at most 12 slow-stage warnings (>100 ms).

### 2.3 Transfer HUD, Text Animation, Visual & Input Continuity

- **`TransferHud` & `TitleAnimation`**: Preserves chat history/scroll position (skipping `ChatComponent.restoreState` rewind on new `ClientPacketListener`), boss bars, tab list, action bar, title, and subtitle across reconfiguration. When the new world arrives, old-server boss bars and tab list reset while retained title/subtitle timelines clamp smoothly to vanilla maxima (`10 / 70 / 20` ticks) with fractional-tick precision to avoid opacity jumps, action bar caps at `60` ticks, and a single boilerplate `resetTitles` packet sent during `RECEIVING_CHUNKS` is ignored.
- **View Distance, Skin, Cape & Orientation**: Applies incoming `serverChunkRadius` before `Minecraft.setLevel`; bridges the local player's remembered skin while pending (`LocalSkinContinuity`, guarded by `player != minecraft.player` fast-path) while preserving current cape/elytra; hands over cape momentum (`CapeContinuity`) and syncs head/body orientation before first render.
- **Input & Resource Safety**: `ScreenTransitions.keepsTransferInput()` preserves mouse grab and held movement keys when a transient `ServerReconfigScreen` flashes past; `MatrixStackSnapshot` uses a zero-allocation reentrant pool on render-frame recovery; `CleanupTasks` isolates and aggregates teardown exceptions.
- **Minimal Settings & Local Command**: `.minecraft/config/noloadingscreen.json` stores only `enabled` (`true`) and `loadingOverlay` (`false`), ignoring legacy fields on load. `/nls` (`/noloadingscreen`, `/noloadscreens`) opens the single-column vanilla `OptionsSubScreen` without mutating the server command tree.

---

## 3. Non-Intrusive Third-Party Mod Compatibility

### Compatibility Principles

1. **Strict yielding**: Never modify third-party mod internals, private fields, private schedulers, or alter their return values.
2. **Version-agnostic probing**: All compatibility Mixins (`noloadingscreen.compat.mixins.json`) target vanilla Minecraft classes only and activate dynamically via `CompatibilityMixinPlugin` + `LoaderServices.modVersion(modId)`. Public third-party APIs are resolved dynamically and bound to `MethodHandle`s; if an upstream API changes, NoLoadingScreen logs a single warning and safely falls back to upstream behavior.

### Coordinated Integrations

- **Sodium**: `RendererWorldHandoffMixin` wraps `LevelExtractor#setLevel` (26.2/26.3) or `LevelRenderer#setLevel` (26.1/1.21.11) to detach (`null`) before binding a different non-null world, avoiding a redundant old-world rebuild. `SodiumCompatibility.prepareClasses()` softly warms common Sodium classes on startup.
- **EntityCulling**: `RetainedEntityVisibilityMixin` and `RetainedBlockEntityVisibilityMixin` (priority `900`, targeting exact single-call extraction entry points per loader/version) invoke `Cullable#setTimeout()` via a cached `MethodHandle` (probing `dev.tr7zw.entityculling.access.Cullable` then `versionless.access.Cullable`) only when the camera moves away from the adopted viewpoint (`PlaceholderWorld.viewMoved()`).
- **WaveyCapes**: `WaveyCapesCompatibility` dynamically binds `CapeHolder#getSimulation()` / `setSimulation()` to `MethodHandle`s and transfers the existing simulation once during player handoff.

### Verified Mod Ecosystem

Tested across supported targets (Fabric / NeoForge / Forge as available): Sodium, Iris, ImmediatelyFast, Sodium Extra, Reese's Sodium Options, MoreCulling, EntityCulling, Particle Core, WaveyCapes, Lithium, FerriteCore, ModernFix (NeoForge), BadOptimizations, Dynamic FPS, RRLS, ViaFabricPlus (Fabric), ViaForge (NeoForge 1.21.11), Mod Menu (Fabric), and Cloth Config.

---

### 26.3 Compatibility Checks

NeoForge `26.3.0.118` completed a combined headless/GPU run with Sodium `0.9.3`, EntityCulling `1.12.2`, WaveyCapes `1.11.3`, Lithium `0.26.4`, FerriteCore `9.0.0`, ImmediatelyFast `1.17.1`, MoreCulling `1.9.2`, BadOptimizations `3.0.1`, Dynamic FPS `3.11.10`, RRLS `5.3.0` and Cloth Config `26.3.161`. These are test inputs, not runtime version allowlists.

Iris `1.11.7` requires the older Sodium `0.9.2` build, whose NeoForge extraction hook fails even without NoLoadingScreen; Sodium `0.9.3` instead rejects that Iris version. That combination is **not verified compatible**. Forge Cubes Without Borders `5.0.0+26.3` is also rejected by Forge `66.1.9` for an unsupported `@OnlyIn` mod entrypoint. Neither upstream check is bypassed and no third-party feature is disabled.

## 4. In-Game Test Checklist

1. **Singleplayer**: Create/enter a world, enter the Nether/End, and save & quit — confirm smooth transitions, local movement, and proper return to title screen.
2. **Multiplayer**: Join a remote server (vanilla initial connect), then switch sub-servers and dimensions repeatedly — confirm retained world, uninterrupted sprint/jump keys, preserved chat scroll, smooth title/action bar decay, and full reset on disconnect.
3. **Settings & Overlay**: Run `/nls` (and open via Mod Menu / Mod list), verify the 2 toggles, confirm `loadingOverlay` shows status text + progress bar in singleplayer, centered status text on multiplayer transfers, and saving text on save & quit; verify disabling `enabled` restores vanilla behavior completely.
4. **Compatibility**: Launch with Sodium + EntityCulling + WaveyCapes (and additional optimization mods for your loader) and verify zero Mixin errors, clean camera look-around in retained worlds, and smooth cape continuity.
