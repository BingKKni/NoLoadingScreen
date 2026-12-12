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
./gradlew buildAll       # Assemble all 18 release targets into build/dist
./gradlew build check
./gradlew -p platforms/fabric-1.20.1 build check
./gradlew -p platforms/forge-1.16.5 build check
```

Every release packaging task also copies its final JAR to the repository's `build/dist/`, keeping `build/libs/` unchanged. Only playable JARs are collected, not sources, development, or test archives. `buildAll` assembles all targets without running tests; individual `build` commands still build only their selected target. Existing files from other versions are retained until root `clean`.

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

The configuration contains nine feature toggles and six per-scenario loading overlay toggles:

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

Legacy `loadingOverlay: true` migrates all six overlay flags to `true` when none of the new keys are present; legacy `loadWorld: false` without `createWorld` migrates `createWorld: false`. Settings expose a root screen plus two sub-screens ("Load World" and "Loading Info Overlay", each with a bottom "Back" button); when a scenario feature is disabled, its overlay control locks inactive showing ON while preserving the stored preference for restoration. `/nls`, `/noloadingscreen`, and `/noloadscreens` are guarded against `ChatScreen.keyPressed` screen clearing across all loaders/versions and merge local Brigadier completions and syntax highlighting into client chat suggestions without mutating the server command tree.

Loading entry captures all eight settings, including disabled entries. Boot, login, and placeholder fallback retain that snapshot; readiness, cancellation, and terminal failures release it. Cancelling or disconnecting during singleplayer resource preparation aborts the world-open continuation before server startup and closes the loaded `WorldStem` and world storage lock cleanly; confirmation dialogs release the placeholder without cancelling continuation. Saving captures a separate policy. Forge 1.16.5 uses exception-safe teardown with a privately relocated Java 8 MixinExtras runtime, so a failed save cannot leave stale policy or retained references.

`JoinClassTypes` supplies remappable class literals for common warmup definitions; version-specific types belong in `EnvironmentWarmup`. This keeps legacy Fabric names valid after remapping and avoids requesting newer classes on older games.

`PlaceholderRegistries` prepares private vanilla registries for a synthetic initial view. `OutgoingWorld` and `PlaceholderWorld.adopt` preserve the departing world's renderer, permissions, skin/cape, and safe local input during transfers. `SavingWorldView` retains that view during the integrated server's synchronous save wait. Renderer preparation runs while the placeholder is bound, so vanilla render hooks and cooperating mods see a valid world.

Initial multiplayer hiding is opt-in. The placeholder is fresh, while the real connection keeps authentication, configuration, resource-pack prompts, cancellation, and failure handling. Retired placeholder listeners are offline; no Fabric API private networking slot is restored by reflection.

### Preload mode and in-place promotion

Across all 18 targets (`26.3` down to `1.16.5` Forge), `preloadMode` replaces the legacy staged arrival pipeline with a three-stage pipelined preload and in-place world promotion architecture:

1. **Read-only Anvil prefetch & decode**: `WorldPreload.begin` resolves the saved player state (`Pos`, `Rotation`, `Dimension`, `playerGameType`, `abilities.mayfly`/`abilities.flying`, and movement eligibility) and prefetches compressed `.mca`/`.mcc` payloads in spawn-first spiral order via `AnvilRegionReader` (closing `FileChannel` handles immediately). Once the target dimension and registries are available, background workers decode sections/heightmaps/light layers and pre-build chunk packets in `WorldPreloadPlatform`, while `WorldPreload.pump` mounts bounded batches per frame and flushes lighting once per batch.
2. **Flight & input policy**: Flight capability comes strictly from saved NBT (`abilities.mayfly`, falling back to `SPECTATOR` only when missing — never blindly from Creative mode), while `abilities.flying` preserves mid-air state. `PlaceholderControls.setFlightToggleLocked(true)` prevents double-tap Space flight toggling until the real server finishes loading; once the spawn chunk mounts, normal walking, sprinting, sneaking, and jumping run at vanilla speed within mounted chunks (staying look-only if `RootVehicle`, `SleepingX`, or `Health <= 0`).
3. **In-place promotion & seamless motion handoff**: When the integrated server connects (`ClientboundLoginPacket` metadata parity confirmed), `WorldPreload.tryBeginPromotion` detaches the preloaded `ClientLevel` / `ClientWorld` without tearing down renderer state or chunk meshes (`PromotableClientLevel` / `PromotableClientWorld`). Before outgoing login packets flush, `PlayerListMixin` invokes `WorldPreload.applyServerSync`, writing moved position, look, sprint, crouch, ground state, and velocity onto `ServerPlayer` (clamped inside `MAX_PRELOAD_TRAVEL_DIST` and world border). After login and across initial `handleMovePlayer` / `ClientboundUpdateAttributesPacket`, `WorldPreload` preserves moved position, pose, and sprint continuity unless a third-party mod relocated the player on join, while allowing real server attributes and effects to apply cleanly.
4. **New-world creation streaming preview**: When creating a singleplayer world with both `createWorld` and `preloadMode` enabled, `IntegratedServer` executes `setInitialSpawn` and `prepareLevels` completely unmodified so vanilla and modded startup hooks run intact. `MinecraftServerMixin` and `NewWorldPreview` observe `prepareLevels` on the server thread, serializing already-`FULL` spawn and nearby chunks (radius capped at 3) into immutable `DecodedChunk` snapshots for `WorldPreload.readyQueue`. The client lazily installs a promotable level restricted to **look-around only** (`movementAllowed = false`, no position sync back to server), then promotes in place on login so authoritative game rules, world time, weather, bonus chest, and mod join logic apply seamlessly.

For 1.18.2–1.20.1, synthetic scenes center chunk storage before mounting and render hands on placeholder interpolation time. Mouse button, scroll, and movement callbacks bind the placeholder at execution and release it in `finally`, including nested callbacks during synchronous world entry. Retained-scene mining reuses vanilla game-mode APIs behind an offline connection; local block changes are disposable and never written back to the save. Legacy Forge logos use a root filename for the mod-list resource API.

The loading pause menu follows the full accelerated loading state, not only placeholder lifetime. Escape and direct vanilla pause-screen requests remain guarded through promotion; the normal pause menu returns after readiness. Singleplayer loading menus expose only Resume, so the vanilla save-and-quit path cannot interrupt an unfinished load.

Retained-scene mining uses native controller calls behind an offline connection, with API-specific reach and hit-context adapters. Action-scoped effects capture debris into the independently ticked/rendered local particle groups and retain native sound dispatch. Forge 1.19.2–1.20.1 registers the loading HUD through the public overlay event; promotion keeps the effective view distance stable and permits live motion within the existing 64-block preload bound after the server claims its login snapshot.

Manual diagnostics are opt-in with the JVM argument `-Dnls.debug=true`. `[nls-debug]` lines in `latest.log` record promotion radius/position decisions, overlay visibility, and one save summary containing render, hand/arm, input, mining, sound, and particle counters. These hooks only observe native paths; they do not override third-party visibility decisions. Remove the argument after collecting a complete load/save cycle.

Current feedback handoff: all 18 targets compile, but the final diagnostic hooks await manual runtime verification. Prioritize Forge 1.20.1 (47.3.0) and Forge 26.1 (62.0.9); regress 26.1.1/26.1.2 afterward. The reported first-person hand disappearance remains unconfirmed. Persistent empty terrain after quitting an unfinished preload is explicitly deferred; the menu guard is not proof that its root cause is fixed. GPU probes remain opt-in and were stopped at the user's request.

### Scheduling and continuity

`LoadingWork` applies frame-aware budgets to packet and client-task drains and retains vanilla synchronous waits. `TransferHud`/`TitleAnimation` preserve chat and title continuity; skin/cape adapters carry local appearance across handoff. Retained-world input and cleanup use scoped bindings and exception-safe teardown.

## 3. Compatibility and verification

Compatibility uses `CompatibilityProbe`, `CompatibilityMixinPlugin`, and public `MethodHandle` bindings. No exact-version runtime allowlists, private scheduler changes, private-field mutation, return-value replacement, or feature disabling are permitted. Safe fallback is a failure of that compatibility scenario, not a successful acceptance result.

Replay mod compatibility uses `ReplayCompatibility` and `ReplayProbe` to dynamically probe **ReplayMod** (including `reforgedplay` / `reforgedplaymod`) via `ReplayModReplay.instance.getReplayHandler()` and **Flashback** via `isInReplay()` / `getReplayServer()`. During active playback, timeline seeking, or video export, NLS yields completely (including pause interception, camera/player hooks, placeholders, save retention, and `LoadingWork.PACKETS` packet throttling so seek bursts are never throttled). During live recording, preview chunk mounts strictly require an offline `PlaceholderConnection`, and when Flashback is present login hands off to a fresh level populated by authoritative packets without disrupting recording finalization.

Survey and test supported releases in Fabric → NeoForge → Forge order. Samples include the latest supported version and the most-downloaded version for each target, with required dependencies. Modrinth per-version download counts are the primary measure; conflicting CurseForge pairings are separate samples. Forge community ports (Embeddium/Rubidium, Oculus, Radium/RoadRunner) remain distinct from upstream Sodium/Iris/Lithium identities. Closed-source obfuscated mods are excluded from compatibility implementation.

Keep sample source, query date, version, release date, target, per-version/file downloads, dependencies, SHA-256, JVM, release-artifact identity, command, and assertions with each result. Do not combine incompatible upstream dependency generations.

GPU entry points:

- Modern targets: `verifyRepairGpu -PassetsDir=/assets -PassetIndex=<index>`.
- Fabric 1.21.11 / 1.21.1 and NeoForge 1.21.1: `verifyWorldGpu`.
- Fabric 1.20.1 and Forge 1.16.5–1.20.1: `verifyGpuSmoke`.
- Root Fabric cold entry: `verifyFirstJoinGpu -PassetsDir=/assets -PassetIndex=<index>`.
- Every Fabric target: `verifyResourceGpu -PassetsDir=/assets -PassetIndex=<index>` renders both settings languages without the full Fabric API bundle. Release JARs embed the target's official resource-loader module and its API-base dependency where needed.
- Real dual-backend proxy transfer lifecycle: `tests/serverAcceptance` (Velocity `3.4.0-SNAPSHOT` + two dedicated Fabric Minecraft servers for `A -> B -> A` toggles, kick, cancel, and reconnect).

Use the target's existing assets arguments where required. GPU checks use isolated saves. The retained Forge production runner is `tests/platforms/forge-legacy/production/run_prod_matrix.py`; it currently requires local launch manifests and dependencies in `build/prod-forge-compat`. Its captured-packet TCP fixture is not a dedicated Minecraft server or a full backend proxy, so its results must be described as scoped protocol tests.

### 1.3 acceptance summary

The Preload Mode rollout has 18/18 build/check and 18/18 world-GPU smoke results (17 GPU results retained from the preceding parallel run; Forge 1.16.5 rebuilt and rerun). The Java 8 smoke additionally requires mounted saved terrain and actual movement before promotion. Forge 1.16.5 releases temporary placeholder bindings before boot teardown and centers its chunk cache at the saved position; the final run mounted 81 chunks before promotion. The multiplayer, third-party, and standalone-resource results below are previously recorded coverage, not rerun by this smoke continuation.

- **Full 18-target build & headless matrix**: all 18 Gradle targets pass `build check` on their respective minimum runtimes (Java 8 for Forge 1.16.5, Java 17 for 1.18.2–1.20.1, Java 21 for 1.21.1–1.21.11, Java 25 for 26.1–26.3), including Mixin transformation, behavior checks, and release metadata/bytecode/isolation verification.
- **Preload Mode & in-place promotion**: shared Java 8 primitives (`AnvilRegionReader`, `PreloadMotionState`, locked `PlaceholderControls`) and versioned `WorldPreloadPlatform` adapters execute across all targets; GPU smoke suites exercise settings rendering, world create/save, Preload Mode reopen with early look/sprint/jump and locked flight toggle, in-place promotion, and zero snap-back or NLS fallback.
- **Multiplayer & proxy transfers**: NeoForge 1.21.1 and 1.21.11 pass dedicated-server and real Velocity dual-backend `A -> B -> A` transfer suites (with `loadNewWorld` on/off, kick, cancellation, reconnect, and zero placeholder-phase movement packets); Fabric 1.20.1, 1.21.1, and 1.21.11 pass dedicated-server mandatory lifecycles; all three 26.3 loaders pass integrated-server single-movement-per-tick regression.
- **Compatibility & resources**: all 32 legacy third-party compatibility cohorts across Fabric, NeoForge, and Forge pass on their minimum JVMs without NLS fallback (including BadOptimizations retained saving on a 21-mod Fabric 1.20.1 stack and deterministic cursor-callback verification on Forge 1.20.1); all six Fabric targets pass standalone English/Chinese settings GPU rendering without an external Fabric API bundle.
- **Recorded scope boundaries**: shaderpack rendering correctness was not exercised (no shaderpack selected), Dynamic FPS compatibility runs kept the mod enabled with an isolated background FPS override, and Forge legacy multiplayer checks use a captured-packet TCP fixture rather than a full proxy.

### 1.3 renderer compatibility follow-up

`SodiumWarmupTargets` probes the manager, build context and cache independently without initializing classes. A successful warmup does not prove terrain is visible. Check rendered sections, light and screenshots separately. These samples do not replace the historical matrix or guarantee all combinations.

Sodium samples that passed creation, save and preload reopen with no full terrain reload after promotion:

| Minecraft | Fabric | NeoForge |
|---|---|---|
| 26.1 and 26.1.1 | 0.8.9 | 0.8.9 |
| 26.1.2 | 0.9.4 | 0.9.2 |
| 26.2 | 0.9.4 | 0.9.1 |
| 26.3 | 0.9.4 | 0.9.4; separately 0.9.3 + Iris 1.12.3 |

- **Rendering**: Some early frames showed only sky before terrain appeared. No shaderpack was selected. Forge 26.x ran without third-party mods.
- **Legacy Forge**: Embeddium and Rubidium each resolved all three warmup roles on 1.16.5, 1.18.2, 1.19.2 and 1.20.1. On 1.16.5 and 1.18.2, each renderer also passed with Oculus and RoadRunner or Radium respectively. Rebuild the probes with `build_probes.py` before `run_prod_matrix.py cohort-mandatory`. The probe checks preload lighting, visible terrain and a 96-block trip out and back at four-chunk view distance. Set `-Dnls.probe.screenshots=true` on the test JVM for screenshots. Frame gaps from concurrent tests are not an FPS benchmark.
- **Local dedicated servers**: Fabric 1.20.1, 1.21.1 and 1.21.11 and NeoForge 1.21.1 completed Overworld → Nether → Overworld transfers with Sodium. The Fabric 1.20.1 and NeoForge 1.21.1 stacks included 21 and 17 third-party JARs including dependencies. This checks same-protocol joins, not translation, replay or online authentication.
- **Forge dedicated servers**: On 1.16.5, the eight-mod stack including ViaForge passed saved-server entry with `joinServer` both off and on. On 1.18.2, Embeddium + Oculus + Radium passed entry. Both clients transferred to the Nether and back by command and reconnected. Some Nether views were obstructed; server logs confirmed the dimension changes. These tests do not exercise natural portals.
- **Failures reproduced without NLS**: Sodium 0.9.4 failed during MixinExtras transformation on NeoForge 26.1.2.109 and 26.2.0.88. NeoForge 21.11.45 + Sodium 0.8.14 failed in `ShaderChunkRenderer.begin` with the development B3D validation layer enabled. With that layer off, the latter passed creation, save and reopen with NLS.
- **OpenGL diagnostics**: Forge 1.18.2 with Embeddium 0.3.18, Oculus 1.6.4 and Radium 0.7.10 logged `glUnmapBuffer GL_INVALID_OPERATION` on dimension changes with and without NLS. Both clients rendered terrain and reconnected. Forge 1.19.2 with Embeddium also logged this error; no matching control was run there.
- **Binary mismatch**: Sodium 0.8.9 calls a four-argument `SectionRenderingContext` constructor, but NeoForge 26.1.2.109 supplies only three arguments. This pairing failed during chunk meshing.

### Historical 26.3 environment findings

The 1.2 baseline completed 26.3 GPU and create/save/reopen checks with `-PsmokeJvmArgs=-XX:-TieredCompilation`. On the tested Windows/AMD RX 580 system, default HotSpot tiered compilation intermittently produced native exits (`0xC0000005`, `0xC0000374`, `0xC0000409`) in both modded and control runs. Debugger captures implicated C1/runtime resolution interacting with Minecraft's SDL3 runtime; disabling C1 removed those exits in 42 consecutive runs. This opt-in test flag is not a default game requirement or proof that new 1.3 scenarios passed.

Earlier NeoForge 26.3 checks found Iris `1.11.7`/Sodium `0.9.2` extraction failure even without NLS, while Sodium `0.9.3` rejected that Iris version. Forge Cubes Without Borders `5.0.0+26.3` was rejected by Forge `66.1.9` for its `@OnlyIn` entrypoint. Upstream checks were preserved; those combinations were not accepted as compatible.
