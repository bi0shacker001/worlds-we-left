# WWL schema v1 — planning versus runtime

World manifest: `schema_version`, `generator_version`, signed 64-bit `world_seed`, inclusive `city_bounds=[xmin,xmax,zmin,zmax]`, nominal `city_grade_y`, layout and optional operations/resolved-plan SHA-256 digests, `rules.base_generator=vanilla-seeded`, `rules.transition_width`, `rules.seam`, `rules.city`, `rules.catacombs`, `rules.lifecycle`, and anchor reservations. A manifest is immutable for a bound world identity/seed unless a narrowly authorized, verified migration exists. A mismatched fingerprint must fail closed.

Surface native ops: `chunks["cx,cz"].operations` is an ordered list of inclusive local coordinates `[lx1,y1,lz1,lx2,y2,lz2,"minecraft:block_state"]`; floor division handles negative world coordinates; local X/Z are 0–15. `grade_mask` lists approved columns. Iteration03 adds exact per-column `grade_columns=[lx1,lz1,lx2,lz2,y]` and a separate shared grade-field hash used by the underground planner. Nominal city grade must not overwrite local grade.

Underground 03: `belowground_operations` strictly below local shared grade; `surface_aperture_operations` exactly local grade and explicitly declared. All touched columns must belong to authoritative grade mask. No bedrock write (min generated block Y−55). A separate door-to-stair clearance reservation in absolute coordinates must be respected by surface archetypes/furniture. Required ordering is terrain preparation, below-grade structural ops, surface geometry with reserved clearances, exact apertures, and typed block entity initialization; independent utility fitout requires expected-state guard. No actual world mutation by Python plan stages.

Typed chest example (absolute coords, chunk-local coordinate redundant for verification):
```json
{"id":"minecraft:chest","x":-19,"y":69,"z":-42,"local_pos":[13,69,6],"block_state":"minecraft:chest[facing=north,type=single,waterlogged=false]","nbt":{"LootTable":"minecraft:chests/village/village_tannery","LootTableSeed":414703378924197719},"status":"planned"}
```
Only allow explicit compatible block type, verified vanilla loot-table namespace/path, signed 64-bit seed and empty initial inventory. Empty utility barrel/hopper/furnace records use explicit `Items:[]`, typed IDs, exact block state, local/world coordinates and planned-empty status. No arbitrary NBT or late edits of player-owned inventories. Resident/POI lifecycle plan is initially metadata: beds, loot, jobs, spawn and villagers not a claim that runtime placement/entity behavior is qualified.

03 surface-to-underground cross-stage audit must pass before combined activation; current provisional 03 surface contains above-ground stair/clearance conflicts, so the separately verified underground block plan is not ready to merge. Lifecycle reset application remains disabled. Fresh/test-only mode is deliberately distinct from migration.
