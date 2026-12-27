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

### Exact lazy edge admission

The coarse planner freezes grades, not permission to write. Adjacent fixed
grades permit one-block steps, checked without sampling native terrain. The
shared native edge policy forbids a dry authored grade below adjacent retained
wet voxels, even where the original native cliff was higher. A retained native
bluff is checked for actual exposed fluid pockets below its visible top;
submerged engineered banks retain their upper water. Keep the original
non-worsening cliff bound at the authored-to-native edge. This proof cannot
replace the separate exact writer support and contiguous ordinary-water
checks, and does not authorize regrading the unowned neighbor.

The dependency-free shared Java regression is executed by the core tests and
the exact native fixture build. Synthetic deterministic fast-origin planner
tests run via scripts/build.sh planners, including grade ownership, entrance
landings and fence-side heights. They do not claim genuine native world or
player acceptance.

### Fence and foundation reservation review

A one-block terrace step may satisfy the ordinary authored grade rule while
defeating a fence at the lower parcel's edge. Before physical admission,
the final authored fence or fence gate is compared against the exact prepared
pre-structure terrain in its own chunk plus the four adjacent columns.
Cross-chunk owned fixed grades use their reserved target (the neighboring
virgin chunk must itself qualify before publication); unowned/native or
retained submerged columns use exact immutable terrain evidence. For Paper
coarse apron dry columns use the same resolved target as the writer. Ground,
retained wet surfaces or snow at the fence block height or higher are
rejected, even if the height difference is an ordinary one-block step.
Final replaced fences are not checked, and neighboring authored walls are
not misclassified as terrain. No recursive chunk admission or extra regional
pregeneration is introduced.

A fixed building operation must lie at or above its owned grade; the virtual
terrain pass writes the grade and clears or explicitly rejects native
obstructions above it before architecture. The exact physical predecessor/
output witnesses and publication policy remain authoritative. The real
fast-origin synthetic plan test now audits the complete parcel grade
footprint, full ground-floor building slab, paired lower/upper door or gate
states, matching road landings and no authored obstruction in their headroom.
Actual native terrain/metadata/player acceptance still requires designated
loader CI. Existing committed chunks and player-created modifications are
not regraded by this generation-time proof.

The v45 fast-origin planner also rejects a candidate parcel before any
architecture is emitted unless its whole immediate exterior ring is owned
by the same planned terrain field and is at most the pad height and no more
than one block lower. This prevents a terrace from rising against a house
facade or fence while preserving ordinary one-block downward slopes. The
final combined grade map rechecks the ring after all roads and plots are
reserved. Do not substitute post-build terrain carving. This affects new
coarse reservations only; it does not relocate or silently regrade an existing
persisted plan.
