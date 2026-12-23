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
def run(S,site,w=500,h=750,rural=250):
 H,wet,mc,rc,f=prepare(S,site,w,h,rural);nodes,links=graph(H,wet,w,h)
 districts=[('main',c) for c in mc if len(c)>=3000]+[('rural',c) for c in rc if len(c)>=2500]
 startpool=set(nodes)&districts[0][1];cent=(statistics.mean(q[0] for q in startpool),statistics.mean(q[1] for q in startpool));start=min(startpool,key=lambda p:(math.dist(p,cent),p))
 grade=max(nodes[start][0],min(nodes[start][1],H[start]));network={start:grade};road={q:grade for q in pad(start)};stairs=[];paths=[];connected=[];missing=[]
 for zone,c in districts:
  if set(network)&c:connected.append((zone,c));continue
  r=route(nodes,links,H,network,set(nodes)&c)
  if r and commit(r,network,road,stairs,H,wet):connected.append((zone,c));paths.append(r)
  else:missing.append((zone,len(c)))
 seed=stable(S['world_seed'],'irregular-grade-graph',site['origin'])
 for i in range(24):
  avail=set().union(*(c for _,c in connected))&set(nodes)-set(network)
  sample=sorted(avail,key=lambda q:stable(seed,'branch',i,q))[:96]
  if not sample:break
  q=max(sample,key=lambda p:(min(math.dist(p,t) for t in network),p))
  if min(math.dist(q,t) for t in network)<25:break
  r=route(nodes,links,H,network,{t for t in avail if math.dist(t,q)<10})
  if r and commit(r,network,road,stairs,H,wet):paths.append(r)
 all_edges={frozenset(((x,z),(x+d[0],z+d[1]))) for x,y,z,d in stairs}
 bad=[(q,t) for q,y in road.items() for t in adj(q) if t in road and road[t]!=y and frozenset((q,t)) not in all_edges]
 assert not bad and not set(road)&wet and all(abs(H[q]-y)<=CUT for q,y in road.items())
 dirs=['north','east','south','west'];o=site['orientation']//90
 return {'source_profile_sha256':S['digest'],'world_seed':S['world_seed'],'site':site,'stage':'spatial proof only, rectangular suitability still declined','native_main_developable_components':[len(c) for c in mc[:8]],'native_rural_developable_components':[len(c) for c in rc[:8]],'connected_patch_sizes':[(zone,len(c)) for zone,c in connected],'unconnected_patch_sizes':missing,'grade_state_nodes':len(nodes),'grade_state_directed_links':len(links),'arterial_path_count':len(paths),'road_support_columns':len(road),'road_stair_blocks':len(stairs),'road_grade_min':min(road.values()),'road_grade_max':max(road.values()),'road_max_cut_fill':max(abs(H[q]-y) for q,y in road.items()),'road_cut_fill_blocks':sum(abs(H[q]-y) for q,y in road.items()),'native_water_reserved_columns':len(wet),'road_grade_discontinuities':len(bad),'road_columns':[[*f(q),y] for q,y in sorted(road.items())],'stair_reservations':[{'position':[f((x,z))[0],y,f((x,z))[1]],'facing':dirs[(dirs.index({(1,0):'east',(-1,0):'west',(0,1):'south',(0,-1):'north'}[d])+o)%4]} for x,y,z,d in stairs],'paths':[[[f(q),y] for q,y in v] for v in paths],'qualification':False,'reason':'district connectors are only feasibility skeleton; no 92 parcel hard-grade packing, overall transition/harbor/drainage/native proof yet'}
def main():
 p=argparse.ArgumentParser();p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--site-report',type=pathlib.Path,required=True);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
 S=read_profile(a.profile);r=json.loads(a.site_report.read_text());assert S['digest']==r['source_profile_sha256'] and r['budget_pass_count']==0
 d=run(S,r['best_score_site']);a.out.write_bytes(canonical(d));print(json.dumps({k:v for k,v in d.items() if k not in ('road_columns','stair_reservations','paths')},indent=2))
if __name__=='__main__':main()
