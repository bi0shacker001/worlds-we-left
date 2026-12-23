# Next runtime perimeter stage (source-only prototype)

Keep the immediate runtime41 surface playtest independent. This module consumes
one ephemeral seed-driven provisional layout/grade/profile in the ordinary
startup planning path. It is not a fixture, manual certificate, or a new
mandatory generation phase outside normal planning.

1. Existing runtime41 derives candidate site, roads, plaza, parcels and bridges
   from seed and native profile. The first shared solve is a **proposal**, not
   terrain publication. Export its ephemeral layout/grade via the same ordinary
   compiler; no world writes.
2. Actual Cycle runtime supplies an immutable persisted whole-chunk authority
   snapshot. Call `reserve(profile,layout,grade,bridges,authority,out)` before
   final terrain publication. It calls generic closed-loop contour/wall planner
   and protected-trail routing. Every reserved wall/gate/trail column must be
   owned, and wet native columns are not proposed for grading. The returned
   operation lists are independent layers, not approved native writes.
3. Call `resolve_final(S,proof,reserved,currentAuthority,width,max_delta)` to
   include exact wall foundation, gate flight/road approach and exploration
   trail supports in the **final** terrain solve. Additional fixed supports
   outside the original city domain have only a one-cell fixed native dry
   guard, not a new transition or Cycle replacement band. Failed constraints
   cause a deterministic site/plan reattempt. If other building pad heights
   change, regenerate building and road geometry from new final grade.
4. Merge authored wall/approach/trail voxel slices with the exact final city
   plan only after native-volume checks and exact collision checks. Treat
   planned wet piers separately from dry foundations/terrain; the existing
   bridge writer does not yet qualify intentional native-water piers.
5. Re-read active Cycle snapshot at native publication. `confirm` checks
   current identity/revision, exact reserved supports and exact boundary
   rows, not an externally supplied certificate. Later authority extensions
   require a normal consistent replan, not mutation of already-generated
   slices or automatic shrinkage.

Current implementation and tests use separate source lane; no active
runtime41, production or actual world changes. No actual authoritative
Cycle mask available yet. Legacy cuboids cannot express the required
whole-city coverage. No native claims. Source dependencies: sibling
catacomb-generator perimeter_wall15.py, wall_emit15.py, emit_parcels13.py,
parcel_features11.py, cycle_authority16.py; shared runtime41 city helpers;
city portable protected_trails40.py. In hosted test packaging place these
source files on PYTHONPATH, do not copy world/profile artifacts.

## Cycle adapter exact touchpoints

At existing Cycle repo revision 9f2d18e:
- `src/main/java/com/oniimediaworks/worldcycle/WorldCycle.java` Engine creates
  world-owned ProtectedAreas and journal. Initialize the durable registry
  before these and fail closed on unreadable/mismatched identity. Server-level
  identity must persist across restarts, not use world seed alone.
- `ProtectedAreas.java` central `masked(BlockPos)` unions legacy cuboids
  with whole-chunk registry membership. This covers change tracking,
  direct donor comparison, protected baseline exclusion, lethal/drop
  handling and callback guards. Add the same explicit check immediately
  before `Engine.Work.applyCell`; same-thread registry updates invalidate
  active/queued work, and completed protected-chunk pending entries need
  journal acknowledgement semantics tested.
- `WorldCycle.Engine.select/tick` queue and reader handoff skip protected
  chunks under the same authority. Must not skip journal acknowledgement
  or resurrect pending work on restart; preserve existing WAL.
- `AmnesiacRuntime` player pins are not a substitute; permanent registry
  must be integrated into the amnesiac retention policy deliberately before
  enabling this mode for a protected Overworld. No automatic assumption.
- Loader provides same active snapshot to planner via trusted internal API,
  persists monotonic whole-chunk extension before generation, and rechecks
  snapshot identity at emission. If Cycle unavailable, disable this trail
  stage or expose controlled explicit configuration, never invent bounds.

Hosted GitHub Actions must qualify loader-specific actual persistence,
reset/neighbor callback behavior, mixed native water support, and
native walking/light/map evidence. No local Java build.

The source lane includes loader-neutral `ProtectionRegistryStore` to persist
monotonic whole-chunk additions atomically, force data and directory,
checksum the file, refuse mismatched world/rules identity or corruption,
and refuse concurrent ownership with a lifetime file lock. Persistence
test and authority contract are wired to an independent manually dispatched
GitHub workflow; not locally Java-built or loader-tested. Live integration
must use this same store for all reset pathways and export the current
snapshot. Any store failure suspends resets/generation, not silently grants
or removes protection.

Next shared runtime invocation: `runtime_plan41.py` accepts an optional
`--active-cycle-snapshot` internal scratch file generated by a trusted loader.
It is not a user-supplied plan or certificate. Normal startup calls the same
candidate pipeline and, if Cycle perimeter enabled, reserves wall/trails before
final grade confirmation; independently emitted dry and wet operation fields
are merged only after exact grade, authority, and collision checks. Existing
seed-only behavior remains unchanged when feature disabled. Paper integration
requires an actual server-owned `CycleAuthorityProvider` Bukkit service
providing a current lease; Paper currently has no such persistent Cycle service.
Seed startup refuses enabling this stage without a provider rather than inventing
a mask. The separate NeoForge Cycle integration implements authoritative
registry and native reset hooks; Youer binding is companion work.

Native Paper reader/writer treats wet wall supports as separate exact
column permits. Actual detached bed and continuous native source water are
verified; non-pier spans may only place structure above water. Piers replace
only their own authorized water with solid stone, reject native obstructions
or flow, and remove only original postprocess positions exactly superseded by
pier solid placement. No generic native-fluid write is authorized. Hosted
build and unit test are compile/synthetic validation; not actual city map
or player qualification. This new branch changes no deployed packages.

Normal automatic Cycle mode uses the same private same-run geometry-envelope
request/reply protocol as Youer: the service's own configured padding is used
only to budget survey coverage, actual protected ownership comes from its
planning-only proposal, and after complete successful virtual geometry/native
preflight the provider adopts its own proposal durably. Native writes still
require active-runtime exact snapshot lease. Rejected candidate attempts do
not persist protected regions. Explicit pre-owned rectangle is only test/
operator override. Paper still lacks the actual provider; source contract is
ready but no active Paper Cycle runtime is claimed. Wall planning now handles
small local support deficits via exact retaining foundations or grade-state
local detours and verifies true enclosure of roads and parcels.

Actual frozen-ocean preflight revealed inconsistent geology definitions between
survey and writer; both now import the same explicit known stock NativeGround
classifier (shared with boundary lane). Stable packed/blue ice, snow block and
obsidian are actual solid substrate; ordinary ice is treated as a frozen wet
surface, not dry terrain or authorized pier water. Native profile records exact
wet surface state alongside legacy-compatible column rows. Sparse piers only
nominate actual ordinary water with direct solid supports, while nonpier spans
may cross frozen/native water without touching it. Unknown upper states and
exposed lava are refused, not silently skipped to lower terrain. No max grade
bound relaxation.
