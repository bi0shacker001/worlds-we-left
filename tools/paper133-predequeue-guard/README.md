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
