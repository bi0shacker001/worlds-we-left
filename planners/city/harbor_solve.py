"""Globally constrained engineered shoreline plan; no server/world writes."""
import argparse,collections,heapq,json,math,pathlib
from engineered_harbor import *
from cityops import split
from citygen import rows
from worldgen import canonical,sha,VERSION
def full_solve(source,profile):
 envelope_bounds=[80,320,40,300]
 layout=json.load(open(source/'city-layout.json'));gdata=json.load(open(source/'grade-field.json'))
 G={(x,z):y for x,z,y in gdata['columns']};m=json.load(open(source/'manifest.json'))
 meta,native=read_profile(profile);domain=rect(envelope_bounds)-rect(RESERVE)
 missing=domain-native.keys()
 if missing:raise ValueError(f'complete native profile required; {len(missing)} columns absent')
 water=raster_waterway()&domain;assert not water&rect(CITY) and not water&rect(RESERVE)
 occupancy=set().union(*(cells(p['cells']) if 'cells' in p else rect(p['bounds']) for p in layout['plots']))
 wall=set().union(*(span(tuple(q),3) for q in layout['wall']))
 road={tuple(q) for k in ('primary_core','primary_edge','minor_core','minor_edge') for q in layout[k]}
 # Set explicit full-width approach profile before solving shared bank elevations.
 controls=[(90,204),(94,204),(94,198),(170,198),(170,183)];path=[];turns=[]
 for a,b in zip(controls,controls[1:]):
  path+=walk(a,b)[:-1];turns.append(len(path))
 path.append(controls[-1]);start=G[path[0]];end=DECK_Y;drop=start-end
 if drop<0 or drop>len(path)//3:raise ValueError(('approach cannot reach dock grade',start,end))
 eligible=[i for i in range(4,len(path)-4) if path[i][0]>=103 and all(abs(i-t)>2 for t in turns)]
 step_indices=[]
 for i in range(drop):
  desired=round(eligible[0]+i*(eligible[-1]-eligible[0])/max(1,drop-1));choice=min((q for q in eligible if all(abs(q-v)>=3 for v in step_indices)),key=lambda q:(abs(q-desired),q));step_indices.append(choice)
 step_indices.sort();approach={};stair_specs=[];approach_core=set();approach_edge=set()
 for i,(x,z) in enumerate(path):
  a=path[max(0,i-1)];b=path[min(len(path)-1,i+1)];dx=b[0]-a[0];dz=b[1]-a[1];h=start-sum(t<=i for t in step_indices)
  cross=set();core=set()
  if dx:cross|={(x,z+j) for j in (-1,0,1,2)};core|={(x,z+j) for j in (0,1)}
  if dz:cross|={(x+j,z) for j in (-1,0,1,2)};core|={(x+j,z) for j in (0,1)}
  if dx and dz:cross|=rect([x-1,x+2,z-1,z+2]);core|=rect([x,x+1,z,z+1])
  for q in cross:
   if q in approach and approach[q]!=h:raise ValueError(('approach cross-section collision',q))
   approach[q]=h
  approach_core|=core;approach_edge|=cross-core
  if i in step_indices:
   a0=path[i-1];dx,dz=a0[0]-x,a0[1]-z;f={(1,0):'east',(-1,0):'west',(0,1):'south',(0,-1):'north'}[dx,dz]
   for xx,zz in sorted(cross):stair_specs.append([xx,h+1,zz,f])
 approach_edge-=approach_core
 if set(approach)&(occupancy|wall|water):raise ValueError('approach intersects existing footprint/wall or water')
 if any(q in G and G[q]!=h for q,h in approach.items()):raise ValueError('approach would alter existing shared city grade')
 pier=(rect([169,172,166,183])|rect([160,180,166,170]))
 # Preserve all existing 03 grade columns, not just structures, and exact
 # native outer edge. Newly designed road/bank only covers currently unplanned land.
 dist=dijkstra(domain,water);boundary={p for p in domain if any(q not in domain for q in adj(p))}
 city_rect=rect(CITY);fixed={p:native[p] for p in boundary if p not in city_rect};fixed.update({p:h for p,h in G.items() if p in domain});fixed.update({p:WATER_Y for p in water});fixed.update(approach)
 for p in pier-water:
  if p in fixed and fixed[p]!=DECK_Y:raise ValueError(('pier land grade conflict',p))
  fixed[p]=DECK_Y
 retaining_edges={frozenset((tuple(a),tuple(b))) for a,b in layout.get('wall_foundation_pairs',[])}
 def weight(p,q):
  if p in G and q in G and frozenset((p,q)) in retaining_edges:return max(1,abs(G[p]-G[q]))
  # Strictly smooth designed banks for 48+ blocks around water, permit
  # the *existing* local native slope in far outer transition ring.
  if min(dist[p],dist[q])<=48 or p in approach or q in approach:return 1
  return max(1,abs(native[p]-native[q]))
 def envelope(sign):
  v={p:sign*h for p,h in fixed.items()};todo=[(-h,p) for p,h in v.items()];heapq.heapify(todo)
  while todo:
   nh,p=heapq.heappop(todo);h=-nh
   if v[p]!=h:continue
   for q in adj(p):
    if q not in domain:continue
    t=h-weight(p,q)
    if t>v.get(q,-1000):v[q]=t;heapq.heappush(todo,(-t,q))
  return {p:sign*h for p,h in v.items()}
 lo=envelope(1);hi=envelope(-1)
 conflicts=[(p,lo[p],hi[p]) for p in sorted(domain) if lo.get(p,-999)>hi.get(p,999)]
 if conflicts:raise ValueError(('shoreline grade pins incompatible with slope constraints',len(conflicts),conflicts[:8]))
 grades={}
 for p in domain:
  if p in fixed:h=fixed[p]
  else:
   dd=dist[p]
   # Gentle bank slope where feasible, floodproof land immediately next to water.
   target=max(63,min(native[p],WATER_Y+int(dd*.82))) if dd<48 else native[p]
   # Smooth transition from engineered slope to native terrain over remaining envelope.
   h=max(lo.get(p,-999),min(hi.get(p,999),target))
  grades[p]=h
 todo=[(-h,p) for p,h in grades.items()];heapq.heapify(todo)
 while todo:
  nh,p=heapq.heappop(todo);h=-nh
  if grades[p]!=h:continue
  for q in adj(p):
   if q not in domain:continue
   v=h-weight(p,q)
   if grades[q]<v:
    if v>hi[q]:raise ValueError('projection exceeds fixed shore constraint')
    grades[q]=v;heapq.heappush(todo,(-v,q))
 bad=[(p,q,grades[p],grades[q]) for p in domain for q in adj(p) if q in domain and abs(grades[p]-grades[q])>weight(p,q)]
 if bad:raise ValueError(('shoreline slope violation',bad[:8]))
 assert all(grades[p]==h for p,h in fixed.items())
 # Bed rises to irregular edge; land remains above planned water within first
 # few columns, preventing unintended rectangular flood.
 beddist=dijkstra(water,{p for p in water if any(q not in water for q in adj(p))})
 bed={p:WATER_Y-min(6,2+int(beddist[p]//4)) for p in water}
 # Only actual changed native columns, the engineered water and approach/pier
 # are prepared. Existing unaffected city grade is not re-prepared.
 changed={p for p in domain if p not in G and grades[p]!=native[p]}
 prep=changed|water|set(approach)|pier
 assert not prep&rect(RESERVE)
 target={p:(bed[p] if p in water else grades[p]) for p in prep}
 # Generate whole global shoreline volume before chunk slicing.
 global_ops=[]
 def put(x,y,z,X,Y,Z,b):global_ops.append([x,y,z,X,Y,Z,'minecraft:'+b])
 for h in sorted(set(target.values())):
  mask={p for p,v in target.items() if v==h}
  for a,b,z in rows(mask):put(a,h-2,z,b,h-1,z,'dirt');put(a,h,z,b,h,z,'sand' if (a,z) in water else 'grass_block')
 # Explicit per-cell water fill from bed, no isolated raised artificial pool.
 for h in sorted(set(bed.values())):
  for a,b,z in rows({p for p,y in bed.items() if y==h}):
   put(a,h,z,b,h,z,'sand');put(a,h+1,z,b,WATER_Y,z,'water')
 # Dry banks near water: sand/gravel only where genuine planned shoreline.
 for p in sorted(prep-water-set(approach)-pier):
  if dist[p]<=3 and p not in occupancy:put(p[0],grades[p],p[1],p[0],grades[p],p[1],'gravel' if dist[p]>2 else 'sand')
 for p,h in sorted(approach.items()):put(p[0],h,p[1],p[0],h,p[1],'polished_andesite' if p in approach_core else 'stone_bricks')
 for x,y,z,f in stair_specs:put(x,y,z,x,y,z,f'stone_brick_stairs[facing={f},half=bottom,shape=straight,waterlogged=false]')
 for a,b,z in rows(pier):put(a,DECK_Y,z,b,DECK_Y,z,'spruce_planks')
 pilings=[]
 for x,z in sorted(pier&water):
  if (z%5==0 and x in (169,172)) or (x%5==0 and z in (166,170)):
   put(x,bed[x,z],z,x,DECK_Y,z,'stripped_oak_log[axis=y]');pilings.append([x,bed[x,z],z,DECK_Y])
 # Quay trim, selected piles visibly connect the deck to underwater bed.
 by=collections.defaultdict(lambda:{'grade_mask':[],'grade_columns':[],'operations':[]})
 for h in sorted(set(target.values())):
  for a,b,z in rows({p for p,y in target.items() if y==h}):
   for key,o in split((a,h,z,b,h,z,'minecraft:grass_block')):
    by[key]['grade_mask'].append([o[0],o[2],o[3],o[5]]);by[key]['grade_columns'].append([o[0],o[2],o[3],o[5],h])
 for op in global_ops:
  for key,o in split(op):by[key]['operations'].append(o)
 result={'schema_version':1,'world_seed':m['world_seed'],'source_city_layout_sha256':m['city_layout_sha256'],'source_city_ops_sha256':m['city_operations_sha256'],'donor_profile_sha256':sha(profile.read_bytes()),'shoreline_bounds':envelope_bounds,'city_bounds':CITY,'natural_reserve_bounds':RESERVE,'water_y':WATER_Y,'deck_y':DECK_Y,'water_cells':sorted(water),'bed_columns':[[x,z,h] for (x,z),h in sorted(bed.items())],'grade_columns':[[x,z,h] for (x,z),h in sorted(target.items())],'approach_centerline':path,'approach_grade_columns':[[x,z,h] for (x,z),h in sorted(approach.items())],'stairs':stair_specs,'pier_cells':sorted(pier),'pilings':pilings,'volume_operations':global_ops,'audit':{'donor_missing_columns':0,'fixed_grade_conflicts':0,'slope_failures':len(bad),'city_existing_grade_changes':sum(grades[p]!=h for p,h in G.items() if p in domain),'reserve_overlaps':len(prep&rect(RESERVE)),'water_cells':len(water),'bank_grade_columns':len(prep),'approach_stair_blocks':len(stair_specs),'pile_count':len(pilings)},'status':'engineering plan only; separate shoreline adapter qualification required'}
 return result,{f'{x},{z}':v for (x,z),v in sorted(by.items())}
if __name__=='__main__':
 p=argparse.ArgumentParser();p.add_argument('--source',type=pathlib.Path,required=True);p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
 d,o=full_solve(a.source,a.profile);a.out.mkdir(exist_ok=False);(a.out/'shoreline-resolved-plan.json').write_bytes(canonical(d));(a.out/'shoreline-chunks.json').write_bytes(canonical(o));print(json.dumps(d['audit'],indent=2));print('sha',sha(canonical(d)),sha(canonical(o)))
