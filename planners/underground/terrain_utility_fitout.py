#!/usr/bin/env python3
"""Separate utility fixture dry-run overlay; no runtime application."""
import argparse,collections,json
from pathlib import Path
from terrain_underground import build,DIRS,digest,rect,load_grade
def plan(layout,grade_field=None,stair_overrides=None):
 meta,blocks=build(layout,grade_field,stair_overrides);original=blocks.copy();edits={};be=[];features=[]
 rooms={r["name"]:r for r in meta["room_records"]}
 def center(r):
  a=[p[0] for p in r["footprint"]];c=[p[1] for p in r["footprint"]]
  return (min(a)+max(a))//2,r["feet_y"],(min(c)+max(c))//2
 def put(p,b,expected=None):
  assert p not in edits,(p,"duplicate fixture")
  old=blocks.get(p)
  if expected is not None:assert old==expected,(p,"expected",expected,old)
  assert old is not None and "chest" not in old,(p,old)
  edits[p]=[old,b];blocks[p]=b
 def entity(p,b,id,nbt=None):
  put(p,b,"air");be.append({"id":"minecraft:"+id,"x":p[0],"y":p[1],"z":p[2],"block_state":"minecraft:"+b,"nbt":nbt or {},"status":"planned-empty"})
 for name in ("Artificial garden","Farm and food reserve","Public autosmelters","Prison guard hall"):
  r=rooms[name];x,y,z=center(r);start=len(edits)
  # All fitout offsets leave center cross aisle untouched; only side quadrants.
  if name=="Artificial garden":
   for a in range(x+4,x+8):
    for c in range(z-7,z-3):
     put((a,y-1,c),"grass_block[snowy=false]")
     put((a,y+7,c),"glowstone" if (a+c)%3==0 else "light_blue_stained_glass")
   for a,c in ((x+5,z-6),(x+7,z-4)):put((a,y,c),"flowering_azalea","air")
  elif name=="Farm and food reserve":
   for a in range(x-7,x-3):
    for c in range(z-7,z-3):
     if a==x-7:
      put((a,y-1,c),"water[level=0]")
      put((a,y,c),"stone_brick_slab[type=top,waterlogged=false]","air")
     else:
      put((a,y-1,c),"farmland[moisture=7]")
      put((a,y,c),"wheat[age=7]" if a%2 else "carrots[age=7]","air")
     if (a+c)%3==0:put((a,y+3,c),"glowstone","air")
  elif name=="Public autosmelters":
   for a in (x-7,x-4):
    c=z+5
    entity((a,y,c),"barrel[facing=up]","barrel",{"Items":[]})
    entity((a,y+1,c),"hopper[facing=down,enabled=true]","hopper",{"Items":[]})
    entity((a,y+2,c),"furnace[facing=north,lit=false]","furnace",{"Items":[]})
    entity((a,y+3,c),"hopper[facing=down,enabled=true]","hopper",{"Items":[]})
    entity((a,y+4,c),"barrel[facing=up]","barrel",{"Items":[]})
    entity((a+1,y+2,c),"hopper[facing=west,enabled=true]","hopper",{"Items":[]})
    entity((a+1,y+3,c),"barrel[facing=up]","barrel",{"Items":[]})
  elif name=="Prison guard hall":
   for a in range(x-8,x-3):
    for c in range(z+4,z+9):
     if a not in (x-8,x-4) and c not in (z+4,z+8):continue
     if (a,c)==(x-6,z+4):continue
     # Explicit connected block data: native staged writes need not
     # trigger neighbor physics to connect the bars.
     ring={(u,v) for u in range(x-8,x-3) for v in range(z+4,z+9) if u in (x-8,x-4) or v in (z+4,z+8)}
     bits=",".join(f"{n}={str((a+dx,c+dz) in ring).lower()}" for n,dx,dz in (("north",0,-1),("east",1,0),("south",0,1),("west",-1,0)))
     for h in range(3):put((a,y+h,c),"iron_bars["+bits+",waterlogged=false]","air")
   for h in (0,1):
    put((x-6,y+h,z+4),f"spruce_door[facing=north,half={'lower' if h==0 else 'upper'},hinge=left,open=true,powered=false]","air")
  features.append({"room":name,"planned_changes":len(edits)-start,"safe_layout":"side quadrant, three-block center aisle retained"})
 # Reconstruct entire block-space walk graph from actual generated support and
 # clear cells, not labels. Surface ground air assumed only at planned apertures.
 pads={c:r["ground_y"] for r in meta["building_foundations"] for c in rect(r["footprint"])}
 square_g=meta["public_entrances"]["Welcome room"]["surface"][1]-1
 for c in rect(layout["plaza_bounds"]):pads.setdefault(c,square_g)
 def grade(x,z):return pads.get((x,z),(grade_field or {}).get((x,z),72))
 def at(p):return "air" if p[1]>=grade(p[0],p[2])+1 else blocks.get(p,"stone")
 P={(x,y,z) for x,y,z in blocks if at((x,y,z))=="air" and at((x,y+1,z))=="air" and at((x,y-1,z))!="air"}
 for r in meta["stairs"]:
  for x,y,z in r["rows"]:
   if y==grade(x,z)+1:P.add((x,y,z))
 from planner import FACING
 start=tuple(meta["public_entrances"]["Welcome room"]["surface"]);P.add(start)
 vis={start};q=collections.deque([start])
 while q:
  x,y,z=q.popleft()
  for dx,dz in DIRS:
   for dy in (0,-1,1):
    n=x+dx,y+dy,z+dz
    if n in vis or n not in P:continue
    if dy:
     hi=n if dy>0 else (x,y,z);lo=(x,y,z) if dy>0 else n
     b=at((hi[0],hi[1]-1,hi[2]));f=FACING[(hi[0]-lo[0],hi[2]-lo[2])]
     if "stairs" not in b or f"facing={f}," not in b or at((lo[0],lo[1]+2,lo[2]))!="air":continue
    vis.add(n);q.append(n)
 assert all(tuple(e["public"]) in vis for e in meta["public_entrances"].values())
 assert tuple(meta["spawn_room"]["spawn"]) in vis
 public_names={r["name"] for r in meta["room_records"] if r["kind"] in ("public","crypt","spawn")}
 for b in meta["block_entities"]:
  if b["location"] not in public_names and b["location"]!="Welcome starter supplies":continue
  assert any((b["x"]+dx,b["y"],b["z"]+dz) in vis for dx,dz in DIRS),("public chest lost",b)
 for name in ("Artificial garden","Farm and food reserve","Public autosmelters","Prison guard hall"):
  assert center(rooms[name]) in vis,("utility inaccessible",name)
 return {"schema_version":1,"status":"dry-run separately guarded overlay, not included in core native export","features":features,"expected_state_edits":[[*p,*v] for p,v in sorted(edits.items())],"typed_block_entities":be,"public_graph_reached_positions":len(vis)}
if __name__=="__main__":
 p=argparse.ArgumentParser();p.add_argument("--layout",type=Path,required=True);p.add_argument("--out",type=Path,required=True);p.add_argument("--grade-field",type=Path);p.add_argument("--stair-overrides",type=Path);args=p.parse_args();layout=json.loads(args.layout.read_text());r=plan(layout,load_grade(args.grade_field) if args.grade_field else None,json.loads(args.stair_overrides.read_text()) if args.stair_overrides else None);r["surface_layout_sha256"]=digest(args.layout);# Explicit chunk-local operation tuples and typed entities for future adapter.
 chunks=collections.defaultdict(lambda:{"operations":[],"expected_old_states":[],"block_entities":[]})
 for x,y,z,old,new in r["expected_state_edits"]:
  q=chunks[f"{x//16},{z//16}"];q["operations"].append([x%16,y,z%16,x%16,y,z%16,"minecraft:"+new]);q["expected_old_states"].append([x%16,y,z%16,"minecraft:"+old])
 for b in r["typed_block_entities"]:
  e=dict(b);e["local_pos"]=[b["x"]%16,b["y"],b["z"]%16];chunks[f"{b['x']//16},{b['z']//16}"]["block_entities"].append(e)
 r["chunks"]=dict(chunks);r["grade_field_sha256"]=digest(args.grade_field) if args.grade_field else None
 args.out.write_text(json.dumps(r,indent=2)+"\n");print([(x["room"],x["planned_changes"]) for x in r["features"]],len(r["typed_block_entities"]),r["public_graph_reached_positions"])
