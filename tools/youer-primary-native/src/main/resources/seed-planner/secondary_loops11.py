"""Optional exact geometry-only loop augmentation: desire lines between existing
destinations with significant network detour. Avoid parcels and duplicate routes.
No final terrain confirmation; seed-derived and deterministic."""
import argparse,collections,heapq,json,math,pathlib,random
from city_geometry import rect,adj,span
from city_geometry import stable,brush,perimeter,connected
from terrain_city11 import profile
from city_geometry import canonical,sha
def augment(d,H,seed,count=18):
 R=set(map(tuple,d['road_cells']));P=set().union(*(rect(p['bounds']) for p in d['plots']))
 P|=rect(d['plaza_bounds']);bounds=rect(d['bounds']);r=random.Random(stable(seed,'secondary'))
 core=set(map(tuple,d['primary_core']));minor_routes=[p for p in d['paths'] if p['class']=='minor'];major_routes=[p for p in d['paths'] if p['class']=='major']
 # Pick actual points along routes at approx 20-block intervals, not a grid.
 nodes=sorted(set(tuple(p['anchors'][i]) for p in major_routes for i in range(8,len(p['anchors'])-8,20)))
 boxes=collections.defaultdict(list)
 for q in nodes:boxes[q[0]//32,q[1]//32].append(q)
 def distance(s,t,limit):
  D={s:0};todo=collections.deque([s])
  while todo:
   p=todo.popleft();v=D[p]
   if p==t:return v
   if v>=limit:continue
   for n in adj(p):
    if n in R and n not in D:D[n]=v+1;todo.append(n)
  return limit+1
 # Major routes must not be bypassed by a nearby parallel minor strip.
 # Search exact center clearance from parcel mask and existing corridors,
 # except limited endpoint joining neighborhoods.
 def find(a,b):
  join=span(a,7)|span(b,7)
  loX=min(a[0],b[0])-22;hiX=max(a[0],b[0])+22;loZ=min(a[1],b[1])-22;hiZ=max(a[1],b[1])+22
  def legal(q):
   if not(loX<=q[0]<=hiX and loZ<=q[1]<=hiZ):return False
   sweep=span(q,2)
   if not sweep<=bounds or sweep&P:return False
   if q not in join and span(q,4)&R:return False
   return True
  pq=[(math.dist(a,b),0,a)];G={a:0};prev={}
  while pq:
   _,g,p=heapq.heappop(pq)
   if g!=G[p]:continue
   if p==b:break
   for q in adj(p):
    if q in (a,b) or legal(q):
     if q not in H or p not in H:continue
     # Low frequency planned terrain preference, no per-block RNG noise.
     w=1+abs(H[q]-H[p])*.8
     # Minor penalty for turning: balances steering toward broad paths.
     if p in prev and ((q[0]-p[0],q[1]-p[1])!=(p[0]-prev[p][0],p[1]-prev[p][1])):w+=.16
     z=g+w
     if z<G.get(q,1e12):G[q]=z;prev[q]=p;heapq.heappush(pq,(z+math.dist(q,b),z,q))
  if b not in G:return None
  p=b;out=[b]
  while p!=a:p=prev[p];out.append(p)
  out=out[::-1];C=brush(out);E=perimeter(C);S=C|E
  if S&P or not S<=bounds or (S&R)-join:return None
  if len(S-R)<60 or len(out)>1.9*math.dist(a,b):return None
  return out,S
 pairs=[]
 for a in nodes:
  for i in range(a[0]//32-3,a[0]//32+4):
   for j in range(a[1]//32-3,a[1]//32+4):
    for b in boxes[i,j]:
     if a>=b:continue
     L=math.dist(a,b)
     if 35<=L<=125:pairs.append((stable(seed,'pair',a,b),a,b,L))
 pairs.sort();out=[];seen=set()
 for _,a,b,L in pairs[:1400]:
  if any(math.dist(x,y)<12 for x in (a,b) for y in seen):continue
  dist=distance(a,b,round(L*2.0))
  if dist<L*1.6:continue
  result=find(a,b)
  if result is None:continue
  p,S=result
  if len(p)>=dist*.9:continue
  out.append({'name':f'Garden crosslink {len(out)+1}','class':'minor_loop','anchors':p,'new_cells':len(S-R),'existing_route_distance_lower_bound':dist,'new_centerline_length':len(p)-1});R|=S;seen.update((a,b))
  if len(out)==count:break
 assert connected(R) and not R&set().union(*(rect(p['bounds']) for p in d['plots']))
 d['paths']+=out;d['road_cells']=sorted(R);d['secondary_loop_audit']={'accepted':len(out),'new_cells':sum(p['new_cells'] for p in out),'minimum_detour_ratio':min((p['existing_route_distance_lower_bound']/p['new_centerline_length'] for p in out),default=None),'preliminary_only':True}
 return d
def main():
 p=argparse.ArgumentParser();p.add_argument('--source',type=pathlib.Path,required=True);p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args();d=json.loads(a.source.read_text());H,W,h,m=profile(a.profile,d['bounds'],d['world_seed']);assert h==d['terrain_source_sha256'];d=augment(d,H,d['world_seed']);a.out.mkdir(exist_ok=False,parents=True);(a.out/'preliminary-layout.json').write_bytes(canonical(d));print(d['secondary_loop_audit'],len(d['road_cells']))
if __name__=='__main__':main()
