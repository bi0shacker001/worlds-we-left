# Provenance and dependency pins

Initial baseline is assembled from the previously exercised Firstlight Paper 02e generation/finalizer source, the deterministic boundary core, and the existing NeoForge preview/client implementation. Core classes were extracted without copy/paste duplication into a single shared tree. The portable shell build was added so callers supply dependency paths explicitly. City and underground planners originate in the current independently developed Firstlight generators; data inputs are the approved authored layout/reference masks, not live world data.

Verified toolchain:
- Java 21 (local test runtime 21.0.13.1)
- Eclipse ECJ 3.38.0.v20240524-2033 SHA256 `97c566b120009c203a2fc8b291f4a9adbc171cf1ccb70f06f6b4e1828c00ce8e`
- Gson 2.10.1 SHA256 `4241c14a7727c34feea6507ec801318a3d4a90f070e4525681079fb94ee4c593`
- Paper 1.21.1-133, git 3cb8529, API 1.21.1-R0.1-SNAPSHOT; tested paper-mojangapi artifact SHA256 `b8df3e7f2739e21072a5263e41b307bd30cfa8d8f72258ce27973167f8ad07c0`. Paper dependencies supplied by a matching runtime, not redistributed.
- NeoForge 21.1.268, mapped Minecraft 1.21.1 client build identifier 1.21.1-20240808.144430 (preview adapter compile path); native NeoForge city/lifecycle functionality not implemented.

Dungeon Crawl inspiration: XYROC/DungeonCrawl revision `6c9b796adfcd82786be378fd4f6e02dd2205e7df`, GPL-3.0. The Firstlight planner uses only general independently implemented ideas (layered chambers, corridor/room distinction, depth palettes, branching, secret masonry cues). No upstream classes, code, models, assets, loot tables, or structure templates copied. A future literal GPL adaptation needs a separately licensed component with upstream notices/corresponding source.

Cycles upstream repository: The Cycle of Existence, revision `9f2d18e36cd91dd89e8e386c51e6086aa0337eb1` observed at assembly. The inspected upstream mod metadata states All Rights Reserved and no explicit LICENSE file was found. Its implementation is intentionally not copied; only independently authored manifest lifecycle policy is present. Any actual integration/publishing requires owner's licensing and compatibility decision. No license grant or public visibility is assumed for this local repository.

Build status, all local only: one shared Java core passed immutable manifest/seed/digest validation, exact terrain boundary/EDT cases, negative-coordinate multi-edge reconciliation, native operation integrity and tamper refusal, and cross-language regenerated surface manifest tests. Previously verified Paper runtime outcomes belong to earlier exact fixture builds, not a freshly assembled repository jar. Native NeoForge operation and destructive cycles remain disabled.

## Current exact 03 snapshot update

Core and Paper adapter Java source were copied byte-for-byte from the tested 03 source revision after the adapter agent's stable signal. Prior built adapter jar SHA256: `585e3f44ea013d339eedf5d1e7584209ce2e35a72d20dc89203092c0ae2b3de5`. The matching full-plan startup and NW four cold tower chunks audited 2,466 states, 307 grades, 12 ladders, with zero mismatches; earlier synthetic 4-chunk variable grade typed chest/hopper and prejoin fixture passed before the last disabled-basement default and accent palette change. The 03 surface deployment candidate leaves underground disabled because final join audit found 329 clearance conflicts (116 critical door-to-stair cells). Both mod/plugin builds from THIS modular repository still require the owner's designated build infrastructure; no packaging ran on the editing workstation after that requirement.
