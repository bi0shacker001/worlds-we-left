"""Exact guardroom full-volume audit; optional typed furnishings with real deck routes."""
import json,sys
from pathlib import Path
from citygen import rect,adj
from audit04 import States
p=Path(sys.argv[1]);o=json.loads((p/'city-operations.json').read_text());S=States({tuple(map(int,k.split(','))):v for k,v in o['chunks'].items()});r=json.loads((p/'report.json').read_text());G={(x,z):y for x,z,y in json.loads((p/'grade-field.json').read_text())['columns']}
blocks=[];bes=[];checked=0;errors=[]
for tx,tz in r['towers']:
 h=G[tx,tz];zone=rect([tx-3,tx+3,tz-3,tz+3]);outer=rect([tx-4,tx+4,tz-4,tz+4]);y=h+8
 for yy in range(y,y+4):
  for x,z in zone:
   state=S.base((x,yy,z));want='minecraft:ladder' if (x,z)==(tx+3,tz) else 'minecraft:lantern' if (x,z,yy)==(tx-2,tz-2,y) else 'minecraft:air'
   checked+=1
   if state!=want:errors.append([x,yy,z,state,want])
 occupied=set()
 def walk(q):
  x,z=q;return q not in occupied and S.base((x,y,z)) in ('minecraft:air','minecraft:ladder') and S.base((x,y+1,z)) in ('minecraft:air','minecraft:ladder') and S.base((x,y-1,z)) not in ('minecraft:air','minecraft:water')
 starts={q for q in outer if any(n not in outer for n in adj(q)) and walk(q)}
 def bfs():
  seen=set(starts);todo=list(seen)
  while todo:
   for q in adj(todo.pop()):
    if q in outer and q not in seen and walk(q):seen.add(q);todo.append(q)
  return seen
 candidates=sorted(zone,key=lambda q:(-(abs(q[0]-tx)+abs(q[1]-tz)),q))
 for role,state in [('guard_storage','minecraft:barrel[facing=up,open=false]'),('guard_seat','minecraft:spruce_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]')]:
  chosen=None
  for q in candidates:
   if not walk(q) or abs(q[0]-tx-3)+abs(q[1]-tz)<2 or any(q in adj(s) for s in starts):continue
   occupied.add(q);seen=bfs()
   if not all(any(n in seen for n in adj(k)) for k in occupied) or not any(n in seen for n in adj((tx+3,tz))):
    occupied.remove(q);continue
   chosen=q;break
  if chosen is None:errors.append(['no guard furniture',tx,tz,role]);continue
  x,z=chosen;blocks.append({'position':[x,y,z],'block_state':state,'kind':role,'building':f'Guard tower {tx},{tz}'})
  if role=='guard_storage':bes.append({'type':'minecraft:barrel','position':[x,y,z],'contents_policy':'empty/default native typed state'})
out={'schema_version':1,'source_city_operations_sha256':__import__('hashlib').sha256((p/'city-operations.json').read_bytes()).hexdigest(),'block_placements':blocks,'block_entities':bes,'validation':{'complete_upper_guardroom_voxel_checks':checked,'towers':len(r['towers']),'guardroom_furniture':len(blocks),'errors':errors,'no_parapet_intrusion':not errors,'runtime_claim':False}}
print(json.dumps(out['validation'],indent=2));assert not errors
(p/'tower-fitout.json').write_text(json.dumps(out,separators=(',',':'),sort_keys=True))
