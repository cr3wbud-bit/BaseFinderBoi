# BaseFinder v2 — untested source prototype

Minecraft 26.3 Fabric target. Build with the included GitHub Actions workflow. No compiled jar is included. The camera mixin and version-specific APIs need testing; compilation alone does not verify runtime behavior.

- X opens/closes the menu. Toggle BlockESP, BaseESP, Freecam; choose blocks in a searchable paginated picker. Shulkers, chests, debris, gilded blackstone and diamond blocks are enabled by default. Other registered blocks can be selected individually.
- Block markers are screen-space boxes, with colored dotted lines to visible on-screen markers within 64 blocks. Lines start at bottom center. Colors are assigned per block type.
- BaseESP requires at least 12 storage blocks and 4 adjacent pairs in a chunk/height category, or 64 crops and 4 machinery blocks. This is a heuristic, not proof. It does not inspect chest contents or observe farm activity. It can miss bases crossing chunk boundaries.
- Built-in Freecam prototype: enable it, close the menu, use arrow keys to move, I/J/K/L to look, Page Up/Down to change height, Shift to move faster. Avoid WASD if you want your player to stay still. Disable in the menu. No separate Freecam mod intended.
- Only client-loaded chunks are scanned. Server-side hidden blocks cannot be revealed. Server rules may prohibit ESP and freecam; using them may result in a ban.
- Build with JDK 25 and Gradle 9.9.0, Fabric API and Loader as specified in build.gradle. Test in a single-player world first.
