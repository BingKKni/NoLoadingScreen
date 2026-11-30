# NoLoadingScreen (NLS, No Loading Screen)

<p align="center">
  <img src="src/main/resources/assets/noloadingscreen/icon.png" alt="NoLoadingScreen icon" width="128">
  <img src="image/banner.png" alt="NoLoadingScreen Banner" width="850">
</p>

**English** | [简体中文](README_zh-CN.md)

[![build](https://github.com/BingKKni/NoLoadingScreen/actions/workflows/build.yml/badge.svg)](https://github.com/BingKKni/NoLoadingScreen/actions/workflows/build.yml)
[![Minecraft](https://img.shields.io/badge/Minecraft-26.1.x%20%7C%2026.2%20%7C%2026.3%20%7C%201.21.10%20%7C%201.21.11-brightgreen)](docs/VERSIONS.md)
[![Loaders](https://img.shields.io/badge/Loader-Fabric%20%2F%20NeoForge%20%2F%20Forge-dbd0b4)](docs/VERSIONS.md)
[![Environment](https://img.shields.io/badge/Environment-Client-blue)]()
[![License](https://img.shields.io/badge/License-Project%20License-orange)](LICENSE)

**Stop staring at loading screens while waiting to enter a world.**

NoLoadingScreen is a client-only Forge / Fabric / NeoForge mod. It hides Minecraft's "Loading terrain" and "Reconfiguring" screens when creating or joining a world, changing dimensions, or switching servers. Instead, it displays an observable placeholder world or the world you just left, so chunks can appear in front of you as they arrive.

> NoLoadingScreen primarily changes how loading is presented and when the client enters the world, while also optimizing parts of the world-loading process.

## Features
![](image/not_installed.png)
![](image/installed.png)

- Replaces loading screens and black frames with a free-look void placeholder!
- Keeps the world you just left visible while switching servers!
- Optionally retain the world after a kick or unexpected disconnect (off by default).

## Installation

Choose the matching loader. **The `26.1.x` JAR works on 26.1, 26.1.1 and 26.1.2; different loaders still require different JARs.**

| Minecraft | Loader | Java |
|---|---|---|
| 26.1.x (26.1 / 26.1.1 / 26.1.2) | Fabric / NeoForge / Forge | 25 |
| 26.2 | Fabric / NeoForge / Forge | 25 |
| 26.3 | Fabric (NeoForge and Forge have not published 26.3 builds yet) | 25 |
| 1.21.10 | NeoForge 21.10.64 | 21 |
| 1.21.11 | NeoForge 21.11.45 | 21 |

Pinned loader versions and artifacts for each version are listed in the [version matrix](docs/VERSIONS.md). Fabric requires Loader >=0.19.3 (26.3 was built and tested with 0.19.5).

1. Install [Fabric Loader](https://fabricmc.net/use/installer), [NeoForge](https://neoforged.net/), or [Forge](https://files.minecraftforge.net/) for your target.
2. Obtain the matching artifact from [Releases](https://github.com/BingKKni/NoLoadingScreen/releases), or build it using the [support/build matrix](docs/VERSIONS.md). All release JARs use the `NoLoadingScreen-version-loader-minecraft.jar` format, for example `NoLoadingScreen-1.2-Fabric-26.1.x.jar`.
3. Place the file in `.minecraft/mods/`.

This mod only needs to be installed on the client. Servers do not need it.

Fabric optionally uses [Mod Menu](https://modrinth.com/mod/modmenu). NeoForge and Forge expose the same settings in their Mod lists. The configuration file can also be edited directly.

## Configuration

Open the settings screen through Fabric Mod Menu, the NeoForge Mod list, or the Forge Mod list, or edit `.minecraft/config/noloadingscreen.json`.

| Option | Default | Description |
|:--|:--:|:--|
| Enable Mod | On | Master switch; disabling it restores vanilla behavior |
| Move While Loading | On | Walk, sprint and jump |
| Flight & Noclip | Off | Override flight permissions locally; pass through walls only while flying |
| Loading Overlay | On | Vanilla status text and progress bar |
| Keep World on Kick | Off | Keep a disposable scene after an unexpected multiplayer disconnect |
| Server Join Timeout | 30 s | 3–60 seconds or Unlimited |

## Compatibility

NeoForge 1.21.10 / 1.21.11 use Sodium 0.7.3 / 0.8.14 and ViaForge 4.3.1 / 4.3.2; these combinations have been tested. The optional optimization-mod matrix, exact versions, build commands, and validation limits are documented in the [NeoForge notes](docs/NEOFORGE.md).

The following existing results concern **Fabric 26.2**:

- Compatibility has been tested with Sodium `0.9.2+mc26.2`, ViaFabricPlus `4.6.1`, and ViaFabricPlus `5.0.1`; compatibility with other Minecraft or mod versions is not guaranteed.
- Sodium's private scheduling hooks are enabled per target for the exact verified build: `0.9.2+mc26.3` (Fabric 26.3), `0.9.2+mc26.1.2` (Fabric/NeoForge 26.1.2), `0.8.9+mc26.1.1` (Fabric/NeoForge 26.1 and 26.1.1) and `0.9.2+mc26.2` (Fabric/NeoForge 26.2). Other builds keep Sodium's native scheduling.
- Other tested mods include Iris 1.11.4, ImmediatelyFast 1.16.4, Lithium 0.25.3, FerriteCore 9.0.0, EntityCulling 1.10.5, MoreCulling 1.8.1, Dynamic FPS 3.11.9, Sodium Extra 0.9.4, BadOptimizations 2.4.1, Particle Core 0.3.3, ModernFix 5.27.22 (NeoForge 26.1.2) and RRLS 5.2.8.

## Known Behavior

- Startup warm-up adds time to client startup completion and does not guarantee a stutter-free world entry.
- Background meshing and frame budgets do not guarantee zero stalls: individual packet handlers, renderer teardown, GPU uploads, drivers, and resource reloads may still block. Loading protection continues for five seconds after early readiness; stages over 100 ms are reported in limited `[loading-work]` diagnostics. See [the findings and limits](docs/LOADING_IMPROVEMENTS.zh-CN.md).
- The mod releases the client readiness gate immediately, so the screen may briefly appear empty before chunks arrive. This is expected.
- Early placeholders use independently prepared vanilla registries asynchronously; until they are ready, or if placeholder creation fails, the corresponding vanilla loading screen remains available. See [the implementation and limits](docs/LOADING_IMPROVEMENTS.zh-CN.md).
- Although the mod was deliberately developed with multiplayer anti-cheat compatibility in mind, such as not fabricating packets and keeping processing synchronized, it cannot guarantee that an anti-cheat system will not detect or flag it. Reports from real multiplayer testing are welcome, including rubber-banding or repeated camera resets after installing the mod.

## Technical Details

Interested in the loading state machine, placeholder world, packet safety, Mixin injection points, and measured results? Read
[Implementation Details and Measurements](docs/TECHNICAL_DETAILS.md).

## Building From Source

```bash
./gradlew build
```

The root command still builds Fabric 26.2, with the artifact in `build/libs/`. Other targets use separate `-p platforms/<loader>-<minecraft>` builds; see the [build matrix and artifact names](docs/VERSIONS.md). Builds run the applicable headless regression and artifact checks. See the [transfer-fix testing guide](docs/TESTING.zh-CN.md) for in-game testing.

## License

[NoLoadingScreen Project License](LICENSE) (c) 2026 BingKKni ([BingKKni](https://github.com/BingKKni))