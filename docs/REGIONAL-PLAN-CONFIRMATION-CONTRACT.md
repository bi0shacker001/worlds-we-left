# WWL plan → terrain → confirm → structures → ecology

Owner's exact architectural requirement (23 Dec 2026 UTC): generating the
plan, then terrain, then confirming the plan, then structures. No independent
chunk-local layout decisions, no terrain shaping after trees or buildings
were physically placed, no mandatory real chunk pregeneration.

## Versioned immutable stage contracts

0. **Pinned source and existing boundaries.** A canonical world/region ID
   derives from actual signed world seed, dimensions/registry, generation
   rule version and deterministic anchor, never first-request order.
   Existing foreign/old/player chunks are read-only authoritative context.
   Freeze their evidence and certified absence, distinguish unavailable
   from absent. A same-plan committed slice has its already-published
   semantic evidence in the journal, not permission to rewrite it.
   Shared-overlap terrain/feature priorities use stable global identity,
   not region-local evidence-window digest.

1. **Preliminary region plan.** Resolve regional city anchor and size,
   district/building/farm/road/plaza/shore geometry and footprint envelopes,
   terrain adaptation intent (including water/cave/bedrock and grade),
   entrances/door thresholds, planned reserved space/biome, underground
   constraints and native feature ownership. This plan expresses proposed
   structure volumes and footprints, not a license to instantiate them.
   Pin complete neighbor constraints and known structure clearance. Fixed
   civic anchors vs optional placements are explicit. Hash its source,
   geometry, seed and rule version before producing terrain.

2. **Finalized terrain (feature-free, structure-free physical base).**
   Compute coherent native terrain using actual world seed and existing
   boundary constraints first, include all simultaneously existing faces
   and corner/3-D context, then native seed variation internally. Apply
   deterministic regional city grade, shore/water, support and terrain
   constraints from preliminary reservations. Resolve full block/biome
   quarts, surfaces, fluids, caves, substrate, height and support at
   agreed native/build limits. An exact verified source-native historical
   donor may support a bounded test only. Native getBaseColumn output
   is NOISE_ONLY; cannot claim finalized carvers/surface/fluids. Do not
   instantiate native vegetation, structures, block entities or feature
   side effects during terrain evaluation.

   "Generate terrain" here means deterministically resolve its complete
   3-D output within the bounded planning context, optionally in a virtual
   buffer/cache. It does not mean eagerly writing real neighbor chunks.
   Physically emit only requested chunk's final terrain once the confirmed
   plan and publication lease permit it.

3. **Confirm plan against final terrain.** Validate every structure
   origin/entire footprint: exact support/substrate, load-bearing ground,
   revised coordinates/elevations, path/door transitions, stairs/landings,
   volume/headroom, retaining walls, biomes and actual water/shore
   connectivity, reserved underground shafts and protected neighbor data.
   Use deterministic stable priorities to adjust optional placement
   positions within approved envelope. Mandatory civic anchors with
   inconsistent terrain must trigger a bounded deterministic re-solve
   or refuse region; no silent clipping or arrival-order workaround.
   Validate complete native origin/feature footprints and side effects
   against final terrain/exclusion masks, but do not instantiate them.
   Require typed block entity/registry metadata qualification before
   confirming any involved placement. Freeze confirmed plan digest
   binding preliminary plan, exact finalized terrain digest, chosen
   structure elevations/geometry/footprints, exclusions and any explicitly
   authorized whole-origin omission. A revision never reuses an old
   confirmation with changed terrain. Adjacent overlapping planning
   windows must reconcile shared constraints before publishing slices.

4. **Generate confirmed structures.** Emit chunk-local authoritative
   planned building/catacomb/road/farm/shore geometry only from confirmed
   plan, in deterministic ordered writes against the already resolved
   terrain. Whole structure footprints computed once, per-chunk slices
   emitted only as chunks requested, no cross-chunk overwrites. Structure
   spawning/terrain adaptation requiring earlier decisions belongs in
   preliminary reservations and terrain solve before confirmation. Native
   StructureStart/placement natively writing pieces or using processors
   cannot bypass structure ownership gate.

5. **Generate ecology/decoration after terrain + confirmed structures.**
   Against same final terrain and confirmed exclusions, derive whole
   feature candidates regionally (native exact registry only for
   qualified implementations, explicit authored vanilla-compatible
   policy otherwise). Resolve complete footprint competition over bounded
   origin/evidence halo. Branch city nature gradually to native:
   deterministic organic density/size policy with nonzero near-wall
   flora and exact outer behavior, appropriate final substrate/biome/
   water and full footprint checks. Never clip a tree/mushroom, do not
   suppress intentional mod floating structures or unknown origins.
   Whole fresh origin non-instantiation requires separately pinned
   complete group evidence and authority; no generic old-world deletions.
   Native external feature callback guard must check complete effects,
   independently of structure stage and before any native write.
   Never allow native game side effects from feature preview.

6. **Typed metadata + verification + publication.** Apply only confirmed
   typed BE metadata after final block state present; preserve exact
   compatible qualified pristine source metadata, not user/player-origin
   data. Check actual FULL semantic block state + biome quarts + typed
   metadata hash matches expected chunk slice, durable checksummed
   publication ledger COMMITTED before permitting player read/packet
   exposure. Native adapter must separately ensure exclusive absence/new
   generation ownership and actual pre-publication hook. On unknown or
   verification mismatch retain unresolved evidence, block publication,
   never rewrite an old persisted or player-built chunk. Optional full
   scratch audit is permitted as a test, not a gameplay pregen requirement.

## What has actually been implemented versus this contract

- Shared pure regional feature planner and deterministic authored
  oak/birch/mushroom candidates tested, actual cross-edge 46-state mushroom
  native chunk-local direct proof successful both orders, prior FULL
  state unchanged; bounded exact frozen donor input/closed replay guard.
- Shared exact final terrain evidence contract exists; actual native
  NoiseBasedChunkGenerator sampling adapter compiles NOISE_ONLY, not
  full analytic surface/carver/context stage.
- Full RC8 frozen preliminary/grade/geometry source reader and baseline
  pure all1465 geometry checks passed; source-only explicit complete
  native physical aggregate omission overlay pending designated build.
  These are source-bound offline stages, not automatic regional
  preliminary→terrain→confirm engine yet.
- Actual exact Paper133 bounded RC6 direct emission + typed metadata
  ledger test six targets 6/6 native FULL/COMMITTED/cold semantic match.
  Explicit login closure; no general pre-packet gate.
- Actual pristine native BE detached codec 191/191 and scoped actual
  metadata attach 13/13 cold across all six source families; no general
  complete origin proof or open boundary safety implied.

Next native development should make stage confirmation explicit and
versioned, not reintroduce independent path heights or after-decoration
editing. A new source or rules hash invalidates the downstream confirmed
plan. No application build is requested here; follow designated build
infrastructure only.
