# LSN+

LSN+ is the combined Fabric client mod for Lifesteal.net, targeting Minecraft 26.3. The goal is one JAR with the selected utility, HUD, party, and client gameplay modules.

## Included modules

- **Mend IQ 1.6.0** — full armor-order planning, XP bottle allocation, durability colors, inventory estimates, HUD positioning and settings. Bundled inside the LSN+ JAR.
- **CannonLines 2.0 (26.3)** — full cannon-memory trails, slime hitboxes, placement guide, block HP controls, configurable reach (1–500), saved enemy list and HUD, player marking, distance and party pings, Auto-Reconnect, and Nether/Overworld coordinate conversion. Its code and Ping Wheel dependency are bundled into the LSN+ JAR.
- **Auto Double Click (ported from DoubleClick 1.0.1)** — when an axe attack targets a living entity actively blocking with an offhand shield, queues one extra normal attack two client ticks later. No keybind is used.
- **Distance Ping** — place a local visual marker at the block you're looking at with **V**. It expires automatically.
- **Phone mini-game** — local Tetris-style game using **WASD**, opened with **P**. Calls, FaceTime, camera/screenshot, browser and unrelated phone apps are excluded.
- **Hotbar Repeat Fix** — coalesces queued hotbar key-repeat events and restores the held hotbar slot after quick taps/swaps. It follows the single master LSN+ switch.
- **Global group chat** — persistent messages and reply references shared across LSN+ installations.
- **Shared enemy list** — add, remove and list names shared across LSN+ installations.
- **Mod Menu** — one master Enabled/Disabled switch for the complete mod.

## Keybinds

| Key | Feature |
|---|---|
| V | Place a distance ping |
| P | Open/close the phone mini-game |
| A / D | Move the game piece |
| W | Rotate |
| S | Soft drop |
| Space | Hard drop |
| R | Restart the mini-game |
| K / J | Toggle Smart Mending HUD / cycle repair priority |\n| 1 | Place a CannonLines distance/party ping |\n| J | Mark/unmark the player you're looking at |\n| Right Shift | Open Auto-Reconnect controls |

Keybinds can be changed in Minecraft's Controls settings.

## Commands

- `/cannonlines` — toggle CannonLines trails.
- `/cannondev` — developer status command, restricted to the configured developer name.
- `/cannondev trails on|off` — control the CannonLines trails.
- `/lsnchat <message>` — send a global message.
- `/lsnchat reply <id> <message>` — reply to a message.
- `/lsnchat history` — request recent messages.
- `/lsnenemy add <player>`, `/lsnenemy remove <player>`, `/lsnenemy list` — manage the shared enemy list.

## Global services

The Mend IQ 1.6.0 client and Ping Wheel dependency are bundled as nested components, and CannonLines 2.0 is compiled directly into LSN+. Only the LSN+ JAR needs to be placed in `mods/`. The single LSN+ master switch controls the bundled client features.

The Worker and D1 database source are in `backend/`. Deploy the Worker, create the D1 database and apply `backend/schema.sql`, then set the Worker URL in `config/lsnplus.json`. Global chat and the shared enemy list will not sync until this online service is deployed and configured.

Local CannonLines features, Auto Double Click, distance pings, Smart Mending, Hotbar Repeat Fix and the phone mini-game do not need the backend.

## Build

Requirements:
- JDK 25
- Gradle 9.6+
- Fabric Loom 1.17-SNAPSHOT
- Minecraft 26.3 and Fabric API 0.170.0+26.3

Run:

```sh
gradle build
```

The JAR will be in `build/libs/`. GitHub Actions runs the same build on every push.

## Status

The project is built by GitHub Actions on every push. A successful compile does not replace an in-game test on Minecraft 26.3.
