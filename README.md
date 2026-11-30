# NoLoadingScreen (NLS, No Loading Screen)

<p align="center">
  <img src="src/main/resources/assets/noloadingscreen/icon.png" alt="NoLoadingScreen icon" width="128">
  <img src="image/banner.png" alt="NoLoadingScreen Banner" width="850">
</p>

**English** | [简体中文](README_zh-CN.md)

[![build](https://github.com/BingKKni/NoLoadingScreen/actions/workflows/build.yml/badge.svg)](https://github.com/BingKKni/NoLoadingScreen/actions/workflows/build.yml)
[![Minecraft](https://img.shields.io/badge/Minecraft-26.1.x%20%7C%2026.2%20%7C%2026.3%20%7C%201.21.11-brightgreen)](docs/TECHNICAL_DETAILS.md)
[![Loaders](https://img.shields.io/badge/Loader-Fabric%20%2F%20NeoForge%20%2F%20Forge-dbd0b4)](docs/TECHNICAL_DETAILS.md)
[![Environment](https://img.shields.io/badge/Environment-Client-blue)]()
[![License](https://img.shields.io/badge/License-Project%20License-orange)](LICENSE)

**Stop staring at loading screens while waiting to enter a world.**

NoLoadingScreen is a client-only Fabric / NeoForge / Forge mod. It removes Minecraft's "Loading terrain" and "Reconfiguring" screens when entering or saving singleplayer worlds, changing dimensions, or switching multiplayer servers, letting the world stay visible while chunks load in front of you.

> NoLoadingScreen changes how loading is presented and spreads heavy loading work across frames without fabricating, dropping, or reordering protocol packets.

## Features
![](image/not_installed.png)
![](image/installed.png)

- Replaces singleplayer loading, dimension change, and world-saving screens with an interactive world view.
- Keeps the world you just left visible across multiplayer server switches and dimension changes, while keeping chat, titles, and action bar animations smooth.
- Leaves your first connection to a remote server on vanilla's connect screen, then accelerates all subsequent server switches automatically.

## Installation

Choose the matching loader. **The `26.1.x` JAR works on 26.1, 26.1.1, and 26.1.2; different loaders still require different JARs.**

| Minecraft | Loader | Java |
|---|---|---|
| 26.1.x (26.1 / 26.1.1 / 26.1.2) | Fabric / NeoForge / Forge | 25 |
| 26.2 | Fabric / NeoForge / Forge | 25 |
| 26.3 | Fabric | 25 |
| 1.21.11 | NeoForge 21.11.45 | 21 |

Pinned loader versions and release JAR names are listed in [Technical Details](docs/TECHNICAL_DETAILS.md). Fabric requires Loader >=0.19.3 (26.3 requires >=0.19.5).

1. Install [Fabric Loader](https://fabricmc.net/use/installer), [NeoForge](https://neoforged.net/), or [Forge](https://files.minecraftforge.net/) for your target version.
2. Download the matching JAR from [Releases](https://github.com/BingKKni/NoLoadingScreen/releases), for example `NoLoadingScreen-1.2-Fabric-26.1.x.jar`.
3. Place the JAR in `.minecraft/mods/`.

This mod only needs to be installed on the client. Servers do not need it.

## Configuration

Open the settings screen through [Mod Menu](https://modrinth.com/mod/modmenu) (Fabric), the Mod list (NeoForge / Forge), the in-game `/nls` command (`/noloadingscreen`, `/noloadscreens`), or edit `.minecraft/config/noloadingscreen.json`.

| Option | Default | Description |
|:--|:--:|:--|
| Enable Mod | On | Master switch; turning it off restores vanilla behavior |
| Loading Overlay | Off | Keep vanilla loading status text (and progress bar in singleplayer) while loading screens are hidden |

## Compatibility

NoLoadingScreen coordinates with popular optimization and utility mods without hardcoding mod versions or modifying their internals:

- **Rendering & Culling**: Sodium, Iris, ImmediatelyFast, Sodium Extra, Reese's Sodium Options, MoreCulling, EntityCulling, Particle Core, WaveyCapes
- **Logic, Memory & Loading**: Lithium, FerriteCore, ModernFix (NeoForge), BadOptimizations, Dynamic FPS, Remove Reloading Screen (RRLS)
- **Protocol & Config**: ViaFabricPlus (Fabric), ViaForge (NeoForge 1.21.11), Mod Menu (Fabric), Cloth Config

## Known Behavior

- While singleplayer chunks are still arriving, the screen may briefly look empty before terrain appears. This is expected.
- First-time connection to a remote multiplayer server uses the vanilla connection and loading screens; server switches and dimension changes after joining stay seamless.
- Outgoing chat messages and commands are blocked during active loading transitions so nothing is accidentally sent mid-transfer.
- Although the mod is designed for multiplayer safety (never fabricating, dropping, or reordering packets), anti-cheat behavior varies by server; reports from live testing are welcome.

## Technical Details & Building

Architecture, full build/verification matrix, compatibility details, and the in-game test checklist are documented in [Technical Details](docs/TECHNICAL_DETAILS.md).

```bash
./gradlew build
```

## License

[NoLoadingScreen Project License](LICENSE) (c) 2026 BingKKni ([BingKKni](https://github.com/BingKKni))
