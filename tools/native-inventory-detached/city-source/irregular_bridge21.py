"""Exact dry-bank + narrow bridge feasibility proof, no live or native writes."""
import argparse,collections,heapq,json,math,pathlib
from irregular_graph19 import prepare,graph,route,commit,contains,CUT,STEP
from gentle_site17 import read_profile
from city_geometry import rect,adj,canonical,sha
def fixed_route(nodes,links,H,existing,target):
 pq=[];cost={};prev={}
 for q,y in sorted(existing.items()):cost[q,y]=0;heapq.heappush(pq,(0,q,y))
 while pq:
  d,q,y=heapq.heappop(pq);k=(q,y)
  if cost[k]!=d:continue
  if k==target:
   out=[k]
   while k in prev:k=prev[k];out.append(k)
   out.reverse();return out if len({q for q,y in out})==len(out) else None
  for dx,dz in ((STEP,0),(0,STEP),(-STEP,0),(0,-STEP)):
   t=q[0]+dx,q[1]+dz;ab=links.get((q,t))
   if not ab or not contains(ab[0],y):continue
   for yy in (y-1,y,y+1):
    if not contains(ab[1],yy) or (t in existing and existing[t]!=yy):continue
    K=(t,yy);d2=d+STEP+.55*abs(H[t]-yy)+1.5*abs(yy-y)
    if d2<cost.get(K,1e12):cost[K]=d2;prev[K]=k;heapq.heappush(pq,(d2,t,yy))
 return None
def comps(nodes,links):
 rem=set(nodes);out=[]
 while rem:
  q=rem.pop();todo=[q]
  for a,b in todo:
   for dx,dz in ((STEP,0),(-STEP,0),(0,STEP),(0,-STEP)):
    t=a+dx,b+dz
    if t in rem and ((a,b),t) in links:rem.remove(t);todo.append(t)
  out.append(set(todo))
 return sorted(out,key=len,reverse=True)
def run(S,proof,parcel):
 site=proof['site'];H,wet,mc,rc,f=prepare(S,site);o=site['orientation']//90;x,z=site['origin'];w,h=500,750
 def inv(q):
  a,b=q;a-=x;b-=z
  return (a,b) if o==0 else (b,h-1-a) if o==1 else (w-1-a,h-1-b) if o==2 else (w-1-b,a)
 forbidden={inv(q) for p in parcel['plots'] for q in rect(p['bounds'])};road={inv((x,z)):y for x,z,y in parcel['road_columns']}
 network={inv(tuple(q)):y for p in proof['paths'] for q,y in p}
 dirs=['north','east','south','west'];D={'east':(1,0),'west':(-1,0),'north':(0,-1),'south':(0,1)}
 stairs=[]
 for p in proof['stair_reservations']:
  a,y,b=p['position'];q=inv((a,b));d=D[dirs[(dirs.index(p['facing'])-o)%4]];stairs.append((q[0],y,q[1],d))
 nodes,links=graph(H,wet|forbidden,w,h);groups=comps(nodes,links);main_group=max(groups,key=lambda c:len(c&set(network)))
 rural_group=max((c for c in groups if c is not main_group),key=lambda c:len(c&rc[0]))
 sx,_,sz,_=S['bounds'];W=S['width'];depth=S['depth'];candidates=[]
 for q in sorted(main_group):
  for dx,dz in ((1,0),(-1,0),(0,1),(0,-1)):
   for length in range(16,65,8):
    t=q[0]+dx*length,q[1]+dz*length
    if t not in rural_group:continue
    tx,tz=(0,1) if dx else (1,0)
    rows=[{(q[0]+dx*j+tx*k,q[1]+dz*j+tz*k) for k in (-1,0,1,2)} for j in range(length+1)]
    wr=[j for j,r in enumerate(rows) if r&wet]
    if not wr or min(wr)<3 or max(wr)>length-3 or len(wr)>32 or wr!=list(range(min(wr),max(wr)+1)):continue
    deck=set().union(*rows[min(wr):max(wr)+1]);banks=set().union(*rows[:min(wr)],*rows[max(wr)+1:])
    if (deck|banks)&forbidden:continue
    kind=S.get('wet_kind')
    if kind is not None and any(kind[(f(v)[1]-sz)*W+f(v)[0]-sx]!=1 for v in deck&wet):continue
    levels=[]
    for u in deck&wet:
     a,b=f(u);levels.append(H[u]+depth[(b-sz)*W+a-sx])
    y=max(levels)
    if not contains(nodes[q],y) or not contains(nodes[t],y):continue
    if any(v not in wet and H[v]>y-1 for v in deck) or any(v in wet or abs(H[v]-y)>CUT for v in banks):continue
    if any(v in road and road[v]!=y for v in deck|banks):continue
    # Piles only at a few columns; leave continuous open water around them.
    piles=[]
    for j in range(min(wr)+2,max(wr),6):
     choices=[v for v in sorted(rows[j]&wet) if y-H[v]<=24]
     if len(choices)>=2:piles.extend((choices[0],choices[-1]))
    if not piles:continue
    # Reuse actual native depth, verify bridge piles do not split local water.
    local={v for u in deck&wet for v in adj(u) if v in wet}|(deck&wet)
    remain=local-set(piles)
    if not remain:continue
    def count(C):
     rem=set(C);n=0
     while rem:
      todo=[rem.pop()];n+=1
      for a in todo:
       for b in adj(a):
        if b in rem:rem.remove(b);todo.append(b)
     return n
    if count(remain)>count(local):continue
    candidates.append((len(wr),length,min(math.dist(q,p) for p in network),q,t,y,deck,banks,piles))
 candidates.sort(key=lambda v:v[:6]);attempts=[]
 for C in candidates[:32]:
  width,length,dist,q,t,y,deck,banks,piles=C;N=dict(network);R=dict(road);T=list(stairs)
  r=fixed_route(nodes,links,H,N,(q,y))
  if not r or not commit(r,N,R,T,H,wet|forbidden):attempts.append({'q':q,'t':t,'reason':'no exact grade main approach'});continue
  if any(v in R and R[v]!=y for v in banks|deck):continue
  # Bridge deck is structure reservation, not grade support/reclamation.
  # Dry banks only update road terrain support. The deck remains separate.
  if any(p2 in R and R[p2]!=y for v in banks for p2 in adj(v) if p2 not in banks):continue
  R.update({v:y for v in banks});N[t]=y
  paths=[];connected_rural=[];miss=[]
  for c in rc:
   if len(c)<2500:continue
   if set(N)&c:connected_rural.append(len(c));continue
   path=route(nodes,links,H,N,set(nodes)&c)
   if path and commit(path,N,R,T,H,wet|forbidden):connected_rural.append(len(c));paths.append(path)
   else:miss.append(len(c))
  if not connected_rural:attempts.append({'q':q,'t':t,'reason':'remote dry network failed'});continue
  assert not set(R)&wet and all(abs(H[v]-g)<=CUT for v,g in R.items())
  return {'status':'narrow bridge and rural grade route feasibility only', 'candidate_count':len(candidates),'attempts_before_pass':len(attempts),'connected_rural_patch_sizes':connected_rural,'unconnected_rural_patch_sizes':miss,'bridge':{'bank_endpoints':[f(q),f(t)],'deck_y':y,'wet_crossing_rows':width,'dry_bank_length':length-width,'deck_columns':[f(v) for v in sorted(deck)],'piles':[[*f(v),H[v],y-1] for v in piles],'water_columns_beneath_deck':len(deck&wet),'pier_water_columns':len(piles),'open_water_columns_beneath_deck':len(deck&wet)-len(piles),'local_water_connectivity_preserved':True,'rail_policy':'reserve both outer deck edges; 2-wide central walk, physical blocks not emitted'},'road_columns':[[*f(v),g] for v,g in sorted(R.items())],'stair_reservations':[{'position':[f((a,b))[0],y,f((a,b))[1]],'facing':dirs[(dirs.index({v:k for k,v in D.items()}[d])+o)%4]} for a,y,b,d in T],'max_dry_road_cut_fill':max(abs(H[v]-g) for v,g in R.items()),'source_profile_sha256':S['digest'],'world_seed':S['world_seed'],'qualification':False}
 return {'status':'declined: no compatible narrow bridge with connected dry banks in bounded search','candidate_count':len(candidates),'attempts':attempts,'qualification':False}
def main():
 p=argparse.ArgumentParser();p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--proof',type=pathlib.Path,required=True);p.add_argument('--parcels',type=pathlib.Path,required=True);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
 S=read_profile(a.profile);d=json.loads(a.proof.read_text());r=json.loads(a.parcels.read_text());assert d['source_profile_sha256']==r['source_profile_sha256']==S['digest']
 v=run(S,d,r);a.out.write_bytes(canonical(v));print(json.dumps({k:x for k,x in v.items() if k not in ('road_columns','stair_reservations')},indent=2))
if __name__=='__main__':main()
