# WWL selective world generation (source-only design, schema 1)

This policy is per stable logical world ID AND actual registered dimension ID,
not dimension name aliases, client mod lists or global mod toggles. It is a
loader-neutral policy resolver, not a second plugin or a mod-removal mechanism.
Firstlight is the authored city plan. Hearthgrid remains unrelated.

## Rule vocabulary

A policy contains schemaVersion=1 and dimensions[]. Each dimension has world,
dimension, rules[]. A rule keys one generation stage AND one exact registry
resource ID, with a selector for exact entry ID or one explicit namespace:*.
The eight stages are TERRAIN, BIOME_ASSIGNMENT, CARVERS, ORES, STRUCTURES,
VEGETATION, OTHER_FEATURES and ENTITY_SPAWNER. Default is deny for unmatched
IDs, unknown IDs, unconfigured stage/registry or unconfigured world/dimension.
Exact selectors override their namespace rule (including narrow explicit
allow overriding broad deny). Duplicate exact or duplicate namespace rules
are rejected. Rule order is irrelevant. There is no wildcard across all
namespaces, stages, registries, dimensions or worlds.

Modes: DENY; REGIONAL_PLAN, meaning an exact registered entry is implemented
by a qualified deterministic whole-origin planning adapter; CERTIFIED_NATIVE,
meaning additionally a qualified isolated native implementation can evaluate
its complete effect before committing owned slices. No arbitrary native bypass.
Presence OPTIONAL means absence is accepted, REQUIRED means missing ID or
effective namespace rule is a blocking configuration issue. DENY never
requires a mod. An allowed installed ID with no exact compatible adapter
certificate is BLOCKED, not delegated and not silently switched off. An
unconfigured dimension blocks admission until explicitly configured; this
does not imply rewriting or deleting existing chunks.

An example data file is supplied as `selective-world-policy.example.json`.
The Old World/Abyss keys are *example placeholders*, not asserted actual
runtime dimensions. Lost Cities is an example integration: only allow the
actual loader-discovered Lost Cities registry IDs in the configured Old World
profile after qualification, never in primary Overworld. Quoted example
namespace is illustrative, not an assertion of mod's actual registry hooks.
Abyss may opt in different integrations and needs its own explicit dimension
binding. No hardcoded dimensions except vanilla resource identifiers in
example. Do not require any mod if its rules are disabled/absent. The primary
Overworld policy intends vanilla and authored city only. Vanilla underground
carvers, ores and ordinary features are NOT globally disabled simply to
exclude mod features; city-exclusive reserved belowground volumes remain
authored constraints, not a global cave/ore ban. This example deliberately
cannot be admitted until exact certification exists. No production settings.

## Stage placement/registry identity

Stage category and registry are separate; e.g. ores and vegetation can both
be placed_feature entries. Loader adapters classify the exact resolved
ConfiguredFeature/PlacedFeature and all placement modifiers/filters, rather
than infer from ID substring. Terrain noise settings, biome sources or
dimension generation providers can be registry-backed or loader-specific
synthetic capability IDs, but those IDs need a separately certified manifest
rather than guessed mappings. Entity/spawner here means worldgen-generated
entities, templates, spawners and BE payloads, not gameplay spawning,
mob AI, recipe systems, or arbitrary mod code. Structure-template processors,
carver/fluid/tick changes and biome assignments must be captured as effects.
A correctly classified vanilla ID still requires qualification under policy.

1. Bind actual world seed, dimension and generator version, exact loaded
   registry snapshot (IDs, classified stages, provider implementations,
   implementation/code+data/config digests, dependencies/versions and
   certification evidence), policy digest, and authoritative boundary
   evidence. Canonical policy hash is independent of rule order; the registry
   digest must come from trusted adapter snapshot verification, not self-
   assertions by mod callbacks. Freeze these before region reservations.
2. Preliminary global/regional plan resolves authorized terrain, climate,
   reserved structure volumes, native structure adaptation and policies.
   Mod structures requiring native terrain adaptation are reserved here,
   not silently applied afterwards. Unknown dependency effects block.
3. Compute terrain virtually from immutable neighbor constraints and actual
   seed/settings: terrain + biome + carvers, then ore/substrate resolution
   and fluid/support state at agreed pre-confirmation stage. No real chunk
   pre-generation mandated, no structure/decorations yet. Any ore placement
   with a side effect outside terrain policy must instead be a qualified
   planning transaction prior to confirmation. Cross-stage configuration
   doesn't grant additional writes.
4. Confirm whole structure footprints/clearance/support, including typed
   metadata, reservations, intentional floating structure policies, then
   deterministic re-solve or fail. Complete native origin effects including
   dependencies must be known before any write. Stable global identity/rank
   resolves collisions; bounded region evidence/halo, not chunk arrival
   order or local cache hashes. Freeze confirmed plan and exact policy and
   registry fingerprints; no silent fallback if registry/version drifts.
5. Emit requested terrain+structure chunk slices only after durable claim;
   ecology/other feature candidates evaluated against finalized terrain and
   confirmed structure reservations, complete footprint accepted/rejected as
   one; then typed metadata and qualified entities. Guard must enforce all
   reachable blocks, BEs, entities, ticks, fluids, postprocessing, direct
   ChunkAccess writes, structure/template processors and cross-boundary
   placement. Reject uncertified native path prior to any physical write;
   never allow a mod to claim certification by returning a self-described
   footprint. Existing and already published chunks strictly immutable.
6. Independent semantic verification + durable publication ledger and
   exposure gate. Diagnostic reasons identify world/dimension/stage/registry/
   entry/selector, absence vs exclusion vs unqualified, provider evidence,
   source versions, footprint decision and blocker. Do not publish failed
   plans. Changing policy/registry requires explicit fresh plan/version or
   separate validated migration, never silently regenerate old chunks.

## Adapter capability matrix (not installation instructions)

| Capability | Paper 1.21.1/133 | NeoForge 21.1.268 |
|---|---|---|
| Loader-neutral allow/deny/required/exact overrides | source resolver; not wired | same resolver; not wired |
| Strict vanilla/authored native bounded replay | prior actual scoped RC6 tests | no equivalent live proof |
| Optional mod namespaces/registries | not present on stock Paper; plugin-specific integration only via exact provider adapter | native mod registries discoverable, exact provider effects still need certification |
| Biome/carver/ore/structure selective native interception | public Paper stage toggles not granular enough; version-pinned native adapter required | registry/biome modifiers change candidates but do not establish whole-origin behavior; version-pinned hook or mod-provided deterministic recipe required |
| Full virtual terrain with exact native carvers | unqualified (native noise-only probe insufficient) | unqualified |
| Whole feature cross-edge footprints | actual bounded frozen mushroom proof; open wild guard not qualified | source-only bounded interception, no runtime proof |
| General native structure/feature transactions | unqualified, open effect paths remain | unqualified; arbitrary mod callbacks cannot be certified automatically |
| Typed metadata/BE and entity admission | bounded native codec/replay proven; no generic live entities or player exposure gate | unqualified |

Actual production default must fail closed until policy + capabilities +
preconfirmation/whole effect guard/old publication enforcement qualify. This
is not full-world vanilla parity or installed mod support. Exact vanilla
registry enumeration and classification on designated runtime remain tasks.
RC9 city overlays do not change this policy API; freeze exact source binding
only after the root authorizes merged RC9 and owner-designated validation.
No live deployment, no local compilation or build.

## Designated verification handoff

Source `src/main/java/com/oniimediaworks/wwlboundary/WorldGenerationPolicy.java`,
test `tests/WorldGenerationPolicyTest.java`. Run the same owner-designated
Java 21 ECJ source and test compile as existing pure core; then
`java -cp build/classes:build/tests com.oniimediaworks.wwlboundary.WorldGenerationPolicyTest`.
Test source covers stage/registry isolation, dimension separation, deny
default, exact allow/deny overrides, required vs optional absence, unknown
capabilities and incomplete guards, duplicates/invalid selectors and canonical
policy fingerprint. No local compilation requested or performed. Next actual
test must bind an exact runtime registry snapshot for Paper and NeoForge,
native provider classification and exact effect certificates, then exercise
both feature orders and immutable neighboring chunks. Current world-policy
resolver does not provide execution authorization on its own.
