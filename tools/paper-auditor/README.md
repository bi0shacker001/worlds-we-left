# WWL exterior terrain audit (experimental, read-only)

The independent pure Java ExteriorAudit compares exact 3-D block-state and biome snapshots
at cardinal and diagonal boundaries of a newly generated target. The caller must identify
the pinned world UUID, actual seed, generator identity and rules digest; every neighbor has
one explicit decision (captured, confirmed absent, or unavailable). Unknown is not absence.

The Paper 1.21.1 observer is **disabled by default** and is not a city editor. It takes
immutable snapshots only from a new chunk event and its already loaded neighbors, then
computes one bounded async report. It does not load or force-load chunks, change block
data, or repair anything. A config digest in the report binds exact sampling settings.
The operator can exclude the city and apron using inclusive rectangle bounds, or run it
standalone over the entire Overworld. Sample stride defaults 32; stride 1 attempts every
new event but busy cases are skipped and counted. It is intentionally not exhaustive.

Each JSON report logs target and neighbor image hashes, origin/provenance status,
face height difference, deep air transitions, fluid face differences, biome transitions,
and isolated interior geology candidate cells. Coordinates/examples are bounded, not a
list of every differing block. Exact block states are hashed, not all exposed in logs.
Natural cliffs, caves, waterfalls and biome boundaries are expected. These observations are
not proof of a fault; there is no automatic remediation or grading rule. The Paper snapshot
adapter cannot prove structure history, player/protection provenance, future neighbor
generation or the original natural donor. It labels these unknown, never invents them.
Structure evidence counts are useful only when supplied by a verified future adapter.

Native event observation is after generation, not a replacement for boundary-first
generation before native noise. True 3-D generation needs separately reviewed density,
fluid/structure and player-boundary provenance, and a frozen donor before writing.

Intentional floating structures: configure registry IDs, not material names. The core
accepts a separately attested registered structure region and its evidence digest. Only
a verified region matching an allowlisted type counts an isolated block as intentional.
A name alone, an unverified region, or an unknown structure remains an observation,
never a removal target. This Paper snapshot adapter has no trustworthy registry region
provenance; it accepts the policy but supplies no verified regions, so cannot suppress
on name alone. Future NeoForge adapters must supply actual loaded registry/start evidence.
