#!/usr/bin/env python3
"""Read-only cross-stage audit: final belowground, exact grade and surface contract."""
import argparse,collections,json
from pathlib import Path
from terrain_underground import load_grade,digest
def audit(layout_path,grade_path,under_path,reservation_path,surface_path=None):
 layout=json.loads(layout_path.read_text());G=load_grade(grade_path)
 d=json.loads(under_path.read_text());r=json.loads(reservation_path.read_text())
 assert d["city_layout_sha256"]==digest(layout_path)==r["surface_layout_sha256"]
 assert d["grade_field_sha256"]==digest(grade_path)==r["grade_field_sha256"]
 roads={tuple(p) for k in ("primary_core","primary_edge","minor_core","minor_edge") for p in layout[k]}
 declared={tuple(v[:3]):v[3] for v in r["surface_access_apertures"]}
 found={};ops=0;count=0;states={};bes=[]
 for k,c in d["chunks"].items():
  cx,cz=map(int,k.split(","))
  for st in ("belowground_operations","surface_aperture_operations"):
   for x,y,z,X,Y,Z,b in c[st]:
    assert 0<=x<=X<16 and 0<=z<=Z<16 and -59<=y<=Y
    ops+=1
    for a in range(x,X+1):
     for q in range(z,Z+1):
      xx,zz=cx*16+a,cz*16+q;grade=G[xx,zz]
      for yy in range(y,Y+1):
       p=xx,yy,zz
       assert p not in states,("duplicate",p)
       states[p]=b
       if st=="belowground_operations":assert yy<grade,(p,grade,"belowground invalid")
       else:
        assert yy==grade and (xx,zz) not in roads,(p,grade,"aperture road/height")
        found[p]=b.removeprefix("minecraft:")
       count+=1
  for e in c["block_entities"]:
   p=e["x"],e["y"],e["z"];assert p in states and states[p]==e["block_state"]
   assert (p[0]//16,p[2]//16)==(cx,cz) and e["local_pos"]==[p[0]%16,p[1],p[2]%16]
   bes.append(p)
 assert found==declared
 assert len(set(bes))==len(bes)
 route_targets={tuple(p) for t in r["surface_access_routes"] for p in t["path"]}
 clearance={(x,y,z) for t in r["surface_access_routes"] for x,Y,z,Z in t["clearance_columns"] for y in range(Y,Z+1)}
 # Door-to-stair planned path positions must agree with the shared grade.
 assert all(y==G[x,z]+1 for x,y,z in route_targets)
 result={"source_layout_sha256":digest(layout_path),"shared_grade_sha256":digest(grade_path),"planned_blocks":count,"chunks":len(d["chunks"]),"operations":ops,"bedrock_edits":0,"apertures":len(found),"aperture_road_conflicts":0,"typed_entities":len(bes),"door_to_stair_routes":len(r["surface_access_routes"]),"reserved_surface_clearance_blocks":len(clearance),"status":"resolved contract verified; not applied"}
 if surface_path:
  surf=json.loads(surface_path.read_text());seen={}
  # Only evaluate final surface states on the tiny route and clearance set.
  bychunk=collections.defaultdict(set)
  for p in clearance:bychunk[p[0]//16,p[2]//16].add(p)
  for k,c in surf["chunks"].items():
   cx,cz=map(int,k.split(","));want=bychunk[cx,cz]
   for x,y,z,X,Y,Z,b in c["operations"]:
    if not want:continue
    for p in want:
     if cx*16+x<=p[0]<=cx*16+X and y<=p[1]<=Y and cz*16+z<=p[2]<=cz*16+Z:seen[p]=b
  doors={"minecraft:oak_door","minecraft:dark_oak_door","minecraft:spruce_door","minecraft:birch_door"}
  allowed={"minecraft:air","minecraft:cave_air"}|doors
  conflicts={p:b for p,b in seen.items() if b.split("[")[0] not in allowed}
  path_conflicts={p:b for p,b in conflicts.items() if p in route_targets or (p[0],p[1]-1,p[2]) in route_targets}
  result.update(surface_clearance_conflicts=len(conflicts),critical_route_conflicts=len(path_conflicts),critical_examples=[[*p,b] for p,b in sorted(path_conflicts.items())[:30]],surface_status="requires archetype/compiler clearance overlay" if conflicts else "no conflicting planned surface states found")
 return result
if __name__=="__main__":
 p=argparse.ArgumentParser();p.add_argument("--layout",type=Path,required=True);p.add_argument("--grade-field",type=Path,required=True);p.add_argument("--underground",type=Path,required=True);p.add_argument("--reservations",type=Path,required=True);p.add_argument("--surface-ops",type=Path);a=p.parse_args()
 print(json.dumps(audit(a.layout,a.grade_field,a.underground,a.reservations,a.surface_ops),indent=2))
