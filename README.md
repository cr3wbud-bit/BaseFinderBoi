# BaseFinder — source project for Minecraft 26.3 Fabric

**Uncompiled, untested prototype.** This is source, not a ready-to-install mod. Build and test in a local development environment or with the included GitHub Actions workflow. It may need fixes for version-specific APIs.

## Features
- X opens/closes a menu with BlockESP, BaseESP and Freecam toggles.
- BlockESP projects colored screen-space markers for shulker boxes, chests/trapped chests, ancient debris, gilded blackstone and diamond blocks.
- BaseESP scores per-chunk groups of storage, adjacent chests, crops and machinery, and labels likely bases as surface or below surface. This is a heuristic, not proof of a base or a live activity detector.
- Range buttons adjust 1–32 chunks. Only client-loaded chunks can be scanned; scan is incremental and can take time. Server rules may prohibit these features.
- Freecam is provided by the separate Freecam mod, not bundled. The menu calls its public toggle API via reflection. Install the matching Fabric 26.3 release alongside this mod. If unavailable, the menu displays a message.

## Build
Requires JDK 25 and Gradle 9.7.1 (or a compatible newer version), with internet access. From this folder run `gradle build`. The mod jar is in `build/libs/`. The included `.github/workflows/build.yml` can also build it on GitHub Actions; upload the project contents to a repository and run the Build mod workflow, then download the artifact. No compiled jar is included.

## Install after a successful build
Use Minecraft Java 26.3, Fabric Loader, Fabric API for 26.3, and the separate Freecam 26.3 Fabric mod. Place the built jar and dependencies in `.minecraft/mods`. Open a world, press X, toggle features, and press X again to close. The key is rebindable in Controls.

Freecam source/API: https://github.com/MinecraftFreecam/Freecam (MIT). Freecam is a separate dependency. This project does not bypass server anti-cheat or obtain unloaded chunks. Markers are approximate HUD projections, not full 3D geometry. The scan can be expensive at large ranges; start at 4–8 chunks.
