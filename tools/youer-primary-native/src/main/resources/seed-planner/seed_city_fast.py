#!/usr/bin/env python3
"""Immutable coarse first-city reservations. Native eligibility is local and not asserted here."""
import argparse,collections,json,math,pathlib,random,statistics,time
from city_geometry import rect,adj,stable,canonical,sha,connected
from parcel_features11 import building as reserve_building,SIDE
from irregular_features12 import farm as reserve_farm
from emit_parcels13 import building as emit_building,is_tile,pack
from runtime_plan41 import validate
Q=rect([-24,24,-22,22]);PLAZA=[-24,24,-22,22]
def exterior_ring_fits(bounds,grade,height,radius):
 # Reserve the immediate surroundings before selecting the architecture.
 # H is the shared terrain field, not a per-building grading exception.
 # Ring must be wholly owned and no terrace step may rise beside a facade
 # or fence. A one-block downward step remains a valid supported apron.
 x,X,z,Z=bounds
 if not all(grade-1<=height(q)<=grade for q in range(z-1,Z+2)):return False
 return max((abs(a)/radius)**4+(abs(b)/radius)**4
            for a in (x-1,X+1) for b in (z-1,Z+1))<=1
def plan(profile,spawn_profile,settings):
 start=time.monotonic();raw=profile.read_bytes();p=json.loads(raw)
 assert p['schema_version']==1 and p['profile_kind']=='native-noise-coarse-v1' and p['step']>=16
 seed=p['world_seed'];samples=p['samples'];assert samples and all(len(row)==4 for row in samples)
 S={(x,z):(y,b) for x,z,y,b in samples};assert len(S)==len(samples)
 # Use actual full exact local evidence solely to select a feasible spawn datum.
 exact_raw=spawn_profile.read_bytes();e=json.loads(exact_raw);assert e['world_seed']==seed
 E={}
 for k,c in e['chunks'].items():
  cx,cz=map(int,k.split(','))
  for lx,lz,g,state,top,water,support,*extra in c['columns']:E[cx*16+lx,cz*16+lz]=(g,water)
 assert Q<=E.keys();lo=max(70,max(g-64 for g,w in E.values()),max((w+1 for g,w in E.values() if w is not None),default=70));hi=min(190,min(g+64 for g,w in E.values()))
 if lo>hi:raise ValueError('exact origin spawn neighborhood cannot meet engineered bound')
 datum=max(lo,min(hi,round(statistics.median(g for g,w in E.values()))));rng=random.Random(stable(seed,'coarse-origin-plan-v1'))
 # The city has one fixed central square, six variable district strips and
 # staggered curved north/south routes rather than a uniform subdivision.
 # A shared staircase plane is away from bends/intersections, not an independent path cut.
 w=settings['width'];main=settings['length']-settings['rural_depth'];assert min(w,main)>=256
 radius=min(w,main)//2-25;rows=[round(v*radius/220) for v in (-174,-112,-51,0,51,112,174)]
 assert all(b-a>=22 for a,b in zip(rows,rows[1:]))
 centers=[[-round(radius*.73)+rng.randint(-9,9),-round(radius*.30)+rng.randint(-8,8),round(radius*.30)+rng.randint(-8,8),round(radius*.73)+rng.randint(-9,9)] for _ in rows]
 # Choose gradual district grade from actual coarse regional trends, bounded
 # to one-block steps at predetermined grade transitions.
 stepz=[a+2*(b-a)//3 for a,b in zip(rows,rows[1:])];stepz[2]=min(-27,stepz[2]);stepz[3]=max(27,stepz[3])
 def native_z(z):
  near=sorted(samples,key=lambda r:abs(r[1]-z)+abs(r[0])//3)[:7];return statistics.median(r[2] for r in near)
 levels=[None]*len(rows);levels[3]=datum
 for i in (4,5,6):levels[i]=levels[i-1]+max(-1,min(1,round(native_z(rows[i])-levels[i-1])))
 for i in (2,1,0):levels[i]=levels[i+1]+max(-1,min(1,round(native_z(rows[i])-levels[i+1])))
 def H(z):return levels[sum(z>=v for v in stepz)]
 assert all(H(z)==datum for _,z in Q)
 R={}
 def roadbox(x,X,z,Z):
  for q in rect([x,X,z,Z]):
   if q not in Q:R[q]=H(q[1])
 for i,z in enumerate(rows):
  extent=radius-rng.randint(8,20);roadbox(-extent,extent,z-1,z+2)
  if i==len(rows)-1:continue
  Z=rows[i+1];bend=z+(Z-z)//3
  for j,x in enumerate(centers[i]):
   X=centers[i+1][j];roadbox(x-1,x+2,z,bend+1);roadbox(min(x,X)-1,max(x,X)+2,bend-1,bend+2);roadbox(X-1,X+2,bend,Z+1)
 # The center square owns all its blocks; explicit axial approaches do not
 # leave grass gaps. All paths must form one connected actual 4-neighbor set.
 assert connected(set(R)|Q)
 stairs={}
 for q,y in R.items():
  rises=[t for t in adj(q) if t in R and R[t]>y]
  assert len(rises)<=1 and all(R[t]==y+1 for t in rises)
  if rises:stairs[q]='south' if rises[0][1]>q[1] else 'north'
 # Frontage candidates are stable and repeatedly checked exact geometry.
 frontage=[]
 for q,y in sorted(R.items()):
  if q in stairs:continue
  for dx,dz in ((1,0),(-1,0),(0,1),(0,-1)):
   tx,tz=(0,1) if dx else (1,0);t=(q[0]+tx,q[1]+tz)
   if R.get(t)!=y or t in stairs:continue
   if q[0]+dx==0 and q[1]+dz==0:continue
   if (q[0]+dx,q[1]+dz) in R or (t[0]+dx,t[1]+dz) in R:continue
   if stable(seed,'frontage',q,dx,dz)%3:continue
   frontage.append((q,dx,dz,tx,tz,y))
 occupied=set(Q);reserved=set(Q);plots=[]
 program=settings['program']
 for typ,n,W,D in (('pasture',program['pasture'],(34,42),(30,36)),('orchard',program['orchard'],(34,42),(28,36)),('crop',program['crop'],(28,35),(24,30)),('civic',program['civic'],(23,31),(20,27)),('home',program['home'],(14,20),(12,18))):
  for i in range(n):
   found=False;ww,dd=rng.randint(*W),rng.randint(*D);candidates=list(frontage);rng.shuffle(candidates)
   for q,dx,dz,tx,tz,y in candidates:
    dist=rng.randint(3,7);off=rng.randint(3,ww-4);first=(q[0]+dx*dist,q[1]+dz*dist);last=(first[0]+dx*(dd-1),first[1]+dz*(dd-1));a=(first[0]-tx*off,first[1]-tz*off);b=(last[0]+tx*(ww-off-1),last[1]+tz*(ww-off-1));B=[min(a[0],b[0]),max(a[0],b[0]),min(a[1],b[1]),max(a[1],b[1])]
    if max(map(abs,B))>radius-4 or H(B[2])!=y or H(B[3])!=y:continue
    if not exterior_ring_fits(B,y,H,radius):continue
    # Shape envelope: reserve diagonal corner greens instead of packing a square.
    if max((abs(x)/radius)**4+(abs(z)/radius)**4 for x in B[:2] for z in B[2:])>.98:continue
    M=rect(B);buf=rect([B[0]-3,B[1]+3,B[2]-3,B[3]+3]);C={(q[0]+dx*j+tx*k,q[1]+dz*j+tz*k) for j in range(1,dist) for k in (-1,0,1,2)}
    if M&R.keys() or buf&occupied or C&occupied or C&M or any(H(z)!=y or R.get(t,y)!=y for t in C for z in [t[1]]):continue
    if any(v in R and R[v]!=y for t in C for v in adj(t)):continue
    door=[first,(first[0]+tx,first[1]+tz)];land=[(a-dx,b-dz) for a,b in door];assert set(door)<=M and set(land)<=C
    side={(-1,0):'east',(1,0):'west',(0,-1):'south',(0,1):'north'}[dx,dz]
    p={'name':f'{typ}-coarse-{i+1}','kind':typ,'zone':'main','bounds':B,'ground_y':y,'entrance_side':side,'gate_or_door':door,'exterior_landing':land,'approach_columns':sorted(C)}
    # Validate real modular interior/farm geometry before reserving. An
    # admissible alternative footprint may replace a rejected asset.
    try:
     if typ in ('home','civic'):rec=reserve_building(p,seed,settings['clear_floor_height'],2,y);M3,_,_,a3=emit_building(rec,p,seed)
     else:
      rec=reserve_farm(p,seed);M3={(x,Y,z):s for x,Y,z,s in rec['blocks'] if not is_tile(s)};a3={'name':p['name'],'farm':True}
    except (AssertionError,ValueError,IndexError,KeyError):continue
    R.update({t:y for t in C});occupied|=M;reserved|=M;plots.append((p,M3,a3));found=True;break
   if not found:raise ValueError('coarse program capacity failed '+typ+' '+str(i+1))
 assert connected(set(R)|Q);assert all(R[tuple(t)]==p['ground_y'] for p,_,_ in plots for t in p['exterior_landing'])
 # The shared landform is explicit. Broad green corridors follow same bands;
 # no independent road/plot heights. Transition intent remains unowned until
 # the native adapter resolves a bounded local apron with exact source halo.
 G={q:H(q[1]) for q in rect([-radius,radius,-radius,radius]) if (abs(q[0])/radius)**4+(abs(q[1])/radius)**4<=1}
 G.update(R);G.update({q:datum for q in Q});G.update({q:p['ground_y'] for p,_,_ in plots for q in rect(p['bounds'])})
 assert all(abs(y-G[t])<=1 for q,y in G.items() for t in adj(q) if t in G)
 # Recheck the final shared field after all plot and road reservations.
 # No later phase may silently raise or remove a parcel's exterior ring.
 exterior_ring_columns=0
 for p,_,_ in plots:
  a,A,b,B=p['bounds'];g=p['ground_y']
  ring=rect([a-1,A+1,b-1,B+1])-rect(p['bounds'])
  assert all(q in G and g-1<=G[q]<=g for q in ring),(p['name'],'exterior terrain ring')
  exterior_ring_columns+=len(ring)
 # Exact road surface ownership and stair direction, square always paved.
 M3={}
 for q,y in sorted((R|{q:datum for q in Q}).items()):
  x,z=q;M3[x,y,z]='minecraft:polished_andesite' if q in Q or all(t in R for t in adj(q)) else 'minecraft:stone_bricks'
  if q in stairs:M3[x,y+1,z]=f'minecraft:stone_brick_stairs[facing={stairs[q]},half=bottom,shape=straight,waterlogged=false]'
 for p,B,a in plots:assert not set(M3)&set(B);M3.update(B)
 chunks=collections.defaultdict(lambda:{'grade_columns':[],'operations':[]});runs=collections.defaultdict(list)
 for (x,z),y in G.items():runs[x//16,z//16,z%16,y].append(x%16)
 for (cx,cz,z,y),xs in sorted(runs.items()):
  xs.sort();a=b=xs[0]
  for x in xs[1:]:
   if x==b+1:b=x
   else:chunks[f'{cx},{cz}']['grade_columns'].append([a,z,b,z,y]);a=b=x
  chunks[f'{cx},{cz}']['grade_columns'].append([a,z,b,z,y])
 for k,v in pack(M3).items():chunks[k]['operations']=v
 layout={'seed':seed,'plaza':{'bounds':PLAZA,'ground_y':datum},'plots':[p for p,_,_ in plots],'grade_bands':list(zip(rows,levels)),'transitions_z':stepz,'roads':[[x,z,y] for (x,z),y in sorted(R.items())]}
 D=sha(canonical(layout));return {'schema_version':1,'world_seed':seed,'stage':'coarse-reserved','source_profile_sha256':sha(raw),'plan_digest':D,'runtime_planner_version':'wwl-runtime-plan-v45-coarse-exterior','settings':settings,'spawn':[0,datum+1,0],'origin_anchored':True,'origin_policy':{'anchor':[0,0],'plaza_bounds':PLAZA,'terrain_mode':'coarse-native-v1','actual_source_profile_sha256':sha(raw),'spawn_source_sha256':sha(exact_raw),'max_engineered_cut_fill':64},'max_cut_fill':settings['max_cut_fill'],'program_counts':dict(collections.Counter(p['kind'] for p,_,_ in plots)),'connected_walk_columns':len(set(R)|Q),'chunks':dict(chunks),'coarse_layout':layout,'transition_intent':{'width':settings['transition_width'],'paper_apron_policy':'bounded-dry-rise-retain-unsupported-v1','requires_native_exact_halo':True,'ownership':'outside dry grade mask; never overwrite existing chunks'},'source_audit':{'stage':'immutable reservation only; exact native source, local support, fluid and edge gates required','geometry_qualification':True,'parcel_audits':[a for _,_,a in plots],'planned_grade_columns':len(G),'planned_surface_voxels':len(M3),'road_stair_count':len(stairs),'exterior_ring_columns':exterior_ring_columns}}
def main():
 import sys
 p=argparse.ArgumentParser();p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--spawn-profile',type=pathlib.Path,required=True);p.add_argument('--settings',type=pathlib.Path);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args();C=validate(json.loads(a.settings.read_text()) if a.settings else {});assert C['server_mode'] and C['spawn_gen'];start=time.monotonic();d=plan(a.profile,a.spawn_profile,C);a.out.mkdir();f=a.out/'city-plan.json';f.write_bytes(canonical(d));print('WWL_COARSE_PLAN_PASS',d['program_counts'],len(d['chunks']),sha(f.read_bytes()),'seconds',round(time.monotonic()-start,3),flush=True)
if __name__=='__main__':main()
