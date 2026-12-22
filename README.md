# LSN+

LSN+ is the combined Fabric client mod for Lifesteal.net, targeting Minecraft 26.3. The goal is one JAR with the selected utility, HUD, party, and client gameplay modules.

## Included modules

- **Smart Mending** — armor durability, Mending status, estimated XP-bottle needs, bottle inventory count, and repair priority.
- **CannonLines** — 64-block visual trails behind nearby slime cannon entities, updated as the entity rotates and moves.
- **Enemy Highlight** — mark a player locally with **H**, toggle the mark off by pressing H while looking at the same player.
- **Distance Ping** — place a local visual marker at the block you're looking at with **1**. It expires automatically.
- **Double Click assistant** — press **G** while holding an axe and shield for the short timing/audio cue. It does not generate clicks or attacks.
- **Phone mini-game** — local Tetris-style game using **WASD**, opened with **P**. Calls, FaceTime, camera/screenshot, browser and unrelated phone apps are excluded.
- **Hotbar Repeat Fix** — coalesces queued hotbar key-repeat events and restores the held hotbar slot after quick taps/swaps. It follows the single master LSN+ switch.
- **Global group chat** — persistent messages and reply references shared across LSN+ installations.
- **Shared enemy list** — add, remove and list names shared across LSN+ installations.
- **Mod Menu** — one master Enabled/Disabled switch for the complete mod.

## Keybinds

| Key | Feature |
|---|---|
| H | Mark/unmark the player you're looking at |
| 1 | Place a distance ping |
| G | Double Click timing cue (axe + shield) |
| P | Open/close the phone mini-game |
| A / D | Move the game piece |
| W | Rotate |
| S | Soft drop |
| Space | Hard drop |
| R | Restart the mini-game |
| H / J | Toggle Smart Mending HUD / cycle repair priority |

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

The Worker and D1 database source are in `backend/`. Deploy the Worker, create the D1 database and apply `backend/schema.sql`, then set the Worker URL in `config/lsnplus.json`. Global chat and the shared enemy list will not sync until this online service is deployed and configured.

Local CannonLines trails, enemy highlighting, distance pings, Double Click, Smart Mending, Hotbar Repeat Fix and the phone mini-game do not need the backend.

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

The current source compiles on GitHub Actions as of the build before the latest CannonLines, Double Click and Hotbar Repeat Fix additions. Those latest additions have their own build checks running and still need a Minecraft 26.3 in-game test. The successful compile is not the same as a complete gameplay test.
