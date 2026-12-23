"""Paired inner/outer wall merlons share one tangent phase, with explicit access exclusions."""
import collections,json,sys
from pathlib import Path
from citygen import cells,span,adj
from audit04 import States
p=Path(sys.argv[1]);o=json.loads((p/'city-operations.json').read_text());d=json.loads((p/'city-layout.json').read_text());r=json.loads((p/'report.json').read_text());G={(x,z):y for x,z,y in json.loads((p/'grade-field.json').read_text())['columns']};S=States({tuple(map(int,k.split(','))):v for k,v in o['chunks'].items()})
wall=cells(d['wall']);deck=set().union(*(span(c,2) for c in wall));boundary={q for q in deck if any(t not in deck for t in adj(q))}
tower=set().union(*(span(tuple(q),4) for q in r['towers']))
landings=set()
for a in r['rampart_access']:
 x,z=a['landing'];dx,dz=a['ascent'];px,pz=-dz,dx
 landings.update((x+px*j,z+pz*j) for j in (0,1))
eligible=boundary-tower-landings
# Canonical paired tangent indices; for each straight shared centerline segment
# both ±2 normal edges get an identical phase from the SAME centerline coordinate.
pairs=[]
for x,z in sorted(wall):
 for dx,dz in ((1,0),(0,1)):
  if not all((x+dx*i,z+dz*i) in wall for i in (-1,1)):continue
  px,pz=-dz,dx;a=x+px*2,z+pz*2;b=x-px*2,z-pz*2
  if a in eligible and b in eligible:pairs.append((a,b,x if dx else z))
parents={q:q for q in eligible}
def find(q):
 while parents[q]!=q:parents[q]=parents[parents[q]];q=parents[q]
 return q
def union(a,b):
 a,b=find(a),find(b)
 if a!=b:parents[max(a,b)]=min(a,b)
for a,b,i in pairs:union(a,b)
phases=collections.defaultdict(list)
for a,b,i in pairs:phases[find(a)].append(i)
# Corners/cutoffs without a matched straight partner retain stable nearest
# centerline tangent/corner phase rather than independently modulo x+z.
def corner_phase(q):
 c=min((c for c in span(q,3) if c in wall),key=lambda c:(abs(c[0]-q[0])+abs(c[1]-q[1]),c))
 x,z=c;horizontal=(x-1,z) in wall and (x+1,z) in wall
 vertical=(x,z-1) in wall and (x,z+1) in wall
 if horizontal and not vertical:return x
 if vertical and not horizontal:return z
 return min(x,z)
desired={q:('minecraft:stone_bricks' if (min(phases[find(q)]) if phases[find(q)] else corner_phase(q))%3!=0 else 'minecraft:air') for q in eligible}
checks=0;diff=[];entries=[]
for a,b,i in pairs:
 checks+=1
 if desired[a]!=desired[b]:diff.append((a,b,i))
for (x,z),state in sorted(desired.items()):
 y=G[x,z]+8
 if S.base((x,y,z))!=state:entries.append({'position':[x,y,z],'block_state':state,'kind':'paired_wall_merlon','building':'City curtain wall','previous_state':S.get((x,y,z))})
# Tower parapet four opposite pairs and solid symmetrical corner merlons.
tower_checks=0
for tx,tz in r['towers']:
 y=G[tx,tz]+13
 for i in range(-4,5):
  for a,b in (((tx+i,tz-4),(tx+i,tz+4)),((tx-4,tz+i),(tx+4,tz+i))):
   state='minecraft:stone_bricks' if abs(i)==4 or i%3!=0 else 'minecraft:air'
   tower_checks+=1
   for q in (a,b):
    x,z=q;k=(x,y,z)
    if S.base(k)!=state and not any(e['position']==list(k) for e in entries):entries.append({'position':list(k),'block_state':state,'kind':'paired_tower_merlon','building':f'Guard tower {tx},{tz}','previous_state':S.get(k)})
assert not diff and all((e['position'][0],e['position'][2]) in G for e in entries)
assert all(tuple(e['position'][::2]) not in landings for e in entries if e['kind']=='paired_wall_merlon')
out={'schema_version':1,'source_city_operations_sha256':__import__('hashlib').sha256((p/'city-operations.json').read_bytes()).hexdigest(),'block_placements':entries,'validation':{'matched_straight_merlon_pairs':checks,'matched_tower_merlon_pairs':tower_checks,'changed_positions':len(entries),'explicit_ramp_landings_preserved':len(landings),'symmetry_mismatches':diff,'all_ops_inside_grade':True,'runtime_claim':False}}
print(json.dumps(out['validation'],indent=2));(p/'crenellation-overlay.json').write_text(json.dumps(out,separators=(',',':'),sort_keys=True))
