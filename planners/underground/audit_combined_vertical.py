#!/usr/bin/env python3
"""Exact known-state surface+underground accessibility audit (no world access).

Replays ordered local block ops with adapter precedence, validates actual
door/landing and upper storey geometry, public entry/crypt/loot and utility
records. Physical checks are conservative block-graph approximations; server
collision, player traversal, POI and actual redstone behaviour still require
runtime fixture acceptance.
"""
import argparse,collections,json,math
from pathlib import Path
from terrain_underground import load_grade,digest,rect,DIRS,FACING

AIR={"minecraft:air","minecraft:cave_air","minecraft:void_air"}
DOOR={"oak","spruce","birch","jungle","acacia","dark_oak","mangrove","cherry","bamboo","crimson","warped"}
def base(b):return b.split("[")[0]
def clear(b):
 n=base(b).removeprefix("minecraft:")
 return base(b) in AIR or n.endswith("_door") and (n[:-5] in DOOR or "open=true" in b)
def supported(b):
 n=base(b).removeprefix("minecraft:")
 return not clear(b) and not (n in ("water","lava","ladder","torch","wall_torch","lantern","chain","wheat","carrots","potatoes","beetroots","hopper","chest","flowering_azalea","azalea","grass","short_grass","tall_grass","iron_bars") or n.endswith(("_fence","_fence_gate","_trapdoor","_carpet","_sign","_wall_sign","_pressure_plate","_button","_bed","_leaves","_sapling")))
def iter_op(cx,cz,o):
 a,y,b,A,Y,B,s=o
 for x in range(a,A+1):
  for z in range(b,B+1):
   for yy in range(y,Y+1):yield (cx*16+x,yy,cz*16+z),s
def fullread(path):return json.loads(path.read_text())
def audit(layout_path,grade_path,surface_path,under_path,down_plan_path,utility_path=None,village_path=None):
 layout=fullread(layout_path);G=load_grade(grade_path);surf=fullread(surface_path);under=fullread(under_path);plan=fullread(down_plan_path)
 assert digest(layout_path)==under["city_layout_sha256"]==plan["surface_layout_sha256"]
 assert digest(grade_path)==under["grade_field_sha256"]==plan["grade_field_sha256"]
 # Surface includes every building shell and both route landings, but no
 # unbounded world scan. Many surface primitives never intersect these columns.
 lowhigh={};building={r["name"]:r for r in layout["plots"] if r["kind"] in ("home","civic")}
 foundations={r["building"]:r for r in plan["building_foundations"]};roofs={r["building"]:r for r in layout.get("roof_assets",[])}
 def want(x,z,lo,hi):
  k=(x,z);old=lowhigh.get(k)
  lowhigh[k]=(min(lo,old[0]),max(hi,old[1])) if old else (lo,hi)
 for name,b in building.items():
  g=b["ground_y"];n=b.get("aboveground_storeys",b["storeys"]);stride=b.get("clear_floor_height",5)+1;assert 3<=stride<=6; x,X,z,Z=b["bounds"]
  # Interior floor, door, all actual storeys and outer door approach.
  roof=roofs.get(name);hi=max(g+stride*n+2,roof["roof_y"]+max(5,b.get("roof_max_rise",0))+3 if roof else g+stride*n+2)
  for a,c in rect([x-1,X+1,z-1,Z+1]):want(a,c,g-1,hi)
 for r in plan["surface_access_routes"]:
  for x,y,z,Y in r["clearance_columns"]:want(x,z,y-1,Y)
 for q in plan["surface_access_apertures"]:
  x,y,z=q[:3];want(x,z,y-2,y+4)
 u=plan["public_entrances"]["Welcome room"]["surface"]
 for x in range(u[0]-2,u[0]+12):
  for z in range(u[2]-2,u[2]+4):want(x,z,u[1]-2,u[1]+3)
 # Typed village placement overlay is checked after native geometry if supplied.
 village=fullread(village_path) if village_path else None
 if village:
  for q in village.get("block_placements",[]):
   pos=q.get("pos",q.get("position"))
   if pos is None and all(v in q for v in ("x","y","z")):pos=[q["x"],q["y"],q["z"]]
   if pos:want(pos[0],pos[2],pos[1]-1,pos[1]+3)
 # Capture exact last-write native surface states within bounded desired world columns.
 surface={}
 for key,c in surf["chunks"].items():
  cx,cz=map(int,key.split(","))
  for x,y,z,X,Y,Z,b in c.get("operations",[]):
   for a in range(x,X+1):
    for q in range(z,Z+1):
     xx,zz=cx*16+a,cz*16+q
     if (xx,zz) not in lowhigh:continue
     lo,hi=lowhigh[xx,zz]
     for yy in range(max(lo,y),min(hi,Y)+1):surface[xx,yy,zz]=b
 blocks=dict(surface);underground={};apertures={};bes=[]
 for key,c in under["chunks"].items():
  cx,cz=map(int,key.split(","))
  for op in c["belowground_operations"]:
   for p,b in iter_op(cx,cz,op):
    assert p[1]<G[p[0],p[2]] and p not in underground;underground[p]=b
  for op in c["surface_aperture_operations"]:
   for p,b in iter_op(cx,cz,op):
    assert p[1]==G[p[0],p[2]] and p not in apertures;apertures[p]=b
  bes.extend(c["block_entities"])
 blocks.update(underground);blocks.update(apertures)
 # All structure and utility typed BEs must have exact approved state.
 utility=fullread(utility_path) if utility_path else None
 if utility:
  assert utility["surface_layout_sha256"]==digest(layout_path) and utility["grade_field_sha256"]==digest(grade_path)
  for x,y,z,old,new in utility["expected_state_edits"]:
   assert blocks[x,y,z]=="minecraft:"+old,("utility guard mismatch",x,y,z)
   blocks[x,y,z]="minecraft:"+new
  bes.extend(utility["typed_block_entities"])
 def at(p):
  if p in blocks:return blocks[p]
  x,y,z=p
  if (x,z) not in G:return "minecraft:stone"
  # Only grade-column prep is inferred from the approved native generator.
  if y>=G[x,z]+1:return "minecraft:air"
  if y==G[x,z]:return "minecraft:grass_block"
  return "minecraft:stone"
 # Fold exact planned lifecycle furniture/BE records as a separate overlay
 # only if they are still empty approved air or their requested state already
 # appears in native exact operations. This is not entity runtime evidence.
 village_errors=[]
 if village:
  for q in village.get("block_placements",[]):
   pos=q.get("pos",q.get("position"))
   if pos is None and all(v in q for v in ("x","y","z")):pos=[q["x"],q["y"],q["z"]]
   s=q.get("state",q.get("block",q.get("block_state")))
   if pos is None or s is None:raise ValueError(("unknown village placement schema",q))
   p=tuple(pos);old=at(p)
   if old!=s and not clear(old):village_errors.append([*p,old,s])
   else:blocks[p]=s
  bes.extend(village.get("block_entities",[]))
 typed_errors=[]
 for e in bes:
  p=tuple(e["pos"]) if "pos" in e else tuple(e["position"]) if "position" in e else (e["x"],e["y"],e["z"])
  s=e.get("block_state",e.get("state"))
  if s is not None and at(p)!=s:typed_errors.append([*p,at(p),s])
  typ=e.get("type",e.get("id"))
  if s is None and typ and base(at(p))!=typ:typed_errors.append([*p,at(p),typ])
 # Candidate graph from all replayed underground air/clear states plus exact
 # surface building envelope; no arbitrary unplanned belowground terrain.
 P=set()
 for p,b in blocks.items():
  x,y,z=p
  if clear(b) and clear(at((x,y+1,z))) and supported(at((x,y-1,z))):P.add(p)
 # Explicit surface ground/approach where preparation yields known air and
 # support even if native operation doesn't spell out AIR.
 for (x,z),(lo,hi) in lowhigh.items():
  for y in range(lo+1,hi):
   if y<G.get((x,z),10**6)+1 and (x,y,z) not in blocks:continue
   p=x,y,z
   if clear(at(p)) and clear(at((x,y+1,z))) and supported(at((x,y-1,z))):P.add(p)
 def reach(start,allowed=None):
  if start not in P:return set()
  seen={start};todo=collections.deque([start])
  while todo:
   x,y,z=todo.popleft()
   for dx,dz in DIRS:
    for dy in (0,-1,1):
     n=x+dx,y+dy,z+dz
     if n in seen or n not in P or (allowed is not None and not allowed(n)):continue
     if dy:
      hi=n if dy>0 else (x,y,z);lo=(x,y,z) if dy>0 else n
      stair=at((hi[0],hi[1]-1,hi[2]));face=FACING[(hi[0]-lo[0],hi[2]-lo[2])]
      if "_stairs[" not in stair or f"facing={face}," not in stair or not clear(at((lo[0],lo[1]+2,lo[2]))):continue
     seen.add(n);todo.append(n)
  return seen
 # Exact individual building gate, landing and basement access; don't count
 # a roof or neighboring connected building as proof of private room access.
 private=[];upper=[];blocked=[];building_reach={};private_loot_errors=[];attic_results=[]
 routes={r["building"]:r for r in plan["surface_access_routes"]}
 for name,b in building.items():
  r=routes[name];f=foundations[name];g=r["feet_y"];door=tuple(r["path"][0]);start=tuple(f["ground_stair"]);end=tuple(f["stairs_end"]);dx,dz={"east":(1,0),"west":(-1,0),"north":(0,-1),"south":(0,1)}[b["entrance_side"]]
  outside=door[0]+dx,g,door[2]+dz
  x,X,z,Z=b["bounds"]
  n=b.get("aboveground_storeys",b["storeys"]);stride=b.get("clear_floor_height",5)+1
  roof=roofs.get(name);top=max(g+stride*n,roof["roof_y"]+3 if roof else g+stride*n)
  permitted=lambda p:x-1<=p[0]<=X+1 and z-1<=p[2]<=Z+1 and f["basement_feet_y"]-7<=p[1]<=top
  seen=reach(outside,permitted)
  # Door must be a genuine traversable threshold in replay; a caller may
  # approach the other half, so also test explicitly from each listed door.
  if door not in seen:
   for xx,zz in b["gate_or_door"]:
    start2=xx+dx,g,zz+dz;v=reach(start2,permitted)
    if door in v:seen|=v;break
  building_reach[name]=seen
  ownchests=[e for e in plan["block_entities"] if e["location"]==name]
  loot_ok=all(any((e["x"]+dx,e["y"],e["z"]+dz) in seen for dx,dz in DIRS) for e in ownchests)
  if not loot_ok:private_loot_errors.append(name)
  ok=door in seen and start in seen and end in seen and loot_ok
  private.append({"building":name,"outside":outside,"door":door,"landing":start,"basement":end,"pass":ok,"walk_positions":len(seen)})
  levels=[]
  for lev in range(n):
   fy=g+stride*lev
   count=sum(1 for a,yy,c in seen if yy==fy and x+1<=a<X and z+1<=c<Z)
   levels.append([fy,count])
  upok=all(count>=2 for fy,count in levels)
  upper.append({"building":name,"levels":levels,"pass":upok})
  if roof:
   lx,lo,lz,hi,facing=roof["ladder"];bx,blo,bz,bhi=roof["backing"];ay=roof["roof_y"]+1
   ladder_ok=all(base(at((lx,yy,lz)))=="minecraft:ladder" and f"facing={facing}," in at((lx,yy,lz)) for yy in range(lo,hi+1))
   backing_ok=all(supported(at((bx,yy,bz))) for yy in range(blo,bhi+1))
   entry=[(lx+dx,lo,lz+dz) for dx,dz in DIRS if (lx+dx,lo,lz+dz) in seen]
   exits=[(lx+dx,ay,lz+dz) for dx,dz in DIRS if (lx+dx,ay,lz+dz) in P]
   declared_attic={(a,ay,c) for a,c in roof["attic_walk_columns"]}
   # Hatch is a ladder node, not a supported horizontal walking tile.
   hatch=(lx,ay,lz);attic_walk=declared_attic-{hatch}
   if hatch in declared_attic:ladder_ok=ladder_ok and base(at(hatch))=="minecraft:ladder"
   av=set()
   for ee in exits:
    av|=reach(ee,lambda p:x<=p[0]<=X and z<=p[2]<=Z and ay<=p[1]<=roof["roof_y"]+3)
   okattic=ladder_ok and backing_ok and bool(entry) and bool(exits) and bool(attic_walk) and attic_walk<=av
   attic_results.append({"building":name,"ladder_exact":ladder_ok,"backing_exact":backing_ok,"upper_floor_approach":bool(entry),"attic_exit":bool(exits),"declared_walk_columns":len(attic_walk),"ladder_hatch_verified":hatch in declared_attic and ladder_ok,"reachable_walk_columns":len(attic_walk&av),"unreached_examples":[list(p) for p in sorted(attic_walk-av)[:6]],"pass":okattic})
  if not ok or not upok:
   blocked.append({"building":name,"door":door in seen,"landing":start in seen,"basement":end in seen,"upper_levels":levels,"path_blocked":[[p,at(tuple(p)),at((p[0],p[1]+1,p[2])),at((p[0],p[1]-1,p[2]))] for p in r["path"] if tuple(p) not in P][:6]})
 # Independent public graph begins at directly accessible plaza threshold.
 source=tuple(plan["public_entrances"]["Welcome room"]["surface"]);pub=reach(source)
 public_results={n:tuple(e["public"]) in pub for n,e in plan["public_entrances"].items()}
 exact_spawn=tuple(plan["spawn_room"]["spawn"]) in pub
 deep={}
 for rr in plan["room_records"]:
  if rr["kind"]!="crypt":continue
  y=rr["feet_y"];deep[rr["name"]]=sum((x,y,z) in pub for x,z in rr["footprint"])
 chest_errors=[]
 for e in plan["block_entities"]:
  p=(e["x"],e["y"],e["z"]);loc=e["location"]
  if loc in building:continue
  if not any((p[0]+dx,p[1],p[2]+dz) in pub for dx,dz in DIRS):chest_errors.append([loc,*p])
 clearance_conflicts=[]
 for r in plan["surface_access_routes"]:
  for x,y,z,Y in r["clearance_columns"]:
   for yy in range(y,Y+1):
    # Normal entrance doors are two blocks tall. The third block
    # lintel is intentional only above an actual designated door.
    if yy==r["feet_y"]+2 and ([x,z] in building[r["building"]]["gate_or_door"] or building[r["building"]].get("clear_floor_height",3)==2):continue
    if not clear(at((x,yy,z))):clearance_conflicts.append([r["building"],x,yy,z,at((x,yy,z))])
 descent_conflicts=[]
 for flight in plan["stairs"]:
  if "ground to basement" not in flight["name"] and flight["name"]!="Welcome room public stair":continue
  rows=flight["rows"];dx=rows[1][0]-rows[0][0];dz=rows[1][2]-rows[0][2]
  for i,(x,y,z) in enumerate(rows):
   for j in range(flight["width"]):
    a=x+dz*j;c=z+dx*j
    # Two clearance blocks are sufficient on a flat top landing;
    # reserve the third only for a lower tread transitioning upward.
    rises=any(0<=k<len(rows) and rows[k][1]>y for k in (i-1,i+1))
    for yy in ((y,y+1,y+2) if rises else (y,y+1)):
     if yy<=G[a,c]:continue
     if not clear(at((a,yy,c))):descent_conflicts.append([flight["name"],a,yy,c,at((a,yy,c))])
 report={"schema_version":1,"layout_sha256":digest(layout_path),"grade_sha256":digest(grade_path),"surface_ops_sha256":digest(surface_path),"underground_ops_sha256":digest(under_path),"downward_plan_sha256":digest(down_plan_path),"utility_sha256":digest(utility_path) if utility_path else None,"village_plan_sha256":digest(village_path) if village_path else None,"status":"known-state block/geometry replay only; runtime acceptance pending","private_basements":len(private),"private_basements_pass":sum(r["pass"] for r in private),"upper_storey_buildings_pass":sum(r["pass"] for r in upper),"upper_storey_buildings_total":len(upper),"attics_total":len(attic_results),"attics_pass":sum(r["pass"] for r in attic_results),"attic_failures":[r for r in attic_results if not r["pass"]],"failed_building_details":blocked,"public_entrances":public_results,"spawn_reachable":exact_spawn,"public_reached_positions":len(pub),"deep_rooms_total":len(deep),"deep_rooms_reached":sum(n>0 for n in deep.values()),"deep_room_walk_counts":deep,"public_loot_aisle_errors":chest_errors,"typed_block_entity_count":len(bes),"typed_state_errors":typed_errors,"surface_clearance_conflicts":len(clearance_conflicts),"surface_descent_headroom_conflicts":len(descent_conflicts),"surface_descent_headroom_examples":descent_conflicts[:50],"surface_clearance_examples":clearance_conflicts[:50],"village_block_conflicts":village_errors,"village_planned":bool(village)}
 if village:
  report["village_counts"]={"villagers":len(village.get("villagers",[])),"jobs":len(village.get("jobs",[])),"wells":len(village.get("wells",[])),"block_placements":len(village.get("block_placements",[])),"typed_BEs":len(village.get("block_entities",[]))}
  errors=[];people=[]
  jobs={tuple(j["position"]):j for j in village.get("jobs",[])}
  for v in village.get("villagers",[]):
   home=v["home_zone"];work=v["work_zone"];hs=building_reach.get(home,set());ws=building_reach.get(work,set())
   bed=tuple(v["bed_head"]);job=tuple(v["job_site"]);spawn=tuple(math.floor(a) for a in v["spawn_feet"])
   bed_ok="_bed[" in at(bed) and "part=head" in at(bed) and any((bed[0]+dx,bed[1],bed[2]+dz) in hs for dx,dz in DIRS)
   spawn_ok=spawn in hs
   j=jobs.get(job)
   job_ok=j is not None and at(job)==j["block_state"] and any((job[0]+dx,job[1],job[2]+dz) in ws for dx,dz in DIRS)
   people.append((bed_ok,spawn_ok,job_ok))
   if not all(people[-1]):errors.append([v.get("id"),home,work,bed_ok,spawn_ok,job_ok])
  well_errors=[]
  for v in village.get("wells",[]):
   p=tuple(v["source"])
   if base(at(p))!="minecraft:water":well_errors.append([v["name"],p,at(p)])
  report["village_resident_local_access_pass"]=sum(all(q) for q in people);report["village_resident_errors"]=errors;report["village_well_errors"]=well_errors
 else:errors=[];well_errors=[]
 report["private_loot_aisle_errors"]=private_loot_errors
 report["integrated_geometry_pass"]=len(private)==sum(r["pass"] for r in private) and all(public_results.values()) and exact_spawn and all(deep.values()) and not chest_errors and not typed_errors and not clearance_conflicts and not descent_conflicts and not village_errors and all(r["pass"] for r in upper) and not private_loot_errors and not errors and not well_errors and all(r["pass"] for r in attic_results)
 return report
if __name__=="__main__":
 p=argparse.ArgumentParser()
 for a in ("layout","grade-field","surface-ops","underground","downward-plan"):p.add_argument("--"+a,type=Path,required=True)
 p.add_argument("--utility",type=Path);p.add_argument("--village-plan",type=Path);a=p.parse_args()
 print(json.dumps(audit(a.layout,a.grade_field,a.surface_ops,a.underground,a.downward_plan,a.utility,a.village_plan),indent=2))
