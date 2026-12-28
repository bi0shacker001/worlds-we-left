"""Pure prospective four-wide road route proof against an approved grade field.

No grade edits, no inferred native permission, no runtime rendering. A turn
requires a complete level 4x4 swept pad. A straight grade change is at most
one block and records the lower-row stair orientation, never a guessed ramp.
"""
from dataclasses import dataclass
from heapq import heappush, heappop
from typing import Mapping

from square_perimeter import Cell, Infeasible, Reservation

Strip = tuple[int,int,int]  # axis (0: x span, 1: z span), x, z


@dataclass(frozen=True)
class GateRoute:
    name: str
    strips: tuple[Strip,...]
    cells: frozenset[Cell]
    stairs: tuple[tuple[Cell,Cell],...]


def strip_cells(q):
    axis,x,z=q
    return frozenset((x+i*(axis==0),z+i*(axis==1)) for i in range(4))


def strip_of(cells):
    if len(cells)!=4:
        raise Infeasible("route landing must have four columns")
    x,z=min(cells)
    for axis in (0,1):
        q=(axis,x,z)
        if strip_cells(q)==cells:
            return q
    raise Infeasible("route landing must be a straight four-wide row")


def plan_gate_routes(plan: Reservation, grade: Mapping[Cell,int],
                     plaza: frozenset[Cell], occupied=frozenset(),
                     max_states=500_000):
    if (0,0) not in plaza or not plaza <= grade.keys() or plaza & occupied:
        raise Infeasible("route requires approved origin plaza")
    if len({grade[q] for q in plaza})!=1:
        raise Infeasible("nonlevel origin plaza")
    if any(type(y) is not int or not -64<=y<=319 for y in grade.values()):
        raise Infeasible("invalid approved grade")
    if not 1<=max_states<=500_000:
        raise Infeasible("route search budget out of range")
    result=[]
    existing_stairs={}
    for gate,gate_y in zip(plan.gates,plan.gate_y):
        # Only own approach can intersect perimeter reservations. Most
        # interior route cells must come from an explicitly approved grade
        # field, never an unbounded surrounding geometric fill.
        blocked=set(occupied)|(set(plan.reserved)-set(gate.approach))
        available=grade.keys()-blocked
        if not gate.inside_landing<=available or any(grade[q]!=gate_y for q in gate.inside_landing):
            raise Infeasible(("gate landing grade absent or mismatched",gate.name))
        route=route_one(gate.name,strip_of(gate.inside_landing),available,grade,
                        plaza,existing_stairs,max_states)
        existing_stairs.update(route.stairs)
        result.append(route)
    return tuple(result)


def route_one(name,start,available,grade,plaza,existing_stairs,max_states):
    def level(q):
        cells=strip_cells(q)
        if not cells<=available:return None
        axis=q[0]
        if any((d[axis]!=0) for c in cells if (d:=existing_stairs.get(c)) is not None):
            return None
        heights={grade[c] for c in cells}
        return next(iter(heights)) if len(heights)==1 else None

    # A* lower bound to rectangular destination bounds; actual target
    # still requires ALL strip cells inside the exact plaza set.
    minx=min(x for x,z in plaza);maxx=max(x for x,z in plaza)
    minz=min(z for x,z in plaza);maxz=max(z for x,z in plaza)
    def heuristic(q):
        _,x,z=q
        return max(minx-x,0,x-maxx)+max(minz-z,0,z-maxz)

    if level(start) is None:
        raise Infeasible(("nonlevel route start",name))
    # Key includes previous lower-row stairs at this strip. This prevents
    # opposite stair directions at a shared valley before exploring its
    # continuation. A final exact union catches nonlocal conflicts too.
    initial=(start,None)
    queue=[(heuristic(start),0,0,initial)]
    prev={initial:None}
    costs={initial:0}
    swept={}
    stairs={}
    counter=0
    target=None
    while queue:
        _,dist,_,state=heappop(queue)
        if costs[state]!=dist:continue
        q,prior=state
        if strip_cells(q)<=plaza:
            target=state;break
        if len(costs)>max_states:
            raise Infeasible(("bounded gate route search exhausted",name))
        axis,x,z=q
        y=level(q)
        for sign in (-1,1):
            dx,dz=(0,sign) if axis==0 else (sign,0)
            n=(axis,x+dx,z+dz)
            ny=level(n)
            if ny is not None and abs(ny-y)<=1:
                low=strip_cells(q if ny>y else n)
                facing=(dx,dz) if ny>y else (-dx,-dz)
                steps={c:facing for c in low} if ny!=y else {}
                if (prior is None or ny<=y or prior==facing) and all(
                        existing_stairs.get(c,d)==d for c,d in steps.items()):
                    child=(n,facing if ny<y else None)
                    cost=dist+1
                    if cost<costs.get(child,10**9):
                        costs[child]=cost;prev[child]=state
                        swept[child]=strip_cells(q)|strip_cells(n)
                        stairs[child]=steps;counter+=1
                        heappush(queue,(cost+heuristic(n),cost,counter,child))
            # Two possible right-angle turns across a level 4x4 pad.
            px,pz=x+min(0,3*dx),z+min(0,3*dz)
            pad=frozenset((px+a,pz+b) for a in range(4) for b in range(4))
            if prior is not None or not pad<=available or any(grade[p]!=y for p in pad):
                continue
            if any(p in existing_stairs for p in pad):
                continue
            for offset in (0,3):
                n=(1-axis,px+offset*(axis==0),pz+offset*(axis==1))
                child=(n,None);cost=dist+4
                if cost>=costs.get(child,10**9):continue
                costs[child]=cost;prev[child]=state;swept[child]=pad
                stairs[child]={};counter+=1
                heappush(queue,(cost+heuristic(n),cost,counter,child))
    if target is None:
        raise Infeasible(("no four-wide route to origin plaza",name))
    path=[];q=target;mask=set();allstairs={};turnpads=set()
    while q is not None:
        path.append(q[0]);mask.update(swept.get(q,strip_cells(q[0])))
        if prev[q] is not None and prev[q][0][0]!=q[0][0]:
            turnpads.update(swept[q])
        for c,d in stairs.get(q,{}).items():
            if c in allstairs and allstairs[c]!=d:
                raise Infeasible(("conflicting nonlocal road stair",name,c))
            allstairs[c]=d
        q=prev[q]
    combined=existing_stairs|allstairs
    if turnpads & combined.keys() or any(
            combined[c][q[0]]!=0 for q in path for c in strip_cells(q) if c in combined):
        raise Infeasible(("road turn or cross-lane stair collision",name))
    return GateRoute(name,tuple(reversed(path)),frozenset(mask),tuple(sorted(allstairs.items())))
