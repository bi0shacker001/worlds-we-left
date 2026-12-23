# Wet native postprocess intent classification (source only)

No world access, compilation, build or native execution. Exact Paper
1.21.1 133 runtime SHA020b6831758cfbaad2890d77eb05d664758319c12a1b190f6abf40323e96120e.
Native implementation class hashes:
- LevelChunk db5f752d2665bf1ba762e0d6b903aa03c1f0290acf1e6c5ea7b0b70e7dde4eec.
- FluidState 8b6eadab5b14a3ef8573de90ffec1f0e7970b74a2d63353f2604c9286f3a4969.
- FlowingFluid 3044d6da14c73e5c882ac4cdbe7712983ce21390a83f139c28450288616d909b.
- WaterFluid 82aadcf9a654298189e38d347b8661007683cf05d0710991ca4c5461d6198686.
- LavaFluid f010222ef062ecde22d20c1f52f1487674be5175f570505b3552e031f594faa1.
- Block 5002bb289e9205776cacc7b40d4c4b020a45a588b246fae2a2d2c6cf92cc0ed0.
- Level a27d32637bad4d47892f39540e5ebd821980dcc827cda764bebfb749dbb8d216.

Native LevelChunk.postProcessGeneration scans section lists in native
stored order (including duplicate marks). ProtoChunk.unpackOffsetCoordinates
was decoded directly: local x=bits[0:3], y=bits[4:7], z=bits[8:11],
section Y and chunk X/Z signed. It reads the actual *current* BlockState
at mark, gets its FluidState, invokes FluidState.tick(Level,BlockPos) if
nonempty @101. Then if the **original** block is not LiquidBlock it runs
Block.updateFromNeighbourShapes @123 (six native UPDATE_SHAPE_ORDER
directions via virtual updateShape; not pure by contract) then
ServerLevel.setBlock @138. Waterlogged blocks execute both paths.
Only after each section's exact ordered processing does it clear marks,
then materialize pending BEs, UpgradeData.upgrade, set postprocessDone.
Never remove marks individually to avoid a failed effect.

FlowingFluid.tick requires a concrete Level, not WorldGenLevel interface.
For flowing states it may change level/remove block, call Bukkit
FluidLevelChangeEvent, scheduleTick, updateNeighborsAt, then spread.
Spread and spreadToSides perform nested state/shape reads, slope-distance
search, neighbor eligibility, Bukkit BlockFromToEvent, spreadTo; some
reads use getBlockStateIfLoaded, others getBlockState. Water destruction
reads BE/drops resources; lava can create stone via BlockFormEvent/fizz.
Level.setBlock may load chunks, set native block state, anti-xray
notification, block capture and notifyAndUpdatePhysics. Thus existing
mushroom WorldGenLevel proxy does not isolate these effects; no native
fluid tick can be called on live Level as a speculative probe.

## Bounded practical milestone
WetMarkIntents classifies every packed mark at the exact captured final
preimage, keeps native order and duplicates, records separate fluid/shape
invocations and owner. Evidence must be immutable detached source or
frozen planned terrain with exact native classes and FluidState facts,
not guessed from names. Unknown/unowned/immutable marks and unknown
preimages defer. Flowing water, lava, waterlogged/combined shape and dry
shape are separate categories; all require their own effect qualification.

One intentionally narrow positive *candidate classification* is a
stationary plain source water LiquidBlock (exact water[level=0],
native source water, amount8, no BE), with every other voxel in a
radius-two 5x5x5 cube proven exact inert stone/bedrock/deepslate and
empty fluid, known ownership, no BE. It is a deliberately artificial
sealed test cell, not an admission rule for arbitrary ponds. The class
returns SEALED_SOURCE_WATER_NOOP_CANDIDATE, **nativeWriteAuthorized=false**.
Source-only tests cover exact packed decode including negatives, missing
halo/open basin, flowing/lava/waterlogged/dry cases, old immutable mark,
duplicate order, invalid high offset bits. Test execution deferred to
designated CI. Native positive candidate proof must compare cold block
states, all scheduled block/fluid tick identities, BE payloads, entity
effects, neighbor chunks and postprocess mark/done-state in isolated exact
runtime before and after full native postprocess. No other effect should
have changed; if anything does, candidate fails. No arbitrary source-water
admission or global fluid disabling.

## Eventual general wet admission
Whole ordered postprocess batch must be a transaction against frozen complete
native+authored preimages and neighbor ownership. Each mark must read the
prior virtual effects (native loop reads current state at each mark; a
previous mark can change a later one). Typed block/shape, fluid tick
schedule (id, position, delay, priority, suborder), BE, drops/entities,
physics/game event/POI/lighting and plugin policy are explicit effects.
Effects outside approved ownership, unsupported virtual calls, missing
read halo, old immutable neighbor changes, unknown mod effects, cap
overflow or changing source preimage defer complete batch. No clipping,
dropping scheduled ticks, bypassing native postprocessDone semantics or
running one native mutation before knowing the rest is admissible.

Qualification options: a per-effect exact version-pinned virtual model
tested against detached native oracle (through complete footprint and
side-effect checks), or genuinely disposable separate native world
sandbox with no authority to live world and full typed captured effects.
Neither is an arbitrary compatibility guarantee. Preserve future
scheduled fluid simulation after legitimate durable publication; old
chunks stay immutable during generation, not permanently fluid-disabled.
Closed/unknown effects prevent publication instead of silently altering
terrain. Keep FULL cap and pre-postprocess/predequeue gates; trigger dry
or qualified wet completion coordinator asynchronously outside queue.
