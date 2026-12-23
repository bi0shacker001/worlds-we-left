"""Deterministic real-native preliminary site feasibility before procedural city.
All translations at one-block resolution within sampled survey and ring, all
cardinal orientations that fit. Explicit budgets are design policy, not proof
of final grading. Decline when no feasible sampled site; no forced ocean fill.
"""
import argparse,collections,heapq,json,math,pathlib
from array import array
from city_geometry import canonical,sha,stable,rect
from terrain_city14 import choose
from secondary_loops11 import augment
from qualify_profiles import audit
def read_profile(path):
 raw=path.read_bytes();d=json.loads(raw)
 assert d['schema_version']==1 and d['generator_type']=='minecraft:noise' and not d['generate_structures'] and d['generator_identity'] and d['native_worldgen_nbt_sha256']
 x,X,z,Z=d['profile_bounds'];w=X-x+1;h=Z-z+1;N=w*h
 H=array('h',[0])*N;D=array('h',[0])*N;seen=bytearray(N);bridgeable=bytearray(N);biomes=collections.Counter()
 for k,c in d['chunks'].items():
  cx,cz=map(int,k.split(','))
  wet_states=c.get('surface_wet_states');assert wet_states is None or len(wet_states)==len(c['columns'])
  for idx,row in enumerate(c['columns']):
   lx,lz,y,state,top,water,support=row[:7];xx=cx*16+lx;zz=cz*16+lz
   if not x<=xx<=X or not z<=zz<=Z:raise ValueError('profile contains out-of-bounds data')
   i=(zz-z)*w+xx-x;assert not seen[i];seen[i]=1;H[i]=y
   D[i]=max(0,water+1-y) if water is not None and water>y else 0
   bridgeable[i]=bool(D[i] and (wet_states is None or wet_states[idx]=='minecraft:water[level=0]'))
  if 'surface_biomes' in c:
   assert len(c['surface_biomes'])==len(c['columns']);biomes.update(c['surface_biomes'])
 assert all(seen) and len(seen)==d['sampled_columns']
 return {'world_seed':d['world_seed'],'digest':sha(raw),'bounds':d['profile_bounds'],'width':w,'height':h,'H':H,'depth':D,'bridgeable':bridgeable,'native_biome_counts':dict(biomes)}
class Integral:
 def __init__(self,S,fn):
  w,h=S['width'],S['height'];stride=w+1;self.w=w;self.h=h;self.stride=stride;I=array('q',[0])*((w+1)*(h+1))
  for z in range(h):
   run=0
   for x in range(w):
    run+=fn(x,z);i=(z+1)*stride+x+1;I[i]=run+I[i-stride]
  self.I=I
 def total(self,b):
  x,X,z,Z=b;s=self.stride;I=self.I
  return I[(Z+1)*s+X+1]-I[z*s+X+1]-I[(Z+1)*s+x]+I[z*s+x]
def world_point(u,v,x,z,w,h,o):
 if o==0:return (x+u,z+v)
 if o==1:return (x+h-1-v,z+u)
 if o==2:return (x+w-1-u,z+h-1-v)
 return (x+v,z+w-1-u)
def world_box(b,x,z,w,h,o):
 a,A,c,C=b;q=[world_point(u,v,x,z,w,h,o) for u in (a,A) for v in (c,C)]
 return [min(t[0] for t in q),max(t[0] for t in q),min(t[1] for t in q),max(t[1] for t in q)]
def local_pad_suitability(S,radius=16,max_relief=16,max_wet=.01):
 """Every survey coordinate's centered 33x33 local pad native suitability.
 Sliding monotonic min/max deques are O(columns), not nested 33x33 scans.
 Quality proxy only; site selection still must confirm exact route and pads."""
 W,L=S['width'],S['height'];H=S['H'];wet=Integral(S,lambda x,z:int(S['depth'][z*W+x]>0))
 rowmin=array('h',[0])*(W*L);rowmax=array('h',[0])*(W*L)
 def extrema(seq):
  lo=collections.deque();hi=collections.deque();vals=[]
  for i,v in enumerate(seq):
   while lo and lo[-1][1]>=v:lo.pop()
   while hi and hi[-1][1]<=v:hi.pop()
   lo.append((i,v));hi.append((i,v))
   while lo[0][0]<i-2*radius:lo.popleft()
   while hi[0][0]<i-2*radius:hi.popleft()
   if i>=2*radius:vals.append((i-radius,lo[0][1],hi[0][1]))
  return vals
 for z in range(L):
  for x,a,b in extrema(H[z*W:(z+1)*W]):rowmin[z*W+x]=a;rowmax[z*W+x]=b
 ok=bytearray(W*L);relief=array('h',[0])*(W*L)
 for x in range(radius,W-radius):
  mins=extrema(rowmin[z*W+x] for z in range(L));maxs=extrema(rowmax[z*W+x] for z in range(L))
  for (z,a,_),(zz,_,b) in zip(mins,maxs):
   assert z==zz;d=b-a;relief[z*W+x]=d
   n=(2*radius+1)**2;wet_fraction=wet.total([x-radius,x+radius,z-radius,z+radius])/n
   ok[z*W+x]=d<=max_relief and wet_fraction<=max_wet
 return ok,relief
def owned_box_checker(S,owned):
 """Integral over actual Cycle owned chunks, O(1) per candidate box."""
 if owned is None:return lambda b:True
 x,X,z,Z=S['bounds'];cx,CX,cz,CZ=x//16,X//16,z//16,Z//16
 width=CX-cx+1;depth=CZ-cz+1
 sample={'width':width,'height':depth}
 integral=Integral(sample,lambda a,b:int((cx+a,cz+b) in owned))
 def contains(b):
  x,X,z,Z=b;a,A,c,C=x//16-cx,X//16-cx,z//16-cz,Z//16-cz
  if not (0<=a<=A<width and 0<=c<=C<depth):return False
  return integral.total([a,A,c,C])==(A-a+1)*(C-c+1)
 return contains

def search(S,w,h,rural,ring,budgets,limit,owned_chunks=None):
 H,D=S['H'],S['depth'];W,L=S['width'],S['height'];sx,_,sz,_=S['bounds']
 wet=Integral(S,lambda x,z:int(D[z*W+x]>0))
 volume=Integral(S,lambda x,z:D[z*W+x])
 elev=Integral(S,lambda x,z:H[z*W+x])
 elev2=Integral(S,lambda x,z:H[z*W+x]**2)
 pad_ok,pad_relief=local_pad_suitability(S)
 developable=Integral(S,lambda x,z:pad_ok[z*W+x])
 rough=Integral(S,lambda x,z:sum(abs(H[z*W+x]-H[zz*W+xx]) for xx,zz in ((x+1,z),(x,z+1)) if xx<W and zz<L))
 N=w*h;M=w*(h-rural);U=w*rural;count=0;passes=0;best=None;best_main=None;best_total=None;selected={};owned_box=owned_box_checker(S,owned_chunks)
 for o in range(4):
  width,height=(w,h) if o%2==0 else (h,w)
  if width+2*ring>W or height+2*ring>L:continue
  for x in range(ring,W-width-ring+1):
   for z in range(ring,L-height-ring+1):
    full=world_box([0,w-1,0,h-1],x,z,w,h,o)
    if not owned_box([full[0]+sx,full[1]+sx,full[2]+sz,full[3]+sz]):continue
    count+=1;main=world_box([0,w-1,0,h-rural-1],x,z,w,h,o)
    wfull=wet.total(full);wmain=wet.total(main);wrural=wfull-wmain
    ffull=wfull/N;fmain=wmain/M;frural=wrural/U;dm=developable.total(main);dr=developable.total(full)-dm;mp=dm/M;rp=dr/U;vol=volume.total(full);mean=elev.total(main)/M;std=math.sqrt(max(0,elev2.total(main)/M-mean**2));edge=rough.total(main)/(2*M)
    # Water reclamation proxy is minimum fill to local standing water+1,
    # not a blanket flatten command. Relief and local slope proxy separate.
    item={'origin':[x+sx,z+sz],'orientation':o*90,'world_bounds':[full[0]+sx,full[1]+sx,full[2]+sz,full[3]+sz],'main_bounds':[main[0]+sx,main[1]+sx,main[2]+sz,main[3]+sz],'whole_wet_fraction':ffull,'main_wet_fraction':fmain,'rural_wet_fraction':frural,'minimum_water_fill_proxy_blocks':vol,'minimum_water_fill_proxy_per_column':vol/N,'main_native_relief_stdev':std,'main_mean_cardinal_height_delta':edge,'main_local_developable_fraction':mp,'rural_local_developable_fraction':rp}
    bad=[]
    for k,v,bkey in [('whole_wet_fraction',ffull,'max_whole_wet'),('main_wet_fraction',fmain,'max_main_wet'),('rural_wet_fraction',frural,'max_rural_wet'),('minimum_water_fill_proxy_per_column',vol/N,'max_water_fill_per_column'),('main_native_relief_stdev',std,'max_main_relief_stdev'),('main_mean_cardinal_height_delta',edge,'max_main_average_slope')]:
     if v>budgets[bkey]:bad.append(k)
    if mp<budgets['min_main_local_developable']:bad.append('main_local_developable_fraction')
    if rp<budgets['min_rural_local_developable']:bad.append('rural_local_developable_fraction')
    item['rejected_by']=bad
    score=100*fmain+40*ffull+20*frural+2*vol/N+1.7*std+1.5*edge+22*(1-mp)+8*(1-rp)
    key=(score,stable(S['world_seed'],'site',x+sx,z+sz,o))
    if best is None or key<best[0]:best=(key,item)
    if best_main is None or (fmain,ffull)<best_main[0]:best_main=((fmain,ffull),item)
    if best_total is None or (ffull,fmain)<best_total[0]:best_total=((ffull,fmain),item)
    if not bad:passes+=1
    # Preserve spatially distinct candidates in 32x32 origin cells, even when
    # thousands of adjacent translations share almost identical score.
    bucket=(o,x//64,z//64)
    if bucket not in selected or key<selected[bucket][0]:selected[bucket]=(key,item)
 shortlist=[q[1] for q in sorted(selected.values(),key=lambda q:q[0])[:limit]]
 return {'candidate_count':count,'budget_pass_count':passes,'candidate_resolution_blocks':1,'best_score_site':best[1] if best else None,'minimum_main_wet_site':best_main[1] if best_main else None,'minimum_whole_wet_site':best_total[1] if best_total else None,'shortlist':shortlist}
def layout(S,site,w,h,rural,budgets):
 x,z=site['origin'];o=site['orientation']//90;sx,_,sz,_=S['bounds'];W=S['width'];H0=S['H'];D0=S['depth'];H={};WET=set();dep={}
 for u in range(w):
  for v in range(h):
   a,b=world_point(u,v,x,z,w,h,o);idx=(b-sz)*W+a-sx;H[u,v]=H0[idx]
   if D0[idx]:WET.add((u,v));dep[u,v]=D0[idx]
 # Seed is deterministic and explicitly bound to chosen site identity.
 seed=stable(S['world_seed'],'site-layout',x,z,o,w,h,rural)
 B=[0,w-1,0,h-1];d=augment(choose(B,seed,H,WET,rural),H,seed);r=audit(d,H,WET)
 P=set().union(*(rect(p['bounds']) for p in d['plots']));R=set(map(tuple,d['road_cells']))
 r.update(parcel_wet_fraction=len(P&WET)/len(P),road_wet_fraction=len(R&WET)/len(R),minimum_parcel_and_road_water_fill_proxy_blocks=sum(dep.get(q,0) for q in P|R))
 bad=[]
 for k,bkey in [('parcel_wet_fraction','max_parcel_wet'),('road_wet_fraction','max_road_wet'),('minimum_parcel_and_road_water_fill_proxy_blocks','max_road_parcel_water_fill_blocks')]:
  if r[k]>budgets[bkey]:bad.append(k)
 return d,r,bad,seed
def transform(d,site,w,h):
 x,z=site['origin'];o=site['orientation']//90
 pt=lambda p:world_point(*p,x,z,w,h,o);box=lambda p:world_box(p,x,z,w,h,o)
 d={**d,'bounds':box(d['bounds']),'main_zone':box(d['main_zone']),'rural_zone':box(d['rural_zone']),'plaza_bounds':box(d['plaza_bounds']),'nodes':{k:pt(v) for k,v in d['nodes'].items()},'parks':[{**p,'bounds':box(p['bounds'])} for p in d['parks']]}
 dirs=['north','east','south','west']
 d['plots']=[{**p,'bounds':box(p['bounds']),'entrance_side':dirs[(dirs.index(p['entrance_side'])+o)%4],'approach_anchor':pt(p['approach_anchor'])} for p in d['plots']]
 d['paths']=[{**p,'anchors':[pt(q) for q in p['anchors']]} for p in d['paths']]
 for k in ('road_cells','primary_core','primary_edge'):d[k]=sorted(pt(q) for q in d[k])
 return d
DEFAULT={'max_whole_wet':.18,'max_main_wet':.12,'max_rural_wet':.30,'max_water_fill_per_column':2.0,'max_main_relief_stdev':12.0,'min_main_local_developable':.60,'min_rural_local_developable':.30,'max_main_average_slope':2.5,'max_parcel_wet':.025,'max_road_wet':.05,'max_road_parcel_water_fill_blocks':18000}
def run(path,w,h,rural,ring,budgets,limit):
 S=read_profile(path);r=search(S,w,h,rural,ring,budgets,limit);r.update({'world_seed':S['world_seed'],'source_profile_sha256':S['digest'],'profile_bounds':S['bounds'],'native_surface_biome_counts':S['native_biome_counts'],'budgets':budgets,'width':w,'length':h,'rural_depth':rural,'ring':ring,'status':'declined: no site in surveyed bounds passed design budgets','layout_attempts':[],'production_qualification':False})
 for site in r['shortlist']:
  try:d,metrics,bad,seed=layout(S,site,w,h,rural,budgets)
  except (ValueError,AssertionError) as exc:r['layout_attempts'].append({'site':site,'status':'failed preliminary layout','reason':str(exc)});continue
  r['layout_attempts'].append({'site':site,'metrics':metrics,'rejected_by':bad})
  if bad:continue
  d=transform(d,site,w,h);d.update(world_seed=S['world_seed'],feature_seed=seed,terrain_source_sha256=S['digest'],terrain_source_mode='actual-native-profile',site=site,generator_version='wwl-preliminary-gentle-site-v17')
  r.update(status='preliminary site and occupancy budgets passed; final shared terrain and physical structures NOT qualified',selected_site=site,plan_sha256=sha(canonical(d)));return r,d
 if r['shortlist']:r['status']='declined: shortlisted sites failed exact preliminary layout/occupancy budgets'
 return r,None
def main():
 p=argparse.ArgumentParser();p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--width',type=int,default=500);p.add_argument('--length',type=int,default=750);p.add_argument('--rural-depth',type=int,default=250);p.add_argument('--ring',type=int,default=48);p.add_argument('--budget-json',type=pathlib.Path);p.add_argument('--max-layout-attempts',type=int,default=4);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args();assert a.width>0 and a.length>a.rural_depth>0 and a.ring>=0 and a.max_layout_attempts>0
 b=DEFAULT|json.loads(a.budget_json.read_text()) if a.budget_json else DEFAULT
 assert set(b)==set(DEFAULT) and all(isinstance(v,(float,int)) and v>=0 for v in b.values())
 r,d=run(a.profile,a.width,a.length,a.rural_depth,a.ring,b,a.max_layout_attempts)
 a.out.mkdir(exist_ok=False,parents=True);(a.out/'site-qualification.json').write_bytes(canonical(r))
 if d:(a.out/'preliminary-layout.json').write_bytes(canonical(d))
 print(json.dumps({k:r.get(k) for k in ('world_seed','candidate_count','budget_pass_count','status','selected_site','minimum_main_wet_site','minimum_whole_wet_site','plan_sha256')},indent=2))
if __name__=='__main__':main()
