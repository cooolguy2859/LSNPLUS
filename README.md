# LSN+

LSN+ is the combined Fabric client mod project for Lifesteal.net, targeting Minecraft 26.3.

The goal is **one installable LSNPlus JAR** with the supported utility and community features in a single project. The Cloudflare Worker and D1 database source live in this repository under `backend/`; the online service is deployed separately because it cannot run inside a client JAR.

## Modules

- **Smart Mending** — armor durability, Mending status, estimated XP-bottle needs, bottle inventory count, and repair priority.
- **Phone game** — a local Tetris-style mini-game, using WASD controls. Phone calls, FaceTime, camera/screenshot, browser, and unrelated phone apps are excluded.
- **Global group chat** — persistent messages shared across LSN+ users on different servers, with reply references.
- **Shared player list** — one online list shared across LSN+ installations, with add/remove/list commands.
- **Hotbar Repeat Fix** — queued hotbar input cleanup and quick-swap return are still on the integration checklist. The available reference was a binary-only JAR, so this clean implementation needs a separate source and in-game test pass before it can be called complete.
- **Mod Menu** — one master LSN+ Enabled/Disabled switch.

Cannon-aiming/tracking and combat-timing assistance are not included.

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

The JAR will be in `build/libs/`.

GitHub Actions builds the project on pushes and pull requests. A successful CI build and an in-game Minecraft 26.3 test are required before treating a JAR as ready to install.

## Backend setup

See [backend/README.md](backend/README.md). Deploy the Worker, create the D1 database, apply `backend/schema.sql`, then set the Worker URL in the client config at `config/lsnplus.json`. Until deployment and configuration are complete, global chat and shared-list synchronization will remain offline.

## Client commands

- `/lsnchat <message>` — send a global message.
- `/lsnchat reply <id> <message>` — reply to a global message.
- `/lsnchat history` — load recent messages.
- `/lsnenemy add <player>`, `/lsnenemy remove <player>`, and `/lsnenemy list` — manage the shared player list.

## Status

This is an integration source project, not a verified release. Hotbar-repeat behavior and the full client must be tested against Minecraft 26.3 before release.
