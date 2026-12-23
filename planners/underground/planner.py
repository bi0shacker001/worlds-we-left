#!/usr/bin/env python3
"""Firstlight procedural east-catacomb extension: independent vanilla design."""
import argparse, collections, hashlib, json, random
from pathlib import Path
from xml.sax.saxutils import escape

LEVELS = (27, 0, -27, -54)
X=(44,75,105); Z=(-150,-40,74,208)
BOUNDS=(28,138,-170,232,-60,38)
OLD_ANCHORS={"library":[-272,39,-112],"hall":[-273,40,177],"forge":[-48,27,208],"spawn":[-98,67,90],"store_b2":[-22,61,99]}
DIRS=((1,0),(-1,0),(0,1),(0,-1))
NAMES=(("archive","garden","lecture","workshop","farm","prison","records","hub","chapel","storage","autosmelter","guard"),
       ("gallery","crypt","ossuary","vault","lava","ruins","chapel","labyrinth","sanctuary","reliquary","cavern","secret"),
       ("cavern","ossuary","vault","crypt","lava","ruins","labyrinth","reliquary","secret","sanctuary","gallery","chapel"),
       ("crypt","ruins","vault","ossuary","lava","cavern","secret","labyrinth","reliquary","sanctuary","ancient hall","terminal"))
FACING={(1,0):"east",(-1,0):"west",(0,1):"south",(0,-1):"north"}

def line(a,b):
    x,z=a; X,Z=b
    yield x,z
    while x!=X:
        x += 1 if x<X else -1; yield x,z
    while z!=Z:
        z += 1 if z<Z else -1; yield x,z

def ring(cells):
    return {(x+u,z+v) for x,z in cells for u,v in DIRS if (x+u,z+v) not in cells}

def resolved_config(config=None):
    config={} if config is None else dict(config)
    known={"schema_version","seed","city_bounds","floor_y","room_rows","enabled"}
    unknown=set(config)-known
    if unknown:raise ValueError(f"unknown configuration keys: {sorted(unknown)}")
    out={"schema_version":1,"seed":20261222,"city_bounds":[-368,143,-272,479],"floor_y":list(LEVELS),"room_rows":4,"enabled":True}
    out.update(config)
    if out["schema_version"]!=1:raise ValueError("unsupported configuration schema version")
    if type(out["seed"]) is not int or not -(2**63)<=out["seed"]<2**63:raise ValueError("seed must be an integer")
    if type(out["enabled"]) is not bool:raise ValueError("enabled must be boolean")
    if out["room_rows"] not in (3,4):raise ValueError("room_rows must be 3 or 4 (9 or 12 chambers per floor)")
    levels=out["floor_y"]
    if not isinstance(levels,list) or len(levels) not in (2,3,4) or any(type(y) is not int for y in levels):raise ValueError("floor_y must contain 2-4 integer feet levels")
    if levels[0]!=27 or levels[-1]<-58 or any(not 9<=a-b<=27 for a,b in zip(levels,levels[1:])):raise ValueError("preserved forge entry requires Y27; floors must descend 9-27 blocks per level, deepest >= -58")
    cb=out["city_bounds"]
    if not isinstance(cb,list) or len(cb)!=4 or any(type(v) is not int for v in cb):raise ValueError("city_bounds must be [min_x,max_x,min_z,max_z]")
    if not(cb[0]<=BOUNDS[0]<=BOUNDS[1]<=cb[1] and cb[2]<=BOUNDS[2]<=BOUNDS[3]<=cb[3]):raise ValueError("city bounds do not contain this historical reserved east extension; no silent clipping")
    return out

def consume_world_manifest(manifest):
    if manifest.get("schema_version")!=1:raise ValueError("unsupported world manifest version")
    if manifest.get("rules",{}).get("base_generator")!="vanilla-seeded":raise ValueError("only vanilla-seeded world manifests supported")
    rules=dict(manifest.get("rules",{}).get("catacombs",{}))
    # Other modules may own additional rule categories. Reject unsupported
    # catacomb keys instead of silently ignoring requested behavior.
    config={**rules,"schema_version":1,"seed":manifest["world_seed"],"city_bounds":manifest["city_bounds"]}
    if config.get("enabled") is False:raise ValueError("catacomb module disabled in world manifest; no block plan emitted")
    config=resolved_config(config)
    if manifest.get("city_grade_y")!=72:raise ValueError("historical reserved underground anchors require surface grade 72")
    # A generated fresh city's arbitrary shaft does not justify using old
    # coordinates. Require explicit legacy anchor reservation.
    anchors=manifest.get("anchor_reservations",{})
    def contains(p,obj):
        if obj==p:return True
        return any(contains(p,v) for v in (obj.values() if isinstance(obj,dict) else obj)) if isinstance(obj,(dict,list)) else False
    if not contains(OLD_ANCHORS["forge"],anchors):raise ValueError("manifest must reserve historical forge shaft [-48,27,208]; fresh-city translation not implemented")
    return config

def make(seed,config=None):
    config=resolved_config(config);config["seed"]=seed
    if not config["enabled"]:raise ValueError("catacomb module disabled; no block plan emitted")
    levels=tuple(config["floor_y"]);zs=Z if config["room_rows"]==4 else Z[1:];slots_n=3*len(zs)
    north_idx=zs.index(-40)*3+2;south_idx=zs.index(74)*3+2;entry_idx=zs.index(208)*3

    rng=random.Random(seed); rooms=[]; edges=[]; layouts=[]; floors={}; heights={}; stairs={}; blocks={}; protected=set(); walk=set(); style={}
    def floor(x,y,z,h=4,material="polished_andesite",stair=None):
        p=x,y,z; floors[p]=material; heights[p]=max(h,heights.get(p,0))
        if stair: stairs[p]=stair
    def put(x,y,z,b):
        assert BOUNDS[0]<=x<=BOUNDS[1] and BOUNDS[2]<=z<=BOUNDS[3] and BOUNDS[4]<=y<=BOUNDS[5], (x,y,z,b)
        blocks[x,y,z]=b
    for l,y in enumerate(levels):
        cells=set(); room_shapes={}; centers={}; corridor=set(); slots=list(NAMES[l]); rng.shuffle(slots)
        if slots_n==9 and l==0:
            required={"archive","garden","farm","prison","autosmelter","hub"}
            slots=[v for v in slots if v in required]+[v for v in slots if v not in required]
        for j,z in enumerate(zs):
            for i,x in enumerate(X):
                k=j*3+i; x,z=X[i],zs[j]
                if k not in (north_idx,south_idx,entry_idx):x+=rng.randrange(-3,4);z+=rng.randrange(-5,6)
                centers[k]=x,z
                rx=rng.randrange(7,11); rz=rng.randrange(8,13); shape=rng.choice(["octagon","oval","rectangle"])
                if slots[k] in ("farm","autosmelter","prison","garden","lava"): shape="rectangle";rx=10;rz=11
                area=set()
                for u in range(-rx,rx+1):
                    for v in range(-rz,rz+1):
                        if shape=="oval" and (u/rx)**2+(v/rz)**2>1: continue
                        if shape=="octagon" and abs(u)+abs(v)>rx+rz-4:continue
                        area.add((x+u,z+v))
                assert not area & cells
                cells |= area; room_shapes[k]=area
                mat="polished_andesite" if l==0 else ("stone_bricks" if l==1 else "deepslate_tiles")
                for a,b in area: floor(a,y,b,7 if l==0 else 6,mat)
                rooms.append({"id":f"L{l}R{k:02}","name":slots[k],"center":[x,y,z],"shape":shape,"radii":[rx,rz]})
        candidates=[]
        for j in range(len(zs)):
            for i in range(3):
                k=j*3+i
                if i<2:candidates.append((k,k+1))
                if j<len(zs)-1:candidates.append((k,k+3))
        rng.shuffle(candidates); roots=list(range(slots_n)); chosen=[]
        def root(k):
            while roots[k]!=k:k=roots[k]
            return k
        for a,b in candidates:
            if root(a)!=root(b):roots[root(a)]=root(b);chosen.append((a,b))
        chosen += [e for e in candidates if e not in chosen][:4]
        for a,b in chosen:
            pa=centers[a];pb=centers[b]
            for x,z in line(pa,pb):
                for u,v in [(0,0),*DIRS]:
                    floor(x+u,y,z+v,4)
                    corridor.add((x+u,z+v))
            edges.append([f"L{l}R{a:02}",f"L{l}R{b:02}"])
        # Link public entrance from a preserved-city handoff stub and stair galleries.
        if l==0:
            endpoint=(30,208); origin=(X[0],208)
            for x,z in line(endpoint,origin):
                for u,v in [(0,0),*DIRS]:floor(x+u,y,z+v);corridor.add((x+u,z+v))
        # Upper ramp exits alternate between north and south. These gallery
        # connectors are at least three blocks wide; no furniture intersects them.
        for n,dy in enumerate(levels[:-1]):
            if n not in (l,l-1):continue
            start=-40 if n%2==0 else 16
            end=16 if n%2==0 else -40
            z=start if n==l else end
            a=(105,-40 if z==-40 else 74)
            for xx,zz in line(a,(123 if n%2==0 else 133,z)):
                for u,v in [(0,0),*DIRS]:floor(xx+u,y,zz+v);corridor.add((xx+u,zz+v))
        layouts.append({"y":y,"room_shapes":room_shapes,"corridor":corridor,"cells":cells})
    for n,(hi,lo) in enumerate(zip(levels,levels[1:])):
        start=-40 if n%2==0 else 16; end=16 if n%2==0 else -40
        step=1 if end>start else -1
        cx=123 if n%2==0 else 133
        for i in range(57):
            z=start+step*i; y=hi-min(hi-lo,max(0,(i-1)//2))
            prior=hi-min(hi-lo,max(0,(i-2)//2))
            # Higher stair block has its high side towards the uphill direction.
            nxt=hi-min(hi-lo,max(0,i//2))
            for x in range(cx-1,cx+2):
                floor(x,y,z,4,stair=FACING[(0,-step)] if nxt<y else None)
            # Banister wall on each side; leave landing side access open.
            if 3<=i<=53:
                for x in (cx-2,cx+2):protected.add((x,y,z))
        edges.append([f"L{n}R{north_idx if start==-40 else south_idx:02}",f"L{n+1}R{north_idx if end==-40 else south_idx:02}"])
    # Build floors and continuous ceiling. Vertical ramps have staircase headroom.
    air=set(); shell={}; lighting=set()
    for (x,y,z),m in sorted(floors.items()):
        floor_pos=(x,y-1,z)
        floor_material=m
        if (x,y,z) in stairs:floor_material=f"stone_brick_stairs[facing={stairs[(x,y,z)]},half=bottom,shape=straight,waterlogged=false]"
        elif (x+z)%5==0:floor_material="glowstone"
        shell[floor_pos]=floor_material
        for h in range(heights[(x,y,z)]):air.add((x,y+h,z))
        shell[(x,y+heights[(x,y,z)],z)]="stone_bricks" if y>=0 else "deepslate_bricks"
    for x,y,z in sorted(air):
        for dx,dz in DIRS:
            q=x+dx,y,z+dz
            if q not in air and q not in shell:
                shell[q]="stone_bricks" if y>=0 else "deepslate_bricks"
    # Lighting and accessible floors are intentionally independent of depth.
    for p,b in sorted(shell.items()):
        if p not in air:put(*p,b)
    for p in sorted(air):put(*p,"air")
    for x,y,z in protected:
        if (x,y,z) not in air:put(x,y,z,"stone_bricks")
    # Reserve central lanes and all graph corridors during room fitout.
    for l,data in enumerate(layouts):
      y=data["y"]; cs=data["corridor"]
      for k,area in data["room_shapes"].items():
        r=rooms[l*slots_n+k]; x,_,z=r["center"]; name=r["name"]
        def deco(a,b,h,material):
            assert (a,b) in area and (a,b) not in cs and abs(a-x)>2 and abs(b-z)>2, (name,a,b)
            assert blocks.get((a,y+h,b))=="air" or h<0
            put(a,y+h,b,material)
        # Small alcove features, never in path or central cross.
        corners=[(u,v) for u,v in [(x+4,z+4),(x-4,z+4),(x+4,z-4),(x-4,z-4)] if (u,v) in area and (u,v) not in cs]
        if name=="lava":
            options=[(x+dx,z+dz) for dx,dz in ((5,5),(-5,5),(5,-5),(-5,-5),(7,7),(-7,7),(7,-7),(-7,-7))]
            a,b=next((a,b) for a,b in options if all((u,v) in area and (u,v) not in cs for u in range(a-1,a+2) for v in range(b-1,b+2)))
            # Enclosed exhibit: glass wall, glass roof, obsidian base, no exposed lava.
            for u in range(a-1,a+2):
              for v in range(b-1,b+2):
                deco(u,v,-1,"obsidian")
                deco(u,v,0,"lava[level=0]" if (u,v)==(a,b) else "glass")
                deco(u,v,1,"glass")
        elif name=="farm":
            for a in range(x+4,x+8):
              for b in range(z+4,z+8):
                if (a,b) not in area or (a,b) in cs:continue
                deco(a,b,-1,"water[level=0]" if a==x+4 else "farmland[moisture=7]")
                deco(a,b,0,"stone_brick_slab[type=top,waterlogged=true]" if a==x+4 else ("wheat[age=7]" if a%2 else "carrots[age=7]"))
                if (a+b)%3==0:deco(a,b,3,"glowstone")
        elif name=="autosmelter":
            for a,b in corners:
              deco(a,b,0,"barrel[facing=up]")
              deco(a,b,1,"hopper[facing=down]")
              deco(a,b,2,"furnace[facing=north]")
              deco(a,b,3,"hopper[facing=down]")
              deco(a,b,4,"barrel[facing=up]")
              if (a+1,b) in area and (a+1,b) not in cs and abs(a+1-x)>2:
                deco(a+1,b,2,"hopper[facing=west]");deco(a+1,b,3,"barrel[facing=up]")
        else:
            material={"archive":"bookshelf","records":"bookshelf","garden":"flowering_azalea","prison":"iron_bars","crypt":"chiseled_deepslate","secret":"chiseled_stone_bricks","workshop":"crafting_table","lecture":"lectern","vault":"chest"}.get(name,"chiseled_stone_bricks")
            for a,b in corners:
                deco(a,b,0,material)
                if name in ("archive","records","prison"):deco(a,b,1,material)
        if name=="secret":r["cue"]="chiseled masonry in offset alcoves; optional branch, no locked progression"
    # Verify every corridor row physically clear (floor support, >=2 air,
    # no recessed or floating stair; no planned cross-level floor collision).
    for p in floors:
        x,y,z=p
        if any((x,y+i,z) not in air for i in (0,1,2)):raise AssertionError(("headroom",p))
        if (x,y-1,z) in air:raise AssertionError(("vertical support collision",p))
    for d in layouts:
        y=d["y"]
        for x,z in d["corridor"]:
            assert blocks[x,y,z]=="air" and blocks[x,y+1,z]=="air",("blocked corridor",x,y,z)
            assert blocks.get((x,y-1,z),"air")!="air",("missing corridor floor",x,y,z)
    adj=collections.defaultdict(set)
    for a,b in edges:adj[a].add(b);adj[b].add(a)
    seen={"L0R00"};queue=list(seen)
    for a in queue:
        for b in sorted(adj[a]-seen):seen.add(b);queue.append(b)
    assert len(seen)==len(rooms)
    # Independent physical walking graph: two-block headroom and solid/tread
    # support, four-neighbor movement at equal Y or by a correctly placed stair.
    physical={p for p in floors if all(blocks.get((p[0],p[1]+h,p[2]))=="air" for h in (0,1)) and blocks.get((p[0],p[1]-1,p[2]),"air")!="air"}
    source=(30,27,208);visited={source};todo=collections.deque([source])
    assert source in physical
    while todo:
        x,y,z=todo.popleft()
        for dx,dz in DIRS:
            for dy in (0,-1,1):
                q=(x+dx,y+dy,z+dz)
                if q in visited or q not in physical:continue
                if dy:
                    higher=q if dy==1 else (x,y,z)
                    low=(x,y,z) if dy==1 else q
                    required=FACING[(higher[0]-low[0],higher[2]-low[2])]
                    tread=blocks.get((higher[0],higher[1]-1,higher[2]),"")
                    if "stone_brick_stairs" not in tread or f"facing={required}," not in tread:continue
                    if blocks.get((low[0],low[1]+2,low[2]))!="air":continue
                visited.add(q);todo.append(q)
    assert all(tuple(r["center"]) in visited for r in rooms),("physical room disconnect",[r["center"] for r in rooms if tuple(r["center"]) not in visited])
    report={"physical_walkable_positions":len(physical),"physical_reached_positions":len(visited),"physical_connected_room_centers":len(rooms),"seed":seed,"resolved_config":config,"bounds":BOUNDS,"rooms":rooms,"edges":edges,"layer_y":levels,"protected_existing_anchors":OLD_ANCHORS,"entry_handoff":[30,27,208],"entry_status":"external bridge to existing forge/gallery requires source-specific survey and explicit review; not generated","planned_blocks":len(blocks),"connected_rooms":len(seen),"cycle_surplus":len(edges)-len(rooms)+1}
    return report,blocks,layouts

def write(out,seed,config=None):
    out.mkdir(parents=True,exist_ok=True)
    report,blocks,layouts=make(seed,config)
    commands=[]
    # Compress equal-state x runs without touching any unplanned cells.
    rows=collections.defaultdict(dict)
    for (x,y,z),b in blocks.items():rows[2 if (b.startswith("water") or b.startswith("lava")) else (1 if b=="air" else 0),y,z][x]=b
    for (phase,y,z),row in sorted(rows.items()):
        xs=sorted(row);start=last=xs[0];b=row[start]
        for x in xs[1:]+[999]:
            if x!=last+1 or row.get(x)!=b:
                commands.append(f"fill {start} {y} {z} {last} {y} {z} minecraft:{b}" if last>start else f"setblock {start} {y} {z} minecraft:{b}")
                start=x;b=row.get(x)
            last=x
    cmds="\n".join(commands)+"\n"; (out/"catacomb.mcfunction").write_text(cmds)
    batches=out/"batches";batches.mkdir(exist_ok=True)
    for old in batches.glob("batch-*.mcfunction"):old.unlink()
    for i in range(0,len(commands),1000):
        (batches/f"batch-{i//1000:03}.mcfunction").write_text("\n".join(commands[i:i+1000])+"\n")
    report.update(batch_count=(len(commands)+999)//1000,command_count=len(commands),command_sha256=hashlib.sha256(cmds.encode()).hexdigest())
    (out/"plan.json").write_text(json.dumps(report,indent=2)+"\n")
    # Small-scale atlas: preserve correct depth coordinates, room names and graph.
    svg=['<svg xmlns="http://www.w3.org/2000/svg" width="1080" height="1080" viewBox="0 0 1080 1080">','<rect width="1080" height="1080" fill="#111827"/>','<text x="30" y="36" fill="white" font-size="22">FIRSTLIGHT — east-catacomb extension / north ↑</text>']
    for l,d in enumerate(layouts):
        bx=30+l*260;by=88;scale=2.15
        def q(x,z):return bx+(x-28)*scale,by+(z+170)*scale
        svg.append(f'<text x="{bx}" y="69" fill="white" font-size="14">Layer {l+1} / Y={d["y"]}</text>')
        for (x,z) in sorted(d["corridor"]):
            u,v=q(x,z);svg.append(f'<rect x="{u:.2f}" y="{v:.2f}" width="{scale+.1}" height="{scale+.1}" fill="#8396ad"/>')
        for k,area in d["room_shapes"].items():
            r=report["rooms"][l*(len(d["room_shapes"]))+k]
            for x,z in sorted(area):
                u,v=q(x,z);svg.append(f'<rect x="{u:.2f}" y="{v:.2f}" width="{scale+.1}" height="{scale+.1}" fill="#716a50"/>')
            x,_,z=r["center"];u,v=q(x,z);svg.append(f'<text x="{u:.1f}" y="{v:.1f}" fill="white" font-size="9" text-anchor="middle">{escape(r["name"])}</text>')
        u,v=q(123 if l%2==0 else 133,-40);svg.append(f'<rect x="{u-3}" y="{v-3}" width="7" height="125" rx="2" fill="#dda74d" opacity=".7"/>')
    svg.append(f'<text x="30" y="1002" fill="white" font-size="15">{len(report["rooms"])} chambers • 3-wide corridors • loops • {len(layouts)-1} stair galleries • east-only expansion</text><text x="30" y="1030" fill="#fbbf24" font-size="14">Existing civic vaults, library shafts, spawn, forge and department-store route reserved. External connection pending survey.</text></svg>')
    (out/"atlas.svg").write_text("\n".join(svg))
    sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
    (out/"resolved-rules.json").write_text(json.dumps(report["resolved_config"],indent=2)+"\n")
    manifest={"schema_version":1,"engine":"WWL Generation Engine","generator":"firstlight.catacomb.east-extension","engine_revision":"1.1","placement_origin":"absolute Minecraft coordinates","seed":seed,"resolved_rules":report["resolved_config"],"reserved_legacy":OLD_ANCHORS,"bounds":report["bounds"],"release_state":"dry-run-only","upstream_inspiration":{"repository":"https://github.com/XYROC/DungeonCrawl","revision":"6c9b796adfcd82786be378fd4f6e02dd2205e7df","reuse":"concepts only; no upstream code/assets copied"},"artifacts":{name:sha(out/name) for name in ("resolved-rules.json","plan.json","catacomb.mcfunction","atlas.svg")}}
    (out/"manifest.json").write_text(json.dumps(manifest,indent=2)+"\n")
    print(json.dumps({k:report[k] for k in ("seed","planned_blocks","connected_rooms","cycle_surplus","command_count","command_sha256")},indent=2))

if __name__=="__main__":
    ap=argparse.ArgumentParser();ap.add_argument("--seed",type=int);ap.add_argument("--config",type=Path);ap.add_argument("--world-manifest",type=Path);ap.add_argument("--out",type=Path,default=Path("fixture"));args=ap.parse_args();assert not(args.config and args.world_manifest),"select one rules source"
    config=consume_world_manifest(json.loads(args.world_manifest.read_text())) if args.world_manifest else resolved_config(json.loads(args.config.read_text()) if args.config else None)
    if args.world_manifest and args.seed is not None and args.seed!=config["seed"]:raise ValueError("cannot override manifest world_seed")
    write(args.out,args.seed if args.seed is not None else config["seed"],config)
