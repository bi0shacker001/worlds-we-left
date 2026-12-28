# Firstlight square reservation experiment

Experimental pure planner only; no loader calls it and no manifest is changed.
The assumed outer city convention is inclusive x,z [-256,255], exactly 512
columns each, including tower projections. Village/rural reserve excluded.
The origin remains (0,0) outside perimeter masks. Historical approved-layout
has gates North, East, South, West, Harbor (old Harbor in southeast region);
the old layout was not this square and its absolute coordinates are not reused.
The fifth slot is a provisional south-side Harbor reservation, not evidence of
existing harbor access. This experiment does not move any existing live city.

Geometry: closed 2,012-column orthogonal centerline, five-wide wall,
three-wide level walk reservation; exactly 32 distinct nine-square towers
including all four corners. Five separate nine-square gatehouse structural
footprints with four-wide through-road tunnel and inward/outward landings.
The old perimeter features supplied the five-wide wall and clearance bounds
(4..21 above surveyed highest surface), not proof of the new counts or actual
gatehouse renderer. These masks reserve gatehouse solid flank columns and
overhead rampart space, not actual floors, stairs, guards, doors or parapets.

Preflight consumes a complete typed map of surveyed native columns for
structure/approaches/exterior guard; no mutation or construction is possible
through this API. The exterior face guard is flood-derived around actual
wall/tower silhouette, not merely the city's bounding box. This conservative
first slice refuses wet and protected/unanchored authored columns, any wet
guard (until native fluid surface authority is wired), missing survey,
overlap with existing authored cells, incompatible common deck height, and
nonlevel native through-road. It chooses a deterministic single deck level
within existing physical height bounds, raising the planned deck (not
terrain) where clearance requires. It reserves outward road as an explicit
native-flat approach, not permission to replace its terrain. Actual native
columns need independently proven highest obstruction and contiguous support
depth, protected/carver/mark and fluid authority; a synthetic
NativeColumn is not that proof. No native support or construction claim is
made for these masks.

Horizontal road verification requires one connected component from origin
to each gate's four-column internal landing and the complete plaza, and
rejects non-gate reservation intrusions. This is not a proof of four-wide
continuous entire road route, actual grades/steps, actual door/stair/headroom
or native support at every voxel. Those remain additional admission gates.

Integration:
1. Build adapter from actual detached native regional/boundary sample, with
   complete native source identity and exact fluid/mark and support evidence.
   Before freezing any layout, reserve this shape, choose an actual compatible
   gate approach, tower and stair footprint, road grade, exterior clearance,
   and verify existing building/fence/ecology constraints. Current conservative
   dry contract may refuse many real terrains and specifically cannot qualify
   native river or harbor passage. Never move/inset wall, substitute a smaller
   city, drop towers/gates or flatten native exterior to obtain acceptance.
2. Reconcile historical wall_emit15 source geometry and grade/support logic,
   emit actual gatehouses/tower interiors/stairs/continuous deck/parapets and
   grade-qualified road approaches rather than copying old organic contour
   or cardinal-only openings. Any physical placement follows new explicit,
   narrow support/wet-operation and exact ownership records in the existing
   strict adapter. Require stair-access and flood/road/headroom checks in the
   actual emitted voxels, not merely the abstract masks; no unsupported fill.
3. Run true planner+native whole-city preflight before physical writes. Must
   reconcile current exact positive seed hard inner apron interval conflict,
   or reject whole candidate without the current partial publication.
   Prior current negative full1112+cold proof passed and latency failed;
   no inference that new square resolves either. Port exact reservation and
   immutable manifest contract to both Paper and Youer, preserve old deployed
   worlds and existing strict native wet, no-op, edge, biome, protected and
   cold restart proof. Test actual native seed geometry, ordinary player
   requests, all scopes/cold restart and measured <=60s spawn acceptance.
4. Only qualify release after actual native success. No release or live
   activation of this experiment.

Run the isolated synthetic tests:
    python3 -m unittest discover -s planners/city -p test_square_perimeter.py -v

## Native adapter slice

`square_native_adapter.py` consumes actual Paper `NativeSeedProfile.write`
CARVERS profile-v1 rows, not coarse noise or preliminary surface estimates.
It recomputes all native v6 chunk surface digests and verifies exact expected
seed/settings/registry/boundary identity, profile bounds, unique row coverage
and wet/mark evidence. Expected identity must originate from the same trusted
native sampler; digests alone do not authenticate arbitrary JSON. Because
the surface producer reports only chunk-level postprocessing marks, any
authored column in a marked chunk is refused. Any non-geological obstruction
above ground is likewise unadmitted. This is deliberately conservative,
not a final protected/voxel proof. A partial profile may demonstrate a
definite infeasibility, but never produce an accepted reservation. A complete
compatible profile may atomically create only a non-replacing prospective
preview; it is explicitly not `wwl-generated-city.json`, and its runtime
activation and final native qualification flags are false.

The manually dispatched `wwl-square-preview.yml` runs two isolated public
seed Paper reference fixtures with native source identity and the same
actual CARVERS producer as the engine. The new scratch-only command is
restricted to designated GitHub CI, explicit opt-in, exact public seeds,
bounded coordinates and no online players. It uses no physical target
requests, and CI verifies the cold slots remain absent and no generated
city manifest exists. It can stop at a definitive physically incompatible
partial sample; this is successful evidence of refusal, not successful
city generation. A complete preview would still need actual road/gate
admission, rendered tower/stair/deck geometry, native physical writer,
whole-city freeze proof, Youer parity and independent <=60s spawn latency.

## Four-wide gate road proof

`square_gate_routes.py` adds a separate pure prospective route proof. It
consumes an explicitly allowed field of planned integer grades and an exact
occupied mask; it does not alter either, infer native permission, or render
blocks. Every gate starts on its own four-wide reserved internal landing at
the verified gate grade and must reach a whole four-column row in the origin
plaza. Straight rows may advance only with adjacent grade delta <=1; the
lower row retains an explicit facing for the required ascent. Turns require
an entirely available level 4×4 swept pad. Sideways stairs, conflicting
opposite valley steps and non-gate reservation intrusions are refused. The
search is deterministic and bounded; its conservative failure is not a
license to remove parcels or grade protections. All five actual square
landing masks reach the origin in a full-size flat synthetic fixture.
Neither the road solver nor native preview is invoked by the active planner.
The combined actual native pre-reservation adapter must still supply a
verified full-grade ownership field, gatehouse/deck/stair collision and
physical admission evidence before a new runtime manifest can be frozen.

## Retained wet-exterior no-op certificate

`square_wet_exterior.py` is a separate v-next certificate for **unchanged**
stationary source-water exterior, not permission to author wet ground. It
consumes the trusted native `VirtualTerrainSource.chunk` full snapshot
(98,304 voxels, 1,536 biome quarts, 24 postprocess rows, exact AIR-carver
mask and no native side effects). It independently recomputes the actual
Java DataOutputStream native SHA-256, pinned to seed, settings, registry,
boundary and chunk coordinates. The guard must be on the actual square
exterior silhouette, not a gate/road or structure column, and cardinally
adjacent to an actual prospective structural face. Its entire 384-block
column, 96 biome quarts, per-column mark rows and carver bits must be
identical; even a declared no-op write is forbidden. The initial certificate
also requires a separately retained guard chunk to remain byte-for-byte
semantically unchanged, or the same prepared chunk in a same-chunk case.

The exact prospective wall face is constructed only above dry stable
three-block native footing, in existing air, with no wet authored column
or marked source chunk, no native fluid/mark write, within the existing
4..21 deck height range. The local prepared wall face and exact declared
operations are compared independently; its actual top must be above the
unchanged native water surface, with the original deck clearance >=4.
This is a conservative local face fixture, not an emitted full city wall or
proof of tower, gatehouse, stairs, actual full native attachment or route.
The receipt records both native/prepared full digests, exact face operations,
guard coordinate, actual native top/state, actual prospective face top,
unchanged proof and false runtime activation/full-wall qualification flags.
No certificate is accepted for arbitrary flowing water, lava, ice or new
wet authored structure. The existing dry-only square reservation remains
unchanged and fails closed even if an independent wet certificate succeeds.

The designated scratch workflow still reproduces dry-only refusal first,
then requests exact full native snapshots for that specific wet guard and
its actual neighboring structural face(s). It compares the native full
column top to the verified surface projection, tries the bounded local dry
face, and prints either an exact no-op wet certificate or explicit physical
refusal. Neither result creates the runtime manifest. It independently
checks all 207 perimeter cold slots absent after shutdown. Synthetic tests
include positive cross-chunk marked water and same-chunk unchanged water,
tampered state/identity/biome/mark/carver, declared writes, wet wall and
clearance refusals. Actual whole-city wet support, full terrain fit, native
routes and independent latency remain separate unresolved qualification.

## Isolated water-open required tower platform

`square_wet_platform.py` tests one actual required nine-by-nine tower
projection, because both previously observed wet wall-face coordinates are
in tower masks (northwest corner center -252,-252; west side center
-252,-189), not just a five-wide wall ribbon. The full 81-column local
footprint is retained, with the inner seven-by-seven level platform,
three-wide wall-walk approaches, actual entry rows and outer parapet. No
tower removal/movement, wall shrink, exterior terrain change or artificial
island. This is a prospective platform, not a full built or habitable tower.

Historical wall_emit15 used water-open deck spans and sparse wet piers
with sixteen-station longitudinal support. This deliberately ports only
the open deck idea: **no wet piers**, no native water removal or fill, no
postprocess mark replacement. Each dry anchoring column requires a complete
native solid three-block footing, no wet voxel in its source column and a
literal contiguous masonry path from that footing to the deck. Native
stationary source-water columns get only above-water deck/parapet voxels.
All proposed edits must target actual native air without exact native
postprocess marks; all other native blocks, biomes, marks and carver bits
stay unchanged. The same existing strict four-column lateral support
distance is enforced over the actual common level solid deck through
verified dry anchor columns. Independent prepared-voxel checks rederive
the vertical anchors and horizontal support distances, check all changed
voxel indices plus protected native metadata, actual deck/headroom,
walkability and entry connectivity. The full exterior face guard remains
unchanged and at least four blocks below deck. The local common deck
height stays within original 4..21 surface constraints; a supplied future
global deck level must itself satisfy those exact bounds, never move to
gain acceptance. No inference that this local level fits the rest of the
square.

Synthetic corner and side tower fixtures admit 36 water-open columns
supported by 45 dry columns, max lateral distance 4, no water/postprocess
writes. All-wet footprint, five-column span, marked proposed deck voxel,
unsafe retained terrain, fixed inadequate level, tampered source/candidate
and missing whole native scope are refused. The designated actual seeds
are evaluated from exact full CARVERS snapshots for the corresponding
required tower and exterior guard, checking original dry-only/wet-face
refusal separately. A failed new wet platform is a genuine bounded
infeasibility witness, not a workaround; all 207 native cold target slots
and nonexistent runtime manifest are still checked after shutdown.

The active planner and existing wet/dry native terrain, fence, feature,
support and publication admission checks are unchanged. In particular the
current native span admission excludes authored structures, so this
prospective structure platform cannot be sent through that active terrain
span path as if it were ordinary dry land. Future integration needs its
own exact typed structure operation and whole-city source/ownership proof,
whole tower and rampart construction/stairs, full gate route and wet/dry
terrain fit, Paper/Youer native admission, cold recovery and <=60s first
spawn latency. No release or native activation of this experiment.
