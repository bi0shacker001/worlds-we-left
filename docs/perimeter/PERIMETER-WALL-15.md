# Generic WWL perimeter wall / gate geometry
Pure Python reusable planner, not a live loader adapter. Takes any world seed plus actual native terrain profile, planned city layout/grade, and optional all-bridge reservation masks. No hardcoded Firstlight positions. Existing playable candidate remains untouched.

1. Run perimeter_wall15.py with --layout, --grade, --profile, optional --bridge-reservations, and --out.
2. Run wall_emit15.py with the same arguments plus --contour pointing to generated wall-contour-analysis.json.

The first pass creates one genuine ordered orthogonal envelope containing parcels, roads and public areas, tests several macro scales and native-ground support bounds, reroutes local cliffs/wet crossings without intersecting reserved parcels or bridges, and solves cyclic integer deck grade with adjacent changes <=1. Outer columns outside original city grade retain exact native ground as proposed structural support; not automatically owned/approved. Initial routing cap18 and final finite 21-block cliff buttress height, no blanket cut/fill. If complete loop cannot pass, no stubs should be emitted.

Emitter materializes 5-wide structural wall, connected center band with aligned stair transitions, mirrored parapets, true 7x7 corner platforms where grade allows, actual ground-to-wall two-lane stairs and cardinal gates. Gate tunnel columns stay clear and two-lane approaches have actual floor/stair states. Native water uses deck spans and sparse single-column supports; pier placement rejects articulation points or singleton water deletion, with bounded support station spacing. Independent native water connectivity replay, gate passage, centerline stair/headroom and connected walk graph must pass.

Gate records specify id,facing,ground_y,exterior_landing with actual adjacent two-column landing. Exterior exploration paths are separate: require authoritative Cycle protected chunk mask/rules digest and native biome/terrain survey. Never infer extent from donor profile bounds or wall radius. Branching scenic trails can extend >=100 blocks when owned, clamp on last fully protected row; no trail emitted here.

Runtime integration must reconcile the wall footprint and outer terrain in next full city plan before parcel placement, plus native feature/cave/blockentity/water admission and actual Minecraft traversal/lighting. These dry geometry artifacts do not authorize live/native writes. Source is deterministic and intended for runtime planner extraction, not requiring a frozen prebuilt certificate in gameplay.

Portable unit tests: python3 -m unittest -v test_perimeter_wall15.py (4 pass).
Actual native-profile rehearsals: 8675309 3644 centerline/4 gates/5 corners/88 piers/77 water components before and after; 123 2280/4/3/58/275; 42 1906/4/3/51/829 (one pier shifted to avoid native water articulation). All full centerline stair geometry tests pass; no native runtime claims.
