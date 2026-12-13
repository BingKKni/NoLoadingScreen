# NoLoadingScreen (NLS)

<p align="center">
  <img src="image/banner.png" alt="NoLoadingScreen Banner" width="850">
</p>

<p align="center">
  <strong>English</strong> | <a href="README_zh-CN.md">简体中文</a>
</p>

<p align="center">
  <a href="https://github.com/BingKKni/NoLoadingScreen/actions/workflows/build.yml"><img src="https://github.com/BingKKni/NoLoadingScreen/actions/workflows/build.yml/badge.svg" alt="build"></a>
  <a href="docs/TECHNICAL_DETAILS.md"><img src="https://img.shields.io/badge/Minecraft-1.16.5%20to%2026.3-brightgreen" alt="Minecraft"></a>
  <a href="docs/TECHNICAL_DETAILS.md"><img src="https://img.shields.io/badge/Loader-Fabric%20%2F%20NeoForge%20%2F%20Forge-dbd0b4" alt="Loaders"></a>
  <img src="https://img.shields.io/badge/Environment-Client-blue" alt="Environment">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Project%20License-orange" alt="License"></a>
</p>

NoLoadingScreen is a **client-only** mod for Fabric, NeoForge, and Forge. It skips the "Loading terrain" and "Reconfiguring" screens when entering or saving singleplayer worlds, traveling through portals, or switching multiplayer sub-servers. Instead of cutting to a blocked waiting screen, the game keeps the world on screen while chunks load.

## What It Does

### Entering & Creating Singleplayer Worlds

With **Preload Mode** (on by default), entering an existing save loads nearby chunks from disk while the internal server starts, so you can look around, walk, sprint, and jump right away.

<p align="center">
  <img src="image/en/enter_world.png" alt="Singleplayer Enter World Comparison" width="850">
</p>

When creating a new world, spawn chunks appear for look-around preview as soon as they finish generating, then hand over once server rules and world time sync.

<p align="center">
  <img src="image/en/create_world.png" alt="Singleplayer Create World Comparison" width="850">
</p>

### Multiplayer Sub-Server & Dimension Switching

When switching sub-servers or dimensions on a multiplayer network, the world you just left remains visible and interactive until the new server is ready. Chat history, screen titles, and actionbar messages carry over instead of cutting off.

<p align="center">
  <img src="image/en/multiplayer_hop.png" alt="Multiplayer Switching Comparison" width="850">
</p>

### Dimension Portals & Saving

Crossing Nether or End portals transitions straight into the destination dimension, and saving a singleplayer world keeps your view visible until saving finishes.

<p align="center">
  <img src="image/en/dimension_portal.png" alt="Dimension Portal Comparison" width="850">
</p>

<p align="center">
  <img src="image/en/save_world.png" alt="Save World Comparison" width="850">
</p>

## Installation

Pick the download matching your Minecraft version and mod loader. The `26.1.x` JAR works across `26.1`, `26.1.1`, and `26.1.2`.

| Minecraft | Loader | Required Loader Version | Java |
|---|---|---|---|
| 26.1.x (26.1 / 26.1.1 / 26.1.2) | Fabric | `>= 0.19.3` | 25 |
| 26.1.x (26.1 / 26.1.1 / 26.1.2) | NeoForge | `>= 26.1.0.19-beta` / `>= 26.1.1.15-beta` / `>= 26.1.2.109` | 25 |
| 26.1.x (26.1 / 26.1.1 / 26.1.2) | Forge | `>= 62.0.9` / `>= 63.0.2` / `>= 64.1.3` | 25 |
| 26.2 | Fabric | `>= 0.19.3` | 25 |
| 26.2 | NeoForge | `>= 26.2.0.88` | 25 |
| 26.2 | Forge | `>= 65.1.3` | 25 |
| 26.3 | Fabric | `>= 0.19.5` | 25 |
| 26.3 | NeoForge | `>= 26.3.0.76` | 25 |
| 26.3 | Forge | `>= 66.0.0` | 25 |
| 1.21.11 | Fabric | `>= 0.19.3` | 21 |
| 1.21.11 | NeoForge | `>= 21.11.45` | 21 |
| 1.21.1 | Fabric | `>= 0.19.3` | 21 |
| 1.21.1 | NeoForge | `>= 21.1.268` | 21 |
| 1.20.1 | Fabric | `>= 0.19.3` | 17 |
| 1.20.1 | Forge | `>= 47.4.0` | 17 |
| 1.19.2 | Forge | `>= 43.4.0` | 17 |
| 1.18.2 | Forge | `>= 40.3.0` | 17 |
| 1.16.5 | Forge | `>= 36.2.34` | 8 |

1. Install [Fabric Loader](https://fabricmc.net/use/installer), [NeoForge](https://neoforged.net/), or [Forge](https://files.minecraftforge.net/) at or above the version listed above.
2. Download the matching JAR from [Releases](https://github.com/BingKKni/NoLoadingScreen/releases) (for example, `NoLoadingScreen-1.3.1-Fabric-1.20.1.jar`).
3. Put the JAR into `.minecraft/mods/` and launch the game.

## Settings

Open the settings screen anytime with `/nls` (also `/noloadingscreen` or `/noloadscreens`, with Tab completion), through [Mod Menu](https://modrinth.com/mod/modmenu) on Fabric, through the Mods menu on NeoForge or Forge, or by editing `.minecraft/config/noloadingscreen.json`.

| Option | Default | What It Does |
|:--|:--:|:--|
| Enable Mod | On | Master switch for all loading scenarios |
| Loading Overlay (Sub-menu) | On for Enter/Create/First Join; Off for others | Per-scenario toggle for the vanilla loading info overlay; locks to On while its parent feature is disabled |
| Load World (Sub-menu) | Enter World On / Create World On | Separately hides loading screens when entering an existing world or creating a new world |
| Preload Mode | On | Shows singleplayer terrain early (walk and look on existing saves, look-around preview on new worlds); requires Enter or Create World |
| Load New Dimension/World | On | Hides loading screens when loading a new singleplayer dimension or world |
| Save World | On | Keeps the current singleplayer world visible until saving finishes |
| Join Server | Off | Hides loading screens on the first multiplayer connection |
| Load New World | On | Keeps the old view on screen during multiplayer dimension and backend server changes |

Settings are grouped into master, singleplayer, and multiplayer sections. Any transition already in progress finishes with its starting settings, and changes take effect on the next transition. If Preload Mode conflicts with another mod, you can disable it without turning off Load World.

## Compatibility

Compatibility support covers these mods where versions exist for your Minecraft release and loader:

- **Rendering & Visuals**: Sodium, Iris, ImmediatelyFast, Sodium Extra, Reese's Sodium Options, MoreCulling, EntityCulling, Particle Core, WaveyCapes, plus Embeddium, Rubidium, and Oculus on Forge (1.16.5–1.20.1)
- **Performance**: Lithium, FerriteCore, ModernFix, BadOptimizations, Dynamic FPS, Remove Reloading Screen (RRLS), plus Radium and RoadRunner on Forge (1.16.5–1.20.1)
- **Replay & Recording**: ReplayMod, ReForgedPlay, Flashback (yields during replay playback, seeking, and export while leaving recording intact)
- **Gameplay**: Tweakeroo (Fabric, with a matching version of MaLiLib)
- **Multiplayer & Menus**: ViaFabricPlus (Fabric), ViaForge (Forge / NeoForge where available), Mod Menu (Fabric), Cloth Config

## Notes

- Preload Mode loads nearby terrain from disk when opening an existing save; during the opening frames, when generating a new world, or if Preload Mode is turned off, briefly seeing sky before chunks appear is normal.
- Initial server connections keep the vanilla connection screen unless Join Server is enabled. Authentication, resource-pack prompts, error screens, and cancellation remain available.
- Sending chat messages or commands is paused during an active transition to prevent accidental input mid-switch.
- Multiplayer anti-cheat rules vary by server. If you run into unexpected behavior on a specific server, please open an issue with the details.

## For Developers

Implementation notes, build commands, and the verification matrix are documented in [Technical Details](docs/TECHNICAL_DETAILS.md).

## License

[NoLoadingScreen Project License](LICENSE) (c) 2026 BingKKni ([BingKKni](https://github.com/BingKKni))
