"""Prospective bedrock-backed stepped corbels, not native runtime authority.

Two literal horizontal contacts count against the unchanged <=4 lateral
support budget. Native fluids and marks are immutable; no lower terrain
replacement, no scope outside the actual required tower. This does not
change the existing dry-anchor platform or physical writer.
"""
from dataclasses import dataclass
from collections import deque
from hashlib import sha256
from heapq import heappush,heappop
import json
from square_native_adapter import require
from square_wet_exterior import (MIN_Y,MAX_Y,AIR,STABLE,base,wet,idx,owner,
    chunk_digest,column,top,column_proof)
from square_wet_platform import footprint_for,neighbors,mark_indexes,prepare_platform

WATER="minecraft:water[level=0]"
STONE="minecraft:stone_bricks"
SPAN=4
CONTACT=3
DIR=((1,0),(-1,0),(0,1),(0,-1))


def required_chunks(witness):
    _,area,guard,_,_=footprint_for(witness)
    adjacent={n for q in area for n in neighbors(q)}
    return frozenset(owner(q) for q in area|guard|adjacent)


def bit(c,i):
    return i//64<len(c.carvers) and bool(c.carvers[i//64]&(1<<(i%64)))


def native(identity,sources,pins,witness,deck_y=None):
    center,area,guard,walk,entry=footprint_for(witness)
    scope=required_chunks(witness)
    require(sources.keys()==pins.keys()==scope,"exact substrate source chunks required")
    for k,c in sources.items():
        require((c.cx,c.cz)==k and chunk_digest(identity,c)==pins[k],
                ("immutable substrate source pin mismatch",k))
    adjacent={n for q in area for n in neighbors(q)}
    states={q:column(sources[owner(q)],q) for q in area|guard|adjacent}
    tops={q:top(states[q]) for q in area|guard}
    require(all(y is not None for y in tops.values()),"unresolved substrate surface")
    lower=max(y+4 for y in tops.values())
    upper=min(tops[q]+21 for q in area)
    if deck_y is None:deck_y=lower
    require(type(deck_y) is int and lower<=deck_y<=upper and deck_y+2<=MAX_Y,
            ("no local level substrate deck with original clearance/height",lower,upper,deck_y))
    marks={k:mark_indexes(c) for k,c in sources.items()}
    return center,area,guard,walk,entry,states,tops,marks,deck_y


def state_at(states,q,y):
    return states[q][y-MIN_Y]


def cut_proof(area,states,deck):
    """Generous necessary reachability, not acceptance.

    Allow every non-wet voxel (even marked air or unknown rock) as a possible
    path and every non-wet bottom voxel as a potential substrate. If the
    deck is disconnected even in this supergraph, no face-connected
    non-fluid path exists in this footprint. No structural authority follows
    from a positive path: real corbels still need exact vertical footing.
    """
    cuts=tuple(y for y in range(MIN_Y,deck)
               if all(state_at(states,q,y)==WATER for q in area))
    starts={(q[0],MIN_Y,q[1]) for q in area if not wet(state_at(states,q,MIN_Y))}
    seen=set(starts);queue=deque(sorted(starts))
    while queue:
        x,y,z=queue.popleft()
        for nx,ny,nz in ((x+1,y,z),(x-1,y,z),(x,y+1,z),(x,y-1,z),
                         (x,y,z+1),(x,y,z-1)):
            v=(nx,ny,nz);q=(nx,nz)
            if q in area and MIN_Y<=ny<=deck and v not in seen and not wet(state_at(states,q,ny)):
                seen.add(v);queue.append(v)
    deck_reachable=sum((x,deck,z) in seen for x,z in area)
    return cuts,len(starts),deck_reachable


@dataclass(frozen=True,order=True)
class Corbel:
    backing:tuple[int,int]
    bracket:tuple[int,int]
    stem:tuple[int,int]
    low_water_y:int


@dataclass(frozen=True)
class Platform:
    center:tuple[int,int]
    footprint:frozenset[tuple[int,int]]
    guard:frozenset[tuple[int,int]]
    walkable:frozenset[tuple[int,int]]
    entries:frozenset[tuple[int,int]]
    deck_y:int
    dry_anchors:frozenset[tuple[int,int]]
    wet_columns:frozenset[tuple[int,int]]
    corbels:tuple[Corbel,...]
    distances:tuple[tuple[tuple[int,int],int],...]
    writes:tuple[tuple[int,int,int,str],...]


def can_write(states,marks,q,y,below_deck):
    x,z=q
    if state_at(states,q,y) not in AIR or idx(x,y,z) in marks[owner(q)]:
        return False
    # Added sub-deck support must never directly replace air beside native
    # fluid horizontally. Bracket terminates under the high water surface;
    # the stem is a second column away. Native water below it is untouched.
    return not below_deck or not any(wet(state_at(states,n,y)) for n in neighbors(q))


def bedrock_backing(sources,states,marks,q,high):
    x,z=q;c=sources[owner(q)]
    return (state_at(states,q,MIN_Y)=="minecraft:bedrock" and
            all(base(state_at(states,q,y)) in STABLE and not wet(state_at(states,q,y))
                and idx(x,y,z) not in marks[owner(q)] and not bit(c,idx(x,y,z))
                for y in range(MIN_Y,high+1)))


def anchor_distance(area,anchors):
    # Weighted contact cost from actual dry columns or two-step corbels.
    d=dict(anchors);queue=[]
    for q,cost in sorted(anchors.items()):heappush(queue,(cost,q))
    while queue:
        cost,q=heappop(queue)
        if d[q]!=cost:continue
        for n in neighbors(q):
            if n in area and cost+1<d.get(n,10**9):
                d[n]=cost+1;heappush(queue,(cost+1,n))
    return d


def plan_substrate(identity,sources,pins,witness,deck_y=None):
    center,area,guard,walk,entry,states,tops,marks,deck=native(identity,sources,pins,witness,deck_y)
    waters={q for q in area if state_at(states,q,tops[q])==WATER}
    require(witness in waters,"actual substrate witness not stationary source water")
    cuts,bottom,reachable=cut_proof(area,states,deck)
    require(bottom,"no potential substrate bottom in immutable footprint")
    require(reachable,
            ("native fluid separates entire required platform from substrate",
             "stationary_source_water_cut_levels",cuts,"potential_bottom_cells",bottom,
             "potential_reachable_deck_columns",reachable,"wet_columns",len(waters)))
    dry=set();support=set();surface=set()
    for q in sorted(area):
        y=tops[q]
        # Retain original dry footing rule; this extra design does not
        # reclassify a wet column as a dry anchor.
        if q not in waters:
            require(not any(map(wet,states[q])) and y>=MIN_Y+2 and
                    all(base(state_at(states,q,v)) in STABLE for v in range(y-2,y+1)),
                    ("unproved native dry substrate anchor",q))
            dry.add(q)
            for yy in range(y+1,deck):
                require(can_write(states,marks,q,yy,True),("dry support would alter native/protected wet neighbor",q,yy))
                support.add((*q,yy))
        for yy in range(deck,deck+(1 if q in walk else 2)):
            require(can_write(states,marks,q,yy,False),("substrate deck intersects native/protected state",q,yy))
            surface.add((*q,yy))
        if q in walk:
            require(all(state_at(states,q,yy) in AIR for yy in (deck+1,deck+2)),
                    ("substrate deck lacks native walk headroom",q))
    candidates=[]
    for b in sorted(waters):
        for dx,dz in DIR:
            a=(b[0]+dx,b[1]+dz);c=(a[0]+dx,a[1]+dz)
            if a not in waters or c not in waters or tops[a]!=tops[c]:continue
            low=tops[a]
            # Three consecutive contacts below the high backing water. A
            # never obstructs the high source fluid at its own elevation.
            if tops[b]<low+CONTACT+1 or low+CONTACT>=deck:continue
            if not bedrock_backing(sources,states,marks,b,low+CONTACT):continue
            if not all(can_write(states,marks,a,y,True) for y in range(low+1,low+CONTACT+1)):continue
            if not all(can_write(states,marks,c,y,True) for y in range(low+1,deck)):continue
            candidates.append(Corbel(b,a,c,low))
    # Select only required motifs, deterministic greedy set cover under
    # exact weighted lateral budget. No assumption that every extra pier
    # should be constructed merely because it is possible.
    anchors={q:0 for q in dry};selected=[];distance=anchor_distance(area,anchors)
    uncovered={q for q in area if distance.get(q,10**9)>SPAN}
    while uncovered:
        best=None;covered=set()
        for motif in sorted(candidates):
            if motif.stem in anchors:continue
            c=motif.stem
            hit={q for q in uncovered if abs(q[0]-c[0])+abs(q[1]-c[1])+2<=SPAN}
            if len(hit)>len(covered):best=motif;covered=hit
        require(best is not None,("no bounded bedrock-backed stepped corbel coverage",
                "dry_anchors",len(dry),"wet_columns",len(waters),"candidate_corbels",len(candidates),
                "uncovered",len(uncovered),"potential_reachable_deck_columns",reachable))
        selected.append(best);anchors[best.stem]=2
        for yy in range(best.low_water_y+1,best.low_water_y+CONTACT+1):
            support.add((*best.bracket,yy))
        for yy in range(best.low_water_y+1,deck):
            support.add((*best.stem,yy))
        distance=anchor_distance(area,anchors)
        uncovered={q for q in area if distance.get(q,10**9)>SPAN}
    writes=tuple((x,y,z,STONE) for x,z,y in sorted(support|surface))
    return Platform(center,area,guard,walk,entry,deck,frozenset(dry),frozenset(waters),
                    tuple(sorted(selected)),tuple(sorted(distance.items())),writes)


def verify_substrate(identity,sources,pins,candidate,plan,witness):
    expected=plan_substrate(identity,sources,pins,witness,plan.deck_y)
    require(plan==expected,"substrate plan or contact proof changed")
    require(candidate==prepare_platform(sources,plan),"prepared substrate differs from exact voxel plan")
    # Independent changed-scope/metadata comparison.
    for k,old in sources.items():
        new=candidate[k]
        edits={idx(x,y,z):s for x,y,z,s in plan.writes if owner((x,z))==k}
        actual={i for i,(a,b) in enumerate(zip(old.blocks,new.blocks)) if a!=b}
        require(actual==edits.keys() and all(new.blocks[i]==edits[i] and old.blocks[i] in AIR
                for i in actual),"unexpected nonair substrate edit")
        require(not actual&mark_indexes(old) and old.marks==new.marks and old.biomes==new.biomes
                and old.side_effects==new.side_effects,"native substrate metadata changed")
        require(all(bit(new,i)==(bit(old,i) and i not in actual) for i in range(98304)),
                "native substrate carver scope changed")
    _,area,guard,walk,entry,states,tops,marks,deck=native(identity,sources,pins,witness,plan.deck_y)
    prepared_cols={q:column(candidate[owner(q)],q) for q in area}
    solid=lambda q,y: state_at(prepared_cols,q,y)==STONE
    require(all((x,z) in area and (y>=deck or can_write(states,marks,(x,z),y,True))
            for x,y,z,_ in plan.writes),"sub-deck support reaches protected fluid/ownership")
    for q in guard:
        k=owner(q)
        require(column_proof(sources[k],q)==column_proof(candidate[k],q) and
                top(column(candidate[k],q))+4<=deck,"retained substrate guard changed or defeats barrier")
    for q in area:
        require(solid(q,deck),"actual substrate deck missing")
        if q in walk:
            prepared=prepared_cols[q]
            require(all(prepared[y-MIN_Y] in AIR for y in (deck+1,deck+2)),"actual deck headroom")
        else:require(solid(q,deck+1),"actual substrate parapet missing")
    # Reconstruct contact paths from actual prepared blocks, not a declared
    # anchor alone. Dry top footing and native bedrock chain are immutable.
    anchors={}
    for q in plan.dry_anchors:
        ground=tops[q]
        require(not any(map(wet,states[q])) and
                all(base(state_at(states,q,y)) in STABLE for y in range(ground-2,ground+1)) and
                all(solid(q,y) for y in range(ground+1,deck+1)),"actual dry support path missing")
        anchors[q]=0
    for m in plan.corbels:
        b,a,c=m.backing,m.bracket,m.stem;low=m.low_water_y
        dx=a[0]-b[0];dz=a[1]-b[1]
        require((dx,dz) in DIR and c==(a[0]+dx,a[1]+dz) and {b,a,c}<=area,
                "actual corbel not straight two-step contact")
        require(all(state_at(states,q,tops[q])==WATER for q in (b,a,c)) and tops[a]==tops[c]==low
                and tops[b]>=low+CONTACT+1 and bedrock_backing(sources,states,marks,b,low+CONTACT),
                "actual native backing lacks unbroken bedrock contact")
        require(all(solid(a,y) and solid(c,y) for y in range(low+1,low+CONTACT+1)) and
                all(solid(c,y) for y in range(low+1,deck+1)),"actual corbel contact or stem missing")
        anchors[c]=2
    distances=anchor_distance(area,anchors)
    require(dict(plan.distances)==distances and area==distances.keys() and
            all(d<=SPAN for d in distances.values()),"actual deck exceeds weighted lateral support bound")
    reached={min(walk)};queue=deque(reached)
    while queue:
        for n in neighbors(queue.popleft()):
            if n in walk and n not in reached:reached.add(n);queue.append(n)
    require(reached==walk and entry<=reached,"actual substrate deck entry connectivity")
    receipt={"schema":"wwl-square-substrate-corbel-preview/v1","world_seed":identity.seed,
        "source_identity_sha256":identity.digest(),"center":plan.center,"deck_y":deck,
        "footprint_columns":len(area),"wet_columns":len(plan.wet_columns),"dry_anchors":len(plan.dry_anchors),
        "bedrock_corbels":len(plan.corbels),"contacts_per_joint":CONTACT,
        "horizontal_contacts_per_corbel":2,"max_weighted_lateral_span":max(distances.values()),
        "retained_guard_columns":len(guard),"entry_columns":len(entry),"walkable_columns":len(walk),
        "voxel_operations":len(plan.writes),"native_fluid_writes":0,"native_postprocess_writes":0,
        "native_horizontal_fluid_adjacent_subdeck_writes":0,
        "source_pins":[(k,pins[k]) for k in sorted(pins)],
        "prepared_pins":[(k,chunk_digest(identity,candidate[k])) for k in sorted(candidate)],
        "runtime_activation":False,"whole_tower_or_city_qualification":False}
    return receipt,sha256(json.dumps(receipt,sort_keys=True,separators=(",",":")).encode()).hexdigest()
