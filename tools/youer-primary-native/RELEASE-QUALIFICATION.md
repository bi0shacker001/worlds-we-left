# Native generation candidate: install and release boundary

The current candidate is not a production mod. The exact public source base is
`ci/youer-fast-origin` at 1d3548958a23a11e35cb24dcf340c22314f1690d; v45 adds
the shared terrain edge/fence checks and exterior-reservation planner. The
ordinary NeoForge server and optional client modules in `neoforge/` are
preview adapters, not the native city writer. The native writer lives here.
Its ID is `wwl_youer_city`, version 0.2.0-test. The generated jar is named
WWLYouerNativeCity.jar. It is server-side and is presently married to
Youer 1.21.1 stable build 1055 / NeoForge 21.1.268. It invokes Python 3
(the bundled planner uses the standard library). Java 21 is required.
Do not advertise compatibility with ordinary NeoForge clients or servers.

## Designated public CI

Commit to canonical Forgejo develop, mirror that exact revision to GitHub,
then explicitly dispatch the hosted `WWL exact Youer fast origin ordinary
login benchmark` workflow on develop. GitHub requires the dispatch workflow
to exist on the default branch; the current main contains no workflows, so
this requires an owner decision before manual dispatch. Never add a push
trigger or alter main/default branch simply to work around this requirement. The existing workflow downloads the checksum-pinned
native server; never commit it. It uses a disposable loopback-only test
world and synthetic protocol client. No actual world or player data is
needed. Hosted-runner guards are deliberate, not setup suggestions.

For each seed, successful native first login plus same-plan/restart and
cold origin verification yields a non-release test jar and qualification
JSON (exact commit, SHA-256, evidence). Failed runs cannot stage a tested
jar. Original bare Youer fast-origin work passed two seeds on that base,
but the new v45 native candidate hasn't passed yet. Full-city exploration
is a further gate, not implied by the first-login test. This workflow never
uploads to CurseForge or creates a GitHub release.

## Future operator configuration (not live install instructions)

The test code reads `wwl-city/planner.json` relative to dedicated server cwd.
Default width=500, length=750, rural_depth=250 (500x500 main city and
rural reserve); `server_mode=true` anchors the plaza around 0,0 and
`spawn_gen=true` enables it. `spawn_gen=false` disables this engine.
Settings accepted by `seed-planner/runtime_plan41.py:validate` include
dimension and program counts within explicit bounds. A config intended to
test a full city must retain >=50 homes with the current fast-login test.
The engine requires a stock noise-based Overworld, structures enabled,
bonus chest disabled, and a new exact test world or verified persisted
identity; an existing world is not relocated. It writes its identity,
plan, and chunk evidence under the world root. Current runtime deliberately
refuses non-hosted operation without a test-only flag, and non-test world
bindings. Neither the flag nor faking CI is a production activation method.

Before publication:
- Qualify both fast-origin startup and whole-city real player demand/restart;
  include coast, high-relief, frozen water, wet/land edges and actual fence/
  entrance inspection. Test the representative server modpack separately.
- Add an operator-controlled production activation with actual server world
  root identity, explicit fresh-world opt-in, existing-world refusal,
  supported runtime/registry checks, and restart/backup verification.
  The current test-only guard remains unchanged until this is qualified.
- Verify the actual native loader and environment before selecting
  CurseForge loader/version. The separate optional native-preview clients
  must not be published as a required dependency of the Youer server writer.
- Publish only owned generated adapter jar, verified checksum and clear
  compatibility notes after qualification. No upstream server binaries,
  sample worlds, or borrowed jars. Establish the owner-controlled
  CurseForge project ID and upload access; a new project requires review.

The manual qualification accepts an optional branch, tag, or commit SHA
(`target_ref`). Leave it blank to test the workflow's selected ref. The
checkout itself determines the immutable tested SHA, which is recorded in
the test artifact; the workflow ref is not substituted for the source
revision. Older revisions without the required current native qualification
entrypoints fail rather than emit a falsely qualified artifact. This is
qualification only, not a release workflow.
