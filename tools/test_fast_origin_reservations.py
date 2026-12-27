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
    for plot in plots:
        for landing in plot["exterior_landing"]:
            assert road[tuple(landing)] == plot["ground_y"]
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
                    base = state.split("[", 1)[0]
                    if base.endswith(("_fence", "_fence_gate")):
                        fences.add((*q, y))
    fence_steps = 0
    for x, z, y in fences:
        for q in ((x - 1, z), (x + 1, z), (x, z - 1), (x, z + 1)):
            assert grades.get(q, y - 1) < y, ("terrain beside fence", q, y)
            fence_steps += 1
    assert edges and landings and operations and fence_steps
    print("WWL_SYNTHETIC_RESERVATION_AUDIT", plan["world_seed"],
          "plots", len(plots), "grades", len(grades), "authored_edges", edges,
          "operations", operations, "entrance_landings", landings,
          "fence_neighbors", fence_steps, flush=True)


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
