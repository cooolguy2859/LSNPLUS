# LSN+

LSN+ is the combined Fabric client mod project for Lifesteal.net, targeting Minecraft 26.3.

The goal is **one installable LSNPlus JAR** with the features that were previously split across separate projects. The Cloudflare Worker and D1 database source live in this same repository under `backend/`; the backend is deployed separately because it is an online service, not part of a client JAR.

## Modules being combined

- **Smart Mending** — armor durability, Mending status, estimated XP-bottle needs, bottle inventory count, and repair priority.
- **CannonLines** — live END_ROD trails behind nearby slime cannon entities. The trail is recalculated as the cannon moves and its horizontal direction is snapped to the eight compass directions at 45-degree steps.
- **Double Click assistant** — axe + shield check and a short visual/audio timing cue. It never performs automatic clicks.
- **Phone game** — the Tetris-style mini-game from MinecraftPhone, kept as a local game and changed to WASD controls. Phone calling, FaceTime, camera/screenshot, browser, and unrelated phone apps are intentionally excluded.
- **Global community service** — shared global chat and one shared enemy list for LSN+ users across servers. Source is in `backend/`; this feature requires the Worker and D1 database to be deployed and the API URL to be configured.
- **Hotbar Repeat Fix** — backlog coalescing and quick-swap return are on the integration checklist. The uploaded 26.3 JAR is a binary-only reference, so this module still needs a clean source implementation and testing before it can be called complete.
- **Mod Menu** — one master LSN+ Enabled/Disabled switch. It controls LSN+ modules together; it does not dynamically unload Fabric from memory.

## Build

Requirements:
- JDK 25
- Gradle 9.6+
- Fabric Loom 1.17
- Minecraft 26.3 mappings and Fabric API configured in `gradle.properties`

Run:

```sh
gradle build
```

The JAR will be in `build/libs/`.

GitHub Actions builds the project on pushes and pull requests. A successful CI build is required before treating a JAR as ready to install.

## Backend setup

See [backend/README.md](backend/README.md). Deploy the Worker, create the D1 database, apply `backend/schema.sql`, then set the Worker URL in the LSN+ config. Until that is done, global chat and enemy synchronization cannot connect.

## Cannon direction tracking

CannonLines uses the cannon entity's current rotation every scan, then snaps the horizontal direction to N, NE, E, SE, S, SW, W, or NW. Because the position and direction are re-read repeatedly, movement and rotation update the visible line instead of leaving it at the cannon's old position.

## Status

This is an integration source project, not a verified release. The initial GitHub Actions run must pass, and the target must be launch-tested in Minecraft 26.3 before release. Some features still require their dedicated port/testing pass as identified above.
