"""Explicit origin-centered engineered terrain proposal, not native evidence.

An authored rounded civic landform with layered dry core, shoreline reclamation,
and submerged bank slope. Native profile remains immutable. The emitted plan
carries actual original ground/water elevations for independent native checks.
"""
import collections,heapq,json,math,pathlib,statistics
from city_geometry import adj,rect,stable,canonical,sha
from gentle_site17 import read_profile,world_point,world_box

MAX_ENGINEERED=64
PLAZA=[-24,24,-22,22]

def select_envelope(S,C):
 w,h,rural=C['width'],C['length'],C['rural_depth'];m=h-rural
 sx,X,sz,Z=S['bounds'];W=S['width'];H=S['H'];D=S['depth'];ring=C['transition_width']
 choices=[]
 for o in range(4):
  ox,oz=world_point((w-1)//2,(m-1)//2,0,0,w,h,o);ox,oz=-ox,-oz
  full=world_box([0,w-1,0,h-1],ox,oz,w,h,o)
  main=world_box([0,w-1,0,m-1],ox,oz,w,h,o)
  if not(sx+ring<=full[0] and full[1]<=X-ring and sz+ring<=full[2] and full[3]<=Z-ring):continue
  f=rect(full);q=rect(main);R=f-q;sample=sorted(R)[::64]
  wet=sum(D[(z-sz)*W+x-sx]>0 for x,z in sample);ys=[H[(z-sz)*W+x-sx] for x,z in sample]
  score=wet/max(1,len(sample))*100+statistics.pstdev(ys)
  choices.append((score,stable(S['world_seed'],'origin-landform',o),o,full,main))
 if not choices:raise ValueError('native profile lacks anchored city envelope plus bounded survey margin')
 _,_,o,full,main=min(choices)
 return o,full,main

def component_audit(wet,after,edge,owned=None,repair_puddles=False):
 """No newly split native water body. Fully reclaimed isolated interior
 pools are allowed; never erase a component touching the survey boundary."""
 rest=set(wet);n=0;retained=0;reclaimed=0;repair=set()
 while rest:
  q=rest.pop();todo=[q];remaining=set()
  for p in todo:
   if p in after:remaining.add(p)
   for t in adj(p):
    if t in rest:rest.remove(t);todo.append(t)
  n+=1
  if not remaining:
   if any(edge(p) for p in todo):raise ValueError('engineered core would erase native boundary water')
   reclaimed+=1;continue
  retained+=1;parts=[]
  while remaining:
   q=remaining.pop();stack=[q]
   for p in stack:
    for t in adj(p):
     if t in remaining:remaining.remove(t);stack.append(t)
   parts.append(stack)
  if len(parts)>1:
   parts.sort(key=lambda part:(-len(part),min(part)))
   stranded=parts[1:]
   # These are tiny NEW isolated puddle artifacts of an otherwise connected
   # authored shoreline, not preexisting lakes or flowing river corridors.
   if repair_puddles and owned is not None and all(len(part)<=4 and set(part)<=owned for part in stranded):
    repair.update(q for part in stranded for q in part)
   else:
    raise ValueError('engineered origin would divide native water connectivity: '+str([(len(part),sum(p not in owned for p in part) if owned is not None else None,[min(x for x,z in part),max(x for x,z in part),min(z for x,z in part),max(z for x,z in part)]) for part in parts[:12]]))
 return {'native_water_components':n,'retained_components':retained,'isolated_interior_pools_reclaimed':reclaimed,'new_water_splits':0,'tiny_stranded_artifact_columns':sorted(repair)}

def derive(path,output,C):
 S=read_profile(path);raw=json.loads(path.read_text())
 o,full,main=select_envelope(S,C)
 sx,X,sz,Z=S['bounds'];W=S['width'];H=S['H'];D=S['depth'];I=lambda q:(q[1]-sz)*W+q[0]-sx
 ground=lambda q:H[I(q)];water=lambda q:H[I(q)]+D[I(q)]-1 if D[I(q)] else None
 x0,x1,z0,z1=main;cx=(x0+x1)/2;cz=(z0+z1)/2;rx=(x1-x0+1)/2-30;rz=(z1-z0+1)/2-30
 if min(rx,rz)<90:raise ValueError('city main envelope too small for engineered landform')
 pset=rect(PLAZA)
 radial=lambda q:(abs((q[0]-cx)/rx)**4+abs((q[1]-cz)/rz)**4)**.25
 domain={q for q in rect(main) if radial(q)<1.12}
 core={q for q in domain if radial(q)<=.90}|pset
 # Explicit bounds derived from actual soil, water and global 64-block maximum.
 core_samples=sorted(core)[::17];levels=[max(ground(q),water(q) if water(q) is not None else ground(q)) for q in core_samples]
 wetmax=max((water(q) for q in core if water(q) is not None),default=62)
 low=max(70,wetmax+3,max(ground(q)-MAX_ENGINEERED for q in pset))
 high=min(250,min(ground(q)+MAX_ENGINEERED for q in pset))
 if low>high:raise ValueError('engineered origin base cannot be supported inside 64-block actual bound')
 base=max(low,min(high,round(statistics.median(levels))))
 seed=stable(S['world_seed'],'origin-engineered-terrain')
 phase=(seed%4096)/4096*math.tau;phase2=((seed>>12)%4096)/4096*math.tau
 def land(q):
  x,z=q;factor=min(1,max(0,(math.hypot(x,z)-30)/50))
  return base+round(factor*(2.5*math.sin(x/51+phase)+2*math.cos(z/67+phase2)))
 desired={};limits={}
 for q in sorted(domain|pset):
  g=ground(q);wt=water(q);r=radial(q)
  if q in pset:
   if abs(base-g)>MAX_ENGINEERED or (wt is not None and base<=wt):raise ValueError('origin plaza exceeds local engineered bound')
   target=base;lo=hi=base
  else:
   t=max(0,min(1,(1.12-r)/.22));a=t*t*(3-2*t)
   target=round(g+(land(q)-g)*a);lo=max(-63,g-MAX_ENGINEERED);hi=min(280,g+MAX_ENGINEERED)
   if q in core and wt is not None:lo=max(lo,wt+1)
   if wt is not None:lo=max(lo,g) # never excavate a submerged column
   if wt is not None and target==wt:target=wt+1 if q in core or a>.55 else wt-1
  if lo>hi:raise ValueError('engineered local native bound impossible '+str(q))
  desired[q]=max(lo,min(hi,target));limits[q]=(lo,hi)
 # Freeze wet/dry classification as disjoint integer intervals before
 # projecting slopes. The maximal lower envelope and monotone upper
 # propagation solve all local difference constraints deterministically.
 # Outside the authored domain, exact native bed heights are immutable.
 owned=set(desired)
 boundary={t for q in owned for t in adj(q) if t not in owned and sx<=t[0]<=X and sz<=t[1]<=Z}
 for q in sorted(owned):
  wt=water(q);lo,hi=limits[q]
  if wt is not None:
   if desired[q]>=wt+1 or q in core:lo=max(lo,wt+1)
   else:hi=min(hi,wt-1)
  if lo>hi:raise ValueError('engineered shoreline class exceeds actual native bound at '+str(q))
  limits[q]=(lo,hi);desired[q]=max(lo,min(hi,desired[q]))
 # Shoreline visibility is distinct from bed slope. A newly reclaimed
 # ordinary-water column must meet adjacent unchanged water without an
 # artificial exposed cliff, even where native *submerged* relief was high.
 for q in sorted(owned):
  if water(q) is not None and limits[q][1]<water(q):continue
  lo,hi=limits[q];native_q=max(ground(q),water(q) if water(q) is not None else ground(q))
  for t in adj(q):
   if not(sx<=t[0]<=X and sz<=t[1]<=Z):continue
   wt=water(t)
   if wt is None or (t in owned and limits[t][0]>wt):continue
   cap=wt+max(2,abs(native_q-wt));hi=min(hi,cap)
  if lo>hi:raise ValueError('visible bank cannot meet native water at '+str(q))
  limits[q]=(lo,hi);desired[q]=max(lo,min(hi,desired[q]))
 # Projection operates on a fresh copy of fixed boundary constraints for
 # deterministic local shoreline artifact repair without changing source.
 def project(desired,limits):
  limits=dict(limits);desired=dict(desired)
  for q in boundary:limits[q]=(ground(q),ground(q));desired[q]=ground(q)
  nodes=owned|boundary;native={q:ground(q) for q in nodes}
  lower={q:limits[q][0] for q in nodes};heap=[(-y,q) for q,y in lower.items()];heapq.heapify(heap)
  while heap:
   neg,q=heapq.heappop(heap);y=-neg
   if y!=lower[q]:continue
   for t in adj(q):
    if t not in nodes:continue
    v=y-max(2,abs(native[q]-native[t]))
    if v>lower[t]:
     if v>limits[t][1]:raise ValueError('engineered slope constraints impossible at '+str(t)+' need '+str(v)+' cap '+str(limits[t][1]))
     lower[t]=v;heapq.heappush(heap,(-v,t))
  desired={q:max(lower[q],desired[q]) for q in nodes}
  heap=[(y,q) for q,y in desired.items()];heapq.heapify(heap)
  while heap:
   y,q=heapq.heappop(heap)
   if y!=desired[q]:continue
   for t in adj(q):
    if t not in nodes:continue
    v=y+max(2,abs(native[q]-native[t]))
    if v<desired[t]:
     if v<lower[t]:raise AssertionError('inconsistent exact engineered projection')
     desired[t]=v;heapq.heappush(heap,(v,t))
  return {q:desired[q] for q in owned}
 desired=project(desired,limits)
 wet={(x,z) for z in range(sz,Z+1) for x in range(sx,X+1) if D[I((x,z))]}
 after=lambda field:{q for q in wet if field.get(q,ground(q))<water(q)}
 edge=lambda p:p[0] in (sx,X) or p[1] in (sz,Z)
 hydro=component_audit(wet,after(desired),edge,owned,repair_puddles=True)
 repair=[tuple(q) for q in hydro['tiny_stranded_artifact_columns']]
 if repair:
  for q in repair:
   g=ground(q);w=water(q);lo=w+1;hi=min(280,g+MAX_ENGINEERED)
   if lo>hi:raise ValueError('stranded surface artifact cannot be safely reclaimed')
   limits[q]=(lo,hi);desired[q]=lo
  desired=project(desired,limits)
 errors=[]
 for q,y in desired.items():
  for t in adj(q):
   if sx<=t[0]<=X and sz<=t[1]<=Z and abs(y-desired.get(t,ground(t)))>max(2,abs(ground(q)-ground(t))):errors.append((q,t))
 if errors:raise ValueError('engineered origin could not blend without new cliff: '+str(len(errors)))
 if any(desired[q]!=base for q in pset):raise ValueError('origin plaza moved')
 hydrology=component_audit(wet,after(desired),edge,owned)
 hydrology['tiny_stranded_artifact_columns_repaired']=repair
 records={}
 for q,y in sorted(desired.items()):
  g=ground(q);wt=water(q)
  if y==g:continue
  if wt is not None and S.get("wet_kind") is not None and S["wet_kind"][I(q)]!=1:raise ValueError("engineered origin would alter unqualified non-source surface water")
  kind='submerged-bank' if wt is not None and y<wt else 'reclaimed-bank' if wt is not None else 'dry-core' if q in core else 'retaining-grade'
  if kind=='submerged-bank' and not(g<y<wt):raise ValueError('invalid submerged bank')
  if kind=='reclaimed-bank' and y<=wt:raise ValueError('invalid reclaimed surface')
  records[q]={'native_ground_y':g,'native_water_top_y':wt,'target_y':y,'kind':kind}
 if not records:raise ValueError('no engineered terrain needed')
 # Materialize a *separate authored* design profile; retain exact original raw
 # bytes and SHA independently. This is the planner terrain intent, not a donor.
 for key,c in raw['chunks'].items():
  cx0,cz0=map(int,key.split(','))
  for i,row in enumerate(c['columns']):
   q=(cx0*16+row[0],cz0*16+row[1]);v=records.get(q)
   if not v:continue
   y=v['target_y'];wt=v['native_water_top_y'];sub=v['kind']=='submerged-bank'
   new=[row[0],row[1],y,'minecraft:stone' if sub else 'minecraft:grass_block[snowy=false]',wt if sub else y,wt if sub else None,16]
   c['columns'][i]=new
 raw['coverage_scope']='authored-engineered-origin-terrain-proposal-not-native'
 raw['source_profile_sha256']=S['digest']
 raw['terrain_stage']='PLANNED_ENGINEERED_ORIGIN'
 raw['native_worldgen_nbt_sha256_semantics']='original native provenance retained as compatibility alias; this derived profile is authored terrain'
 output.write_bytes(canonical(raw))
 audit={'actual_source_profile_sha256':S['digest'],'planned_terrain_profile_sha256':sha(output.read_bytes()),'orientation':o*90,'city_envelope':full,'main_bounds':main,'plaza_bounds':PLAZA,'plaza_grade':base,'engineered_columns':len(records),'kinds':dict(collections.Counter(v['kind'] for v in records.values())),'max_actual_delta':max(abs(v['target_y']-v['native_ground_y']) for v in records.values()),'new_cliff_edges':0,'hydrology':hydrology,'native_emission_pending':True}
 return records,audit

def merge(plan,records,audit,actual=None):
 grades={}
 for key,c in plan['chunks'].items():
  cx,cz=map(int,key.split(','))
  for x,z,X,Z,y in c['grade_columns']:
   for a in range(x,X+1):
    for b in range(z,Z+1):grades[(cx*16+a,cz*16+b)]=y
 if actual is not None:
  sx,X,sz,Z=actual['bounds'];W=actual['width'];H=actual['H'];D=actual['depth'];I=lambda q:(q[1]-sz)*W+q[0]-sx
  original=lambda q:H[I(q)]
  G={q:v['target_y'] for q,v in records.items()}|grades
  errors=[]
  for q,y in G.items():
   if abs(y-original(q))>MAX_ENGINEERED:errors.append((q,'delta'))
   for t in adj(q):
    if not(sx<=t[0]<=X and sz<=t[1]<=Z):continue
    uy=G.get(t,original(t));qw=original(q)+D[I(q)]-1 if D[I(q)] else None;tw=original(t)+D[I(t)]-1 if D[I(t)] else None
    qwet=qw is not None and y<qw;twet=tw is not None and uy<tw
    if qwet!=twet:
     # At a shoreline, the exposed grade meets the water surface, not its
     # submerged bed. Retain a strict visible bank-height bound.
     a=qw if qwet else y;b=tw if twet else uy
     native_a=qw if qw is not None else original(q);native_b=tw if tw is not None else original(t)
    else:a,b=y,uy;native_a,native_b=original(q),original(t)
    if abs(a-b)>max(2,abs(native_a-native_b)):errors.append((q,t))
  if errors:raise ValueError('final authored/native grade adjacency violated: '+str(len(errors))+' '+str(errors[:5]))
  wet={(x,z) for z in range(sz,Z+1) for x in range(sx,X+1) if D[I((x,z))]}
  remaining={q for q in wet if G.get(q,original(q))<original(q)+D[I(q)]-1}
  audit['final_hydrology']=component_audit(wet,remaining,lambda p:p[0] in (sx,X) or p[1] in (sz,Z),set(G))
  audit['final_new_cliff_edges']=0
 kinds=collections.Counter()
 for q,v in sorted(records.items()):
  x,z=q;k=f'{x//16},{z//16}';c=plan['chunks'].setdefault(k,{'grade_columns':[],'operations':[]})
  g=v['native_ground_y'];w=v['native_water_top_y'];sub=v['kind']=='submerged-bank';y=grades.get(q,v['target_y'])
  if sub:
   if q in grades:raise ValueError('submerged bank overlaps dry grade ownership')
   if not g<y<w:raise ValueError('submerged bank target lost water')
  else:
   if w is not None and y<=w:raise ValueError('city final grade would drown reclaimed surface')
   if q not in grades:c['grade_columns'].append([x%16,z%16,x%16,z%16,y])
  if abs(y-g)>MAX_ENGINEERED:raise ValueError('final engineered grade exceeds actual native bound')
  if y==g and w is None:continue
  c.setdefault('engineered_terrain_columns',[]).append([x%16,z%16,g,w,y,y,v['kind']]);kinds[v['kind']]+=1
 plan['source_profile_sha256']=audit['actual_source_profile_sha256']
 plan['source_digests']['planned_terrain_profile_sha256']=audit['planned_terrain_profile_sha256']
 plan['origin_policy']={'anchor':[0,0],'plaza_bounds':PLAZA,'terrain_mode':'engineered-core-v1','actual_source_profile_sha256':audit['actual_source_profile_sha256'],'planned_terrain_profile_sha256':audit['planned_terrain_profile_sha256'],'max_engineered_cut_fill':MAX_ENGINEERED,'engineered_column_count':sum(kinds.values()),'engineered_kinds':dict(kinds),'terrain_audit':audit}
 assert plan['spawn'][::2]==[0,0]
 return plan
