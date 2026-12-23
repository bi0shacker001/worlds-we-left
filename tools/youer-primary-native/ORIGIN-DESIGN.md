# Origin-anchored WWL server city

`server_mode=true` with `spawn_gen=true` fixes the first plaza to inclusive
X −24..24, Z −22..22 and the actual spawn to (0, plaza surface+1, 0).
`spawn_gen=false` disables first-city placement. `server_mode=false` preserves
standalone unanchored planning. Existing persisted worlds are not relocated.

Planning is global, deterministic and native-source-bound. A native-fit city
may branch from the fixed central square; roads reserve an exact approach,
verges and junctions, bridges preserve water, parcels reserve flat foundations
and paired entrances. Where native terrain cannot support that program, an
explicit seeded rounded civic landform is proposed, with dry core, shaped dry
banks, reclaimed shoreline and submerged banks retaining the original water
surface. Original donor bytes/ground/water provenance remain unchanged.

The engineered field is projected through exact per-column native cut/fill
bounds (64 blocks only for the explicit engineered origin mode), fixed native
boundary heights, dry/wet classification, visible bank bounds and local slope
constraints. No new water-component splits are permitted; narrow new stranded
artifacts can only be explicitly reclaimed if wholly in the authored domain,
then the field is solved again and strictly audited. The shared road/pad grade
solver has actual (not derived) bounds and retained wet-edge constraints; a
final audit checks the combined field against original evidence before emission.

Exact native adapter contract: `origin_anchored`, `origin_policy`, and per-chunk
`engineered_terrain_columns` rows `[lx,lz,actual_bed,actual_water_top|null,
final_grade,fill_to_grade,kind]`. Dry kinds must match normal grade ownership;
submerged bank owns no dry architecture and leaves at least one original source
water voxel. Adapters independently validate actual native contiguous water,
substrate and historical marks; only exact superseded owned source-water marks
can be removed, not arbitrary cave/fluid intents. Structures are emitted only
after terrain confirmation. Native cold-world/actual-player tests remain needed.

An origin anchor never means native generator coordinate translation, teleport
only, moving a saved city, or mandatory physical chunk pre-generation. Sampling
windows may be biased around (0,0) to contain the full planning envelope and
rural reservation. Their coordinates do not determine the public square.

Current limitations: an actual river/channel split, unknown water or substrate,
unsupported cavity, or out-of-bound terrain declines with explicit evidence.
No claim of universal arbitrary-seed support before native validation of dry,
coastal, ocean, high-relief and frozen cases; engineered city biome quart
selection is a separate needed stage from native donor-evidence retention.
