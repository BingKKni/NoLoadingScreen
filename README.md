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

NoLoadingScreen is a **client-only** mod for Fabric, NeoForge, and Forge. It removes loading screens so entering, switching, and saving worlds flow smoothly without breaking your pace.

## Side-by-Side Comparisons

Each clip shows vanilla Minecraft on the left and NoLoadingScreen on the right. Some clips have part of the wait trimmed for brevity; actual loading times vary by hardware and world.

### Entering a Singleplayer World

With **Preload Mode**, opening an existing save lets you see the world and start walking, sprinting, and jumping right away while loading finishes.

> Please turn off Preload Mode in technical Minecraft modpacks and heavy modpacks to avoid unexpected issues.

<p align="center">
  <img src="image/enter_world.gif" alt="Opening the same save with vanilla on the left and Preload Mode showing terrain first on the right" width="850">
</p>

When creating a new world, **Preload Mode** lets you preview the spawn terrain early and look around until the world finishes loading.

### Switching Sub-Servers

When switching between servers on a network, the world you left stays visible until the next one is ready. Chat history, screen titles, and action bar messages carry over smoothly while loading.

<p align="center">
  <img src="image/multiplayer_hop.gif" alt="Side-by-side comparison of switching servers in vanilla Minecraft versus with NoLoadingScreen" width="850">
</p>

### Going Through Portals

When going through a Nether or End portal, NoLoadingScreen also removes the loading screen—you can keep moving in your current world until the destination finishes loading and switches over cleanly.

<p align="center">
  <img src="image/dimension_portal.gif" alt="Going through a Nether portal, where only the vanilla side on the left shows the loading screen" width="850">
</p>

## Installation

Pick the download matching your Minecraft version and mod loader. The `26.1.x` JAR works across `26.1`, `26.1.1`, and `26.1.2`.

| Minecraft | Loader | Required Loader Version | Java |
|:---:|:---:|:---:|:---:|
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
3. Put the JAR into `.minecraft/mods/` and launch the game to play.

## Settings

Run `/nls` (or `/noloadingscreen` / `/noloadscreens`) in-game to open the settings screen, or open NoLoadingScreen's config page from your mod list.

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

## Compatibility

NoLoadingScreen is compatible with the following mods:

- **Rendering & Visuals**: Sodium, Iris, ImmediatelyFast, Sodium Extra, Reese's Sodium Options, MoreCulling, EntityCulling, Particle Core, WaveyCapes, plus Embeddium, Rubidium, and Oculus on Forge (1.16.5–1.20.1)
- **Performance**: Lithium, FerriteCore, ModernFix, BadOptimizations, Dynamic FPS, Remove Reloading Screen (RRLS), plus Radium and RoadRunner on Forge (1.16.5–1.20.1)
- **Replay & Recording**: ReplayMod, ReForgedPlay, Flashback (yields during replay playback, seeking, and export while leaving recording intact)
- **Gameplay**: Tweakeroo (Fabric)
- **Multiplayer & Menus**: ViaFabricPlus (Fabric), ViaForge (Forge / NeoForge), Mod Menu (Fabric), Cloth Config

## Notes

- Preload Mode changes how worlds load, so players using technical Minecraft modpacks or large modpacks are advised to turn it off—or back up their worlds before testing on existing saves.
- While switching worlds or sub-servers in multiplayer, NoLoadingScreen briefly pauses sending chat messages and commands to prevent accidental input mid-switch.
- While we test compatibility across common multiplayer setups, server anti-cheat rules vary widely. On a small number of servers, you may occasionally run into rubberbanding or similar quirks during a server switch (especially if holding W to move forward mid-transfer). If you encounter this, please open an issue with the details.

## For Developers

Implementation notes, build commands, and the verification matrix are documented in [Technical Details](docs/TECHNICAL_DETAILS.md).

## License

[NoLoadingScreen Project License](LICENSE) (c) 2026 BingKKni ([BingKKni](https://github.com/BingKKni))
