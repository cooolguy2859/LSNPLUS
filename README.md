# LSN+

LSN+ is the combined Fabric client mod for Lifesteal.net, targeting Minecraft 26.3. The goal is one JAR with the selected utility, HUD, party, and client gameplay modules.

## Included modules

- **Mend IQ 1.6.0** — full armor-order planning, XP bottle allocation, durability colors, inventory estimates, HUD positioning and settings. Bundled inside the LSN+ JAR.
- **CannonLines 2.0 (26.3)** — full cannon-memory trails, slime hitboxes, placement guide, block HP controls, configurable reach (1–500), saved enemy list and HUD, player marking, distance and party pings, Auto-Reconnect, and Nether/Overworld coordinate conversion. Its code and Ping Wheel dependency are bundled into the LSN+ JAR.
- **CannonLines distance/party ping** — place a visual marker with **1**; party pings are shared with other CannonLines users in the same party.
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
| 1 | Place a CannonLines distance/party ping |
| J | Mark/unmark the player you're looking at |
| Right Shift | Open Auto-Reconnect controls |
| F8 | Toggle Auto-Reconnect |
| Mouse 5 | Ping Wheel ping |

The keys of LSN+ and Ping Wheel are not listed in Minecraft's Controls. Change them in Mod Menu → LSN+ → **Keys** (click a key, then press the new one; Esc clears it). Mend IQ is switched on and off with **Smart mend** on the General page, and its own key is set in **Mend IQ settings**.

## Menu and sounds

The **Enemies** page adds names (type, then Enter), shows who is online and removes names (click × twice). The **Sounds** page switches menu sounds, hover ticks, alert sounds (the Among Us role reveal for a cannon, a pump shotgun for raid TNT, a phone buzz for an eye of ender or a vex) and the message when an enemy comes online, and sets their volume.

## Commands

- `/cannonlines [on|off|length <1-500>|flip|clear|status]` — control cannon trails and remembered cannons.
- `/cannondev` and `/cannondev trails on|off` — LSN+ developer-only controls; the configured developer names are preserved.
- `/cannon gui`, `/cannon reach <1-500>`, `/cannon guide on|off`, `/cannon turnon hp`, `/cannon turnoff hp` — CannonLines controls.
- `/clafk` and `/clafk status` — toggle/check Auto-Reconnect. `/cannon afk` is intentionally not registered because Lifesteal uses `/cannon`.
- `/cannonparty join <code>`, `/cannonparty leave`, `/cannonparty status` — party pings.
- `/enemy add|remove|list`, `/enemyhud`, `/alerthud` — enemy and alert HUD controls.
- `/nether <x> <z>` and `/overworld <x> <z>` — coordinate conversion.
- `/lsnchat <message>` — send a global message.
- `/lsnchat reply <id> <message>` — reply to a message.
- `/lsnchat history` — request recent messages.
- `/lsnenemy add <player>`, `/lsnenemy remove <player>`, `/lsnenemy list` — manage the shared enemy list.

## Global services

The Mend IQ 1.6.0 client and Ping Wheel dependency are bundled as nested components, and CannonLines 2.0 is compiled directly into LSN+. Only the LSN+ JAR needs to be placed in `mods/`. The single LSN+ master switch controls the bundled client features.

The Worker and D1 database source are in `backend/`. Deploy the Worker, create the D1 database and apply `backend/schema.sql`, then set the Worker URL in `config/lsnplus.json`. Global chat and the shared enemy list will not sync until this online service is deployed and configured.

Local CannonLines features, distance pings, Smart Mending, Hotbar Repeat Fix and the phone mini-game do not need the backend.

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
