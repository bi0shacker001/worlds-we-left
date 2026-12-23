Pure Python source only; no map, saved world, region file, credentials, private
landmark coordinates or authored layout dependency. Public configurable example:
bounds -250 249 -300 449, rural depth250. Four profile inputs eventually needed
for production review, with real native terrain variation. This harness verifies
preliminary road/parcel geometry only. It intentionally reports wet overlap and
relief; native grading, physical stairs/gates, shoreline, biome-engine selection,
functionality, and actual render/runtime tests remain separate hard gates.
CLI:
python3 qualify_profiles.py --profiles profile1.json profile2.json profile3.json --repeat --out geometry-results
Input schema version1: world_seed, generator_identity, native_worldgen_nbt_sha256,
generator_type minecraft:noise, generate_structures false, chunks keyed cx,cz,
columns rows lx,lz,ground_y,ground_state,top_y,water_y_or_null,support_depth.
Every requested coordinate must appear once, exact profile digest pinned.
