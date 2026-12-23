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
