#!/usr/bin/env python3
"""WWL Firstlight fresh-city underground planner; standalone dry-run only.

Consumes exact organic surface footprint. Emits resolved block map (gzip JSONL,
typed block entities and coordinate reservations), not commands or live writes.
"""
import argparse,collections,gzip,hashlib,json,random,io
from pathlib import Path
from planner import DIRS,FACING

GRADE=72
ALLOWED_PAD=(65,82)
YMIN=-59
DEEPS=(27,0,-27,-54)
BASEMENT_Y=67
CIVIC_Y=49
LOOT={"house":"minecraft:chests/village/village_plains_house","library":"minecraft:chests/stronghold_library","forge":"minecraft:chests/village/village_weaponsmith","general":"minecraft:chests/village/village_tannery","crypt":"minecraft:chests/simple_dungeon","vault":"minecraft:chests/stronghold_corridor"}
def rect(b):
 x,X,z,Z=b;return {(a,c) for a in range(x,X+1) for c in range(z,Z+1)}
def path(a,b,zfirst=False):
 x,z=a;X,Z=b;out=[a]
 for axis,target in ((1,Z),(0,X)) if zfirst else ((0,X),(1,Z)):
  while (z if axis else x)!=target:
   if axis:z+=1 if Z>z else -1
   else:x+=1 if X>x else -1
   out.append((x,z))
 return out
def digest(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def point_seed(seed,point):
 return int.from_bytes(hashlib.sha256(repr((seed,point)).encode()).digest()[:8],"big",signed=True)
def build(layout,grade_field=None,stair_overrides=None):
 seed=layout["stats"]["seed"];rng=random.Random(seed);stair_overrides=stair_overrides or {}
 xmin,xmax,zmin,zmax=layout["bounds"];assert (xmax-xmin+1,zmax-zmin+1)==(500,500)
 W={};S={};A=set();footings={};apertures={};ground={};stair_profiles=[];rooms=[];entries={};BE=[];basements=[];private=[];public=[];required=[];patch={}
 # A single signed authoritative surface field. Building pads and
 # public plaza override only by exact matching entries, never silently.
 grade_field=grade_field or {}
 def grade(x,z):return ground.get((x,z),grade_field.get((x,z),GRADE))
 def set_pad(cells,y,name):
  if type(y) is not int or not ALLOWED_PAD[0]<=y<=ALLOWED_PAD[1]:raise ValueError((name,"bad ground_y",y))
  for q in cells:
   if q in ground:assert ground[q]==y,(name,"pad overlap",q)
   if grade_field:assert q in grade_field,(name,"missing authoritative grade",q)
   if q in grade_field:assert grade_field[q]==y,(name,"shared grade mismatch",q,y,grade_field[q])
   ground[q]=y
 def floor(x,y,z,h=3,mat="polished_andesite",stair=None):
  p=(x,y,z);old=W.get(p)
  W[p]=(max(old[0] if old else 0,h),stair or (old[1] if old else None),mat if not old else old[2])
 def room(cells,y,name,h=5,kind="public",exclusions=()):
  cells=set(cells)-set(exclusions);assert cells,(name,"empty")
  for x,z in cells:floor(x,y,z,h)
  rooms.append({"name":name,"kind":kind,"feet_y":y,"footprint":[list(p) for p in sorted(cells)]})
  return cells
 def ramp(start,delta,direction,width=2,spacing=1,label="",surface=False):
  x,y,z=start;dx,dz=direction;face=FACING[(-dx,-dz)]
  rows=[];n=delta*spacing+2
  for i in range(n):
   off=max(0,(i-1)//spacing);yy=y-min(delta,off)
   nxt=y-min(delta,max(0,i//spacing))
   for j in range(width):
    a=x+i*dx+dz*j;c=z+i*dz+dx*j
    floor(a,yy,c,3,stair=face if nxt<yy else None)
    if surface and yy>=y-3:
     assert grade(a,c)==y-1,(label,"nonlevel top stair",a,c,grade(a,c),y-1)
     apertures[a,c]=y-1
   rows.append([x+i*dx,yy,z+i*dz])
  stair_profiles.append({"name":label,"start":rows[0],"end":rows[-1],"width":width,"rows":rows})
  return tuple(rows[-1]),{(x+i*dx+dz*j,z+i*dz+dx*j) for i in range(n) for j in range(width)}
 def corridor(a,b,y,label,zfirst=False,width=3):
  line=path(a,b,zfirst);r=width//2
  for x,z in line:
   for u,v in [(0,0),*DIRS]:floor(x+u,y,z+v)
  return line
 def chest(p,typ,name):
  BE.append({"id":"minecraft:chest","x":p[0],"y":p[1],"z":p[2],"block_state":"minecraft:chest[facing=north,type=single,waterlogged=false]","nbt":{"LootTable":LOOT[typ],"LootTableSeed":point_seed(seed,p)},"status":"planned", "location":name})
 buildings=[p for p in layout["plots"] if p["kind"] in ("home","civic")]
 civic={"Grand library":"archive","City hall":"administration","Public forge":"workshops"}
 for p in buildings:
  name=p["name"];x,X,z,Z=p["bounds"];inside=rect([x+1,X-1,z+1,Z-1]);wall=rect(p["bounds"])-inside
  g=p.get("ground_y",GRADE);set_pad(rect(p["bounds"]),g,name);by=g-5;bottom2=g-11
  # Full outside perimeter and structural floor, reserving original footprint.
  for a,c in wall:
   for y in range(g-7,g+1):footings[a,y,c]="stone_bricks"
  for a,c in rect(p["bounds"]):footings[a,by-1,c]="stone_bricks";footings[a,by-2,c]="stone_bricks"
  if X-x>=Z-z:
   start=(x+2,g+1,z+2);direction=(1,0)
  else:start=(x+2,g+1,z+2);direction=(0,1)
  if name in stair_overrides:
   spec=stair_overrides[name];assert set(spec)=={"start_xz","direction"},(name,"invalid override")
   a,c=spec["start_xz"];direction=tuple(spec["direction"]);assert direction in DIRS,(name,"invalid direction")
   start=(a,g+1,c)
  end,cut=ramp(start,6,direction,width=2,label=name+" ground to basement",surface=True)
  assert cut<=inside,(name,"stair outside footing")
  exclude=cut-{(end[0],end[2]),(end[0]+direction[1],end[2]+direction[0])}
  # Dedicated public stairs, on a separate lane from each private flight.
  if name in civic:
   ps=(x+3,by,z+7);pubend,pcut=ramp(ps,by-CIVIC_Y,(1,0),width=3,label=name+" public gallery")
   assert not pcut&cut,(name,"interfering staircase")
   for xx,yy,zz in stair_profiles[-1]["rows"]:
    for j in range(3):
     if (xx,zz+j) not in inside:assert yy<=min(grade(xx,zz+j)-12,by-7),(name,"shallow public exit outside building",xx,yy,zz+j)
   exclude|=pcut-{(ps[0]+j*0,ps[2]+j) for j in range(3)}
   entries[name]={"surface":list(start),"basement":list(end),"public":list(pubend)}
   public.append((pubend[0],pubend[2],name))
  cell=room(inside,by,name+" basement",kind="private" if name not in civic else "civic",exclusions=exclude)
  # Designated chest on an accessible clear perimeter aisle, not stair lanes.
  choices=sorted(cell-{(end[0],end[2])},key=lambda q:(-abs(q[0]-end[0])-abs(q[1]-end[2]),q))
  cp=next(q for q in choices if sum((q[0]+dx,q[1]+dz) in cell for dx,dz in DIRS)>=2)
  chest((cp[0],by,cp[1]),"house" if p["kind"]=="home" else ("library" if name=="Grand library" else ("forge" if name=="Public forge" else "general")),name)
  private.append((name,start,end,cp,by))
  basements.append({"building":name,"footprint":p["bounds"],"ground_y":g,"ground_stair_direction":list(direction),"foundation_y":[g-7,g],"basement_feet_y":by,"ground_stair":list(start),"stairs_end":list(end),"private":name not in civic})
  if name=="Firstlight department store":
   # Independent B1/B2 staircase with 6 blocks rise; preserve exact south concourse anchor.
   s2=(x+6,by,z+2);e2,c2=ramp(s2,6,(0,1),width=2,label="Department store B1 to B2")
   assert c2<=inside and not c2&cut
   # B1 floor still exists except access hole; remove walk cells along descent.
   for a,c in c2-{(s2[0]+j,s2[2]+i) for j in range(2) for i in range(2)}:W.pop((a,by,c),None)
   for a,c in cut:pass
   for a,c in rect(p["bounds"]):
    footings[a,bottom2-1,c]="stone_bricks"
   for a,c in wall:
    for yy in range(bottom2-1,by-1):footings[a,yy,c]="stone_bricks"
   room(inside,bottom2,"Department store B2 expedition supplies",kind="civic",exclusions=c2-{(e2[0],e2[2]),(e2[0]+1,e2[2])})
   store=list(p["catacomb_link"]["start"])
   assert store[1] in (61,bottom2),("incompatible reserved B2 Y",store,bottom2)
   store[1]=bottom2
   assert store[2]==Z
   corridor((e2[0],e2[2]),(store[0],store[2]),bottom2,"Store B2 link")
   se,sc=ramp(tuple(store),bottom2-CIVIC_Y,(0,1),width=3,label="Department store B2 to gallery")
   public.append((se[0],se[2],name));entries[name]={"surface":list(start),"B2":store,"public":list(se)}
 # Dedicated underground spawn room under square with clear surface stair footprint.
 px,PX,pz,PZ=layout["plaza_bounds"];amen=set()
 square_g=layout.get("town_square",{}).get("ground_y",layout.get("plaza_ground_y",GRADE))
 # On sloped square, choose a verified level stair footprint without
 # asserting the entire public square is the same elevation.
 if not grade_field:set_pad(rect(layout["plaza_bounds"]),square_g,"town square")
 sg=square_g-5
 for a in layout["town_square"]["amenities"]:amen|=rect(a["bounds"])
 for a,c in layout["portal_anchors"]:amen|={(a+i,c+j) for i in range(-4,5) for j in range(-4,5)}
 roads={tuple(v) for k in ("primary_core","primary_edge","minor_core","minor_edge") for v in layout[k]}
 spawn_choice=None
 for zz in range(pz+2,PZ-7):
  for xx in range(px+3,PX-18):
   cells={(xx+i,zz+j) for i in range(8) for j in range(2)}
   if cells&(amen|roads):continue
   if any(grade(a,c)!=square_g for a,c in cells):continue
   if xx+12>PX-1 or zz+8>PZ-1:continue
   spawn_choice=(xx,zz);break
  if spawn_choice:break
 assert spawn_choice,"no unobstructed square stair slot"
 sx,sz=spawn_choice;spawn_e,spawn_cut=ramp((sx,square_g+1,sz),6,(1,0),width=2,surface=True,label="Welcome room public stair")
 spawnb=[sx-1,sx+12,sz-1,sz+8]
 spawn_cells=room(rect(spawnb),sg,"Welcome / respawn room",kind="spawn",exclusions=spawn_cut-{(spawn_e[0],spawn_e[2]),(spawn_e[0],spawn_e[2]+1)})
 # Next descent follows square's long direction; starts at lower spawn room interior.
 ss=(sx+4,sg,sz+5);se,sc=ramp(ss,sg-CIVIC_Y,(1,0),width=3,label="Welcome room to civic gallery")
 for a,c in sc-{(ss[0]+i,ss[2]+j) for i in range(2) for j in range(3)}:W.pop((a,sg,c),None)
 public.append((se[0],se[2],"Welcome room"));entries["Welcome room"]={"surface":[sx,square_g+1,sz],"spawn":[sx+9,sg,sz+3],"public":list(se)}
 chest((sx+10,sg,sz+2),"general","Welcome starter supplies")
 # Public district utilities and access galleries, all below private cellars.
 utility=[]
 for x,z,n in public:
  b=[x-8,x+8,z-8,z+8]
  room(rect(b),49,n+" public concourse",6)
  utility.append((x,z,n))
 cx=(xmin+xmax)//2;cz=(zmin+zmax)//2
 for name,x,z in [("Grand civic hub",cx,cz),("Artificial garden",cx-55,cz+52),("Farm and food reserve",cx+52,cz-46),("Public autosmelters",cx+54,cz+52),("Prison guard hall",cx-54,cz-47),("Deep entry",xmin+23,zmin+67)]:
  room(rect([x-10,x+10,z-9,z+9]),49,name,7)
  chest((x+7,49,z+6),"general",name);utility.append((x,z,name))
 hub=next((x,z) for x,z,n in utility if n=="Grand civic hub")
 for x,z,n in utility:
  corridor((x,z),hub,49,n+" public link")
 # Three-/four-tier seeded dungeons across the complete new city envelope.
 def deep_room(cx,cz,y,name):
  rx=rng.randint(7,11);rz=rng.randint(7,11);sh=rng.choice((0,1,2))
  area={(cx+u,cz+v) for u in range(-rx,rx+1) for v in range(-rz,rz+1) if (not sh or (abs(u)+abs(v)<=rx+rz-4 if sh==1 else (u/rx)**2+(v/rz)**2<=1))}
  room(area,y,name,5 if y<0 else 6,kind="crypt")
  q=next((q for q in sorted(area) if abs(q[0]-cx)>=3 and abs(q[1]-cz)>=3 and sum((q[0]+dx,q[1]+dz) in area for dx,dz in DIRS)>=2))
  chest((q[0],y,q[1]),"vault" if "vault" in name else "crypt",name)
  return (cx,cz)
 dz0=zmin+67;dz1=dz0+56
 topstub=(xmin+23,49,dz0)
 dee,dc=ramp(topstub,22,(0,1),width=3,spacing=2,label="Civic galleries to deep catacomb")
 centers=[]
 for i,y in enumerate(DEEPS):
  slots=[];X=[xmin+100,xmin+245,xmin+400];Z=[zmin+67,zmin+180,zmin+310,zmin+430]
  themes=["vault","ossuary","crypt","chapel","cavern","reliquary","old archive","watch chamber","gallery","memorial","secret alcove","sanctuary"];rng.shuffle(themes)
  for j,z in enumerate(Z):
   for k,x in enumerate(X):
    slots.append(deep_room(x+rng.randint(-4,4),z+rng.randint(-4,4),y,f"L{i+1} {themes[j*3+k]}"))
  edges=[(j*3+k,j*3+k+1) for j in range(4) for k in range(2)]+[(j*3+k,(j+1)*3+k) for j in range(3) for k in range(3)]
  rng.shuffle(edges);parent=list(range(12));selected=[]
  def root(k):
   while parent[k]!=k:k=parent[k]
   return k
  for a,b in edges:
   if root(a)!=root(b):parent[root(a)]=root(b);selected.append((a,b))
  selected += [e for e in edges if e not in selected][:4]
  for a,b in selected:corridor(slots[a],slots[b],y,"crypt link",zfirst=(a%3==b%3))
  if i==0:corridor((dee[0],dee[2]),slots[0],y,"deep entrance",zfirst=False)
  # Ramp lanes switch, both at reserved west margin, no foundation overlap.
  for n in (i-1,i):
   if not 0<=n<3:continue
   xx=xmin+40 if n%2==0 else xmin+55
   zz=dz1 if n%2==0 else dz0
   dd=-1 if n%2==0 else 1
   if n==i:
    end,rset=ramp((xx,y,zz),27,(0,dd),width=3,spacing=2,label=f"Deep stair {n+1}")
    corridor((xx,zz),slots[0],y,"lower stair approach",zfirst=False)
   else:
    zz=dz0 if n%2==0 else dz1
    corridor((xx,zz),slots[0],y,"upper stair arrival",zfirst=False)
  centers.extend((x,y,z) for x,z in slots)
 # Stair envelopes own the 3D column around each ramp tread. Remove
 # overlapping higher/lower deck walk cells that would roof over a descent.
 for flight in stair_profiles:
  rows=flight["rows"];dx=rows[1][0]-rows[0][0];dz=rows[1][2]-rows[0][2]
  for x,y,z in rows:
   for j in range(flight["width"]):
    a=x+dz*j;c=z+dx*j
    for yy in range(y-3,y+4):
     if yy!=y:W.pop((a,yy,c),None)
 # Generate exact support, air volume and structural shell with explicit
 # overlay rules. Stair treads override cavity air; floor/ceiling fixture
 # conflicts are resolved only at intentional access apertures.
 for (x,y,z),(h,stair,mat) in W.items():
  S[x,y-1,z]=f"stone_brick_stairs[facing={stair},half=bottom,shape=straight,waterlogged=false]" if stair else ("glowstone" if (x+z)%5==0 else mat)
  for u in range(h):A.add((x,y+u,z))
  S.setdefault((x,y+h,z),"stone_bricks" if y>=0 else "deepslate_bricks")
 # Surface patch must affect only access holes and treads, no future flat slab.
 supports={(x,y-1,z) for x,y,z in W}
 for x,y,z in A:
  for dx,dz in DIRS:
   q=(x+dx,y,z+dz)
   if q not in A:S.setdefault(q,"stone_bricks" if y>=0 else "deepslate_bricks")
 blocks=dict(footings)
 blocks.update({p:b for p,b in S.items() if p not in A or p in supports})
 for p in A:
  if p not in supports:blocks[p]="air"
 # Do not impose underground shell changes into surface exterior air.
 # Explicit stair treads plus apertures at Y72 are delivered separately.
 for p in list(blocks):
  surface_y=grade(p[0],p[2])
  if p[1]>=surface_y:
   if p[1]==surface_y and apertures.get((p[0],p[2]))==surface_y:patch[p]=blocks[p]
   del blocks[p]
 for p in patch:blocks[p]=patch[p]
 # Reserve ground-floor approach from actual door to basement stair
 # landing. Do not assume a diagonal straight line through an exterior wall
 # or over a stair aperture. The future surface compiler must honor this
 # route's air volume and its support; furniture is not yet merged.
 approach=[]
 for p,r in zip(buildings,basements):
  x,X,z,Z=p["bounds"];g=r["ground_y"];inside=rect([x+1,X-1,z+1,Z-1]);doors={tuple(q) for q in p.get("gate_or_door",[])}
  assert doors,(p["name"],"missing entrance coordinates")
  dest=(r["ground_stair"][0],r["ground_stair"][2])
  def valid(q):
   if q not in inside and q not in doors:return False
   b=patch.get((q[0],g,q[1]),"ground_slab")
   return b!="air" and ("stairs[" not in b or q==dest)
  frontier=collections.deque(sorted(doors));prev={q:None for q in doors}
  while frontier and dest not in prev:
   q=frontier.popleft()
   for dx,dz in DIRS:
    n=q[0]+dx,q[1]+dz
    if n not in prev and valid(n):prev[n]=q;frontier.append(n)
  assert dest in prev,(p["name"],"door to stair landing disconnected")
  route=[];q=dest
  while q is not None:route.append(q);q=prev[q]
  route.reverse()
  clear=set(route)
  for a,c in route:
   clear|={(a+dx,c+dz) for dx,dz in DIRS if valid((a+dx,c+dz))}
  clear_height=p.get("clear_floor_height",3);assert 2<=clear_height<=4
  approach.append({"building":p["name"],"door":list(route[0]),"landing":[*dest],"feet_y":g+1,"path":[[a,g+1,c] for a,c in route],"clearance_columns":[[a,g+1,c,g+min(3,clear_height)] for a,c in sorted(clear)],"state":"planned reserve, surface interior must honor"})
 # Reserve actual typed chest coords by material overlay, assert no overlap.
 for b in BE:
  p=(b["x"],b["y"],b["z"])
  assert blocks.get(p)=="air",(b["location"],"loot conflict",p,blocks.get(p))
  blocks[p]=b["block_state"].removeprefix("minecraft:")
 # Exact walking graph all planned support heights, 2-block headroom, stair
 # direction. Surface Y>72 uses dry-run air above ground interior footprint.
 def at(p):
  if p[1]>=grade(p[0],p[2])+1:return "air"
  return blocks.get(p,"stone")
 physical={p for p in W if all(at((p[0],p[1]+i,p[2]))=="air" for i in (0,1)) and at((p[0],p[1]-1,p[2]))!="air"}
 # Surface stair landings belong to surface structure; where floor not cut,
 # assume its explicitly planned Y72 ground slab rather than inventing edits.
 def reach(source):
  assert source in physical,(source,"entry obstructed")
  seen={source};q=collections.deque([source])
  while q:
   x,y,z=q.popleft()
   for dx,dz in DIRS:
    for dy in (0,-1,1):
     v=(x+dx,y+dy,z+dz)
     if v in seen or v not in physical:continue
     if dy:
      high=v if dy>0 else (x,y,z);low=(x,y,z) if dy>0 else v
      facing=FACING[(high[0]-low[0],high[2]-low[2])];tread=at((high[0],high[1]-1,high[2]))
      if not ("stairs" in tread and f"facing={facing}," in tread and at((low[0],low[1]+2,low[2]))=="air"):continue
     seen.add(v);q.append(v)
  return seen
 for name,start,end,cp,by in private:
  source=tuple(start);visited=reach(source)
  assert tuple(end) in visited,(name,"basement disconnected",start,end)
  assert any((cp[0]+dx,by,cp[1]+dz) in visited for dx,dz in DIRS),(name,"chest inaccessible")
 source=tuple(entries["Welcome room"]["surface"]);visited=reach(source)
 assert all(tuple(e["public"]) in visited for e in entries.values()),("public disconnect",[n for n,e in entries.items() if tuple(e["public"]) not in visited])
 assert all(p in visited for p in centers),("deep disconnected",[p for p in centers if p not in visited])
 assert tuple(entries["Welcome room"]["spawn"]) in visited,"spawn position blocked"
 for b in BE:
  if b["location"] in {n for n,*_ in private}:continue
  assert any((b["x"]+dx,b["y"],b["z"]+dz) in visited for dx,dz in DIRS),(b["location"],"public loot chest unreachable")
 assert all(xmin<=x<=xmax and zmin<=z<=zmax and YMIN<=y<=grade(x,z) for x,y,z in blocks),("world extent",min(p[1] for p in blocks))
 if grade_field:
  missing={(x,z) for x,y,z in blocks if (x,z) not in grade_field}
  if missing:
   raise ValueError(("belowground footprint outside authoritative grade mask",len(missing),sorted(missing)[:10]))

 actual_min_y=min(y for x,y,z in blocks)
 assert actual_min_y>-60
 meta={"schema_version":1,"stair_overrides":stair_overrides,"actual_min_planned_y":actual_min_y,"city_column_protection":{"horizontal_bounds":layout["bounds"],"from_y":-64,"cap_y":max(ground.values(),default=GRADE),"policy":"whole city vertical protection; bedrock Y-64..-60 reserved; no regeneration inside sealed city envelope","status":"planned, runtime protection adapter pending"},"entrance_clearance":{"private_stairs_width":2,"public_stairs_width":3,"minimum_headroom":3,"ventilation":"open public stair/corridor volumes provide connected passages to surface; no sealed public room"} ,"engine":"WWL Generation Engine","module":"firstlight.fresh-underground","seed":seed,"source_bounds":layout["bounds"],"foundation_count":len(basements),"building_foundations":basements,"surface_access_routes":approach,"surface_access_apertures":[[*p,b] for p,b in sorted(patch.items())],"public_entrances":entries,"spawn_room":{"bounds":spawnb,"feet_y":sg,"spawn":entries["Welcome room"]["spawn"]},"volume_bounds":[xmin,xmax,YMIN,max(ground.values(),default=GRADE),zmin,zmax],"bedrock_reserved_through":-60,"room_records":rooms,"stairs":stair_profiles,"block_entities":BE,"public_reached_positions":len(visited),"deep_connected_rooms":len(centers),"planned_blocks":len(blocks),"all_planned_chest_aisles_checked":True,"spawn_position_reachable":True,"ground_pad_range":[min(ground.values()),max(ground.values())],"surface_overlay_status":"requires coordinated ground-floor compiler reservation","status":"dry-run planned geometry; no live world writes"}
 return meta,blocks
def emit(layout_path,out,grade_path=None,overrides_path=None):
 layout=json.loads(layout_path.read_text())
 grade_field=load_grade(grade_path) if grade_path else None
 meta,blocks=build(layout,grade_field,json.loads(overrides_path.read_text()) if overrides_path else None);out.mkdir(parents=True,exist_ok=True)
 meta["surface_layout_sha256"]=digest(layout_path);meta["grade_field_sha256"]=digest(grade_path) if grade_path else None
 # Compact layered map of geometric room reservations and stairs.
 svg=['<svg xmlns="http://www.w3.org/2000/svg" width="1180" height="980" viewBox="0 0 1180 980">','<rect width="1180" height="980" fill="#131b29"/>','<text x="20" y="30" font-size="25" fill="white">FIRSTLIGHT · Full underground plan</text>']
 levels=[67,61,49,*DEEPS];colors={67:"#d4a25f",61:"#dda74d",49:"#96bbbe",27:"#b18d6b",0:"#9a806c",-27:"#858297",-54:"#796782"}
 x0,X,z0,Z=layout["bounds"]
 for i,y in enumerate(levels):
  bx=20+(i%4)*285;by=70+(i//4)*440;scale=.52
  label=(f"Cellars — pad minus 5 ({meta['ground_pad_range'][0]-5}..{meta['ground_pad_range'][1]-5})" if i==0 else ("Department store B2" if i==1 else f"Y {y:+d}"))
  svg.append(f'<text x="{bx}" y="{by-8}" fill="white" font-size="13">{label}</text><rect x="{bx}" y="{by}" width="260" height="260" stroke="#8396ad" fill="none"/>')
  if i==0:
   floor_points={tuple(p) for r in meta["room_records"] if r["name"].endswith(" basement") or r["kind"]=="spawn" for p in r["footprint"]}
  elif i==1:
   floor_points={tuple(p) for r in meta["room_records"] if r["name"].startswith("Department store B2") for p in r["footprint"]}
  else:floor_points={(x,z) for (x,yy,z),b in blocks.items() if yy==y-1 and b!="air"}
  pathdata=" ".join(f"M{bx+(x-x0)*scale:.2f},{by+(z-z0)*scale:.2f}h.53v.53h-.53z" for x,z in sorted(floor_points))
  svg.append(f'<path d="{pathdata}" fill="{colors[y]}"/>')
  for r in meta["room_records"]:
   if r["feet_y"]!=y:continue
   pts=r["footprint"];a=sum(v[0] for v in pts)/len(pts);c=sum(v[1] for v in pts)/len(pts)
   if r["kind"]!="private":svg.append(f'<circle cx="{bx+(a-x0)*scale:.2f}" cy="{by+(c-z0)*scale:.2f}" r="2" fill="white"/>')
 svg.append('<text x="20" y="955" font-size="15" fill="white">Private foundations & cellars · civic gallery · connected deep chamber floors · bedrock reserved</text></svg>')
 (out/"underground.svg").write_text("\n".join(svg))
 # Elevation section diagram clarifies pad-relative and fixed deep levels.
 sec=['<svg xmlns="http://www.w3.org/2000/svg" width="1000" height="800" viewBox="0 0 1000 800"><rect width="1000" height="800" fill="#131b29"/>','<text x="30" y="40" font-size="25" fill="white">FIRSTLIGHT · Vertical generation section</text>']
 ymap=lambda y:70+(82-y)*4.7
 for y,label in [(meta["ground_pad_range"][1],"Highest building pad"),(meta["ground_pad_range"][0],"Lowest building pad"),(49,"Connected civic galleries"),(27,"Upper crypts"),(0,"Middle crypts"),(-27,"Deep crypts"),(-54,"Lowest chamber feet"),(-60,"Reserved bedrock ceiling"),(-64,"World bottom")]:
  yy=ymap(y);sec.append(f'<line x1="45" x2="950" y1="{yy:.1f}" y2="{yy:.1f}" stroke="#b9c7d5" stroke-dasharray="5 5"/><text x="55" y="{yy-5:.1f}" fill="white" font-size="13">Y{y:+d} · {label}</text>')
 for i,r in enumerate(meta["building_foundations"]):
  gy=r["ground_y"];x=260+i*8;top=ymap(gy);bot=ymap(gy-6)
  sec.append(f'<rect x="{x}" y="{top:.1f}" width="5" height="{bot-top:.1f}" fill="#d4a25f"/>')
 for y in (49,27,0,-27,-54):
  yy=ymap(y);sec.append(f'<rect x="270" y="{yy-20:.1f}" width="680" height="20" fill="#716a50" opacity=".75"/>')
 sec.append(f'<rect x="45" y="{ymap(-60):.1f}" width="905" height="{ymap(-64)-ymap(-60):.1f}" fill="#665b76"/>')
 sec.append('<text x="30" y="785" fill="#e5e7eb" font-size="13">Private cellars follow each pad. Civic and crypt levels are connected by verified stair profiles. No world writes.</text></svg>')
 (out/"vertical-section.svg").write_text("\n".join(sec))
 # exact sparse row runs with deterministic gzip timestamp.
 rows=collections.defaultdict(dict)
 for (x,y,z),b in blocks.items():rows[y,z][x]=b
 with (out/"blocks.jsonl.gz").open("wb") as raw,gzip.GzipFile(fileobj=raw,mode="wb",mtime=0) as gz:
  for (y,z),r in sorted(rows.items()):
   xs=sorted(r);a=b=xs[0];state=r[a]
   for x in xs[1:]+[10**8]:
    if x!=b+1 or r.get(x)!=state:
     gz.write((json.dumps([a,b,y,z,"minecraft:"+state],separators=(",",":"))+"\n").encode())
     a=x;state=r.get(x)
    b=x
 # Native local-coordinate chunk operation stage, later than surface
 # terrain preparation and earlier than explicit access/BE finalization.
 chunks=collections.defaultdict(lambda:{"belowground_operations":[],"surface_aperture_operations":[],"block_entities":[]})
 aperture_positions={tuple(p[:3]) for p in meta["surface_access_apertures"]}
 for (y,z),r in sorted(rows.items()):
  bychunk=collections.defaultdict(dict)
  for x,state in r.items():
   stage="surface_aperture_operations" if (x,y,z) in aperture_positions else "belowground_operations"
   bychunk[x//16,stage][x%16]=state
  for (cx,stage),rr in sorted(bychunk.items()):
   xs=sorted(rr);a=b=xs[0];state=rr[a]
   for x in xs[1:]+[100]:
    if x!=b+1 or rr.get(x)!=state:
     chunks[f"{cx},{z//16}"][stage].append([a,y,z%16,b,y,z%16,"minecraft:"+state]);a=x;state=rr.get(x)
    b=x
 for e in meta["block_entities"]:
  q=dict(e);q["local_pos"]=[e["x"]%16,e["y"],e["z"]%16]
  chunks[f"{e['x']//16},{e['z']//16}"]["block_entities"].append(q)
 native={"schema_version":1,"module":"firstlight.terrain-underground","world_seed":meta["seed"],"city_layout_sha256":meta["surface_layout_sha256"],"grade_field_sha256":digest(grade_path) if grade_path else None,"bounds":layout["bounds"],"stage":"underground_after_preparation_before_aperture_and_BE_finalization","chunks":dict(chunks),"status":"dry-run typed record; adapter integration not deployed"}
 (out/"underground-operations.json").write_text(json.dumps(native,separators=(",",":"))+"\n")
 (out/"block-entities.json").write_text(json.dumps(meta["block_entities"],indent=2)+"\n")
 # Separate small runtime contract instead of forcing consumers to read room masks.
 keys=("building_foundations","surface_access_apertures","surface_access_routes","stair_overrides","public_entrances","spawn_room","volume_bounds","bedrock_reserved_through","surface_layout_sha256","grade_field_sha256","block_entities","city_column_protection","entrance_clearance")
 (out/"downward-reservations.json").write_text(json.dumps({k:meta[k] for k in keys},indent=2)+"\n")
 (out/"plan.json").write_text(json.dumps(meta,separators=(",",":"))+"\n")
 (out/"manifest.json").write_text(json.dumps({"schema_version":1,"engine":"WWL Generation Engine","module":"firstlight.fresh-underground","seed":meta["seed"],"surface_layout_sha256":meta["surface_layout_sha256"],"grade_field_sha256":meta["grade_field_sha256"],"state":"dry-run","artifacts":{n:digest(out/n) for n in ("plan.json","blocks.jsonl.gz","block-entities.json","downward-reservations.json","underground.svg","vertical-section.svg","underground-operations.json")}},indent=2)+"\n")
 print(json.dumps({k:meta[k] for k in ("foundation_count","public_reached_positions","deep_connected_rooms","planned_blocks")},indent=2),f"block_entities={len(meta['block_entities'])}")
def load_grade(path):
 d=json.loads(path.read_text())
 if isinstance(d,dict) and "columns" in d:d=d["columns"]
 if isinstance(d,list):return {(x,z):y for x,z,y in d}
 if isinstance(d,dict):return {tuple(map(int,k.split(","))):v for k,v in d.items()}
 raise ValueError("grade field requires [x,z,y] records or x,z->y mapping")

if __name__=="__main__":
 p=argparse.ArgumentParser();p.add_argument("--layout",type=Path,required=True);p.add_argument("--out",type=Path,required=True);p.add_argument("--grade-field",type=Path);p.add_argument("--stair-overrides",type=Path);a=p.parse_args();emit(a.layout,a.out,a.grade_field,a.stair_overrides)
