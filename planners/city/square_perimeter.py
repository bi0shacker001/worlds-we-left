"""Experimental, pure Firstlight reservation contract. No runtime/world writes.

The 512 envelope includes all tower projections, not the rural reserve.
Dry-only proof is intentionally conservative until native column/voxel
support and wet-operation authority have adapters. Failure returns no plan.
"""
from dataclasses import dataclass
from typing import Mapping

Cell = tuple[int, int]


class Infeasible(ValueError):
    pass


@dataclass(frozen=True)
class NativeColumn:
    surface_y: int  # highest actual surface/obstruction (including fluid)
    support_depth: int
    wet: bool = False
    protected: bool = False


@dataclass(frozen=True)
class Tower:
    center: Cell
    footprint: frozenset[Cell]


@dataclass(frozen=True)
class Gatehouse:
    name: str
    center: Cell
    footprint: frozenset[Cell]
    tunnel: frozenset[Cell]
    approach: frozenset[Cell]
    inside_landing: frozenset[Cell]
    outside_landing: frozenset[Cell]


@dataclass(frozen=True)
class Reservation:
    envelope: tuple[int, int, int, int]
    centerline: tuple[Cell, ...]
    wall: frozenset[Cell]
    walk: frozenset[Cell]
    towers: tuple[Tower, ...]
    gates: tuple[Gatehouse, ...]
    exterior_guard: frozenset[Cell]
    deck_y: int
    gate_y: tuple[int, ...]
    reserved: frozenset[Cell]


def box(x, z, r):
    return frozenset((x+a, z+b) for a in range(-r, r+1)
                     for b in range(-r, r+1))


def ring(lo, hi):
    return tuple([(x, lo) for x in range(lo, hi)] +
                 [(hi, z) for z in range(lo, hi)] +
                 [(x, hi) for x in range(hi, lo, -1)] +
                 [(lo, z) for z in range(hi, lo, -1)])


def geometry():
    # Five-wide wall, three-wide rampart and nine-wide tower reservation
    # suggested by historical feature assets. These are new reserved masks,
    # not claims of historical dimensions or actual emitted blocks.
    lo, hi = -252, 251
    line = ring(lo, hi)
    wall = frozenset().union(*(box(*q, 2) for q in line))
    walk = frozenset().union(*(box(*q, 1) for q in line))
    # Eight stations per side (start corner, seven intermediates). End
    # corner is next side's start, yielding exactly 32 distinct towers.
    corners = ((lo, lo), (hi, lo), (hi, hi), (lo, hi))
    towers = tuple(Tower(line[side*(hi-lo)+i*(hi-lo)//8],
                         box(*line[side*(hi-lo)+i*(hi-lo)//8], 4))
                   for side in range(4) for i in range(8))
    assert len({t.center for t in towers}) == 32
    assert all(q in {t.center for t in towers} for q in corners)
    occupied = frozenset().union(*(t.footprint for t in towers))
    # One gate on each cardinal side, plus southeast-side Harbor gate.
    # The historical fifth gate is named Harbor: this is a reserved land
    # approach, NOT proof that a harbor or water approach is feasible.
    sites = (("North", (lo+220, lo), (0,-1)),
             ("East", (hi, lo+220), (1,0)),
             ("South", (hi-220, hi), (0,1)),
             ("West", (lo, hi-220), (-1,0)),
             ("Harbor", (hi-95, hi), (0,1)))
    gates = []
    for name, (x,z), (dx,dz) in sites:
        tx,tz = -dz,dx
        footprint = box(x,z,4)
        # Four-wide two-way tunnel and its explicitly reserved road
        # landings; no ordinary exterior earthwork is authorized.
        road = lambda a,b: frozenset((x+dx*k+tx*j,z+dz*k+tz*j)
                        for k in range(a,b+1) for j in range(-1,3))
        tunnel = road(-4,4)
        approach = road(-16,8)
        if footprint & occupied or approach & occupied:
            raise Infeasible(("gate overlaps tower/gate/road reservation", name))
        gates.append(Gatehouse(name,(x,z),footprint,tunnel,approach,
                               road(-16,-16),road(8,8)))
        occupied |= footprint | approach
    structure = wall | frozenset().union(*(t.footprint for t in towers),
                                          *(g.footprint for g in gates))
    # Guard outside each actual outward face, including tower projection
    # and wall inset between towers, not merely outside the 512 boundary.
    guard = set()
    exterior = {(-257,-257)}
    queue = [(-257,-257)]
    for x,z in queue:
        for q in ((x-1,z),(x+1,z),(x,z-1),(x,z+1)):
            if q in structure:
                guard.add((x,z))
            elif (-257<=q[0]<=256 and -257<=q[1]<=256 and
                  q not in exterior):
                exterior.add(q)
                queue.append(q)
    # Gate road is explicit grade-constrained access, not a clearance waiver.
    return line,wall,walk,towers,tuple(gates),structure,frozenset(guard)


def reserve(native: Mapping[Cell, NativeColumn],
            occupied: frozenset[Cell] = frozenset()) -> Reservation:
    line,wall,walk,towers,gates,structure,guard = geometry()
    roads = frozenset().union(*(g.approach for g in gates))
    reserved = structure | guard | roads
    if reserved & occupied:
        raise Infeasible(("authored overlap", min(reserved & occupied)))
    if reserved - native.keys():
        raise Infeasible(("native survey missing", min(reserved-native.keys())))
    # Don't allow wet/unproven/marked substrate beneath authored structure
    # or roads. Guard native columns are retained exactly, not claimed.
    for q in sorted(structure | roads):
        n = native[q]
        if n.wet or n.protected or n.support_depth < 1:
            raise Infeasible(("unproven dry native support", q))
    for q in sorted(guard):
        if native[q].wet:
            raise Infeasible(("wet exterior needs explicit native survey authority",q))
    # Continuous *level* rampart: one globally feasible level, never a
    # disconnected local fit; historical bounds 4..21 above surveyed grade.
    lower = max(native[q].surface_y+4 for q in structure|guard|roads)
    upper = min(native[q].surface_y+21 for q in structure)
    if lower > upper:
        raise Infeasible(("no level deck satisfying clearance and height", lower,upper))
    grades = []
    for g in gates:
        # First slice only accepts exact existing flat paired road grade.
        # No digging or filling outside wall; future adapters may certify
        # explicitly authorized interior approach grades.
        vals = {native[q].surface_y for q in g.approach}
        if len(vals) != 1:
            raise Infeasible(("unproved level gate approach", g.name))
        grades.append(next(iter(vals)))
    return Reservation((-256,255,-256,255),line,wall,walk,towers,gates,
                       guard,lower,tuple(grades),reserved)


def verify_road_connections(plan: Reservation, road: frozenset[Cell],
                            plaza: frozenset[Cell]) -> None:
    """All four-wide reserved landings must reach a shared plaza network.

    This checks horizontal connectivity only; native elevation/actual road
    and building collision proof belong in the runtime planning adapter.
    """
    if not plaza or not plaza <= road:
        raise Infeasible("town square not on road network")
    allowed = frozenset().union(*(g.approach for g in plan.gates))
    if road & (plan.reserved-allowed):
        raise Infeasible("road overlaps non-gate perimeter/clearance")
    if (0,0) not in plaza:
        raise Infeasible("origin not in town square")
    reachable = {(0,0)}
    queue = [(0,0)]
    for x,z in queue:
        for q in ((x+1,z),(x-1,z),(x,z+1),(x,z-1)):
            if q in road and q not in reachable:
                reachable.add(q)
                queue.append(q)
    if not plaza <= reachable:
        raise Infeasible("disconnected town square")
    for g in plan.gates:
        if not g.inside_landing <= reachable:
            raise Infeasible(("disconnected gate approach",g.name))
