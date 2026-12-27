#!/usr/bin/env python3
"""Run the real fast-origin CLI with synthetic, not native, profiles.

Verifies deterministic frozen reservations and structural grade invariants; it
does not qualify native CARVERS/player login, runtime edges or performance.
"""
import argparse
import json
import math
from pathlib import Path
import subprocess
import sys
import tempfile


def write(path, data):
    path.write_text(json.dumps(data, separators=(",", ":")))


def inputs(root, seed):
    def height(x, z):
        return 75 + round(3 * math.sin(x / 90) + 2 * math.cos(z / 85))

    coarse = root / "coarse.json"
    exact = root / "spawn.json"
    write(coarse, {
        "schema_version": 1, "profile_kind": "native-noise-coarse-v1",
        "step": 32, "world_seed": seed,
        "samples": [[x, z, height(x, z), height(x, z)]
                    for z in range(-384, 385, 32)
                    for x in range(-384, 385, 32)],
    })
    write(exact, {
        "world_seed": seed,
        "chunks": {
            f"{cx},{cz}": {"columns": [
                [x, z, height(cx * 16 + x, cz * 16 + z),
                 "minecraft:grass_block[snowy=false]",
                 height(cx * 16 + x, cz * 16 + z), None, True]
                for z in range(16) for x in range(16)
            ]}
            for cz in range(-2, 2) for cx in range(-2, 2)
        },
    })
    return coarse, exact


def audit(plan, program):
    assert plan["stage"] == "coarse-reserved"
    assert plan["spawn"][0] == plan["spawn"][2] == 0
    assert plan["program_counts"] == program
    grades = {}
    for key, chunk in plan["chunks"].items():
        cx, cz = map(int, key.split(","))
        for x, z, X, Z, y in chunk["grade_columns"]:
            for i in range(x, X + 1):
                for j in range(z, Z + 1):
                    q = cx * 16 + i, cz * 16 + j
                    assert q not in grades, ("duplicate", q)
                    grades[q] = y
    px, PX, pz, PZ = plan["origin_policy"]["plaza_bounds"]
    assert (px, PX, pz, PZ) == (-24, 24, -22, 22)
    assert all(grades[x, z] == plan["spawn"][1] - 1
               for z in range(pz, PZ + 1) for x in range(px, PX + 1))
    edges = 0
    for (x, z), y in grades.items():
        for q in ((x + 1, z), (x, z + 1)):
            if q in grades:
                assert abs(y - grades[q]) <= 1, ("authored step", (x, z), q)
                edges += 1
    road = {(x, z): y for x, z, y in plan["coarse_layout"]["roads"]}
    plots = plan["coarse_layout"]["plots"]
    assert len(plots) == sum(program.values())
    landings = 0
    footprint = set()
    exterior_ring_columns = 0
    building_floor = {}
    watched = {}
    wanted = {}
    def watch(x, z, y):
        wanted.setdefault((x,z),set()).add(y)
    for plot in plots:
        x,X,z,Z=plot["bounds"];g=plot["ground_y"]
        coords={(a,b) for a in range(x,X+1) for b in range(z,Z+1)}
        assert not footprint & coords, ("overlapping parcels", plot["name"])
        footprint.update(coords)
        assert all(grades.get(q)==g for q in coords), ("unprepared footprint", plot["name"])
        ring={(a,b) for a in range(x-1,X+2) for b in range(z-1,Z+2)}-coords
        assert all(q in grades and g-1<=grades[q]<=g for q in ring), ("raised or unowned exterior terrain",plot["name"])
        exterior_ring_columns += len(ring)
        if plot["kind"] in ("home","civic"):
            for a,b in coords:
                building_floor[a,b]=g
                watch(a,b,g)
        doors=plot["gate_or_door"]; outside=plot["exterior_landing"]
        assert len(doors)==len(outside)==2
        dx,dz={"east":(1,0),"west":(-1,0),"north":(0,-1),"south":(0,1)}[plot["entrance_side"]]
        for (a,b),(c,d) in zip(doors,outside):
            assert (a,b) in coords and (c,d) not in coords and (c,d)==(a+dx,b+dz)
            assert road[c,d]==g and grades[c,d]==g
            for h in (g,g+1,g+2):
                watch(a,b,h);watch(c,d,h)
            landings += 1
    fences = set()
    operations = 0
    for key, chunk in plan["chunks"].items():
        cx, cz = map(int, key.split(","))
        for x, y, z, X, Y, Z, state in chunk["operations"]:
            operations += 1
            for i in range(x, X + 1):
                for j in range(z, Z + 1):
                    q = cx * 16 + i, cz * 16 + j
                    assert grades[q] <= y, ("operation buried", q, grades[q], y)
                    for h in wanted.get(q,()):
                        if y<=h<=Y:watched[q[0],h,q[1]]=state
                    base = state.split("[", 1)[0]
                    if base.endswith(("_fence", "_fence_gate")):
                        fences.add((*q, y))
    assert exterior_ring_columns==plan["source_audit"]["exterior_ring_columns"]
    # Full building pad is physically specified at the reserved grade, not
    # just a bounding box. Outside landings may rely on future native air,
    # but no authored obstruction is permitted in their two-block headroom.
    for (x,z),g in building_floor.items():
        assert watched.get((x,g,z)) in ("minecraft:stone_bricks","minecraft:glowstone"), ("missing building floor",x,g,z)
    for plot in plots:
        g=plot["ground_y"];face=plot["entrance_side"]
        for (x,z),(a,b) in zip(plot["gate_or_door"],plot["exterior_landing"]):
            lower=watched.get((x,g+1,z),""); upper=watched.get((x,g+2,z),"minecraft:air")
            if plot["kind"] in ("home","civic"):
                assert lower.split("[")[0].endswith("_door") and "half=lower" in lower and f"facing={face}" in lower
                assert upper.split("[")[0]==lower.split("[")[0] and "half=upper" in upper and f"facing={face}" in upper
            else:
                assert lower.split("[")[0].endswith("_fence_gate") and f"facing={face}" in lower
            assert watched.get((a,g,b)) in ("minecraft:stone_bricks","minecraft:polished_andesite")
            assert all(watched.get((a,h,b),"minecraft:air")=="minecraft:air" for h in (g+1,g+2)), ("authored entrance obstruction",plot["name"])
    fence_steps = 0
    for x, z, y in fences:
        for q in ((x - 1, z), (x + 1, z), (x, z - 1), (x, z + 1)):
            assert grades.get(q, y - 1) < y, ("terrain beside fence", q, y)
            fence_steps += 1
    assert edges and landings and operations and fence_steps
    print("WWL_SYNTHETIC_RESERVATION_AUDIT", plan["world_seed"],
          "plots", len(plots), "grades", len(grades), "authored_edges", edges,
          "operations", operations, "entrance_landings", landings,
          "prepared_footprint_columns",len(footprint),"building_floor_columns",len(building_floor),
          "exterior_ring_columns",exterior_ring_columns,"fence_neighbors", fence_steps, flush=True)


def main():
    root = Path(__file__).resolve().parent
    parser = argparse.ArgumentParser()
    parser.add_argument("--planner", type=Path)
    parser.add_argument("--full", action="store_true",
                        help="Exercise the complete default 72-parcel program")
    args = parser.parse_args()
    candidates = [
        root / "native-inventory-detached/city-source/seed_city_fast.py",
        root / "youer-primary-native/src/main/resources/seed-planner/seed_city_fast.py",
    ]
    planners = [args.planner.resolve()] if args.planner else [
        p for p in candidates if p.is_file()]
    assert planners, "no exact repository fast-origin planner"
    program = ({"pasture": 2, "orchard": 1, "crop": 3, "civic": 16, "home": 50}
               if args.full else
               {"pasture": 1, "orchard": 1, "crop": 1, "civic": 2, "home": 6})
    with tempfile.TemporaryDirectory(prefix="wwl-reservations-") as tmp:
        for pi, planner in enumerate(planners):
            for seed in (42, 8397010567049089710):
                run = Path(tmp) / f"{pi}-{seed}"
                run.mkdir()
                coarse, exact = inputs(run, seed)
                settings = run / "settings.json"
                write(settings, {"program": program})
                seen = []
                for letter in ("a", "b"):
                    out = run / letter
                    subprocess.run([sys.executable, "-B", str(planner),
                                    "--profile", str(coarse), "--spawn-profile", str(exact),
                                    "--settings", str(settings), "--out", str(out)],
                                   check=True, cwd=planner.parent)
                    seen.append((out / "city-plan.json").read_bytes())
                assert seen[0] == seen[1], ("nondeterministic reservation", seed)
                audit(json.loads(seen[0]), program)


if __name__ == "__main__":
    main()
