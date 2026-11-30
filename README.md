# NoLoadingScreen (NLS)

<p align="center">
  <img src="image/banner.png" alt="NoLoadingScreen Banner" width="850">
</p>

<p align="center">
  <strong>English</strong> | <a href="README_zh-CN.md">简体中文</a>
</p>

<p align="center">
  <a href="https://github.com/BingKKni/NoLoadingScreen/actions/workflows/build.yml"><img src="https://github.com/BingKKni/NoLoadingScreen/actions/workflows/build.yml/badge.svg" alt="build"></a>
  <a href="docs/TECHNICAL_DETAILS.md"><img src="https://img.shields.io/badge/Minecraft-26.1.x%20%7C%2026.2%20%7C%2026.3%20%7C%201.21.11-brightgreen" alt="Minecraft"></a>
  <a href="docs/TECHNICAL_DETAILS.md"><img src="https://img.shields.io/badge/Loader-Fabric%20%2F%20NeoForge%20%2F%20Forge-dbd0b4" alt="Loaders"></a>
  <img src="https://img.shields.io/badge/Environment-Client-blue" alt="Environment">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Project%20License-orange" alt="License"></a>
</p>

**Say goodbye to staring at "Loading terrain" screens—make switching worlds feel effortless.**

NoLoadingScreen is a **client-only** mod for Fabric, NeoForge, and Forge. It hides Minecraft's loading and reconnecting screens when entering or saving singleplayer worlds, stepping through portals, or hopping between multiplayer sub-servers. Instead of cutting to a blank waiting screen, the world stays right in front of you while chunks appear.

> NoLoadingScreen only improves how loading looks and feels—it never messes with how your game communicates with servers.

## What It Does

![](image/not_installed.png)
![](image/installed.png)

- **Smooth Singleplayer Transitions**: Enter worlds, travel to the Nether or End, and save & quit without getting interrupted by loading panels—just watch the world load around you.
- **Seamless Multiplayer Server Hopping**: When switching sub-servers or dimensions, the world you just left stays on screen until the new one is ready. Chat history, on-screen titles, and bottom bar messages carry over smoothly instead of cutting off.
- **Plug-and-Play & Server-Friendly**: Install it on your client only (servers don't need it). First-time connections to a server still use vanilla's normal join screen, and every switch after that becomes seamless automatically.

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
| 1.21.11 | NeoForge | `>= 21.11.45` | 21 |

1. Install [Fabric Loader](https://fabricmc.net/use/installer), [NeoForge](https://neoforged.net/), or [Forge](https://files.minecraftforge.net/) meeting the version listed above.
2. Grab the matching JAR from [Releases](https://github.com/BingKKni/NoLoadingScreen/releases) (for example, `NoLoadingScreen-1.2-Fabric-26.1.x.jar`).
3. Drop the JAR into your `.minecraft/mods/` folder and launch the game.

## Settings

You can tweak settings anytime in-game with `/nls` (also `/noloadingscreen` or `/noloadscreens`), via [Mod Menu](https://modrinth.com/mod/modmenu) on Fabric, through the Mods screen on NeoForge / Forge, or by editing `.minecraft/config/noloadingscreen.json`.

| Option | Default | What It Does |
|:--|:--:|:--|
| Enable Mod | On | Master switch—turn it off anytime to restore vanilla loading screens |
| Loading Overlay | Off | Shows small loading status text (and progress bar in singleplayer) while keeping the loading screen hidden |

## Compatibility

Plays nicely out of the box with popular performance, shader, and utility mods:

- **Visuals & Performance**: Sodium, Iris, ImmediatelyFast, Sodium Extra, Reese's Sodium Options, MoreCulling, EntityCulling, Particle Core, WaveyCapes
- **Optimization**: Lithium, FerriteCore, ModernFix (NeoForge), BadOptimizations, Dynamic FPS, Remove Reloading Screen (RRLS)
- **Multiplayer & Menus**: ViaFabricPlus (Fabric), ViaForge (NeoForge 1.21.11), Mod Menu (Fabric), Cloth Config

## Good to Know

- When entering a singleplayer world, the view may briefly look empty for a moment while nearby terrain finishes loading—that's completely normal.
- Your first join to a multiplayer server uses vanilla's connect screen; once you're in, sub-server transfers and portal jumps become seamless automatically.
- Sending chat messages or commands is briefly paused during a transition so nothing gets sent accidentally mid-switch.
- Although the mod stays gentle and respects vanilla networking, every multiplayer server has its own anti-cheat setup—if you spot anything unusual on a server, feel free to open an issue!

## For Developers

Curious about how it works under the hood, build commands, or the full compatibility matrix? Check out [Technical Details](docs/TECHNICAL_DETAILS.md).

## License

[NoLoadingScreen Project License](LICENSE) (c) 2026 BingKKni ([BingKKni](https://github.com/BingKKni))
