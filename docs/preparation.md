# Bounded fresh preparation and eventual lazy generation

Full preparation is currently the qualified mode. For an explicitly authorized blank disposable
world, the complete immutable plan is loaded and its planned chunks + transition + two-chunk
native feature halo are requested. The login gate stays closed through generated-chunk coverage,
reconciliation, and the separate loaded audit. Prior player worlds remain forbidden.

- `fresh-preparation-mode: FULL`
- `fresh-preparation-concurrency: 1` (default; bounded 1–8)
- `fresh-preparation-tick-budget-ms: 10` (bounded 1–25 ms)

A wider window issues independent Paper asynchronous requests only up to the chosen cap.
Context-sensitive exterior seam-apply requests remain deliberately serial and are never overlapped
with another deliberately issued request. This is not a proof that the native generation
scheduler internally processes feature halos in a completely identical order. The final plan
coverage gate and explicit city reconciliation/audit remain essential.

Finalization/audit load only existing FULL chunks. Each reference has at most one bounded
temporary plugin ticket until its deterministic plan-order main-thread turn. Tickets are removed
on completion, failure or plugin shutdown. Multiple available chunks may be reconciled in a tick
only until the budget; a single expensive chunk can exceed it and no further one starts afterward.
No permanent force-load tickets. Window/peak counters are in `wwlprepare status`.

The eventual native architecture does not require mandatory world pregeneration:
1. First intersecting chunk deterministically identifies the city's canonical anchor/bounds
   from actual seed, policy/version and registry/context evidence. Arrival order cannot choose
   different city boundaries.
2. The global plan is a pure derived artifact; cache is optional and validated by its complete
   input digest. Native seed/density sampling need not generate the entire live city.
3. Each native chunk generator consumes only its deterministic slice at generation stages,
   with explicitly clipped native feature placement/structure reservations and no old-world
   write authority. Native feature spill from neighboring chunks cannot be permitted
   to modify already finalized/player-visible city cells.
4. `SPAWN_BOOTSTRAP` generates just the visible spawn region and its feature dependency halo.
   `ON_DEMAND` derives/finishes required slices as chunks become visible. No chunk is streamed
   to a client until the exact pinned slice is finalized and audited, and a player-modified
   chunk retains its immutable initial admission receipt, never getting rewritten.

`LazyAdmission` is a pure tested dependency rule, not a packet interceptor. Current Paper
populator cannot guarantee chunk visibility and late feature isolation from a movement listener
alone. Both proposed lazy modes are fail-closed in this adapter; only FULL mode can open login.
Future NeoForge/native Paper adapters must supply exact chunk-stream admission or prove generation
stage finality, registry and world seed provenance, and separately qualify boundary-first generation
ordering dependencies. Unknown context does not silently become native-empty context.

### Optional exact Paper coast projection (test-only v2)

The previous whole-city Paper qualification failed seed 123 on retained wet
62 versus authored dry 66 (native surfaces 62/64), and seed -987654321
on retained wet 62 versus authored dry 65 (native surfaces 62/62).
Those failure witnesses remain explicit strict edge regressions. The fresh
reservation policy `bounded-dry-rise-coast-v2` computes the optional fill
ceiling from exact retained native wet columns, with the same native edge
step allowance already required by the verifier. That ceiling propagates
through the existing bounded four-column dry-apron correction halo.
It never changes fixed grades, edits unowned columns, lowers a dry bank
below retained wetness, deepens an authored cut, or converts a reclaimed
bank into submerged terrain. Infeasible constraints remain a refusal,
not an exception to wet, step, support or fence admission. Both exact
admission and the virtual writer share the same native evidence projection.
The earlier v1 policy remains recognized without applying the new coast
correction to its preexisting reservation; no existing world was changed.
The synthetic native-edge tests precede designated manual Paper qualification.
Do not publish an artifact until actual native parity, both whole-city
seeds, normal-player demand and restart/cold admission all pass.

### Local dry span and bounded native demand (fresh test policy v3)

The exact v2 support-cache run passed the first four ordinary player views
for Paper seed 123, then refused fixed grade 67 over native ground -6
(chunk 10,-11, local 11,0): 73 blocks exceeds the existing 64-block
cut/fill guard. v3 does not fill that native depth. It may prepare a
three-block elevated dry slab only at an already fixed owned grade, with
exact native air/snow clearance and no retained upper fluid. Native
blocks/carving marks below the slab are untouched. The actual support
graph must prove a lateral anchor no more than four steps away before any
physical publication. Unknown, wet, obstructed or unsupported spans remain
a strict refusal. Existing v1/v2 reservations do not use this new span.

Native demand qualification also remains performance-sensitive: the
negative seed previously timed out on the first edge view. Exact local
support preparation now coalesces duplicate requests and holds only
bounded source-instance-specific in-memory witnesses (24 full/128 support).
Bank support reads the same native states and geology qualification as the
full column, proven against actual native parity. An optional apron
demand may submit a single bounded nine-witness local clone batch rather
than serially waiting for each proof neighbor. That batch is detached
CARVERS evidence only, never a physical chunk ticket, region write or
mandatory pre-generation. Actual normal-player demand, anchor proof and
cold restart still gate release.

The v3 fresh-test city 123 subsequently refused a different fixed column,
chunk 10,-12 local 10,15 (native ground -4, grade 67). The v4 disposable
startup logs exact native ground, water extent, clearance and planned
span eligibility for both public-seed failure columns before preparation.
It does not infer a dry cavity or fill a submerged column. A raised
three-block deck may span exact contiguous ordinary source water only
when its lowest slab block lies strictly above that water and the existing
four-step lateral anchor proof succeeds. v4 explicitly excludes every
planned building/farm parcel, the origin plaza, and any above-grade
structure/ecology other than an ordinary single road stair. All native
water, rock, cave volume and marks below the deck remain unchanged.
The normal 64-block cut/fill, edge, and fence checks remain in force.
Previous policies are pinned to their own raw plan digests.

Negative-seed timing showed a 16-entry native evidence LRU saturated
during the ordinary player view (49 chunks at configured view radius 3,
before support halos). Only the disposable fast-origin trial now admits
64 immutable native snapshots, still strictly bounded; nontrial limits stay
unchanged. Actual clone parity verifies revisiting the original native
witnesses after >16 exact witnesses does not reconstruct them. Cache hit
counts and preparation timing are reported for real demand.

### Native demand and optional retention (fresh test policy v5)

The v4 actual startup diagnostic measured both seed 123 deep fixed columns
as permitted nonparcel land, native ground -4/-6 with ordinary retained
water at 62, planned grade 67. The full native column was not contiguous
water. The v5 deck retains those native water/air pockets untouched;
only the actual dry three-block slab above the observed wet surface is
eligible, with the same parcel exclusion, exact geometry and four-step
lateral support gate. Earlier v4 reservations retain their old behavior.

The same v4 run passed six ordinary player views (213 received / 181
ticking) before strict authored grades 67/64 at -109,234 -> -109,235
failed. v5 may leave a reclaimed optional wet fill entirely native if and
only if the proposed authored edge is a cliff and the exact retained
column passes every adjacent provisional edge. All final adjacent edge,
fence and support checks still run. No fixed grade is moved and the native
wet column is not edited.

The negative seed's trial cache reduced first join to 74.83 seconds,
native constructions to 236, target resolution to 0.56 seconds; however
the ordinary distant teleport still caused a synchronous main-thread
chunk wait and client timeout. The trial engine now defers only already
authorized cold command destinations using Paper 1.21.1's
[asynchronous chunk load API](https://jd.papermc.io/paper/1.21.1/org/bukkit/World.html).
It checks the same managed-admission policy before requesting the single
destination and again before resuming the original cause on the server
thread; new commands/disconnect/shutdown invalidate stale pending requests.
The qualification still uses ordinary player teleport/view demand,
unchanged timeout and distant-unclaimed checks, and requires the actual
async destination completion. There are no additional physical pregen
requests or artificial test generation commands.

### Fresh-test v6: preserve native substrate and smooth optional fill

v5 exercised the actual authorized asynchronous first-edge teleport in
both native seeds (20.7s and 23.2s) without the earlier client disconnect,
and the negative seed reached 13 ordinary player views, 393 received /
356 ticking. It then refused authored dry 60/63 at 21,264 -> 22,264
(native surfaces both 58). v6 permits only lowering optional fill toward
the immutable neighboring provisional authored-grade envelope, bounded
to two columns, never below the existing safe ground/wet floor and
never deeper than an existing cut. Fixed grades stay fixed. The original
strict two-block authored edge check remains authoritative.

The positive seed's next refusal was an attempt to overwrite exact native
marked packed ice with stone (local index 31186). v6 retains the original
solid ground block when raising an owned grade and places fill above it.
Only an exact original packed-ice mark may proceed when its native state
is still identical, fluid-empty and unprotected; arbitrary nonfluid or
protected marks and any write through an existing native mark remain
refused. Existing ordered-mark, native-effect, block/fluid tick, protected
geometry and durable publication audits still run, including after
postprocess; any packed-ice state drift is a refusal. This is a narrow
test qualification, not a blanket native postprocess bypass or release.

The v7 fresh reservation uses the exact retained dry edge allowance as an additional cap for optional fills. The negative public native seed advanced through 18 ordinary player views (525 received, 483 ticking) under v6, before a one-block optional fill at `(11,270)` worsened native surfaces 55/53 into an authored 56/retained 53 cliff. The fit now retains native 55 in that witness; all fixed, native, wet-floor and strict final checks remain unchanged. The positive v6 cold command reported an unavailable destination without distinguishing failure from registration. The callback now reports actual exception/null/coordinates, and only the successful exact chunk result may defer a single normal tick for registration; no new load, ticket, synchronous fallback or timeout extension is introduced. Native v7 qualification remains required.

The v8 fresh reservation replaces chained one-sided fitting with a bounded two-sided immutable interval graph. Optional terrain may move only toward original native ground within its prior proposed displacement; fixed grades stay exact. Every retained-facing interval uses the original edge allowance and retained wet floor. A shortest-cardinal-distance envelope propagates both lower and upper limits across connected authored candidates within twelve columns, terminates at fixed vertices, and selects the common midpoint. No fitted target is reused as an input to another target, and no physical terrain is generated to compute the fit. Where interval constraints conflict or effects cross the finite proof horizon, the unchanged exact final edge verifier remains authoritative; this is not a claim of universal feasibility. Synthetic fixtures cover the real v7 78/75 cut and a chained 64/67 ripple, iteration order and incompatible intervals. Both v7 cold commands succeeded; native v8 seed and runtime qualification remain required.

The v9 fresh reservation treats the coarse authored grade as a soft preference. Exact v8 native interval evidence at `21,264` found native 58, proposed 60, propagated lower 61 from `24,266`; the artificial preference cap 60 was incompatible. The second native coast witness, `-108,235` preferred 64/`-107,235` preferred 68, similarly required a deeper optional cut than its previous preference allowed. For an already-reserved optional authored candidate, preserve native edit direction but use the existing 64-block displacement and world height as physical interval, plus exact retained-edge/wet constraints and fixed anchors. The bounded immutable preferred envelopes choose a deterministic midpoint clamped to hard feasible bounds. Candidate ownership, fixed land, fence, exact water, support, native intent and final edge admission remain unchanged. Hard interval conflicts refuse rather than publishing an unsafe fallback. Synthetic true witnesses are included; native whole-city and independent ≤60s first spawn qualification remain outstanding.

The v10 fresh reservation additionally treats the direction of an already reserved dry optional edit as a preference. The existing writer explicitly admitted either sign of `grade-ground` only within the same absolute 64-block bound and rejected any changed native postprocess/fluid voxel. The actual v9 diagnostic at `172,-241` showed raw cut69, native70, prior raised preference81, immediate retained-edge cap70 and upstream lower71 from `172,-248`. Preserve every fixed/unowned/no-op column and wet reclamation direction; for dry authored optional columns the valid cut floor is additionally derived from actual highest retained native fluid and postprocess mark, retaining the exact original solid substrate when grade returns to native. Physical writer, exact final edges, native postprocessing, fence and support verification remain unchanged. The real v9 coast pair became 64/66 and passed the exact edge; hard incompatible v10 bounds still refuse. Neither a whole-city release nor the separate ≤60s first spawn gate has been proven.

Native v9 negative fixture reached all 1,112 ordinary sent/ticking chunks and matched commits, then clean restart reloaded all 1,112 receipts. Independent cold audit correctly refused an unclassified empty mask. For an exact fresh coarse apron with no fixed grades, authored operations, engineered columns, support or modified voxels, the runtime now explicitly checks that every preparation phase preserves original blocks, biomes, native marks and carving mask. Its trial pin declares the native-only apron and records the immutable source and prepared semantic digest. The independent stopped-world decoder will accept an empty mask only for that exact declared native-only proof, with the scope absent from the fixed seed plan and the original checksum-protected COMMITTED ledger matching plan/source/prepared/protected digests and coordinates. It continues checking FULL state, all biome quarts, scope digest and region immutability; authored or historical scopes still require nonempty masks. Eight offline admission regressions cover forged/missing/tampered proofs. The negative v9 first spawn took 129.87s, independently exceeding the unchanged 60s requirement; no production release is claimed.

The v11 fresh optional apron preserves actual natural steep dry terrain only in the outer half of its existing bounded width. Exact v10 diagnostics at `172,-241` and `172,-248` proved a genuinely incompatible all-authored interval: native70 beside retained66 caps70; native87 has retained-facing minimum85 seven authored steps away, propagating lower71. The new deterministic immutable decision retains actual native dry columns on an existing steep (>2-block) natural edge only outside the inner apron, with no fixed grade, engineered cell or structure/ecology/bridge operation. It never authors a cliff to imitate native land, never changes a fixed/structural/fence column, and every retained neighbor constrains adjacent authored intervals using the unchanged physical verifier. The writer skips the retained native column and final geometry/fence/support/native intent checks still refuse unsafe results. The native v10 negative seed and cold proof remain separate evidence, and no release or latency qualification is inferred.

Independent planner CPU optimization: reuse exact room-candidate membership sets, traverse the same connectivity relation without reconstructing neighbor lists and repeat the identical per-floor reachability traversal only once. The full 72-parcel synthetic CLI manifests were byte-identical before/after for seeds42 and8397010567049089710 (SHA256 b19a30c6c08227632c4b9a145fcdd01f96326d7bcb3bc51fffd221ff952145a9 and 6c2a934964573e7dc3bd5099c9e92f3c26506b55dd4eb777e6904631af62c8e6), all parcel/exterior/fence proofs passed. Local measured wall times17.379→9.267s and14.957→9.901s. No layout, ownership, material, randomness, native fitting or release criterion changed. This is a synthetic planner CPU result only; actual first-spawn ≤60s native qualification remains required.
