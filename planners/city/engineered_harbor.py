"""Force an irregular waterfront with coherent quay/bank grading; fail closed if donor survey insufficient."""
import argparse,collections,heapq,json,math,pathlib
from citygen import rect,cells,adj,rows,span
from worldgen import canonical,sha
ROOT=pathlib.Path(__file__).parent
WATER_Y=62;DECK_Y=63
CITY=[-362,137,-272,227];RESERVE=[-362,137,228,477]
ENVELOPE=[80,320,80,260]
CENTERS=[(150,170,12),(165,165,15),(189,151,18),(214,148,19),(240,153,16),(255,160,10)]
def raster_waterway():
 water=set()
 for (x,z,r),(X,Z,R) in zip(CENTERS,CENTERS[1:]):
  length=math.ceil(math.hypot(X-x,Z-z))
  for i in range(length+1):
   t=i/max(1,length);xx=x+(X-x)*t;zz=z+(Z-z)*t;rr=r+(R-r)*t
   for a in range(math.floor(xx-rr),math.ceil(xx+rr)+1):
    for b in range(math.floor(zz-rr),math.ceil(zz+rr)+1):
     # A smooth irregular shore, not an excavated square.
     if math.hypot(a-xx,b-zz)<=rr and a>=138:water.add((a,b))
 return water
def read_profile(p):
 d=json.loads(p.read_bytes());assert d['world_seed']==8397010567049089709
 result={}
 for key,v in d['chunks'].items():
  cx,cz=map(int,key.split(','))
  for q in v['columns']:
   # Exact donor column schema: local_x,z,ground_y,state,highest,water...
   x,z,y=q[:3];result[cx*16+x,cz*16+z]=y
 return d,result
def dijkstra(domain,seeds):
 dist={p:0. for p in seeds};todo=[(0.,p) for p in sorted(seeds)];heapq.heapify(todo)
 while todo:
  h,p=heapq.heappop(todo)
  if h!=dist[p]:continue
  x,z=p
  for dx,dz in ((1,0),(-1,0),(0,1),(0,-1),(1,1),(1,-1),(-1,1),(-1,-1)):
   q=x+dx,z+dz
   if q not in domain:continue
   v=h+(math.sqrt(2) if dx and dz else 1)
   if v<dist.get(q,float('inf')):dist[q]=v;heapq.heappush(todo,(v,q))
 return dist
def walk(a,b):
 x,z=a;X,Z=b;out=[a]
 while (x,z)!=(X,Z):
  if abs(X-x)>=abs(Z-z) and x!=X:x+=1 if X>x else -1
  elif z!=Z:z+=1 if Z>z else -1
  else:x+=1 if X>x else -1
  out.append((x,z))
 return out
def design(source,profile):
 layout=json.loads((source/'city-layout.json').read_text());grade=json.loads((source/'grade-field.json').read_text())
 existing={(x,z):h for x,z,h in grade['columns']}
 occupied=set().union(*(cells(p['cells']) if 'cells' in p else rect(p['bounds']) for p in layout['plots']))
 roads={tuple(q) for k in ('primary_core','primary_edge','minor_core','minor_edge') for q in layout[k]}
 wall=set().union(*(span(tuple(q),3) for q in layout['wall']))
 domain=rect(ENVELOPE)-rect(RESERVE);water=raster_waterway()&domain
 assert not water&rect(CITY) and not water&rect(RESERVE)
 # Dock entry from dry historic warehouse road to actual engineered quay.
 # Controls move north around the fish-market footprint.
 controls=[(90,204),(98,202),(128,200),(130,178),(137,170)]
 path=[]
 for a,b in zip(controls,controls[1:]):path.extend(walk(a,b)[:-1])
 path.append(controls[-1]);approach={(x+dx,z+dz) for x,z in path for dx in (-1,0,1,2) for dz in (-1,0,1,2)}
 conflicts=approach&(occupied|wall)
 # Water region continuous and shaped; prove no accidental tiny pools.
 seen={next(iter(water))};todo=list(seen)
 while todo:
  for q in adj(todo.pop()):
   if q in water and q not in seen:seen.add(q);todo.append(q)
 assert seen==water
 dist=dijkstra(domain,water)
 meta,donor=read_profile(profile);missing=domain-donor.keys()
 # Bank rises gradually 1 block per horizontal block at steepest; city-side
 # upper land ties to existing grade, outer ring to exact native donor.
 # Water bed varies gradually 2–6 blocks below water surface.
 bed_dist=dijkstra(water,{p for p in water if any(q not in water for q in adj(p))})
 bed={p:WATER_Y-min(6,2+int(bed_dist[p]//4)) for p in water}
 boundary={p for p in domain if any(q not in domain for q in adj(p))}
 fixed={p:donor[p] for p in boundary if p in donor}
 # Exact city buildings and unaffected streets are fixed; the harbor approach
 # alone will be jointly solved by the next city plan, not silently overwritten.
 fixed.update({p:existing[p] for p in occupied|wall|roads if p in existing and p in domain and p not in approach})
 lower={};todo=[]
 for p,h in fixed.items():lower[p]=h;heapq.heappush(todo,(-h,p))
 while todo:
  nh,p=heapq.heappop(todo);h=-nh
  if lower[p]!=h:continue
  for q in adj(p):
   if q in domain and h-1>lower.get(q,-1000):lower[q]=h-1;heapq.heappush(todo,(-(h-1),q))
 impossible=[(p,lower[p],WATER_Y) for p in water if lower.get(p,-1000)>WATER_Y]
 # Provisional design elevations for represented area; missing donor columns
 # are never invented for an executable freeze.
 grades={}
 if not missing and not impossible and not conflicts:
  for p in domain:
   if p in water:grades[p]=WATER_Y;continue
   if p in fixed:grades[p]=fixed[p];continue
   grades[p]=max(lower.get(p,62),min(donor[p],WATER_Y+int(dist[p])))
 # A T-pier at grade63 over engineered water, actual support to designed bed.
 pier=rect([136,169,168,171])|rect([166,171,160,180])
 # Keep pier land endpoint dry until over water; exact grade/bed ties await solver.
 dock_supports=[{'position':[x,bed.get((x,z),WATER_Y-3),z],'top_y':DECK_Y} for x in range(144,170,5) for z in (168,171) if (x,z) in water]
 return {'schema_version':1,'world_seed':meta['world_seed'],'city_bounds':CITY,'natural_reserve_bounds':RESERVE,'shoreline_generation_bounds':ENVELOPE,'water_y':WATER_Y,'pier_deck_y':DECK_Y,'water_cells':sorted(water),'bed_columns':[[x,z,h] for (x,z),h in sorted(bed.items())],
  'approach_centerline':path,'approach_mask':sorted(approach),'pier_cells':sorted(pier),'planned_pilings':dock_supports,'grading_rule':'global max 1 block rise per horizontal step; match native outer edge; reserve excluded; no square excavation','donor_profile_sha256':sha(profile.read_bytes()),'donor_scope':meta['coverage_scope'],'missing_donor_columns':len(missing),'fixed_constraint_conflicts':len(impossible),'approach_footprint_conflicts':sorted(conflicts),'water_connected':True,'grade_columns':[[x,z,h] for (x,z),h in sorted(grades.items())],'runtime_ready':bool(grades),'blocker':'requires complete donor profile and joint final city-bank constraint validation' if not grades else 'none'}
def preview(d,out):
 x,X,z,Z=d['shoreline_generation_bounds']
 with out.open('w') as f:
  f.write(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{x-10} {z-15} {X-x+20} {Z-z+30}"><rect x="{x-10}" y="{z-15}" width="{X-x+20}" height="{Z-z+30}" fill="#f4f0df"/><rect x="{x}" y="{z}" width="{X-x+1}" height="{Z-z+1}" fill="#b2c29b"/><path d="M138,{z}V{Z}" stroke="#887d64" stroke-dasharray="3 2"/><text x="{x}" y="{z-5}" font-size="7" fill="#344">Engineered shoreline design (not deployment)</text>')
  for a,b,zz in rows(cells(d['water_cells'])):f.write(f'<path d="M{a},{zz+.5}h{b-a+1}" stroke="#5799b9" stroke-width="1"/>')
  for a,b,zz in rows(cells(d['approach_mask'])):f.write(f'<path d="M{a},{zz+.5}h{b-a+1}" stroke="#d0b08c" stroke-width="1"/>')
  for a,b,zz in rows(cells(d['pier_cells'])):f.write(f'<path d="M{a},{zz+.5}h{b-a+1}" stroke="#95673f" stroke-width="1"/>')
  f.write(f'<text x="{x}" y="{Z+10}" font-size="6" fill="#344">Water Y62 / pier Y63 / gradual global bank / outer native donor pinned</text></svg>')
if __name__=='__main__':
 p=argparse.ArgumentParser();p.add_argument('--source',type=pathlib.Path,required=True);p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
 d=design(a.source,a.profile);a.out.mkdir(exist_ok=False);(a.out/'harbor-plan.json').write_bytes(canonical(d));preview(d,a.out/'harbor-plan.svg')
 print(json.dumps({k:d[k] for k in ('missing_donor_columns','fixed_constraint_conflicts','approach_footprint_conflicts','water_connected','runtime_ready','blocker')},indent=2))
