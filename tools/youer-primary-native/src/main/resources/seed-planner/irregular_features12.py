#!/usr/bin/env python3
"""Absolute provisional rebind of spatially proved parcels, never native placement.

The source site explicitly remains unqualified as a whole. Exact parcel pad
and two-wide entrance-grade assertions permit an absolute geometry rehearsal,
not terrain-confirmed/feature-owned status.
"""
import argparse,collections,hashlib,json
from pathlib import Path
from parcel_features11 import building,door_candidates,rect,interior,nbr,conn,stable,catacomb_plan,digest,SIDE,FACING,DIR

def farm(p,seed):
 """Parcel-local dry farm reservation independent of historical coordinates."""
 g=p['ground_y'];b=p['bounds'];x,X,z,Z=b;C=interior(b);doors,entry=door_candidates(p)
 dx,dz=SIDE[p['entrance_side']]; inward=(-dx,-dz);side=(-dz,dx)
 # Map local u into parcel, local v across facade; exact entrance anchor.
 def loc(q,u,v):return q[0]+inward[0]*u+side[0]*v,q[1]+inward[1]*u+side[1]*v
 courtyard={q for q in C}
 # Two-wide walking route from actual gate directly into plot, no arbitrary
 # crop/animal obstacles. Keep gate approach and pedestrian track.
 centerline=[]
 for u in range(1,max(X-x,Z-z)+1):
  row=[loc(q,u,0) for q in doors]
  if not set(row)<=C:break
  centerline.extend(row)
 track=set(centerline);assert set(entry)<=track
 # Reserve real 7x7 supported barn/utility hut off the track. Select near
 # gate and prove both door columns face a reachable two-wide access lane.
 candidates=[]
 for a,c in sorted(C):
  box=[a,a+8,c,c+6];area=rect(box)
  if not area<=C or area&track:continue
  for D in DIR:
   ux,uz=D
   if ux:
    dd=[(a+8 if ux>0 else a,c+2),(a+8 if ux>0 else a,c+3)]
   else:dd=[(a+3,c+6 if uz>0 else c),(a+4,c+6 if uz>0 else c)]
   land=[(q[0]+ux,q[1]+uz) for q in dd]
   if not set(land)<=C-area:continue
   accessible=conn(C-area,{entry[0]})
   if not set(land)<=accessible:continue
   # Two-lane path search from barn landing pair to existing track pair,
   # keeping full pair swept mask inside available parcel.
   initial=tuple(sorted(land));avail=C-area;Q=collections.deque([initial]);prev={initial:None};sweeps={};finish=None
   while Q:
    pair=Q.popleft()
    if set(pair)<=track:finish=pair;break
    A,B=pair;vx,vz=B[0]-A[0],B[1]-A[1]
    for kx,kz in DIR:
     nxt=tuple(sorted(((A[0]+kx,A[1]+kz),(B[0]+kx,B[1]+kz))))
     if nxt not in prev and set(nxt)<=avail:prev[nxt]=pair;sweeps[nxt]=set(pair)|set(nxt);Q.append(nxt)
    # Quarter-turn sweeps both lanes of 2x2 square; no corner squeeze.
    for kx,kz in ((-vz,vx),(vz,-vx)):
     sweep={(A[0],A[1]),(B[0],B[1]),(A[0]+kx,A[1]+kz),(B[0]+kx,B[1]+kz)}
     if not sweep<=avail:continue
     for pivot in pair:
      nxt=tuple(sorted((pivot,(pivot[0]+kx,pivot[1]+kz))))
      if nxt not in prev:prev[nxt]=pair;sweeps[nxt]=sweep;Q.append(nxt)
   if finish is None:continue
   Qlist=[];q=finish
   while q is not None:Qlist.append(q);q=prev[q]
   route=set(q for pair in Qlist for q in pair)|set().union(*(sweeps.get(pair,set()) for pair in Qlist))
   score=(min(abs(a0-b0)+abs(c0-d0) for a0,c0 in land for b0,d0 in entry),len(route),stable(seed,p['name'],box,D))
   candidates.append((score,box,area,dd,land,route,D))
  # Limit expensive BFS for candidate boxes near entrance; all viable cases
  # still use actual full two-wide path verification.
  if len(candidates)>=12:break
 if not candidates:raise ValueError(('no two-wide barn/service access',p['name']))
 _,box,area,dd,land,route,D=min(candidates,key=lambda q:q[0]);track|=route
 a,A,c,Cz=box;ux,uz=D;face=FACING[D]
 blocks=[];typed=[]
 def put(q,y,s):blocks.append([q[0],y,q[1],'minecraft:'+s.removeprefix('minecraft:')])
 def container(q,s):
  put(q,g+1,s);typed.append({'position':[q[0],g+1,q[1]],'id':'minecraft:'+s.split('[')[0],'block_state':'minecraft:'+s,'nbt':{'Items':[]}})
 # Real barn shell floors, hollow interior, double doors and supported
 # sloped hip roof reserved with no invisible geometry.
 for q in sorted(area):put(q,g,'spruce_planks')
 wall=area-interior(box)
 for q in sorted(wall):
  if q in dd:continue
  for y in range(g+1,g+4):put(q,y,'stripped_oak_log[axis=y]' if q in {(a,c),(a,Cz),(A,c),(A,Cz)} else 'spruce_planks')
 for j,q in enumerate(dd):
  for k,half in ((1,'lower'),(2,'upper')):put(q,g+k,f'spruce_door[facing={face},half={half},hinge={"left" if j==0 else "right"},open=false,powered=false]')
  put(q,g+3,'spruce_planks')
 for xx,zz in sorted(area):
  inset=min(xx-a,A-xx,zz-c,Cz-zz)
  # Full roof solids on outline per inset with hollow interior.
  put((xx,zz),g+4+inset,'spruce_planks')
 # These barn fixtures are placed away from roof entrance approaches.
 inner=interior(box);ing={(q[0]-ux,q[1]-uz) for q in dd};assert ing<=inner
 keep=ing|{t for q in ing for t in nbr(q)};used=set()
 for q in sorted(inner-keep):
  if not any(t not in inner for t in nbr(q)):continue
  if conn(inner-used-{q},{min(ing)})!=inner-used-{q}:continue
  container(q,'barrel[facing=up,open=false]');used.add(q)
  if len(used)==2:break
 # Every barn retains a visible inset light from an ordinary floor cell.
 # Two corner lights cover the 9x7 shell without blocking walk space.
 for q in sorted(inner-used-keep):
  if (q[0]-a,q[1]-c) not in ((1,1),(A-a-1,Cz-c-1)):continue
  idx=next(i for i,row in enumerate(blocks) if tuple(row[:3])==(q[0],g,q[1]));blocks[idx][3]='minecraft:glowstone'
 if not any(row[3]=='minecraft:glowstone' for row in blocks):
  q=min(inner-used-keep);idx=next(i for i,row in enumerate(blocks) if tuple(row[:3])==(q[0],g,q[1]));blocks[idx][3]='minecraft:glowstone'
 free=courtyard-track-area
 # Farm crop/trough/orchard assets. No block placements in native land outside
 # authorized parcel. Crop fields use 7x7 squares and center irrigation.
 field_cells=set();verge_reserved=set();field=[]
 if p['kind']=='crop':
  for xx,zz in sorted(free):
   f=rect((xx,xx+6,zz,zz+6))
   if not f<=free-field_cells-verge_reserved:continue
   # Guard a one-cell access verge around each plot.
   verge={q for q0 in f for q in nbr(q0)}-f
   if not verge<=free|track or verge&field_cells:continue
   field_cells|=f;verge_reserved|=verge;field.append({'bounds':[xx,xx+6,zz,zz+6],'water':[xx+3,g,zz+3]})
   for q in sorted(f):
    if q==(xx+3,zz+3):put(q,g,'water[level=0]')
    else:put(q,g,'farmland[moisture=7]');put(q,g+1,'wheat[age=7]' if len(field)%2 else 'carrots[age=7]')
 elif p['kind']=='pasture':
  # Internal open-access watering basins and protected animal yard. No
  # spawners; entity admission requires separate native lifecycle.
  for q in sorted(free):
   if all(t in free for t in nbr(q)) and not set(nbr(q))&track:
    put(q,g,'water[level=0]')
    for t in nbr(q):put(t,g,'stone_bricks')
    field_cells|={q}|set(nbr(q));field.append({'water':[q[0],g,q[1]],'basin':sorted(field_cells)});break
 elif p['kind']=='orchard':
  # Tree sites only; native tree feature/canopy volume admission must confirm
  # whole template before any tree block is placed.
  for q in sorted(free):
   if all(abs(q[0]-t[0])+abs(q[1]-t[1])>=7 for t in field_cells) and all((q[0]+i,q[1]+j) in free for i in (-2,0,2) for j in (-2,0,2)):
    field_cells.add(q);field.append({'tree_site':[q[0],g+1,q[1]],'status':'whole tree template and canopy clearance pending'})
 # Keep physical perimeter fence gate positions only if not on barn structure.
 rim=rect(b)-C
 for q in sorted(rim):
  if q in doors:put(q,g+1,f'oak_fence_gate[facing={p["entrance_side"]},open=false,powered=false,in_wall=false]')
  else:
   n,e,s,w=[(q[0]+a,q[1]+b) in rim for a,b in ((0,-1),(1,0),(0,1),(-1,0))]
   put(q,g+1,f'oak_fence[north={str(n).lower()},east={str(e).lower()},south={str(s).lower()},west={str(w).lower()},waterlogged=false]')
 for q in sorted(track):put(q,g,'dirt_path')
 assert not track&area and not track&field_cells
 assert len({tuple(q[:3]) for q in blocks})==len(blocks)
 # Known-state six-neighbor enclosure check: closed doors are opaque
 # collision states, no leaking roof or walls in the dry barn fixture.
 occupancy={tuple(q[:3]) for q in blocks if a<=q[0]<=A and c<=q[2]<=Cz and q[1]>=g}
 air_domain={(xx,yy,zz) for xx in range(a-1,A+2) for zz in range(c-1,Cz+2) for yy in range(g+1,g+9)}-occupancy
 start=(a-1,g+1,c-1);seen={start};Q=[start]
 while Q:
  xx,yy,zz=Q.pop()
  for dx,dy,dz in ((1,0,0),(-1,0,0),(0,1,0),(0,-1,0),(0,0,1),(0,0,-1)):
   t=xx+dx,yy+dy,zz+dz
   if t in air_domain and t not in seen:seen.add(t);Q.append(t)
 interior_air={(xx,g+1,zz) for xx,zz in inner-used}
 assert not interior_air&seen,('barn enclosure leaks',p['name'],len(interior_air&seen))
 return {'name':p['name'],'kind':p['kind'],'bounds':p['bounds'],'grade':g,'gate_thresholds':doors,'two_wide_track':sorted(track),'barn_bounds':box,'barn_doors':dd,'barn_access_pair':land,'blocks':blocks,'typed_block_entities':typed,'fields_or_tree_sites':field,'barn_closed_enclosure_leaks':0,'barn_walk_cells':len(inner-used),'passive_spawners':{'enabled':False},'native_entity_lifecycle':False,'status':'absolute provisional spatial reservation; roof corner/weatherproof, fence connections, actual block state/native occupancy still need compiler audit'}

def run(main,rural,out,clearheight,public=None,max_levels=3):
 A=json.loads(main.read_text());B=json.loads(rural.read_text());assert A['world_seed']==B['world_seed'] and A['source_profile_sha256']==B['source_profile_sha256'] and A['site']==B['site']
 assert A['missing_main_program']==[] and B['missing_rural_program']==[]
 seed=A['world_seed'];plots=A['plots']+B['plots'];G={};road={}
 for x,z,y in B['road_columns']:
  assert road.get((x,z),y)==y;road[x,z]=y
 footprint=set();buildings=[];farms=[];rejections=[]
 for p in plots:
  mask=rect(p['bounds']);assert not mask&footprint and not mask&road.keys();footprint|=mask
  g=p['ground_y'];assert -55<g<310 and p['max_native_cut_fill']<=12
  for q in mask:G[q]=g
  doors,inner=door_candidates(p);dx,dz=SIDE[p['entrance_side']]
  for x,z in doors:assert road.get((x+dx,z+dz))==g,('mismatched exterior road',p['name'],x,z,g)
  try:
   if p['kind'] in ('home','civic'):
    n=p.get('aboveground_storeys',p.get('storeys',2));buildings.append(building(p,seed,clearheight,n,g))
   else:farms.append(farm(p,seed))
  except ValueError as e:rejections.append([p['name'],str(e)])
 cat={'status':'blocked: no frozen civic plaza allocation; do not invent entrance or write underground'}
 if public:
  P=json.loads(public.read_text());assert P['world_seed']==seed and P['source_profile_sha256']==A['source_profile_sha256'] and P['source_main_sha256']==digest(main) and P['source_rural_sha256']==digest(rural)
  assert P['plots']==plots and P['qualification'] is False
  confirmed_support={(x,z):y for x,z,y in P['grade_support_columns']}
  assert all(confirmed_support.get(q)==y for q,y in G.items())
  # Public source explicitly owns candidate plaza bounds and exact pad grade.
  plaza=P['plaza']['bounds'];pg=P['plaza']['ground_y'];assert not rect(plaza)&footprint
  G.update({(x,z):y for x,z,y in P['road_columns']});G.update({q:pg for q in rect(plaza)})
  layout={'bounds':A['site']['world_bounds'],'plaza_bounds':plaza}
  cat=catacomb_plan(layout,seed,min(G.values()),True,G,max_levels)
 result={'schema_version':1,'source_main_sha256':digest(main),'source_rural_sha256':digest(rural),'source_profile_sha256':A['source_profile_sha256'],'source_public_sha256':digest(public) if public else None,'world_seed':seed,'mode':'absolute provisional spatial parcel reservations; full site explicitly unqualified','native_volume_eligibility':False,'city_bounds':A['site']['world_bounds'],'buildings':buildings,'farms':farms,'catacomb':cat,'rejections':rejections,'totals':{'buildings':len(buildings),'floors':sum(len(p['floors']) for p in buildings),'farms':len(farms),'typed_farm_storage':sum(len(p['typed_block_entities']) for p in farms),'typed_indoor_storage':sum(len(f['typed_block_entities']) for p in buildings for f in p['floors']),'dark_model_floor_cells':sum(f['modeled_dark_targets'] for p in buildings for f in p['floors']),'attic_reservations':sum(p['attic_reservation'] is not None for p in buildings),'catacomb_rooms':len(cat.get('rooms',[])),'exact_plot_pad_cells':len(footprint),'exact_door_pairs_checked':len(plots)}}
 out.mkdir(exist_ok=False);(out/'feature-reservations.json').write_text(json.dumps(result,sort_keys=True,separators=(',',':'))+'\n');print(json.dumps({'totals':result['totals'],'rejections':rejections,'catacomb_status':cat['status']},indent=2))
if __name__=='__main__':
 a=argparse.ArgumentParser()
 for name in ('main','rural','out'):a.add_argument('--'+name,type=Path,required=True)
 a.add_argument('--public',type=Path);a.add_argument('--clear-floor-height',type=int,default=3);a.add_argument('--catacomb-levels',type=int,default=3);args=a.parse_args();run(args.main,args.rural,args.out,args.clear_floor_height,args.public,args.catacomb_levels)
