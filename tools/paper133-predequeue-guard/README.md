# Paper133 pre-dequeue admission hook (SOURCE ONLY)
No build, runtime, live or old-world data used. Exact Paper 1.21.1 build 133
remapped server jar SHA020b6831758cfbaad2890d77eb05d664758319c12a1b190f6abf40323e96120e.
RegionizedPlayerChunkLoader$PlayerChunkLoaderData.class exact SHA
9650420f19109463258c410e109da1f470d861c2ac77e672982ede4394b6a3ac.
ASM 9.7.1 startup hook in updateQueues(J)V inserts readiness check just before
sendQueue.dequeueLong at original offsets1091–1098, after native
postProcessGeneration and native queue revalidation. False jumps to existing
flushDelayedTicketOps/RETURN at original1121. No queue pop, sentChunks
mutation, received-holder marker, ticket manipulation, retry bypass or packet
batch alteration. Until readiness becomes true the existing head blocks later
sends for that player (head-of-line delay, intentional for first prototype).
Native rate quota may be consumed but queue remains and retries next ticks.
No synchronous IO/chunk requests inside readiness predicate.

Separate bootstrap-visible bridge required (Paperclip isolated class loader);
configure exact managed Bukkit world names via
-Dwwl.admission.managed-worlds=firstlight-scratch. Other worlds pass unchanged.
Scoped world defaults deny until explicit UUID-bound registration by adapter,
and denies on wrong UUID, missing readiness entry or readiness error.
Registration.close returns scope to deny. Readiness monotonic durable receipt
lookup only, no world/chunk/tickets/scheduler calls. The startup transformer
aborts exact scratch JVM on target fingerprint/shape mismatch rather than
silently dropping instrumentation. Absence of hook activation must also block
adapter login/operation until independently attested; source-only prototype
has not been tested to activate on real Paper.

Bounded failure policy (adapter responsibility, not implemented here):
track managed request/player age on main thread outside native queue,
deny movement/interaction/teleport into uncommitted areas, and disconnect
with explicit "chunk preparation unavailable" reason when bounded admission
deadline or terminal durable failure occurs. Do not remove stalled chunks
from sendQueue, do not synthesize sent markers, do not unblock on timeout.
Avoid per-tick logs/hot-path IO; guard counters available for monitoring.
Synchronous request causing gate delay cannot wait on main thread for IO.

This is a packet queue gate, NOT full physical runtime publication/ticking
barrier. Native full promotion marks chunks accessible before autosave/
entity transitions/load callback; gating FULL early would deadlock an adapter
that waits getChunkAtAsync/FULL then save-all. Native postprocessing can change
states before send, so durable admission must account for final audited
postprocessing and ownership before joining. A production scheduler needs
explicit pre-tick access gating too. Bukkit PlayerChunkLoadEvent is called
AFTER packet send (static PlayerChunkSender.sendChunk at bytecode29); Bukkit
ChunkLoadEvent occurs before legacy population in LevelChunk.loadCallback and
is not an admission gate.

Exact Paper main server still calls vanilla PlayerChunkSender.sendNextChunks,
but both internal ChunkMap.markChunkPendingToSend methods throw unsupported and
class scan finds no internal caller beyond those classes. This prototype
guards normal Moonrise sendQueue only; custom NMS direct/static packet sends,
plugins modifying pendingChunks, proxy packets, and alternate server builds
are NOT qualified. Do not add early return in static sendChunk: Moonrise calls
after dequeuing, adding sentChunks and moonrise$addReceivedChunk, so retry/
tracking state would be irreparably inconsistent.

CI script build-and-check.sh requires JDK21 and pinned ASM core/tree and exact
remapped server jar; shape tests assert source class fingerprint, one guard
branch immediately before existing dequeue, existing flush path, exact
instruction-count increase, invalid hash rejection. Bridge tests cover scope,
UUID, unregistered, durable-ready and error denial. Actual JVM verification,
real queue lifecycle, multiple concurrent managed/unmanaged players,
disconnect/timeouts, retries, and native tick/access gate need separate
controlled dedicated server tests. No live installation.

## v2 managed dry pre-postprocess gate (source only)

This separate revision adds a guard to the original exact loader class
before ALOAD26 at native offset1055 (postProcessGeneration invocation
@1057). False takes existing flush/RETURN @1121; original predequeue
protection at @1091 remains intact. Native FULL admission and ticket-stage
logic untouched. The new tests verify two exact boolean branch sites and
+23 real instructions. Not compiled or run yet.

Adapter must use
`Guard.registerDry(worldName, worldUuid, durableReady, exactDrySample, LevelChunk.class)`
instead of the ordinary registration for the explicit managed dry sample.
Ordinary registration deliberately does **not** authorize managed native
postprocessing. Known unmanaged worlds pass unchanged. Exact sample
eligibility is a fast predicate supplied by the trusted scratch adapter
(and remains separate from the durable receipt predicate). A receipt before
required postprocessing is treated as an ordering error and denied.
Registration performs unique resource-byte pin checks for the following
original Paper133 classes outside the queue hot path:
- LevelChunk db5f752d2665bf1ba762e0d6b903aa03c1f0290acf1e6c5ea7b0b70e7dde4eec
- ChunkAccess 9e4dd04a79afe1a69344fdd46c2579f0e1b86c59b1d6c0c248d473eaf6a3387e
- UpgradeData 9293dc81bd2db3c23575aae6424c39b67f785cd64726b277bb1083262131a200
- UpgradeData$BlockFixers a8b3fb81973ac59642a7e73a47f1c29ee52aa59edc90db4977d9db5cc3b64c
- UpgradeData$BlockFixers$4 343a28a9d84c3102e1c0d4cb9c55bdecec7934da38e6736185462762c9724aab
- UpgradeData$BlockFixer 5f16b9010c607630c2883edaf28d77dc23b9b9b99f4c4b8f929d634e3e1919b8

For exact known LevelChunk (not subclass) and exact local x/z, the read-only
empty gate requires all postprocessing section lists null/empty, actual
pendingBlockEntities empty, UpgradeData index/sides empty plus both private
neighbor block/fluid tick lists empty, exact singleton native LEAVES fixer
and all sets in that fixer's current-thread queue empty. The native caller
has already passed the tick-thread check; ThreadLocal.get may initialize a
fresh empty list, but does not execute a fixer or mutate world blocks.
Unexpected classes, reflection issues, malformed/unknown state or missing
registration fail closed; no marks cleared, no queue mutation, no postprocess
flag set. Qualified call still executes ordinary native postProcessGeneration
and its done flag, after which the separate final semantic audit and durable
receipt must precede packet dequeue. Do not call native postprocessing from
other paths on managed uncommitted chunks unless separately qualified.
Resource hash is not proof against an arbitrary competing runtime
transformer; first scratch scope must exclude such transformers/other plugins.
Native proof needs actual positive dry-empty case and negative nonempty marks,
pending BE, both neighbor tick lists, fixer queue and wrong/absent scope.
Designated CI only; no local builds.
