"""Terrain-first useful crossing/loop candidates, no native or live writes.
Score new links by actual existing-route savings between nearby plot doors;
reserve dry approaches before shared terrain solver. Water remains native."""
import argparse,collections,heapq,json,math,pathlib
import irregular_graph19 as ig
from irregular_bridge21 import fixed_route
from gentle_site17 import read_profile
from city_geometry import adj,rect,canonical,sha
D=((1,0),(-1,0),(0,1),(0,-1));STEP=8
def bfs(start,mask):
 dist={start:0};q=collections.deque([start])
 while q:
  v=q.popleft()
  for t in adj(v):
   if t in mask and t not in dist:dist[t]=dist[v]+1;q.append(t)
 return dist
def run(S,P):
 site=P['site'];w,h=site['width'],site['length'];H,wet,mc,rc,f=ig.prepare(S,site,w,h,site['rural_depth']);x,z=site['origin'];o=site['orientation']//90
 def inv(q):
  a,b=q;a-=x;b-=z
  return (a,b) if o==0 else (b,h-1-a) if o==1 else (w-1-a,h-1-b) if o==2 else (w-1-b,a)
 forbidden={inv(q) for p in P['plots'] for q in rect(p['bounds'])}|{inv(q) for q in rect(P['plaza']['bounds'])}
 oldR={inv((x,z)):y for x,z,y in P['road_columns']};oldB={inv(q) for q in P['bridge']['deck_columns']};oldwalk=set(oldR)|oldB
 door=[inv(p['exterior_landing'][0]) for p in P['plots']]
 olddist=[bfs(q,oldwalk) for q in door]
 pairs=[(i,j,olddist[i][door[j]]) for i in range(len(door)) for j in range(i) if math.dist(door[i],door[j])<=180 and olddist[i].get(door[j],0)>=math.dist(door[i],door[j])*1.8]
 print('existing nearby high-detour pairs',len(pairs),flush=True)
 nodes,links=ig.graph(H,wet|forbidden|oldB,w,h)
 # Constrain route states wherever candidate traverses known road ownership.
 def restrict(I,mask):
  v={oldR[q] for q in mask if q in oldR}
  if len(v)>1:return None
  if not v:return I
  y=next(iter(v));return (y,y) if ig.contains(I,y) else None
 nodes={q:J for q,I in nodes.items() if (J:=restrict(I,ig.pad(q)))}
 L={}
 for (q,t),(I,J) in links.items():
  if q not in nodes or t not in nodes:continue
  a,b=ig.edge(q,t);I=restrict(I,a);J=restrict(J,b)
  if I and J:L[q,t]=I,J
 links=L
 network={}
 for q in nodes:
  pad=ig.pad(q)
  if pad<=oldR.keys() and len({oldR[t] for t in pad})==1:network[q]=oldR[q]
 print('existing grade-network nodes',len(network),'candidate nodes',len(nodes),flush=True)
 # Shortest dry lattice approach estimates before costly exact grade route.
 near={q:(0,q) for q in network};heap=[(0,q,q) for q in network];heapq.heapify(heap)
 while heap:
  d,q,a=heapq.heappop(heap)
  if near[q]!=(d,a) or d>=64:continue
  for dx,dz in D:
   t=q[0]+dx*STEP,q[1]+dz*STEP
   if (q,t) not in links:continue
   if (d+STEP,a)<near.get(t,(1e9,(0,0))):near[t]=(d+STEP,a);heapq.heappush(heap,(d+STEP,t,a))
 sx,_,sz,_=S['bounds'];W=S['width'];dep=S['depth'];cand=[]
 cache={}
 def anchor_dist(q):
  if q not in cache:cache[q]=bfs(q,oldwalk)
  return cache[q]
 for q in sorted(near):
  for dx,dz in ((1,0),(0,1)):
   for length in range(16,81,STEP):
    t=q[0]+dx*length,q[1]+dz*length
    if t not in near:continue
    tx,tz=-dz,dx
    rows=[{(q[0]+dx*j+tx*k,q[1]+dz*j+tz*k) for k in (-1,0,1,2)} for j in range(length+1)]
    wetrows=[j for j,r in enumerate(rows) if r&wet]
    if not wetrows or min(wetrows)<3 or max(wetrows)>length-3 or len(wetrows)>32 or wetrows!=list(range(min(wetrows),max(wetrows)+1)):continue
    deck=set().union(*rows[min(wetrows):max(wetrows)+1]);banks=set().union(*rows[:min(wetrows)],*rows[max(wetrows)+1:])
    if (deck|banks)&(forbidden|oldB):continue
    kind=S.get('wet_kind')
    if kind is not None and any(kind[(f(v)[1]-sz)*W+f(v)[0]-sx]!=1 for v in deck&wet):continue
    wl=[]
    for v in deck&wet:
     a,b=f(v);wl.append(H[v]+dep[(b-sz)*W+a-sx]-1)
    y=max(wl)+1
    if y!=P['bridge']['deck_y'] or not ig.contains(nodes[q],y) or not ig.contains(nodes[t],y):continue
    if any(v in wet or abs(H[v]-y)>ig.CUT or (v in oldR and oldR[v]!=y) for v in banks):continue
    if any(v not in wet and H[v]>y-1 for v in deck):continue
    if deck&oldR.keys():continue
    d,a=near[q];e,b=near[t]
    if a==b:continue
    old=anchor_dist(a).get(b,0);cost=d+e+length
    if old-cost<32:continue
    cand.append((old-cost,old,cost,q,t,y,deck,banks,len(wetrows),a,b))
 print('useful geometric candidates',len(cand),flush=True)
 cand.sort(key=lambda c:(-c[0],c[8],c[2],c[3],c[4]))
 scored=[]
 for c in cand[:120]:
  save,old,cost,q,t,y,deck,banks,n,a,b=c
  da=anchor_dist(a);db=anchor_dist(b)
  reductions=[max(0,base-min(da.get(door[i],10**9)+cost+db.get(door[j],10**9),db.get(door[i],10**9)+cost+da.get(door[j],10**9))) for i,j,base in pairs]
  score=sum(v for v in reductions if v>=16)
  scored.append((score,sum(v>=16 for v in reductions),max(reductions,default=0),c))
 scored.sort(key=lambda v:(-v[0],-v[1],-v[2],v[3][8],v[3][3]))
 dirs=['north','east','south','west'];dv=dict(zip(dirs,((0,-1),(1,0),(0,1),(-1,0))))
 oldstairs=[]
 for s in P['stair_reservations']:
  a,y,b=s['position'];u=inv((a,b));d=dv[dirs[(dirs.index(s['facing'])-o)%4]];oldstairs.append((u[0],y,u[1],d))
 out=[]
 for score,np,largest,c in scored[:20]:
  if not score:continue
  save,old,cost,q,t,y,deck,banks,n,a,b=c
  N=dict(network);R=dict(oldR);T=list(oldstairs)
  u=fixed_route(nodes,links,H,N,(q,y))
  if not u or not ig.commit(u,N,R,T,H,wet|forbidden|oldB):print('reject approach A',f(q),flush=True);continue
  v=fixed_route(nodes,links,H,N,(t,y))
  if not v or not ig.commit(v,N,R,T,H,wet|forbidden|oldB):print('reject approach B',f(t),flush=True);continue
  if deck&R.keys() or any(p in R and R[p]!=y for p in banks) or any(v in R and R[v]!=y for q0 in banks for v in adj(q0) if v not in banks):continue
  R.update({v:y for v in banks})
  wetcells=len(deck&wet);assert not set(R)&wet and not (set(R)|deck)&forbidden
  newwalk=set(R)|oldB|deck
  newdist=[bfs(q0,newwalk) for q0 in door]
  reductions=[base-newdist[i][door[j]] for i,j,base in pairs];assert min(reductions,default=0)>=0
  total=sum(v for v in reductions if v>=16)
  if total<32:continue
  report={'bank_endpoints':[f(q),f(t)],'deck_columns':[f(t) for t in sorted(deck)],'deck_y':y,'wet_crossing_rows':n,'native_wet_cells_untouched':wetcells,'additional_dry_road_cells':len(R)-len(oldR),'improved_nearby_plot_pairs':sum(v>=16 for v in reductions),'total_nearby_route_reduction':total,'max_single_route_reduction':max(reductions),'native_fluid_writes':0,'old_road_cells':len(oldR),'new_road_cells':len(R)}
  updated={**P,'road_columns':[[*f(q0),g] for q0,g in sorted(R.items())],'stair_reservations':[{'position':[f((a,b))[0],Y,f((a,b))[1]],'facing':dirs[(dirs.index({v:k for k,v in dv.items()}[d])+o)%4]} for a,Y,b,d in T]}
  updated['bridge']={**P['bridge'],'deck_columns':P['bridge']['deck_columns']+report['deck_columns'],'bank_endpoints':P['bridge']['bank_endpoints']+report['bank_endpoints'],'piles':[],'water_columns_beneath_deck':P['bridge'].get('water_columns_beneath_deck',0)+wetcells}
  updated['stage']='extra crossing reservation, shared grade revalidation pending';updated['qualification']=False
  return report,updated
 return {'status':'no exact grade-route candidate; do not emit','candidate_count':len(cand),'high_detour_pairs':len(pairs),'scored_candidates':len(scored)},None
def main():
 p=argparse.ArgumentParser();p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--proof',type=pathlib.Path,required=True);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
 S=read_profile(a.profile);P=json.loads(a.proof.read_text());assert S['digest']==P['source_profile_sha256'];a.out.mkdir(exist_ok=False)
 report,d=run(S,P);report.update(source_profile_sha256=S['digest'],source_proof_sha256=sha(a.proof.read_bytes()));(a.out/'audit.json').write_bytes(canonical(report))
 if d:(a.out/'proof.json').write_bytes(canonical(d))
 print(json.dumps(report,indent=2))
if __name__=='__main__':main()
