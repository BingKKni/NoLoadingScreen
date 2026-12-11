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

**Say goodbye to staring at "Loading terrain" screens—make switching worlds feel effortless.**

NoLoadingScreen is a **client-only** mod for Fabric, NeoForge, and Forge. It hides Minecraft's loading and reconnecting screens when entering or saving singleplayer worlds, stepping through portals, or hopping between multiplayer sub-servers. Instead of cutting to a blank waiting screen, the world stays right in front of you while chunks appear.

## What It Does

![](image/not_installed.png)
![](image/installed.png)

- **Smooth Singleplayer Transitions**: Enter worlds, travel to the Nether or End, and save & quit without getting interrupted by loading panels—just watch the world load around you.
- **Seamless Multiplayer Server Hopping**: When switching sub-servers or dimensions, the world you just left stays on screen until the new one is ready. Chat history, on-screen titles, and bottom bar messages carry over smoothly instead of cutting off.
- **Choose Your Transitions**: Separate switches control entering or creating singleplayer worlds, loading new dimensions/worlds, saving, first server joins, and multiplayer world changes—with a dedicated sub-menu to toggle the loading info overlay per scenario.
- **Preload Mode (On by Default)**: Preloads nearby chunks while entering an existing singleplayer world so you can look around, walk, sprint, and jump right away; when creating a new world, displays the first generated spawn terrain right away for look-around preview before smoothly syncing server rules and time.

## Installation

Pick the download that matches your Minecraft version and mod loader.
**Tip:** The `26.1.x` JAR works on `26.1`, `26.1.1`, and `26.1.2`—just make sure you pick the right loader!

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

1. Install [Fabric Loader](https://fabricmc.net/use/installer), [NeoForge](https://neoforged.net/), or [Forge](https://files.minecraftforge.net/) meeting the version listed above.
2. Grab the matching JAR from [Releases](https://github.com/BingKKni/NoLoadingScreen/releases) (for example, `NoLoadingScreen-1.3-Fabric-1.20.1.jar`).
3. Drop the JAR into your `.minecraft/mods/` folder and launch the game.

## Settings

You can tweak settings anytime in-game with `/nls` (also `/noloadingscreen` or `/noloadscreens`, with Tab completion), via [Mod Menu](https://modrinth.com/mod/modmenu) on Fabric, through the Mods screen on NeoForge / Forge, or by editing `.minecraft/config/noloadingscreen.json`.

| Option | Default | What It Does |
|:--|:--:|:--|
| Enable Mod | On | Master switch for all loading scenarios |
| Loading Overlay (Sub-menu) | On for Enter/Create/First Join; Off for others | Per-scenario toggle for the vanilla loading info overlay; locks to On when its parent feature is disabled |
| Load World (Sub-menu) | Enter World On / Create World On | Separately hides loading screens when entering an existing world or creating a new world |
| Preload Mode | On | Shows singleplayer terrain early (walk/look on existing saves, look-around preview on new worlds); requires Enter or Create World |
| Load New Dimension/World | On | Hides loading screens when loading a new singleplayer dimension or world |
| Save World | On | Keeps the current singleplayer world visible until saving finishes |
| Join Server | Off | Hides loading screens on the first multiplayer connection |
| Load New World | On | Retains the old view during multiplayer dimension and backend server changes |

The options are grouped into master, singleplayer, and multiplayer settings. An active transition finishes with its original settings; changes apply to the next transition. Preload Mode changes how singleplayer worlds load; if you experience mod conflicts, you can disable it without turning off Load World.

## Compatibility

Compatibility work covers these mods where releases exist for your Minecraft version and loader:

- **Visuals & Performance**: Sodium, Iris, ImmediatelyFast, Sodium Extra, Reese's Sodium Options, MoreCulling, EntityCulling, Particle Core, WaveyCapes
- **Optimization**: Lithium, FerriteCore, ModernFix, BadOptimizations, Dynamic FPS, Remove Reloading Screen (RRLS)
- **Replay & Recording**: ReplayMod, ReForgedPlay, Flashback (yields cleanly during replay playback/scrubbing while keeping recordings intact)
- **Multiplayer & Menus**: ViaFabricPlus (Fabric), ViaForge (Forge / NeoForge where available), Mod Menu (Fabric), Cloth Config

## Good to Know

- When entering a singleplayer world, the view may briefly look empty for a moment while nearby terrain finishes loading—that's completely normal.
- First server joins use vanilla's connection screen unless you enable Join Server. Authentication, resource-pack prompts, errors, and cancellation remain available.
- Sending chat messages or commands is briefly paused during a transition so nothing gets sent accidentally mid-switch.
- Although the mod stays gentle and respects vanilla networking, every multiplayer server has its own anti-cheat setup—if you spot anything unusual on a server, feel free to open an issue!

## For Developers

Curious about how it works under the hood, build commands, or the full compatibility matrix? Check out [Technical Details](docs/TECHNICAL_DETAILS.md).

## License

[NoLoadingScreen Project License](LICENSE) (c) 2026 BingKKni ([BingKKni](https://github.com/BingKKni))
