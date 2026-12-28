"""Isolated water-open local tower platform candidate for the square wall.

Historical wall_emit15 wet deck idea without its water-replacing piers or
16-block support allowance. Current strict four-column lateral anchor bound.
No native world or active planner calls; no full city/tower approval.
"""
from collections import deque
from dataclasses import dataclass,replace
from hashlib import sha256
import json
from square_perimeter import Infeasible,geometry
from square_wet_exterior import (AIR,STABLE,MIN_Y,MAX_Y,base,wet,idx,owner,
    chunk_digest,column,top,column_proof)
from square_native_adapter import require

DIR=((1,0),(-1,0),(0,1),(0,-1))


def neighbors(q):
    return tuple((q[0]+a,q[1]+b) for a,b in DIR)


def footprint_for(witness):
    _,wall,walk,towers,gates,structure,exterior=geometry()
    selected=[t for t in towers if witness in t.footprint]
    require(len(selected)==1,"witness does not identify one required tower platform")
    t=selected[0]
    area=t.footprint
    road=frozenset().union(*(g.approach for g in gates))
    require(not area&road and area<=structure,"tower overlaps gate road or exterior")
    guard=frozenset(q for p in area for q in neighbors(p) if q in exterior)
    inside=frozenset(q for q in area if max(abs(q[0]-t.center[0]),abs(q[1]-t.center[1]))<4)
    walkable=inside|(area&walk)
    entry=frozenset(q for q in area&walk if any(n in walk-area for n in neighbors(q)))
    require(len(entry)>=2,"tower platform lacks reserved connected wall approaches")
    # Actual square platform geometry, no shrinking or invented alternate site.
    require(len(area)==81 and len(inside)==49,"invalid required tower dimensions")
    return t.center,area,guard,walkable,entry


def required_chunks(witness):
    _,area,guard,_,_=footprint_for(witness)
    return frozenset(owner(q) for q in area|guard)


def mark_indexes(chunk):
    return frozenset(section*4096+(p&15)+16*((p>>8)&15)+256*((p>>4)&15)
                     for section,row in enumerate(chunk.marks) for p in row)


@dataclass(frozen=True)
class Platform:
    center:tuple[int,int]
    footprint:frozenset[tuple[int,int]]
    guard:frozenset[tuple[int,int]]
    walkable:frozenset[tuple[int,int]]
    entries:frozenset[tuple[int,int]]
    deck_y:int
    anchors:frozenset[tuple[int,int]]
    wet_columns:frozenset[tuple[int,int]]
    distances:tuple[tuple[tuple[int,int],int],...]
    writes:tuple[tuple[int,int,int,str],...]


def plan_platform(identity,sources,pins,witness,deck_y=None):
    center,area,guard,walk,entries=footprint_for(witness)
    required=required_chunks(witness)
    require(sources.keys()==pins.keys()==required,"exact platform source chunks required")
    for k,s in sources.items():
        require((s.cx,s.cz)==k and chunk_digest(identity,s)==pins[k],
                f"full immutable native platform pin mismatch {k}")
    states={q:column(sources[owner(q)],q) for q in area|guard}
    tops={q:top(s) for q,s in states.items()}
    require(all(y is not None for y in tops.values()),"unresolved native platform surface")
    lower=max(y+4 for y in tops.values())
    upper=min(tops[q]+21 for q in area)
    if deck_y is None:deck_y=lower
    require(type(deck_y) is int and lower<=deck_y<=upper and deck_y+2<=MAX_Y,
            ("no local level deck with native clearance/height",lower,upper,deck_y))
    anchors=set();waters=set()
    marks={k:mark_indexes(c) for k,c in sources.items()}
    supports={}
    for q in sorted(area):
        s=states[q];y=tops[q]
        if s[y-MIN_Y]=="minecraft:water[level=0]":
            # Native wet footprint is a suspended deck, never a wet pier.
            waters.add(q);supports[q]=deck_y
        else:
            require(not any(map(wet,s)) and y>=MIN_Y+2 and
                    all(base(s[v-MIN_Y]) in STABLE for v in range(y-2,y+1)),
                    ("unproved native dry platform anchor",q))
            # Native support remains intact, and all added masonry starts
            # immediately above its contiguous stable solid top.
            anchors.add(q);supports[q]=y+1
        x,z=q
        # All added solid deck/support/parapet cells must be actual native
        # air and absent from exact native postprocess intents. Protected
        # water and all nonair voxels remain where native generated them.
        ymax=deck_y if q in walk else deck_y+1
        for yy in range(supports[q],ymax+1):
            require(s[yy-MIN_Y] in AIR and idx(x,yy,z) not in marks[owner(q)],
                    ("platform would replace native state/postprocess",q,yy))
        if q in walk:
            require(s[deck_y+1-MIN_Y] in AIR and s[deck_y+2-MIN_Y] in AIR,
                    ("platform walk headroom not native air",q))
    require(witness in waters,"actual wet platform witness not stationary source water")
    # Same strict current elevated-span distance: BFS through actual shared
    # level deck cells, starting at verified dry footings. No inferred bank
    # anchors or sparse wet piers. Every cell must reach <=4 columns.
    distances={q:0 for q in anchors}
    queue=deque(sorted(anchors))
    while queue:
        q=queue.popleft()
        for n in neighbors(q):
            if n in area and n not in distances:
                distances[n]=distances[q]+1;queue.append(n)
    unbound=sorted(area-distances.keys())
    too_far=sorted(q for q,d in distances.items() if d>4)
    require(not unbound and not too_far,
            ("wet platform lacks bounded lateral anchor","dry_anchors",len(anchors),
             "wet_columns",len(waters),"unbound",len(unbound),"distance_above4",len(too_far),
             "example",(unbound or too_far)[:3]))
    writes=tuple((x,y,z,"minecraft:stone_bricks") for x,z in sorted(area)
                 for y in range(supports[x,z],deck_y+(1 if (x,z) in walk else 2)))
    return Platform(center,area,guard,walk,entries,deck_y,frozenset(anchors),
                    frozenset(waters),tuple(sorted(distances.items())),writes)


def prepare_platform(sources,plan):
    """Prospective immutable output snapshots. No actual chunk writes."""
    by={k:[] for k in sources}
    for x,y,z,state in plan.writes:by[owner((x,z))].append((idx(x,y,z),state))
    result={}
    for k,s in sources.items():
        if not by[k]:
            result[k]=s;continue
        states=list(s.blocks);carvers=list(s.carvers);protected_marks=mark_indexes(s)
        for i,state in by[k]:
            require(states[i] in AIR and i not in protected_marks,
                    ("unapproved platform edit",k,i))
            states[i]=state
            if i//64<len(carvers):
                n=(carvers[i//64]&((1<<64)-1))&~(1<<(i%64))
                carvers[i//64]=n if n<(1<<63) else n-(1<<64)
        while carvers and carvers[-1]==0:carvers.pop()
        result[k]=replace(s,blocks=tuple(states),carvers=tuple(carvers))
    return result


def verify_platform(identity,sources,pins,candidate,plan,witness):
    expected=plan_platform(identity,sources,pins,witness,plan.deck_y)
    require(plan==expected,"platform write/anchor plan changed")
    require(candidate==prepare_platform(sources,plan),"prepared platform differs from exact voxel plan")
    # Independent full changed-scope check, untouched native fluid/marks/
    # biomes and carver bits outside actual declared edits.
    for k,old in sources.items():
        new=candidate[k]
        edits={idx(x,y,z):s for x,y,z,s in plan.writes if owner((x,z))==k}
        actual={i for i,(a,b) in enumerate(zip(old.blocks,new.blocks)) if a!=b}
        require(actual==edits.keys() and all(new.blocks[i]==edits[i] and old.blocks[i] in AIR
                for i in actual),"unexpected or nonair native platform delta")
        require(not actual&mark_indexes(old) and old.marks==new.marks and old.biomes==new.biomes and
                old.side_effects==new.side_effects,"native protected platform metadata changed")
        for i in range(98304):
            def bit(c):
                return i//64<len(c.carvers) and bool(c.carvers[i//64]&(1<<(i%64)))
            require(bit(new)==(bit(old) and i not in actual),"native carved scope changed")
    for q in plan.guard:
        k=owner(q)
        require(column_proof(sources[k],q)==column_proof(candidate[k],q),
                ("retained exterior guard changed",q))
        require(top(column(candidate[k],q))+4<=plan.deck_y,("native terrain defeats outer barrier",q))
    for q in plan.footprint:
        s=column(candidate[owner(q)],q)
        require(s[plan.deck_y-MIN_Y]=="minecraft:stone_bricks","deck missing actual solid voxel")
        if q in plan.walkable:
            require(s[plan.deck_y+1-MIN_Y] in AIR and s[plan.deck_y+2-MIN_Y] in AIR,
                    "deck lacks actual walk headroom")
        else:
            require(s[plan.deck_y+1-MIN_Y]=="minecraft:stone_bricks","deck parapet missing")
    # Re-derive actual physical support graph from prepared output voxels.
    # Each marked anchor must connect uninterrupted added stone to the
    # verified native dry solid footing, rather than trusting nominated IDs.
    actual_anchors=set()
    for q in plan.footprint:
        before=column(sources[owner(q)],q);after=column(candidate[owner(q)],q)
        ground=top(before)
        if (ground is not None and not any(map(wet,before)) and ground>=MIN_Y+2 and
            all(base(before[y-MIN_Y]) in STABLE for y in range(ground-2,ground+1)) and
            all(after[y-MIN_Y]=="minecraft:stone_bricks" for y in range(ground+1,plan.deck_y+1))):
            actual_anchors.add(q)
    require(actual_anchors==plan.anchors,"actual platform anchor identity differs")
    # Every prepared deck cell above actual native fluid/air has a literal
    # face-connected solid deck path to an anchored column; BFS distances
    # are independently recomputed from actual deck states.
    actual_deck={q for q in plan.footprint if
                 column(candidate[owner(q)],q)[plan.deck_y-MIN_Y]=="minecraft:stone_bricks"}
    d={q:0 for q in actual_anchors};support_queue=list(sorted(actual_anchors))
    for q in support_queue:
        for n in neighbors(q):
            if n in actual_deck and n not in d:
                d[n]=d[q]+1;support_queue.append(n)
    require(d==dict(plan.distances) and actual_deck==d.keys() and all(v<=4 for v in d.values()),
            "actual solid platform lacks bounded anchored support")
    reached={min(plan.walkable)};queue=list(reached)
    for q in queue:
        for n in neighbors(q):
            if n in plan.walkable and n not in reached:reached.add(n);queue.append(n)
    require(reached==plan.walkable and plan.entries<=reached,"actual prospective deck disconnected")
    receipt={"schema":"wwl-square-wet-tower-platform-preview/v1","world_seed":identity.seed,
        "source_identity_sha256":identity.digest(),"center":plan.center,"deck_y":plan.deck_y,
        "footprint_columns":len(plan.footprint),"dry_anchors":len(plan.anchors),
        "water_open_columns":len(plan.wet_columns),"max_lateral_span":max(dict(plan.distances).values()),
        "retained_guard_columns":len(plan.guard),"walkable_deck_columns":len(reached),
        "entry_columns":len(plan.entries),"voxel_operations":len(plan.writes),"native_fluid_writes":0,
        "native_postprocess_writes":0,"source_pins":[(k,pins[k]) for k in sorted(pins)],
        "prepared_pins":[(k,chunk_digest(identity,candidate[k])) for k in sorted(candidate)],
        "runtime_activation":False,"whole_tower_or_city_qualification":False}
    return receipt,sha256(json.dumps(receipt,sort_keys=True,separators=(",",":")).encode()).hexdigest()
