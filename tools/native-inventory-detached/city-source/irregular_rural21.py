"""Hard-grade parcel capacity on an exact dry arterial proof.
No physical structures or general city qualification. Frontage and pad directly
checked against actual native soil and chosen road grade."""
import argparse,collections,json,pathlib,random,statistics
from irregular_graph19 import prepare,interval,CUT,graph,route,commit,pad
from gentle_site17 import read_profile
from site_search12 import world_point,world_box
from city_geometry import rect,adj,stable,canonical,sha
def pack(S,proof,main,bridge):
 site=proof['site'];H,wet,mc,rc,f=prepare(S,site);x,z=site['origin'];o=site['orientation']//90;w,h=500,750
 def inv(q):
  a,b=q;a-=x;b-=z
  return (a,b) if o==0 else (b,h-1-a) if o==1 else (w-1-a,h-1-b) if o==2 else (w-1-b,a)
 road={inv((x,z)):y for x,z,y in bridge['road_columns']};initial=set(road);stair={inv((p['position'][0],p['position'][2])) for p in bridge['stair_reservations']}
 A=set().union(*(c for c in rc if len(c)>=2500));occupied={inv(q) for p in main['plots'] for q in rect(p['bounds'])};fixed=set(occupied);parcels=[];rng=random.Random(stable(S['world_seed'],'irregular-rural-frontages',site['origin']))
 dirs=['north','east','south','west'];DIRMAP={'east':(1,0),'west':(-1,0),'north':(0,-1),'south':(0,1)}
 stairs=[]
 for p in bridge['stair_reservations']:
  a,y,b=p['position'];q=inv((a,b));direction=DIRMAP[dirs[(dirs.index(p['facing'])-o)%4]];stairs.append((q[0],y,q[1],direction))
 nodes,links=graph(H,wet|occupied,w,h);network={}
 for q in nodes:
  P=pad(q)
  if P<=road.keys() and len({road[t] for t in P})==1:network[q]=road[q]
 added_branches=0
 for i in range(20):
  avail=A&set(nodes)-set(network);sample=sorted(avail,key=lambda q:stable(S['world_seed'],'rural-branch',i,q))[:96]
  if not sample:break
  q=max(sample,key=lambda p:(min(__import__('math').dist(p,t) for t in network),p))
  if min(__import__('math').dist(q,t) for t in network)<25:break
  path=route(nodes,links,H,network,{t for t in avail if __import__('math').dist(t,q)<10})
  if path and commit(path,network,road,stairs,H,wet|occupied):added_branches+=1
 stair={(a,b) for a,y,b,d in stairs}
 frontage=[]
 for q,y in sorted(road.items()):
  if q[1]<500 or q in stair:continue
  for dx,dz in ((1,0),(-1,0),(0,1),(0,-1)):
   tx,tz=(0,1) if dx else (1,0);t=(q[0]+tx,q[1]+tz)
   if t not in road or road[t]!=y or t in stair:continue
   if (q[0]+dx,q[1]+dz) in road or (t[0]+dx,t[1]+dz) in road:continue
   frontage.append((q,dx,dz,tx,tz,y))
 # Main program follows original density; rural explicitly remains unresolved.
 program=[('pasture',4,(42,50),(40,48)),('civic',8,(21,30),(19,26)),('home',9,(15,20),(13,18))]
 missing=[]
 for kind,n,wr,hr in program:
  for i in range(n):
   found=False;W,D=rng.randint(*wr),rng.randint(*hr)
   for q,dx,dz,tx,tz,y in rng.sample(frontage,min(2600,len(frontage))):
    dist=rng.randint(3,12);offset=rng.randint(2,W-3)
    first=(q[0]+dx*dist,q[1]+dz*dist);last=(first[0]+dx*(D-1),first[1]+dz*(D-1))
    a=(first[0]-tx*offset,first[1]-tz*offset);b=(last[0]+tx*(W-offset-1),last[1]+tz*(W-offset-1))
    B=[min(a[0],b[0]),max(a[0],b[0]),min(a[1],b[1]),max(a[1],b[1])]
    cx,cz=(B[0]+B[1])//2,(B[2]+B[3])//2
    if (cx,cz) not in A or B[2]<500 or B[3]>=750:continue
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
    parcels.append({'name':f'{kind}-rural-{i+1}','zone':'rural','kind':kind,'bounds':world_box(B,x,z,w,h,o),'ground_y':y,'entrance_side':side,'gate_or_door':[f(t) for t in door],'exterior_landing':[f(t) for t in exterior],'approach_columns':[f(t) for t in sorted(connector)],'max_native_cut_fill':max(abs(H[t]-y) for t in M)})
    found=True;break
   if not found:missing.append((kind,i+1))
 assert not set(road)&occupied and not (set(road)|occupied)&wet and all(abs(H[q]-y)<=CUT for q,y in road.items())
 return {'source_profile_sha256':S['digest'],'world_seed':S['world_seed'],'site':site,'stage':'irregular rural parcel and road capacity only','plots':parcels,'missing_rural_program':missing,'new_local_rural_branches':added_branches,'plot_counts':dict(collections.Counter(p['kind'] for p in parcels)),'road_columns':[[*f(q),y] for q,y in sorted(road.items())],'extra_road_support_columns':len(road)-len(initial),'max_road_cut_fill':max(abs(H[q]-y) for q,y in road.items()),'max_parcel_cut_fill':max(p['max_native_cut_fill'] for p in parcels),'median_structure_bbox_area':statistics.median((p['bounds'][1]-p['bounds'][0]+1)*(p['bounds'][3]-p['bounds'][2]+1) for p in parcels if p['kind'] in ('home','civic')),'dry_native_water_preserved_except_bridge_pile_reservations':len(wet)-bridge['bridge']['pier_water_columns'],'bridge':bridge['bridge'],'stair_reservations':[{'position':[f((a,b))[0],y,f((a,b))[1]],'facing':dirs[(dirs.index({v:k for k,v in DIRMAP.items()}[d])+o)%4]} for a,y,b,d in stairs],'qualification':False,'reason':'combined exact terrain blend and actual structures/native proof pending; rural packing only'}
def main():
 p=argparse.ArgumentParser();p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--proof',type=pathlib.Path,required=True);p.add_argument('--main',type=pathlib.Path,required=True);p.add_argument('--bridge',type=pathlib.Path,required=True);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
 S=read_profile(a.profile);d=json.loads(a.proof.read_text());assert S['digest']==d['source_profile_sha256']
 main=json.loads(a.main.read_text());bridge=json.loads(a.bridge.read_text());assert main['source_profile_sha256']==bridge['source_profile_sha256']==S['digest'];r=pack(S,d,main,bridge);r['source_road_proof_sha256']=sha(a.proof.read_bytes());a.out.write_bytes(canonical(r));print(json.dumps({k:v for k,v in r.items() if k not in ('road_columns','plots')},indent=2))
if __name__=='__main__':main()
