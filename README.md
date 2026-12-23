# The Worlds We Left — WWL Generation Engine

A deterministic Minecraft 1.21.1 world-planning and generation engine with a shared core and loader adapters. **One core, two integrations.** Java classes in `core/` contain the plan/manifest, lifecycle policy and terrain algorithms once. The Paper plugin and NeoForge server mod compile against that same code; an optional NeoForge client handles world-information payloads. Plugin and mod binaries are separate loader-specific builds, not interchangeable jars.

## Repository layout

- `core/`: portable Java 21 manifest, terrain, boundary and typed-operation contracts.
- `paper/`: Paper 1.21.1 adapter and runtime-fixture test sources.
- `neoforge/server/`: NeoForge 21.1.268 server manifest/operation preview and network integration. **Native terrain/city application and destructive lifecycle are not qualified on NeoForge.**
- `neoforge/client/`: optional display/status client; no requirement for vanilla Paper players.
- `planners/city/`: deterministic Python surface plans, variable-grade solver, typed village lifecycle planning, configuration examples and authored reference layout inputs.
- `planners/underground/`: historical additive and fresh variable-grade catacomb generators, typed chests and utility records, exact grades/door reservations and independent cross-stage audit.
- `tools/`: boundary/donor samplers and read-only audit tool sources; some historical donor readers require an external foundation parser.
- `docs/`: provenance, data contract and test status.

## Designated build infrastructure

Run loader packaging on the owner-designated build infrastructure, not the editing workstation. Requires Java 21 plus Python 3.11+ (planners use the standard library). Maven/Gradle are not required for the reproducible local compile path. Supply dependency paths; no application binary, world save, credential, runtime jar or generated plan is committed.

```sh
export JAVA_HOME=/path/to/jdk-21
export GSON_JAR=/path/to/gson-2.10.1.jar
./scripts/build.sh core
./scripts/build.sh planners
# External exact-version loader API/mapped dependencies (colon-separated classpath):
export PAPER_API_CP=/path/to/paper-api.jar:/path/to/other-api-dependencies.jar
WWL_DESIGNATED_BUILD=1 ./scripts/build.sh paper
export NEOFORGE_CP=/path/to/mapped-minecraft-1.21.1.jar:/path/to/neoforge-21.1.268.jar:/path/to/dependencies.jar
WWL_DESIGNATED_BUILD=1 ./scripts/build.sh neoforge
```

If only a Java 21 JRE is available, set `JAVA_BIN` and `ECJ_JAR` (Eclipse Compiler 3.38.0) rather than `JAVA_HOME`/javac. Exact tested dependency versions and hashes are in [docs/provenance.md](docs/provenance.md). Core tests regenerate a compact native Python fixture and manifest under ignored `build/`; jars are reproducibly packed without timestamps. Build outputs are in ignored `build/`.

## Generate a planning artifact

```sh
python3 planners/city/worldgen.py freeze --config planners/city/wwl-example-config.json --out outputs/example
python3 planners/city/worldgen.py verify --out outputs/example
python3 planners/city/organic_city.py --seed 8397010567049089709 --route-revision 02e --out outputs/organic
python3 planners/underground/planner.py --config planners/underground/sample-rules.json --out outputs/catacombs
```

Variable-grade iteration03 is donor-informed. Pass explicit partial donor profile and previously frozen base layout/manifest to `planners/city/iteration03_export.py --help`; this compiler emits a dry-run surface artifact. The underground planner consumes its exact layout and shared grade field:

```sh
python3 planners/underground/terrain_underground.py --layout outputs/iteration03/city-layout.json --grade-field outputs/iteration03/grade-field.json --out outputs/under03
python3 planners/underground/terrain_utility_fitout.py --layout outputs/iteration03/city-layout.json --grade-field outputs/iteration03/grade-field.json --out outputs/under03/utility-fitout.json
python3 planners/underground/audit_terrain_join.py --layout outputs/iteration03/city-layout.json --grade-field outputs/iteration03/grade-field.json --underground outputs/under03/underground-operations.json --reservations outputs/under03/downward-reservations.json --surface-ops outputs/iteration03/city-operations.json
```

Village loot verification requires an external vanilla 1.21.1 jar (`WWL_VANILLA_JAR`). Historical donor/probe readers use external `WWL_FOUNDATION_TOOLS` for the existing Anvil/NBT reader. Do not use these tools as a world writer.

## Status and safety

The repository includes the current exact 03 adapter source (previously qualified fixture build), plus prior 02e baseline in Git history. Variable-grade 03 surface-only generation was audited on its fixture; the underground plan remains separate and disabled in this candidate due above-ground stair clearance conflicts. Repository packaging must be run on designated infrastructure; no fresh loader jars are claimed from this assembly. The NeoForge code currently parses/validates the same manifests and refuses native apply and enabled destructive lifecycle. The Cycles mod is a separate upstream project and not vendored. Do not activate reset hooks, regeneration or city replacement on an established save from this repository without separately qualified adapters, backup/restore and approval. No world contents, player data, credentials or server artifacts belong here. The public source repository contains code and authored planning fixtures, not deployed world saves. No software license grant is implied by public visibility.
