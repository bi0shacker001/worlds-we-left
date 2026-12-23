"""Combined spatial proof and planned civic green reservations. Exact dry
supports and grade checks, not overall terrain-confirmed or generation."""
import argparse,collections,json,math,pathlib,random,statistics
from irregular_graph19 import prepare,CUT
from gentle_site17 import read_profile
from city_geometry import rect,adj,stable,canonical,sha
def run(S,main,rural):
 site=main['site'];LH,LW,mc,rc,f=prepare(S,site,site['width'],site['length'],site['rural_depth']);H={f(q):y for q,y in LH.items()};wet={f(q) for q in LW}
 plots=main['plots']+rural['plots'];assert len(plots)>=0;P=set();G={}
 for p in plots:
  m=rect(p['bounds']);assert not m&P and not m&wet;P|=m
  for q in m:assert abs(H[q]-p['ground_y'])<=CUT;G[q]=p['ground_y']
 R={(x,z):y for x,z,y in rural['road_columns']};assert not set(R)&P and not set(R)&wet
 assert all(abs(H[q]-y)<=CUT for q,y in R.items())
 for p in plots:
  assert len(p['gate_or_door'])==len(p['exterior_landing'])==2
  assert all(G[tuple(q)]==p['ground_y'] for q in p['gate_or_door'])
  assert all(R[tuple(q)]==p['ground_y'] for q in p['exterior_landing'])
 bridge=rural['bridge'];B={tuple(q):bridge['deck_y'] for q in bridge['deck_columns']};assert not set(B)&P;assert all(R.get(q,y)==y for q,y in B.items())
 road=R|B;D={'north':(0,-1),'east':(1,0),'south':(0,1),'west':(-1,0)}
 stairs=rural['stair_reservations'];se=set()
 for s in stairs:
  x,y,z=s['position'];dx,dz=D[s['facing']];q=(x,z);n=(x+dx,z+dz);assert road[q]==y-1 and road[n]==y
  se.add(frozenset((q,n)))
 bad=[(q,t) for q,y in road.items() for t in adj(q) if t in road and road[t]!=y and frozenset((q,t)) not in se]
 assert not bad,bad[:3]
 seen={next(iter(road))};todo=list(seen)
 for q in todo:
  for t in adj(q):
   if t in road and t not in seen:seen.add(t);todo.append(t)
 assert seen==set(road),('disconnected road supports',len(road)-len(seen))
 # Allocate real central civic square (49x45) from remaining ground, not
 # fictional coordinates. Exact same-grade two-wide threshold and connectors.
 A0=rect(site['main_bounds']);cx=(site['main_bounds'][0]+site['main_bounds'][1])/2;cz=(site['main_bounds'][2]+site['main_bounds'][3])/2
 rng=random.Random(stable(S['world_seed'],'civic-plaza',site['origin']));F=[]
 for q,y in R.items():
  if q not in A0:continue
  for dx,dz in ((1,0),(-1,0),(0,1),(0,-1)):
   tx,tz=(0,1) if dx else (1,0);t=(q[0]+tx,q[1]+tz)
   if R.get(t)!=y or (q[0]+dx,q[1]+dz) in road or (t[0]+dx,t[1]+dz) in road:continue
   F.append((q,y,dx,dz,tx,tz))
 F.sort(key=lambda v:math.dist(v[0],(cx,cz)))
 best=None
 anchored=rural.get('origin_plaza')
 if anchored:
  box=anchored['bounds'];M=rect(box);C=set(map(tuple,anchored['connector_columns']));y=anchored['ground_y']
  assert M<=A0 and not M&(P|road.keys()|wet) and C<=R.keys() and all(R[t]==y for t in C)
  assert any(t in M for q in C for t in adj(q))
  assert all(abs(H[t]-y)<=site.get('origin_grade_bound',16) for t in M)
  best=(0,box,M,C,y);F=[]
 for q,y,dx,dz,tx,tz in F[:1800]:
  for dist in (3,6,10):
   # Orient long public square frontage along road direction.
   for off in (12,24,36):
    first=(q[0]+dx*dist,q[1]+dz*dist);last=(first[0]+dx*44,first[1]+dz*44);a=(first[0]-tx*off,first[1]-tz*off);b=(last[0]+tx*(48-off),last[1]+tz*(48-off));box=[min(a[0],b[0]),max(a[0],b[0]),min(a[1],b[1]),max(a[1],b[1])]
    c=(sum(box[:2])/2,sum(box[2:])/2)
    if any(v not in A0 or v in P or v in road or v in wet or abs(H[v]-y)>CUT for v in ((box[0],box[2]),(box[0],box[3]),(box[1],box[2]),(box[1],box[3]))):continue
    M=rect(box)
    if M&P or M&road.keys() or M&wet or any(abs(H[t]-y)>CUT for t in M):continue
    conn={(q[0]+dx*j+tx*k,q[1]+dz*j+tz*k) for j in range(1,dist) for k in (-1,0,1,2)}
    if conn&P or conn&wet or conn&M or any(t not in H or abs(H[t]-y)>CUT or (t in road and road[t]!=y) for t in conn):continue
    if any(t in road and road[t]!=y for p in conn|M for t in adj(p)):continue
    score=math.dist(c,(cx,cz))+sum(abs(H[t]-y) for t in M)/len(M)*3
    if best is None or score<best[0]:best=(score,box,M,conn,y)
  if best is not None and math.dist(q,(cx,cz))>best[0]+65:break
 plaza=None
 if best:
  _,box,M,C,y=best;plaza={'bounds':box,'ground_y':y,'connector_columns':sorted(C),'max_native_delta':max(abs(H[t]-y) for t in M),'area':len(M),'status':'origin-anchored public square and flush connector' if anchored else 'reserved public square support only; fountain/portal/market/welcome shaft planning pending'}
  P|=M;G.update({q:y for q in M});R.update({q:y for q in C});road.update({q:y for q in C|M})
 # Native greenways: choose six connected irregular dry-slope areas abutting
 # road clear of all built reservations, leave their elevations native.
 parks=[];reserved=set();candidates=sorted(road,key=lambda q:stable(S['world_seed'],'greenway',q))
 for q in candidates:
  if len(parks)>=6:break
  if any(math.dist(q,p['entry'])<70 for p in parks):continue
  A={t for t in rect([q[0]-13,q[0]+13,q[1]-13,q[1]+13]) if t in H and t not in wet and t not in P and t not in road and t not in reserved}
  seed=next((t for t in adj(q) if t in A),None)
  if seed is None:continue
  seen={seed};todo=[seed]
  for t in todo:
   for u in adj(t):
    if u in A and u not in seen:seen.add(u);todo.append(u)
  if len(seen)<220:continue
  reserved|=seen;parks.append({'entry':q,'cells':sorted(seen),'status':'native greenway reservation; landscape design and grade blend pending'})
 # Independent whole-wet-pool connectivity check with just bridge piles.
 # River/drainage may naturally occur in several components. A successful
 # pier placement must not increase number of connected water components.
 piles={(x,z) for x,z,y,Y in bridge['piles']}
 def ccount(C):
  C=set(C);n=0
  while C:
   todo=[C.pop()];n+=1
   for q in todo:
    for t in adj(q):
     if t in C:C.remove(t);todo.append(t)
  return n
 wet_before=ccount(wet);wet_after=ccount(wet-piles)
 assert wet_after<=wet_before
 return {'source_profile_sha256':S['digest'],'world_seed':S['world_seed'],'bounds':site['world_bounds'],'main_zone':site['main_bounds'],'site':site,'stage':'irregular exact reservation proof; not terrain-confirmed','plots':plots,'road_columns':[[x,z,y] for (x,z),y in sorted(R.items())],'bridge':bridge,'stair_reservations':stairs,'plaza':plaza,'parks':parks,'grade_support_columns':[[x,z,y] for (x,z),y in sorted(G.items())],'audit':{'plots':len(plots),'exact_paired_door_landings':len(plots),'road_columns':len(R),'connected_road_components':1,'road_grade_discontinuities':0,'road_parcel_overlap':0,'max_road_native_cut_fill':max(abs(H[q]-y) for q,y in R.items()),'max_parcel_native_cut_fill':max(abs(H[q]-y) for q,y in G.items()),'native_water_columns':len(wet),'open_water_columns':len(wet-piles),'native_water_components_before':wet_before,'native_water_components_after_pile_reservations':wet_after,'parks':len(parks),'plaza_reserved':plaza is not None,'unallocated_native_columns':len(set(H)-P-set(R)-set(B))},'qualification':False,'reason':'whole grade blend, civic program, walls, terrain confirmation, native structures still pending'}
def main():
 p=argparse.ArgumentParser();p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--main',type=pathlib.Path,required=True);p.add_argument('--rural',type=pathlib.Path,required=True);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
 S=read_profile(a.profile);m=json.loads(a.main.read_text());r=json.loads(a.rural.read_text());assert S['digest']==m['source_profile_sha256']==r['source_profile_sha256']
 d=run(S,m,r);d['source_main_sha256']=sha(a.main.read_bytes());d['source_rural_sha256']=sha(a.rural.read_bytes());a.out.write_bytes(canonical(d));print(json.dumps(d['audit'],indent=2));print('plaza',d['plaza']['bounds'] if d['plaza'] else None)
if __name__=='__main__':main()
