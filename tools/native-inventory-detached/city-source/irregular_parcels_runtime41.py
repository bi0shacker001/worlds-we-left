"""Hard-grade parcel capacity on an exact dry arterial proof.
No physical structures or general city qualification. Frontage and pad directly
checked against actual native soil and chosen road grade."""
import argparse,collections,json,pathlib,random,statistics
from irregular_graph19 import prepare,interval,CUT
from gentle_site17 import read_profile
from site_search12 import world_point,world_box
from city_geometry import rect,adj,stable,canonical,sha
def pack(S,proof):
 site=proof['site'];w,h,rural=site['width'],site['length'],site['rural_depth'];main_depth=h-rural;H,wet,mc,rc,f=prepare(S,site,w,h,rural);x,z=site['origin'];o=site['orientation']//90
 def inv(q):
  a,b=q;a-=x;b-=z
  return (a,b) if o==0 else (b,h-1-a) if o==1 else (w-1-a,h-1-b) if o==2 else (w-1-b,a)
 road={inv((x,z)):y for x,z,y in proof['road_columns']};initial=set(road);stair={inv((p['position'][0],p['position'][2])) for p in proof['stair_reservations']}
 A=set().union(*(c for c in mc if len(c)>=3000));occupied={inv(q) for q in rect(proof['reserved_plaza']['bounds'])} if proof.get('reserved_plaza') else set();occupied|={inv(q) for q in proof.get('bridge',{}).get('deck_columns',[]) if inv(q) not in wet};parcels=[];rng=random.Random(stable(S['world_seed'],'irregular-frontages',site['origin']))
 frontage=[]
 for q,y in sorted(road.items()):
  if q[1]>=main_depth or q in stair:continue
  for dx,dz in ((1,0),(-1,0),(0,1),(0,-1)):
   tx,tz=(0,1) if dx else (1,0);t=(q[0]+tx,q[1]+tz)
   if t not in road or road[t]!=y or t in stair:continue
   if (q[0]+dx,q[1]+dz) in road or (t[0]+dx,t[1]+dz) in road:continue
   frontage.append((q,dx,dz,tx,tz,y))
 # Main program follows original density; rural explicitly remains unresolved.
 P=site['program'];program=[('pasture',P['pasture'],(36,44),(34,40)),('orchard',P['orchard'],(36,44),(32,40)),('crop',P['crop'],(30,38),(26,34)),('civic',P['civic'],(23,33),(20,28)),('home',P['home'],(15,21),(13,19)),('home',P['home'],(13,15),(11,13))]
 missing=[]
 for kind,n,wr,hr in program:
  for i in range(n):
   if kind=='home' and sum(p['kind']=='home' for p in parcels)>=P['home']:break
   found=False;W,D=rng.randint(*wr),rng.randint(*hr)
   for q,dx,dz,tx,tz,y in rng.sample(frontage,min(2600,len(frontage))):
    dist=rng.randint(3,12);offset=rng.randint(2,W-3)
    first=(q[0]+dx*dist,q[1]+dz*dist);last=(first[0]+dx*(D-1),first[1]+dz*(D-1))
    a=(first[0]-tx*offset,first[1]-tz*offset);b=(last[0]+tx*(W-offset-1),last[1]+tz*(W-offset-1))
    B=[min(a[0],b[0]),max(a[0],b[0]),min(a[1],b[1]),max(a[1],b[1])]
    cx,cz=(B[0]+B[1])//2,(B[2]+B[3])//2
    if (cx,cz) not in A or B[2]<0 or B[3]>=main_depth:continue
    if any(t not in H or t in occupied or t in road or t in wet or abs(H[t]-y)>CUT for t in ((B[0],B[2]),(B[0],B[3]),(B[1],B[2]),(B[1],B[3]),(cx,cz))):continue
    M=rect(B);buf=rect([B[0]-3,B[1]+3,B[2]-3,B[3]+3])
    if M&road.keys() or buf&occupied or any(t not in H or t in wet or abs(H[t]-y)>CUT for t in M):continue
    connector={(q[0]+dx*j+tx*k,q[1]+dz*j+tz*k) for j in range(1,dist) for k in (-1,0,1,2)}
    if connector&M or connector&occupied or any(t not in H or t in wet or abs(H[t]-y)>CUT or (t in road and road[t]!=y) for t in connector):continue
    if any(v in road and v not in connector and road[v]!=y for t in connector for v in adj(t)):continue
    door=[first,(first[0]+tx,first[1]+tz)]
    if not set(door)<=M:continue
    exterior=[(t[0]-dx,t[1]-dz) for t in door]
    if not set(exterior)<=connector:continue
    road.update({t:y for t in connector});occupied|=M
    side={(-1,0):'east',(1,0):'west',(0,-1):'south',(0,1):'north'}[dx,dz]
    dirs=['north','east','south','west'];side=dirs[(dirs.index(side)+o)%4]
    parcels.append({'name':f'{kind}-main-{len(parcels)+1}','zone':'main','kind':kind,'bounds':world_box(B,x,z,w,h,o),'ground_y':y,'entrance_side':side,'gate_or_door':[f(t) for t in door],'exterior_landing':[f(t) for t in exterior],'approach_columns':[f(t) for t in sorted(connector)],'max_native_cut_fill':max(abs(H[t]-y) for t in M)})
    found=True;break
   if not found:missing.append((kind,i+1))
 assert not set(road)&occupied and not (set(road)|occupied)&wet and all(abs(H[q]-y)<=CUT for q,y in road.items())
 return {'source_profile_sha256':S['digest'],'world_seed':S['world_seed'],'site':site,'stage':'irregular main parcel and road capacity only','plots':parcels,'missing_main_program':missing,'plot_counts':dict(collections.Counter(p['kind'] for p in parcels)),'road_columns':[[*f(q),y] for q,y in sorted(road.items())],'extra_road_support_columns':len(road)-len(initial),'max_road_cut_fill':max(abs(H[q]-y) for q,y in road.items()),'max_parcel_cut_fill':max(p['max_native_cut_fill'] for p in parcels),'median_structure_bbox_area':statistics.median((p['bounds'][1]-p['bounds'][0]+1)*(p['bounds'][3]-p['bounds'][2]+1) for p in parcels if p['kind'] in ('home','civic')),'dry_native_water_preserved':len(wet),'qualification':False,'reason':'rural connection/plots, whole-city terrain blend, actual structures and native proof pending'}
def main():
 p=argparse.ArgumentParser();p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--proof',type=pathlib.Path,required=True);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
 S=read_profile(a.profile);d=json.loads(a.proof.read_text());assert S['digest']==d['source_profile_sha256']
 r=pack(S,d);r['source_road_proof_sha256']=sha(a.proof.read_bytes());a.out.write_bytes(canonical(r));print(json.dumps({k:v for k,v in r.items() if k not in ('road_columns','plots')},indent=2))
if __name__=='__main__':main()
