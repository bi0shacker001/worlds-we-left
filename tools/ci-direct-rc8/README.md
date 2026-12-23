# RC8 implementation / synthetic public CI
This is the bounded RC8 native direct-writer source plus frozen portable reader
and core dependencies, not the exact private Firstlight plan. The public probe
substitutes its compile-time source, aggregate and donor fixture digests with
a generated synthetic source. All geometry is synthetic flat public seed 42,
two city chunks (empty and loot single chests), one shoreline and one apron,
with 166 synthetic guard chunks. It contains no private world save, seed,
donor, layout, generated plan, credentials or private binaries. The deployed
private candidate requires separately approved exact inputs and cold audit.
This workflow does not access them. No binaries/worlds/artifacts uploaded;
compilation and ephemeral test data remain on runner only.

CI uses exact Paper 1.21.1-133 launcher and patched server SHA256, ECJ 3.38.0
and Gson 2.10.1 pinned byte hashes and Java 21. Paperclip patch-only uses
official Paper distribution and its embedded pinned libraries/checksums.
If the legacy build is no longer served by Paper's official host, CI fails
rather than using a newer build or unverified mirror. See
https://docs.papermc.io/misc/downloads-service/ and
https://github.com/PaperMC/Paperclip for source distribution details.

Pure tests cover policy, regional candidate selection, receipt ledger and
portable bundle/typed chest reader. The native smoke exercises the same
bounded direct-writer implementation on Paper, checks actual FULL semantic
digests and journal COMMITTED checksums after clean stop. This is not the
independent cold block/biome/NBT re-read, reversed native order or open wild
feature guard. Neither private plan generation nor production runtime
qualification is claimed. Native smoke must fail closed on error.
All compilation/runtime verification happens on GitHub-hosted CI only.

Multi-seed matrix: Flat/public 42 (plains), terraces/public 123
(forest), rolling/public -987654321 (dark forest), rugged/public 20261223
(birch forest). Distinct synthetic per-column height functions, generated
source image and native biome assignment; still no authentic native donor
survey or procedural city calibration. Each matrix job starts independent
scratch worlds, verifies all four FULL receipts in forward and reverse
request order, reads already committed outputs again without requesting
generation, and compares actual semantic hashes across both trials.
Pure whole-origin policy and exact scope/namespace tests run in each job.
Selective mod policy is not yet wired into actual native generation callbacks.

### Lazy phase experiment (separate source branch)
New empty synthetic worlds only. The same globally frozen plan and virtual
terrain evidence are immediately available, but no generation claims or
physical target chunks at startup. Native generation callback makes an
exclusive per-chunk claim; emit finalized terrain, confirmed structure
changes, then permitted ecology; typed metadata stage follows. A separate
far-away city target stays absent/unclaimed until requested. Test both request
orders and read-only rechecks. Player login remains closed because actual
pre-dequeue packet/tick/movement gate is not yet qualified. This test is not
live-ready, native open-wild guard, nor automatic city confirmation.

Player-view integration branch only: exact startup agent pre-dequeue hook;
managed requested chunks remain in queue until the actual FULL semantic
receipt is durably COMMITTED. Predicate queues verification without world
calls; server-thread consumes only existing FULL target. Native packet
client verifies journal on receipt. No target generation commands; a CI
spectator teleports to known unowned frozen guard and native view-demand
requests managed slices. Only a fixed loopback CI identity can log in.
Known safe spawn and unowned synthetic guard positions only. This is not
native whole-world provenance/complete pre-tick/access, real modded or
real city gameplay admission; the CI fixture disables ticking changes.

Confirmation stage: whole immutable preliminary origins are canonical-digest
bound, evaluate actual finalized virtual terrain support/clearance, explicit
registry and typed metadata certification; mandatory origins fail closed,
optional alternatives resolved deterministically, unknown and old ownership
never clipped. CI's two adjacent synthetic city chunks are one origin, the
shore another; confirmation occurs before first write claim in that region,
then bound into receipt digest. The fixture contains simple chests/paving,
not a production procedural building or validated full native terrain solver.

Organic apron branch: actual authored large shapes are generated with policy
height/radius caps (not clipped) and spaced independent small-groundcover
origins with a higher near-edge density floor. Complete footprint resolution
still precedes each chunk-local slice. Unknown biomes intentionally have no
authored recipes; this is not native registry-exact ecology or open-world
guard qualification. At the outer edge only the supported recipe multiplier
reaches one; do not claim full native feature parity.
