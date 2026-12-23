"""Spatial feasibility alternative on a rectangular-site-declined donor.
Exact dry four-wide grade corridors and native cut/fill bound ±12.
Preliminary graph/capacity only, not an emitted or approved city."""
import argparse,collections,heapq,json,math,pathlib,statistics
from gentle_site17 import read_profile,local_pad_suitability
from site_search12 import world_point
from city_geometry import rect,adj,stable,canonical,sha
CUT=12;STEP=8
def components(S):
 rest=set(S);out=[]
 while rest:
  q=min(rest);rest.remove(q);todo=[q]
  for p in todo:
   for t in adj(p):
    if t in rest:rest.remove(t);todo.append(t)
  out.append(set(todo))
 return sorted(out,key=lambda p:(-len(p),min(p)))
def interval(mask,H,wet):
 if not mask or any(q not in H or q in wet for q in mask):return None
 lo=max(H[q]-CUT for q in mask);hi=min(H[q]+CUT for q in mask)
 return (max(-60,lo),min(280,hi)) if lo<=hi else None
def contains(I,y):return I is not None and I[0]<=y<=I[1]
def pad(q):return rect([q[0]-1,q[0]+2,q[1]-1,q[1]+2])
def edge(a,b):
 x,z=a;X,Z=b;dx=X-x;dz=Z-z;assert abs(dx)+abs(dz)==STEP
 if dx:
  whole=rect([min(x,X)-1,max(x,X)+2,z-1,z+2]);left={q for q in whole if (q[0]<x+STEP//2 if dx>0 else q[0]>x-STEP//2)}
 else:
  whole=rect([x-1,x+2,min(z,Z)-1,max(z,Z)+2]);left={q for q in whole if (q[1]<z+STEP//2 if dz>0 else q[1]>z-STEP//2)}
 return left,whole-left
def graph(H,wet,w,h):
 nodes={}
 for x in range(12,w-12,STEP):
  for z in range(12,h-12,STEP):
   q=x,z;I=interval(pad(q),H,wet)
   if I:nodes[q]=I
 links={}
 for q in nodes:
  for dx,dz in ((STEP,0),(0,STEP),(-STEP,0),(0,-STEP)):
   t=q[0]+dx,q[1]+dz
   if t not in nodes:continue
   a,b=edge(q,t);I=interval(a,H,wet);J=interval(b,H,wet)
   if I and J and I[0]<=J[1]+1 and J[0]<=I[1]+1:links[q,t]=I,J
 return nodes,links
def route(nodes,links,H,existing,targets):
 pq=[];cost={};prev={}
 for q,y in sorted(existing.items()):
  k=(q,y);cost[k]=0;heapq.heappush(pq,(0,q,y))
 win=None
 while pq:
  d,q,y=heapq.heappop(pq);k=(q,y)
  if cost[k]!=d:continue
  if q in targets and q not in existing:win=k;break
  for dx,dz in ((STEP,0),(0,STEP),(-STEP,0),(0,-STEP)):
   t=q[0]+dx,q[1]+dz;ab=links.get((q,t))
   if not ab or not contains(ab[0],y):continue
   for yy in (y-1,y,y+1):
    if not contains(ab[1],yy) or (t in existing and existing[t]!=yy):continue
    K=(t,yy);d2=d+STEP+abs(H[t]-yy)*.55+abs(yy-y)*1.5
    if d2<cost.get(K,1e12):cost[K]=d2;prev[K]=k;heapq.heappush(pq,(d2,t,yy))
 if win is None:return None
 p=win;out=[p]
 while p in prev:p=prev[p];out.append(p)
 out.reverse()
 return out if len({q for q,y in out})==len(out) else None
def commit(path,network,road,stairs,H,wet):
 add={};next_stairs=[]
 for (q,y),(t,Y) in zip(path,path[1:]):
  a,b=edge(q,t)
  for v,g in [(v,y) for v in a]+[(v,Y) for v in b]:
   if (v in road and road[v]!=g) or (v in add and add[v]!=g) or v in wet or abs(H[v]-g)>CUT:return False
   add[v]=g
  if y!=Y:
   assert abs(y-Y)==1
   dx=t[0]-q[0];dz=t[1]-q[1];lo,hi=(a,b) if y<Y else (b,a)
   direction=(dx//STEP,dz//STEP) if y<Y else (-dx//STEP,-dz//STEP)
   cross={v for v in lo if (v[0]+direction[0],v[1]+direction[1]) in hi}
   if len(cross)!=4:return False
   next_stairs.extend((v[0],min(y,Y)+1,v[1],direction) for v in sorted(cross))
 if any(q in network and network[q]!=y for q,y in path):return False
 trial=road|add;edges={frozenset(((x,z),(x+d[0],z+d[1]))) for x,y,z,d in stairs+next_stairs}
 if any(t in trial and trial[t]!=y and frozenset((q,t)) not in edges for q,y in add.items() for t in adj(q)):return False
 network.update(path);road.update(add);stairs.extend(next_stairs);return True
def prepare(S,site,w=500,h=750,rural=250):
 x,z=site['origin'];o=site['orientation']//90;sx,_,sz,_=S['bounds'];W=S['width'];H={};wet=set();good=set();ok,_=local_pad_suitability(S)
 f=lambda q:world_point(*q,x,z,w,h,o)
 for a in range(w):
  for b in range(h):
   u,v=f((a,b));idx=(v-sz)*W+u-sx;q=(a,b);H[q]=S['H'][idx]
   if S['depth'][idx]:wet.add(q)
   if ok[idx]:good.add(q)
 main={q for q in good if q[1]<h-rural}
 return H,wet,components(main),components(good-main),f
def anchored_start(site,H,wet,nodes,links,f,w,h,rural):
 """Reserve exact centered plaza before any road or parcel; dry-native fit only.
 Road graph stays off the plaza except an explicit flush, four-wide connector.
 """
 world=site['origin_plaza_bounds'];Qworld=rect(world);local={q for q in H if f(q) in Qworld}
 if len(local)!=len(Qworld) or any(q[1]>=h-rural or q in wet for q in local):
  raise ValueError("origin plaza requires engineered dry terrain")
 cap=site.get('origin_grade_bound',16)
 I=(max(-60,max(H[q]-cap for q in local)),min(280,min(H[q]+cap for q in local)))
 if I[0]>I[1]:raise ValueError("origin plaza relief requires engineered terrain")
 target=int(round(statistics.median(H[q] for q in local)))
 x0,x1=min(q[0] for q in local),max(q[0] for q in local)
 z0,z1=min(q[1] for q in local),max(q[1] for q in local)
 verge=local|{v for q in local for v in adj(q)}
 nodes={q:v for q,v in nodes.items() if not pad(q)&verge}
 links={k:v for k,v in links.items() if all(q in nodes for q in k) and not set.union(*edge(*k))&verge}
 choices=[]
 for q in sorted(nodes):
  x,z=q;C=None
  if x0-22<=x<=x0-3 and z0+1<=z<=z1-2:C=rect([x-1,x0-1,z-1,z+2])
  elif x1+3<=x<=x1+22 and z0+1<=z<=z1-2:C=rect([x1+1,x+2,z-1,z+2])
  elif z0-22<=z<=z0-3 and x0+1<=x<=x1-2:C=rect([x-1,x+2,z-1,z0-1])
  elif z1+3<=z<=z1+22 and x0+1<=x<=x1-2:C=rect([x-1,x+2,z1+1,z+2])
  if not C or C&local or not pad(q)<=C:continue
  K=interval(C,H,wet)
  if K is None:continue
  lo=max(K[0],I[0]);hi=min(K[1],I[1])
  if lo>hi:continue
  y=max(lo,min(hi,target));degree=sum((q,t) in links for t in ((x-STEP,z),(x+STEP,z),(x,z-STEP),(x,z+STEP)))
  if degree<1:continue
  score=len(C)+sum(abs(H[t]-y) for t in C)/len(C)*6+abs(y-target)*5-degree*2
  choices.append((score,q,y,C))
 if not choices:raise ValueError("origin plaza has no exact dry road connector")
 _,start,grade,C=min(choices,key=lambda a:(a[0],a[1],a[2]))
 plaza={'bounds':world,'ground_y':grade,'connector_columns':sorted(f(q) for q in C),'max_native_delta':max(abs(H[q]-grade) for q in local),'area':len(local),'status':'origin-anchored public square and flush connector'}
 return start,grade,{q:grade for q in C},nodes,links,plaza
def anchor_bridge(S,H,wet,nodes,links,network,road,stairs,districts,f,forbidden,existing):
 """Connect a missing buildable district BEFORE parcel packing. Native sea
 surface stays untouched; deterministic short bank-supported crossings only.
 """
 from irregular_bridge21 import fixed_route
 D=((1,0),(-1,0),(0,1),(0,-1));active=set(network);todo=list(active)
 for q in todo:
  for dx,dz in D:
   t=q[0]+dx*STEP,q[1]+dz*STEP
   if t not in active and (q,t) in links:active.add(t);todo.append(t)
 missing=[(zone,c) for zone,c in districts if not c&set(network)]
 if not missing:return None
 # Reachable dry lattice components, rank unconnected targets by usable main area.
 comp={};scores={};left=set(nodes)-active;cid=0
 while left:
  q=min(left);left.remove(q);group={q};todo=[q]
  for q in todo:
   for dx,dz in D:
    t=q[0]+dx*STEP,q[1]+dz*STEP
    if t in left and (q,t) in links:left.remove(t);group.add(t);todo.append(t)
  for q in group:comp[q]=cid
  scores[cid]=sum(len(c) for zone,c in missing if group&c and zone=='main')+sum(len(c)//3 for zone,c in missing if group&c and zone=='rural')
  cid+=1
 if not any(scores.values()):return None
 sx,_,sz,_=S['bounds'];W=S['width'];dep=S['depth'];C=[]
 for q in sorted(active & nodes.keys()):
  for dx,dz in D:
   tx,tz=-dz,dx
   for length in range(16,81,STEP):
    t=q[0]+dx*length,q[1]+dz*length
    if not scores.get(comp.get(t),0) or not contains(nodes[q],63) or not contains(nodes[t],63):continue
    rows=[{(q[0]+dx*j+tx*k,q[1]+dz*j+tz*k) for k in (-1,0,1,2)} for j in range(length+1)]
    wr=[i for i,r in enumerate(rows) if r&wet]
    if not wr or min(wr)<3 or max(wr)>length-3 or len(wr)>32 or wr!=list(range(min(wr),max(wr)+1)):continue
    deck=set().union(*rows[min(wr):max(wr)+1]);bank=set().union(*rows[:min(wr)],*rows[max(wr)+1:])|pad(q)|pad(t)
    if (deck|bank)&(forbidden|existing) or deck&bank or deck&road.keys():continue
    if any(v in wet or v not in H or abs(H[v]-63)>CUT or (v in road and road[v]!=63) for v in bank):continue
    if any(v not in wet and (H[v]>62 or abs(H[v]-63)>CUT) for v in deck):continue
    if any(H[u]+dep[(f(u)[1]-sz)*W+f(u)[0]-sx]-1!=62 for u in deck&wet):continue
    kind=S.get("wet_kind")
    if kind is not None and any(kind[(f(u)[1]-sz)*W+f(u)[0]-sx]!=1 for u in deck&wet):continue
    distance=min(math.dist(q,n) for n in network)
    C.append((-scores[comp[t]],len(wr),distance+length,q,t,deck,bank))
 C.sort(key=lambda v:v[:5])
 for _,width,_,q,t,deck,bank in C[:48]:
  N=dict(network);R=dict(road);T=list(stairs)
  path=fixed_route(nodes,links,H,N,(q,63))
  if not path or not commit(path,N,R,T,H,wet|forbidden|existing):continue
  if any(v in R and R[v]!=63 for v in bank) or deck&R.keys():continue
  if any(v in R and R[v]!=63 for u in bank for v in adj(u) if v not in bank):continue
  R.update({v:63 for v in bank});N[t]=63
  if not pad(t)<=R.keys():continue
  return N,R,T,deck,[q,t],path
 return None
def run(S,site,w=500,h=750,rural=250):
 H,wet,mc,rc,f=prepare(S,site,w,h,rural);nodes,links=graph(H,wet,w,h)
 districts=[('main',c) for c in mc if len(c)>=3000]+[('rural',c) for c in rc if len(c)>=2500]
 plaza=None
 if site.get('origin_anchor') is not None:
  start,grade,road,nodes,links,plaza=anchored_start(site,H,wet,nodes,links,f,w,h,rural)
 else:
  if not districts:raise ValueError("no viable main district")
  startpool=set(nodes)&districts[0][1]
  if not startpool:raise ValueError("no viable road start")
  cent=(statistics.mean(q[0] for q in startpool),statistics.mean(q[1] for q in startpool));start=min(startpool,key=lambda p:(math.dist(p,cent),p))
  grade=max(nodes[start][0],min(nodes[start][1],H[start]));road={q:grade for q in pad(start)}
 network={start:grade};stairs=[];paths=[];connected=[];missing=[]
 for zone,c in districts:
  if set(network)&c:connected.append((zone,c));continue
  r=route(nodes,links,H,network,set(nodes)&c)
  if r and commit(r,network,road,stairs,H,wet):connected.append((zone,c));paths.append(r)
  else:missing.append((zone,len(c)))
 seed=stable(S['world_seed'],'irregular-grade-graph',site['origin'])
 B=set();banks=[]
 if plaza and missing:
  forbidden={q for q in H if f(q) in rect(plaza['bounds'])}
  for _ in range(2):
   added=anchor_bridge(S,H,wet,nodes,links,network,road,stairs,districts,f,forbidden,B)
   if not added:break
   network,road,stairs,deck,ends,approach=added;B|=deck;banks.extend(ends);paths.append(approach)
   # Route into the newly connected dry district before reserving parcels.
   connected=[];missing=[]
   for zone,c in districts:
    if set(network)&c:connected.append((zone,c));continue
    r=route(nodes,links,H,network,set(nodes)&c)
    if r and not any(edge(a,b)[0]&B or edge(a,b)[1]&B for (a,_),(b,_) in zip(r,r[1:])) and commit(r,network,road,stairs,H,wet|B):connected.append((zone,c));paths.append(r)
    else:missing.append((zone,len(c)))
   if not missing:break
 if not connected:raise ValueError('anchored plaza has no connected buildable district')
 for i in range(40 if plaza else 24):
  avail=set().union(*(c for _,c in connected))&set(nodes)-set(network)
  sample=sorted(avail,key=lambda q:stable(seed,'branch',i,q))[:96]
  if not sample:break
  q=max(sample,key=lambda p:(min(math.dist(p,t) for t in network),p))
  if min(math.dist(q,t) for t in network)<(20 if plaza else 25):break
  r=route(nodes,links,H,network,{t for t in avail if math.dist(t,q)<10})
  if r and commit(r,network,road,stairs,H,wet|B):paths.append(r)
 all_edges={frozenset(((x,z),(x+d[0],z+d[1]))) for x,y,z,d in stairs}
 bad=[(q,t) for q,y in road.items() for t in adj(q) if t in road and road[t]!=y and frozenset((q,t)) not in all_edges]
 assert not bad and not set(road)&wet and all(abs(H[q]-y)<=CUT for q,y in road.items())
 dirs=['north','east','south','west'];o=site['orientation']//90
 return {'source_profile_sha256':S['digest'],'world_seed':S['world_seed'],'site':site,'origin_plaza':plaza,'bridge':{'deck_columns':sorted(f(q) for q in B),'bank_endpoints':[f(q) for q in banks],'deck_y':63,'piles':[],'water_columns_beneath_deck':len(B&wet)},'stage':'spatial proof only, rectangular suitability still declined','native_main_developable_components':[len(c) for c in mc[:8]],'native_rural_developable_components':[len(c) for c in rc[:8]],'connected_patch_sizes':[(zone,len(c)) for zone,c in connected],'unconnected_patch_sizes':missing,'grade_state_nodes':len(nodes),'grade_state_directed_links':len(links),'arterial_path_count':len(paths),'road_support_columns':len(road),'road_stair_blocks':len(stairs),'road_grade_min':min(road.values()),'road_grade_max':max(road.values()),'road_max_cut_fill':max(abs(H[q]-y) for q,y in road.items()),'road_cut_fill_blocks':sum(abs(H[q]-y) for q,y in road.items()),'native_water_reserved_columns':len(wet),'road_grade_discontinuities':len(bad),'road_columns':[[*f(q),y] for q,y in sorted(road.items())],'stair_reservations':[{'position':[f((x,z))[0],y,f((x,z))[1]],'facing':dirs[(dirs.index({(1,0):'east',(-1,0):'west',(0,1):'south',(0,-1):'north'}[d])+o)%4]} for x,y,z,d in stairs],'paths':[[[f(q),y] for q,y in v] for v in paths],'qualification':False,'reason':'district connectors are only feasibility skeleton; no 92 parcel hard-grade packing, overall transition/harbor/drainage/native proof yet'}
def main():
 p=argparse.ArgumentParser();p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--site-report',type=pathlib.Path,required=True);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
 S=read_profile(a.profile);r=json.loads(a.site_report.read_text());assert S['digest']==r['source_profile_sha256'] and r['budget_pass_count']==0
 d=run(S,r['best_score_site']);a.out.write_bytes(canonical(d));print(json.dumps({k:v for k,v in d.items() if k not in ('road_columns','stair_reservations','paths')},indent=2))
if __name__=='__main__':main()
