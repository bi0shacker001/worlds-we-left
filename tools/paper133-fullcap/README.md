# Paper 133 FULL-status simulation cap — source-only scratch hypothesis

Exact source Paper runtime jar SHA 020b6831758cfbaad2890d77eb05d664758319c12a1b190f6abf40323e96120e.
Moonrise NewChunkHolder SHA f4d6f20da1a437374654ec3854c9a39f5abea91a5ac77da2ab163386993f752a.
No live access, compilation, native runtime, instrumentation or deployment
has been performed. Exact method/class bytecode was read from the cached jar.

`NewChunkHolder.updatePendingStatus()Z` computes ticket status from
oldTicketLevel, neighbor readiness from fullNeighbourChunksLoadedBitset,
and currentGenStatus. At original bytecode 57..74 it loads owner, reads
pendingFullChunkStatus (@58), compares desired local 2, and writes desired
local 2 (@69) only when changed. ASM injects before the read, replacing local
2 with FULL only when desired is a higher simulation status in armed managed
scope and no independently verified durable receipt exists. Original
INACCESSIBLE (unload), native FULL, unmanaged worlds and receipt-admitted
requests pass. No ticket edits, no direct promotion, no cancellation of the
existing status consumers. Pin class bytes, exact one read and one write
site, bootstrap bridge because Paperclip has an isolated classloader.

Status recomputation candidate: on receipt, native tick thread only;
lock scheduler.schedulingLockArea.lock(x,z,2) (radius literal iconst_2
verified in native onFullChunkLoadChange), get current holder under native
lock, invoke native updatePendingStatus, release lock, call package-private
ChunkHolderManager.addChangedStatuses(List). It enqueues
pendingFullLoadUpdate; manager processPendingFullUpdate calls native
handleFullStatusChange and collects propagated changes. No fake tickets,
no direct handleFullStatusChange. If no holder, avoid a force load and let
future request use receipt. This lock/reflective path is a candidate,
NOT verified safe under real scheduler concurrency. Unknown/error means
withhold access and consider scratch run failed, not a claim of rollback.

A cap to FULL is not full publication isolation:
* FULL transition runs onChunkPreBorder (native full-cache), autosave,
  changeEntityChunkStatus, onChunkBorder (loaded list + LevelChunk.loadCallback).
  loadCallback fires Bukkit ChunkLoadEvent and entity load events, and can
  invoke decoration callbacks. Entity status tracking/packet/plugin APIs
  require independent publication barriers, even without entity ticking.
* BLOCK_TICKING calls ChunkSystem.onChunkTicking: inserts into ticking list,
  invokes LevelChunk.postProcessGeneration if not done, then
  ServerLevel.startTickingChunk -> unpack block/fluid ticks. Postprocessing
  runs fluid.tick, updateFromNeighbourShapes, ServerLevel.setBlock and
  pending BE/upgrade mutations. This is a real side-effect boundary;
  final semantic audit must include qualified effects or exact empty
  postprocessing evidence, or publication remains blocked.
* ENTITY_TICKING inserts into entity ticking list and changes entity lookup.
* ServerChunkCache.tickChunks reads the ticking list, then random/ordinary
  chunk ticks and natural mob spawn.
* Both ServerLevel scheduled block/fluid LevelTicks constructors bind the
  exact same LongPredicate isPositionTickingWithEntitiesLoaded(J)Z, which
  calls NewChunkHolder.isTickingReady(). LevelTicks.sortContainersToTick(J)V
  tickCheck at 131..141 before iterator remove @145/queue add @156.
  False leaves the due container pending. Do not gate after drain/poll or
  in tickBlock/tickFluid callbacks (would silently lose ticks). Existing
  scheduled tick registration/unpack semantics need cold NBT tests.

## Designated CI test entrypoint, not local execution
build-ci.sh requires WWL_DESIGNATED_BUILD and exact prepared Paper tree. It
compiles pure enum cap tests, packages exact class-pinned Java agent and
bootstrap bridge, and a synthetic smoke plugin. No source compilation or
test execution has occurred in this agent. The native smoke is a manual
CI recipe, not production receipt evidence:
- Fresh disposable Paper normal dimension seamtest, no players, no other
  plugins, no Crafty or old region paths; copy WWLFullCapSmoke.jar into
  plugins/. Start exact build with agent beside bridge:
  java -Dwwl.fullcap.disposableSmoke=true -javaagent:build/fullcap-agent.jar ... -jar paper.jar nogui.
- Scope only target chunk 100,100, far from default spawn. Require explicit
  startup log exact hook installed and smoke scope armed before requests.
- Console forceload add 1568 1568 1632 1632 (5x5 around target; keep force
  tickets until proof ends); wait until full=true, block=false,
  entity=false, receipt=false reported by wwlcaptest status.
- Console wwlcaptest release writes+fsyncs a TEST_ONLY synthetic receipt
  marker and invokes native recomputation. Then status should show
  full=true and requested native ticking states true, subject to actual
  native ticket/neighbor status (measure, don't assume).
- Remove force tickets, ensure unload transitions and clean shutdown.
  Repeat fresh opposite native request orders; capture queued scheduled
  block/fluid tick evidence and temporal old-chunk hashes before/after
  native promotion. The smoke currently reports status only; scheduled
  tick queue retention and postprocessing/native plugin/packet isolation
  **remain untested**. Production authority must come solely from verified
  durable semantic receipt, never a synthetic marker or console switch.
