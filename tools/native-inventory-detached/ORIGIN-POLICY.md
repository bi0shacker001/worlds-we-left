# First town at world origin (server policy)
 
The seed is unchanged. In server mode, with spawn generation enabled, the
first square is centered exactly at block (0,0) in X/Z, and spawn is its actual
clear, dry surface. A virtual native CARVERS survey is centered at the origin.
The planner may grade deliberately planned land, including bounded ordinary
source-water reclamation, but cannot silently translate the world or retreat
to a distant seed-dependent city. No physical regional pregeneration.
 
Paper plugin configuration (top-level):
 
    server-mode: true
    spawn-gen: true
 
Defaults true. Explicit server-mode false permits old nonanchored site selection
for standalone-style generation. Spawn-gen false disables the city generation
pipeline and uses stock native world/spawn handling; does not silently detach a
world already managed by a city publication ledger. Neither switch moves
existing chunks or overrides world ownership. The shared planner receives
server_mode and spawn_gen as exact booleans.
 
The plan origin_policy carries anchor, symmetric plaza_bounds, terrain_mode,
and actual_source_profile_sha256. Native preflight checks actual paving and
headroom at every square cell, actual spawn surface, and all support. A
native-fit plan uses ordinary dry grade limits. An engineered-core-v1 plan can
attach engineered_terrain_columns to the existing grade owners:
[lx,lz,native_ground_y,native_water_y_or_null,target_y,fill_to_y,kind].
Kinds are dry-core, retaining-grade, reclaimed-bank, submerged-bank. Every column matches
exact actual native bed and grade. Explicit engineered displacement is limited
to 64 blocks. Reclamation only takes contiguous ordinary source water above
its real native geological bed, never lava, frozen surfaces, modded fluids,
waterlogged unknowns, or cave water. An obsolete CARVERS mark can be
superseded only when its exact source-water voxel is owned and replaced by
new solid land; all other source marks retain their order and identity.
A submerged-bank has no dry grade ownership and fills only up to a target
strictly below the original surface water level, on an actual solid bed.
Water above, cave water, and all unrelated marks remain native. The bank
uses non-falling stone support and never clears its overlying water.
 
This source is not a live rollout. Hosted actual seed-city generation, normal
player traversal, saved-state comparison, and restart must pass before calling
it usable. Existing non-origin plans must not be silently rewritten or
repositioned; use explicit migration/reset authority as applicable.
