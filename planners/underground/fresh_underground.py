#!/usr/bin/env python3
"""WWL Firstlight fresh-city underground planner; standalone dry-run only.

Consumes exact organic surface footprint. Emits resolved block map (gzip JSONL,
typed block entities and coordinate reservations), not commands or live writes.
"""
import argparse,collections,gzip,hashlib,json,random,io
from pathlib import Path
from planner import DIRS,FACING

GRADE=72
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
def build(layout):
 seed=layout["stats"]["seed"];rng=random.Random(seed)
 xmin,xmax,zmin,zmax=layout["bounds"];assert (xmax-xmin+1,zmax-zmin+1)==(500,500)
 W={};S={};A=set();footings={};apertures=set();stair_profiles=[];rooms=[];entries={};BE=[];basements=[];private=[];public=[];required=[];patch={}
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
    if surface and yy>=GRADE-2:
     apertures.add((a,c))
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
  # Full outside perimeter and structural floor, reserving original footprint.
  for a,c in wall:
   for y in range(65,73):footings[a,y,c]="stone_bricks"
  for a,c in rect(p["bounds"]):footings[a,66,c]="stone_bricks";footings[a,65,c]="stone_bricks"
  if X-x>=Z-z:
   start=(x+2,73,z+2);direction=(1,0)
  else:start=(x+2,73,z+2);direction=(0,1)
  end,cut=ramp(start,6,direction,width=2,label=name+" ground to basement",surface=True)
  assert cut<=inside,(name,"stair outside footing")
  exclude=cut-{(end[0],end[2]),(end[0]+direction[1],end[2]+direction[0])}
  # Dedicated public stairs, on a separate lane from each private flight.
  if name in civic:
   ps=(x+3,67,z+7);pubend,pcut=ramp(ps,18,(1,0),width=3,label=name+" public gallery")
   assert pcut<=inside and not pcut&cut,(name,"interfering staircase")
   exclude|=pcut-{(ps[0]+j*0,ps[2]+j) for j in range(3)}
   entries[name]={"surface":list(start),"basement":list(end),"public":list(pubend)}
   public.append((pubend[0],pubend[2],name))
  cell=room(inside,BASEMENT_Y,name+" basement",kind="private" if name not in civic else "civic",exclusions=exclude)
  # Designated chest on an accessible clear perimeter aisle, not stair lanes.
  choices=sorted(cell-{(end[0],end[2])},key=lambda q:(-abs(q[0]-end[0])-abs(q[1]-end[2]),q))
  cp=next(q for q in choices if sum((q[0]+dx,q[1]+dz) in cell for dx,dz in DIRS)>=2)
  chest((cp[0],67,cp[1]),"house" if p["kind"]=="home" else ("library" if name=="Grand library" else ("forge" if name=="Public forge" else "general")),name)
  private.append((name,start,end,cp))
  basements.append({"building":name,"footprint":p["bounds"],"foundation_y":[65,72],"basement_feet_y":67,"ground_stair":list(start),"stairs_end":list(end),"private":name not in civic})
  if name=="Firstlight department store":
   # Independent B1/B2 staircase with 6 blocks rise; preserve exact south concourse anchor.
   s2=(x+6,67,z+2);e2,c2=ramp(s2,6,(0,1),width=2,label="Department store B1 to B2")
   assert c2<=inside and not c2&cut
   # B1 floor still exists except access hole; remove walk cells along descent.
   for a,c in c2-{(s2[0]+j,s2[2]+i) for j in range(2) for i in range(2)}:W.pop((a,67,c),None)
   for a,c in cut:pass
   for a,c in rect(p["bounds"]):
    footings[a,60,c]="stone_bricks"
   for a,c in wall:
    for yy in range(60,66):footings[a,yy,c]="stone_bricks"
   room(inside,61,"Department store B2 expedition supplies",kind="civic",exclusions=c2-{(e2[0],e2[2]),(e2[0]+1,e2[2])})
   store=p["catacomb_link"]["start"];assert store[1]==61
   assert store[2]==Z
   corridor((e2[0],e2[2]),(store[0],store[2]),61,"Store B2 link")
   se,sc=ramp(tuple(store),12,(0,1),width=3,label="Department store B2 to gallery")
   public.append((se[0],se[2],name));entries[name]={"surface":list(start),"B2":store,"public":list(se)}
 # Dedicated underground spawn room under square with clear surface stair footprint.
 px,PX,pz,PZ=layout["plaza_bounds"];amen=set()
 for a in layout["town_square"]["amenities"]:amen|=rect(a["bounds"])
 for a,c in layout["portal_anchors"]:amen|={(a+i,c+j) for i in range(-4,5) for j in range(-4,5)}
 roads={tuple(v) for k in ("primary_core","primary_edge","minor_core","minor_edge") for v in layout[k]}
 spawn_choice=None
 for zz in range(pz+2,PZ-7):
  for xx in range(px+3,PX-18):
   cells={(xx+i,zz+j) for i in range(8) for j in range(2)}
   if cells&(amen|roads):continue
   if xx+12>PX-1 or zz+8>PZ-1:continue
   spawn_choice=(xx,zz);break
  if spawn_choice:break
 assert spawn_choice,"no unobstructed square stair slot"
 sx,sz=spawn_choice;spawn_e,spawn_cut=ramp((sx,73,sz),6,(1,0),width=2,surface=True,label="Welcome room public stair")
 spawnb=[sx-1,sx+12,sz-1,sz+8]
 spawn_cells=room(rect(spawnb),67,"Welcome / respawn room",kind="spawn",exclusions=spawn_cut-{(spawn_e[0],spawn_e[2]),(spawn_e[0],spawn_e[2]+1)})
 # Next descent follows square's long direction; starts at lower spawn room interior.
 ss=(sx+4,67,sz+5);se,sc=ramp(ss,18,(1,0),width=3,label="Welcome room to civic gallery")
 for a,c in sc-{(ss[0]+i,ss[2]+j) for i in range(2) for j in range(3)}:W.pop((a,67,c),None)
 public.append((se[0],se[2],"Welcome room"));entries["Welcome room"]={"surface":[sx,73,sz],"spawn":[sx+9,67,sz+3],"public":list(se)}
 chest((sx+10,67,sz+2),"general","Welcome starter supplies")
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
  if p[1]>=72:
   if p[1]==72 and (p[0],p[2]) in apertures:patch[p]=blocks[p]
   del blocks[p]
 for p in patch:blocks[p]=patch[p]
 # Reserve actual typed chest coords by material overlay, assert no overlap.
 for b in BE:
  p=(b["x"],b["y"],b["z"])
  assert blocks.get(p)=="air",(b["location"],"loot conflict",p,blocks.get(p))
  blocks[p]=b["block_state"].removeprefix("minecraft:")
 # Exact walking graph all planned support heights, 2-block headroom, stair
 # direction. Surface Y>72 uses dry-run air above ground interior footprint.
 def at(p):
  if p[1]>=73:return "air"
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
 for name,start,end,cp in private:
  source=tuple(start);visited=reach(source)
  assert tuple(end) in visited,(name,"basement disconnected",start,end)
  assert any((cp[0]+dx,67,cp[1]+dz) in visited for dx,dz in DIRS),(name,"chest inaccessible")
 source=tuple(entries["Welcome room"]["surface"]);visited=reach(source)
 assert all(tuple(e["public"]) in visited for e in entries.values()),("public disconnect",[n for n,e in entries.items() if tuple(e["public"]) not in visited])
 assert all(p in visited for p in centers),("deep disconnected",[p for p in centers if p not in visited])
 assert tuple(entries["Welcome room"]["spawn"]) in visited,"spawn position blocked"
 for b in BE:
  if b["location"] in {n for n,*_ in private}:continue
  assert any((b["x"]+dx,b["y"],b["z"]+dz) in visited for dx,dz in DIRS),(b["location"],"public loot chest unreachable")
 assert all(xmin<=x<=xmax and zmin<=z<=zmax and YMIN<=y<=GRADE for x,y,z in blocks),("world extent",min(p[1] for p in blocks))
 actual_min_y=min(y for x,y,z in blocks)
 assert actual_min_y>-60
 meta={"schema_version":1,"actual_min_planned_y":actual_min_y,"city_column_protection":{"horizontal_bounds":layout["bounds"],"from_y":-64,"cap_y":GRADE,"policy":"whole city vertical protection; bedrock Y-64..-60 reserved; no regeneration inside sealed city envelope","status":"planned, runtime protection adapter pending"},"entrance_clearance":{"private_stairs_width":2,"public_stairs_width":3,"minimum_headroom":3,"ventilation":"open public stair/corridor volumes provide connected passages to surface; no sealed public room"} ,"engine":"WWL Generation Engine","module":"firstlight.fresh-underground","seed":seed,"source_bounds":layout["bounds"],"foundation_count":len(basements),"building_foundations":basements,"surface_access_apertures":[[*p,b] for p,b in sorted(patch.items())],"public_entrances":entries,"spawn_room":{"bounds":spawnb,"feet_y":67,"spawn":entries["Welcome room"]["spawn"]},"volume_bounds":[xmin,xmax,YMIN,GRADE,zmin,zmax],"bedrock_reserved_through":-60,"room_records":rooms,"stairs":stair_profiles,"block_entities":BE,"public_reached_positions":len(visited),"deep_connected_rooms":len(centers),"planned_blocks":len(blocks),"all_planned_chest_aisles_checked":True,"spawn_position_reachable":True,"surface_overlay_status":"requires coordinated ground-floor compiler reservation","status":"dry-run planned geometry; no live world writes"}
 return meta,blocks
def emit(layout_path,out):
 layout=json.loads(layout_path.read_text());meta,blocks=build(layout);out.mkdir(parents=True,exist_ok=True)
 meta["surface_layout_sha256"]=digest(layout_path)
 # Compact layered map of geometric room reservations and stairs.
 svg=['<svg xmlns="http://www.w3.org/2000/svg" width="1180" height="980" viewBox="0 0 1180 980">','<rect width="1180" height="980" fill="#131b29"/>','<text x="20" y="30" font-size="25" fill="white">FIRSTLIGHT · Full underground plan</text>']
 levels=[67,61,49,*DEEPS];colors={67:"#d4a25f",61:"#dda74d",49:"#96bbbe",27:"#b18d6b",0:"#9a806c",-27:"#858297",-54:"#796782"}
 x0,X,z0,Z=layout["bounds"]
 for i,y in enumerate(levels):
  bx=20+(i%4)*285;by=70+(i//4)*440;scale=.52
  svg.append(f'<text x="{bx}" y="{by-8}" fill="white" font-size="15">Y {y:+d}</text><rect x="{bx}" y="{by}" width="260" height="260" stroke="#8396ad" fill="none"/>')
  floor_points={(x,z) for (x,yy,z),b in blocks.items() if yy==y-1 and b!="air"}
  pathdata=" ".join(f"M{bx+(x-x0)*scale:.2f},{by+(z-z0)*scale:.2f}h.53v.53h-.53z" for x,z in sorted(floor_points))
  svg.append(f'<path d="{pathdata}" fill="{colors[y]}"/>')
  for r in meta["room_records"]:
   if r["feet_y"]!=y:continue
   pts=r["footprint"];a=sum(v[0] for v in pts)/len(pts);c=sum(v[1] for v in pts)/len(pts)
   if r["kind"]!="private":svg.append(f'<circle cx="{bx+(a-x0)*scale:.2f}" cy="{by+(c-z0)*scale:.2f}" r="2" fill="white"/>')
 svg.append('<text x="20" y="955" font-size="15" fill="white">Private foundations & cellars · civic gallery · connected deep chamber floors · bedrock reserved</text></svg>')
 (out/"underground.svg").write_text("\n".join(svg))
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
 (out/"block-entities.json").write_text(json.dumps(meta["block_entities"],indent=2)+"\n")
 # Separate small runtime contract instead of forcing consumers to read room masks.
 keys=("building_foundations","surface_access_apertures","public_entrances","spawn_room","volume_bounds","bedrock_reserved_through","surface_layout_sha256","block_entities","city_column_protection","entrance_clearance")
 (out/"downward-reservations.json").write_text(json.dumps({k:meta[k] for k in keys},indent=2)+"\n")
 (out/"plan.json").write_text(json.dumps(meta,separators=(",",":"))+"\n")
 (out/"manifest.json").write_text(json.dumps({"schema_version":1,"engine":"WWL Generation Engine","module":"firstlight.fresh-underground","seed":meta["seed"],"surface_layout_sha256":meta["surface_layout_sha256"],"state":"dry-run","artifacts":{n:digest(out/n) for n in ("plan.json","blocks.jsonl.gz","block-entities.json","downward-reservations.json","underground.svg")}},indent=2)+"\n")
 print(json.dumps({k:meta[k] for k in ("foundation_count","public_reached_positions","deep_connected_rooms","planned_blocks")},indent=2),f"block_entities={len(meta['block_entities'])}")
if __name__=="__main__":
 p=argparse.ArgumentParser();p.add_argument("--layout",type=Path,required=True);p.add_argument("--out",type=Path,required=True);a=p.parse_args();emit(a.layout,a.out)
