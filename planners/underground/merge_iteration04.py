#!/usr/bin/env python3
"""Assemble immutable integrated fresh-test plan only after exact dry-run audit.

Never contacts Minecraft. Village entity/POI records remain plan-only.
Runtime must support explicit inventory IDs and approved fresh palette first.
"""
import argparse,collections,hashlib,json,shutil
from pathlib import Path
from terrain_underground import load_grade,digest
from audit_combined_vertical import iter_op,base
TYPED={"minecraft:chest","minecraft:barrel","minecraft:hopper","minecraft:furnace","minecraft:smoker","minecraft:blast_furnace","minecraft:lectern"}
def read(p):return json.loads(p.read_text())
def canonical(x):return (json.dumps(x,sort_keys=True,separators=(",",":"))+"\n").encode()
def sha(x):return hashlib.sha256(x).hexdigest()
def add_local(d,p,state,stage):
 x,y,z=p;k=f"{x//16},{z//16}";chunk=d["chunks"][k]
 chunk.setdefault(stage,[]).append([x%16,y,z%16,x%16,y,z%16,state])
def final_state(c,lx,y,lz):
 for stage in ("surface_aperture_operations","belowground_operations","operations"):
  for a,b,z,A,B,Z,s in reversed(c.get(stage,[])):
   if a<=lx<=A and b<=y<=B and z<=lz<=Z:return s
def canonical_be(q,state):
 p=q.get("position")
 if p is None:p=[q["x"],q["y"],q["z"]]
 x,y,z=p;typ=q.get("type",q.get("id"));assert typ in TYPED
 assert base(state)==typ
 if typ=="minecraft:chest":
  n=q.get("nbt") or {"LootTable":q["loot_table"],"LootTableSeed":q["loot_seed"]}
  assert set(n)=={"LootTable","LootTableSeed"} and n["LootTable"].startswith("minecraft:") and -(2**63)<=n["LootTableSeed"]<2**63
 elif typ=="minecraft:lectern":n={"Page":0}
 else:n={"Items":[]}
 return {"id":typ,"x":x,"y":y,"z":z,"local_pos":[x%16,y,z%16],"block_state":state,"nbt":n,"status":"planned" if typ=="minecraft:chest" else "planned-empty"}
def merge(surface_dir,under_dir,village_path,audit_path,out,tower_path=None,crenel_path=None):
 layout_path=surface_dir/"city-layout.json";grade_path=surface_dir/"grade-field.json";G=load_grade(grade_path)
 surface_path=surface_dir/"city-operations.json";under_path=under_dir/"underground-operations.json";utility_path=under_dir/"utility-fitout.json"
 audit=read(audit_path)
 assert audit["integrated_geometry_pass"],"refuse combined manifest: geometric proof failed"
 assert audit["surface_ops_sha256"]==digest(surface_path) and audit["underground_ops_sha256"]==digest(under_path) and audit["layout_sha256"]==digest(layout_path) and audit["grade_sha256"]==digest(grade_path)
 assert audit.get("village_planned") and audit.get("village_resident_local_access_pass")==58
 assert audit["village_plan_sha256"]==digest(village_path) and audit["utility_sha256"]==digest(utility_path) and audit["downward_plan_sha256"]==digest(under_dir/"plan.json")
 d=read(surface_path);u=read(under_path);v=read(village_path);f=read(utility_path)
 assert u["city_layout_sha256"]==digest(layout_path)==d["city_layout_sha256"]
 assert u["grade_field_sha256"]==digest(grade_path)==f["grade_field_sha256"]
 tower=read(tower_path) if tower_path else {"block_placements":[],"block_entities":[]}
 if tower_path:
  assert tower["source_city_operations_sha256"]==digest(surface_path) and not tower["validation"]["errors"] and tower["validation"]["no_parapet_intrusion"]
 crenel=read(crenel_path) if crenel_path else {"block_placements":[]}
 if crenel_path:
  cv=crenel["validation"];assert crenel["source_city_operations_sha256"]==digest(surface_path) and cv["all_ops_inside_grade"] and not cv["symmetry_mismatches"]
 seen={}
 for q in crenel["block_placements"]:
  x,y,z=q["position"];p=x,y,z;k=f"{x//16},{z//16}";gr=G[x,z];chunk=d["chunks"][k]
  assert y>gr and p not in seen
  previous=final_state(chunk,x%16,y,z%16) or "minecraft:air"
  assert previous==q["previous_state"],("crenel expected-state guard",p,previous,q["previous_state"])
  seen[p]=q["block_state"];add_local(d,p,q["block_state"],"operations")
 for p in v["block_placements"]+tower["block_placements"]:
  pos=tuple(p["position"]);state=p["block_state"];assert pos not in seen or seen[pos]==state
  if pos in seen:continue
  seen[pos]=state;assert (pos[0],pos[2]) in G and pos[1]>=G[pos[0],pos[2]]
  add_local(d,pos,state,"operations")
 records=[]
 for k,c in u["chunks"].items():
  chunk=d["chunks"][k]
  for stage in ("belowground_operations","surface_aperture_operations"):
   assert not chunk.get(stage),("previously merged stage",k,stage)
   chunk[stage]=c[stage]
  records.extend(c["block_entities"])
 # Guard exact utility old states against the already resolved merged map.
 for x,y,z,old,new in f["expected_state_edits"]:
  k=f"{x//16},{z//16}";chunk=d["chunks"][k]
  assert y<G[x,z] and final_state(chunk,x%16,y,z%16)=="minecraft:"+old,(x,y,z,"utility old state mismatch")
  add_local(d,(x,y,z),"minecraft:"+new,"belowground_operations")
 records.extend(f["typed_block_entities"]);records.extend(v["block_entities"]);records.extend(tower["block_entities"])
 typed={}
 # Original RC1 market stalls contain exactly two intentional empty
 # barrel fixtures each. They predate the village lifecycle record; type
 # only these explicit approved coordinates, never unknown tile states.
 layout=read(layout_path);market=[a for a in layout["town_square"]["amenities"] if a["kind"]=="market_stall04"]
 market_records=[]
 for k,c in d["chunks"].items():
  cx,cz=map(int,k.split(","));points=set()
  for a,y,b,A,Y,B,state in c.get("operations",[]):
   if state!="minecraft:barrel[facing=up,open=false]":continue
   for lx in range(a,A+1):
    for lz in range(b,B+1):
     for yy in range(y,Y+1):points.add((lx,yy,lz))
  for lx,y,lz in sorted(points):
   x,z=cx*16+lx,cz*16+lz
   matching=[m for m in market if m["bounds"][0]<=x<=m["bounds"][1] and m["bounds"][2]<=z<=m["bounds"][3]]
   if not matching:continue
   assert len(matching)==1 and y==G[x,z]+1
   if final_state(c,lx,y,lz)!="minecraft:barrel[facing=up,open=false]":continue
   market_records.append({"id":"minecraft:barrel","x":x,"y":y,"z":z,"source":"approved market04 stall "+matching[0]["name"]})
 assert len(market_records)==2*len(market)==12
 records.extend(market_records)
 for q in records:
  x,y,z=q["position"] if "position" in q else (q["x"],q["y"],q["z"])
  k=f"{x//16},{z//16}";chunk=d["chunks"][k];s=final_state(chunk,x%16,y,z%16);p=x,y,z
  assert p not in typed and s is not None
  e=canonical_be(q,s);typed[p]=e;chunk.setdefault("block_entities",[]).append(e)
 # Native parser's coverage/volume/typed final-state checks reproduced here.
 counts=collections.Counter();maxvol=0;materials=set();checked=0
 for k,c in d["chunks"].items():
  cx,cz=map(int,k.split(","));volume=0;typed_candidate=set()
  for stage in ("operations","belowground_operations","surface_aperture_operations"):
   for op in c.get(stage,[]):
    a,y,b,A,Y,B,s=op;assert 0<=a<=A<16 and 0<=b<=B<16 and -55<=y<=Y<=319
    volume+=(A-a+1)*(Y-y+1)*(B-b+1);counts[stage]+=1;materials.add(base(s))
    for x in range(a,A+1):
     for z in range(b,B+1):
      xx,zz=cx*16+x,cz*16+z;gr=G[xx,zz]
      if stage=="belowground_operations":assert Y<gr
      if stage=="surface_aperture_operations":assert y==Y==gr
      if base(s) in TYPED:
       for yy in range(y,Y+1):typed_candidate.add((x,yy,z))
   assert volume<=65536,(k,"chunk operation volume",volume)
  maxvol=max(maxvol,volume)
  for lx,y,lz in typed_candidate:
   s=final_state(c,lx,y,lz)
   if base(s) in TYPED:
    assert (cx*16+lx,y,cz*16+lz) in typed,("untyped final machine/inventory",k,lx,y,lz,s)
    checked+=1
 assert checked==len(typed)
 # Output manifest and content-address all exact component sources.
 manifest=read(surface_dir/"manifest.json")
 source_policy=manifest["rules"]["city"]["generation_policy"]
 assert source_policy in ("preview","fresh-test")
 # The original preview remains immutable. Produce only a separately
 # derived scratch fixture; runtime activation is not authorized here.
 manifest["rules"]["city"]["generation_policy"]="fresh-test"
 manifest["rules"]["city"]["source_generation_policy"]=source_policy
 manifest["rules"]["city"]["deployment_authorization"]="none; isolated scratch candidate only"
 manifest["rules"]["city"]["basements"]={"enabled":True,"min_y":-55}
 manifest["rules"]["city"]["village_lifecycle"]={"enabled":False,"planned":True,"reason":"entity and POI activation needs separate runtime acceptance"}
 resolved=read(surface_dir/"resolved-plan.json")
 resolved["integrated_downward"]={"surface_layout_sha256":digest(layout_path),"grade_field_sha256":digest(grade_path),"underground_operations_sha256":digest(under_path),"downward_reservations_sha256":digest(under_dir/"downward-reservations.json"),"utility_fitout_sha256":digest(utility_path),"typed_village_sha256":digest(village_path),"combined_geometry_audit_sha256":digest(audit_path),"tower_fitout_sha256":digest(tower_path) if tower_path else None,"crenellation_overlay_sha256":digest(crenel_path) if crenel_path else None,"min_y":-55,"status":"exact merged dry-run; loader metadata and fresh fixture runtime acceptance pending"}
 ob=canonical(d);rb=canonical(resolved);manifest["city_operations_sha256"]=sha(ob);manifest["resolved_plan_sha256"]=sha(rb)
 mb=canonical(manifest)
 out.mkdir(parents=True,exist_ok=False)
 for n,p in (("city-layout.json",layout_path),("grade-field.json",grade_path),("village-lifecycle-plan.json",village_path),("combined-geometry-audit.json",audit_path),("downward-reservations.json",under_dir/"downward-reservations.json"),("utility-fitout.json",utility_path)):
  shutil.copyfile(p,out/n)
 if tower_path:shutil.copyfile(tower_path,out/"tower-fitout.json")
 if crenel_path:shutil.copyfile(crenel_path,out/"crenellation-overlay.json")
 (out/"city-operations.json").write_bytes(ob);(out/"resolved-plan.json").write_bytes(rb);(out/"manifest.json").write_bytes(mb);(out/"manifest.sha256").write_text(sha(mb)+"\n")
 report={"status":"merged dry-run only; loader runtime fixture qualification required","manifest_sha256":sha(mb),"city_operations_sha256":sha(ob),"layout_sha256":digest(layout_path),"grade_field_sha256":digest(grade_path),"native_chunks":len(d["chunks"]),"ops_by_stage":dict(counts),"highest_chunk_operation_volume":maxvol,"typed_block_entities":len(typed),"typed_by_type":dict(collections.Counter(e["id"] for e in typed.values())),"villager_lifecycle_planned_only":len(v["villagers"]),"guard_tower_furnishings":len(tower["block_placements"]),"typed_market_barrels":len(market_records),"crenellation_changes":len(crenel["block_placements"]),"palette":sorted(materials),"no_world_edits":True}
 (out/"merge-audit.json").write_bytes(canonical(report));print(json.dumps({k:v for k,v in report.items() if k!="palette"},indent=2))
if __name__=="__main__":
 p=argparse.ArgumentParser()
 for a in ("surface-dir","under-dir","village","audit","out"):p.add_argument("--"+a,type=Path,required=True)
 p.add_argument("--tower",type=Path);p.add_argument("--crenellation",type=Path);a=p.parse_args();merge(a.surface_dir,a.under_dir,a.village,a.audit,a.out,a.tower,a.crenellation)
