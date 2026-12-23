"""Adjust grade supports within hard native ±12 intervals, fixed footprint.
Equality groups for road plateaus, parcel and plaza, paired approach/verge.
Feasibility via exact difference constraints, no artificial jump concealment."""
import argparse,collections,heapq,json,pathlib,statistics
from gentle_site17 import read_profile
from city_geometry import adj,rect,canonical,sha
from grade_reservations13 import Union
D={'north':(0,-1),'east':(1,0),'south':(0,1),'west':(-1,0)}
def solve(S,proof,width=48,max_delta=20):
 sx,X,sz,Z=S['bounds'];W=S['width'];H0=S['H'];D0=S['depth']
 def valid(q):return sx<=q[0]<=X and sz<=q[1]<=Z
 def idx(q):return (q[1]-sz)*W+q[0]-sx
 def H(q):return H0[idx(q)]
 def wet(q):return D0[idx(q)]>0
 road={(x,z):y for x,z,y in proof['road_columns']};pad={(x,z):y for x,z,y in proof['grade_support_columns']};support=road|pad
 bridge={tuple(q) for q in proof['bridge']['deck_columns']};deck_y=proof['bridge']['deck_y'];under={q for q in bridge if not wet(q)}
 oldstairs={}
 for p in proof['stair_reservations']:
  x,y,z=p['position'];dx,dz=D[p['facing']];a=(x,z);b=(x+dx,z+dz);oldstairs[frozenset((a,b))]=(a,b)
 staircols={q for edge in oldstairs for q in edge};doorcols={tuple(q) for p in proof['plots'] for q in p['exterior_landing']}
 bankanchors={q for q in road if any(t in bridge for t in adj(q))}
 verges={};cliff_guards=[]
 for q in sorted(road):
  for t in adj(q):
   if not valid(t) or t in support or t in bridge or wet(t):continue
   # Reserve a guard only for actual preexisting deep dry drop whose native
   # relief makes flush verge impossible within hard ±12, never on doors/stairs.
   if H(q)-H(t)>2*max_delta and road[q]-H(t)>max_delta and q not in staircols|doorcols|bankanchors:
    cliff_guards.append({'road_edge':q,'native_verge':t,'native_drop':H(q)-H(t),'role':'guard reservation on actual road edge; structural geometry/support check before emission'})
    continue
   verges.setdefault(t,[]).append(q)
 guard_edges={frozenset((tuple(p['road_edge']),tuple(p['native_verge']))) for p in cliff_guards}
 U=Union(set(support)|set(verges)|under)
 for q,y in road.items():
  for t in adj(q):
   if t in road and road[t]==y:U.merge(q,t)
 for p in proof['plots']:
  M=rect(p['bounds']);q=min(M)
  for t in M:U.merge(q,t)
  for t in p['approach_columns']:U.merge(q,tuple(t))
 if proof['plaza']:
  M=rect(proof['plaza']['bounds']);q=min(M)
  for t in M:U.merge(q,t)
  for t in proof['plaza']['connector_columns']:U.merge(q,tuple(t))
 for q,R in verges.items():U.merge(q,min(R,key=lambda t:(abs(road[t]-H(q)),t)))
 dist={q:0 for q in U.p};todo=collections.deque(sorted(dist))
 while todo:
  q=todo.popleft()
  if dist[q]>=width:continue
  for t in adj(q):
   if valid(t) and t not in dist and not wet(t):dist[t]=dist[q]+1;todo.append(t)
 domain=set(dist);outer={q for q,d in dist.items() if d==width};root={q:U.root(q) if q in U.p else q for q in domain}
 members=collections.defaultdict(list)
 for q,r in root.items():members[r].append(q)
 fixed={q:H(q) for q in outer|under}
 engineered=S.get('engineered_records',{});actual=S.get('actual_native');
 if engineered:
  # Authored wet shoreline is an immutable hydraulic boundary. Dry road/pad
  # refinement cannot drown reclaimed land nor change the centered plaza.
  for q in domain:
   v=engineered.get(q)
   if -24<=q[0]<=24 and -22<=q[1]<=22 or v and any(valid(t) and wet(t) for t in adj(q)):fixed[q]=H(q)
 for q in bankanchors:fixed[q]=deck_y
 lo={};hi={};desired={}
 errors=[]
 for r,M in members.items():
  lo[r]=max(H(q)-max_delta for q in M);hi[r]=min(H(q)+max_delta for q in M)
  for q in M:
   if actual is not None:
    original=actual['H'][idx(q)];lo[r]=max(lo[r],original-64);hi[r]=min(hi[r],original+64)
    v=engineered.get(q)
    if v and v['native_water_top_y'] is not None:lo[r]=max(lo[r],v['native_water_top_y']+1)
    # Wet cells cannot join dry grading groups; constrain the adjacent
    # dry verge against the exact immutable water surface; submerged
    # bed slopes are independently audited by the terrain landform.
    for t in adj(q):
     if valid(t) and wet(t):
      surface=H(t)+D0[idx(t)]-1
      nativeWet=actual['H'][idx(t)]+actual['depth'][idx(t)]-1
      nativeDry=max(original,original+actual['depth'][idx(q)]-1)
      step=max(2,abs(nativeDry-nativeWet));lo[r]=max(lo[r],surface-step);hi[r]=min(hi[r],surface+step)
   if q in fixed:lo[r]=max(lo[r],fixed[q]);hi[r]=min(hi[r],fixed[q])
   w=[t for t in adj(q) if valid(t) and wet(t)]
   if w:lo[r]=max(lo[r],min(H(q),max(H(t)+D0[idx(t)] for t in w)))
  want=[support[q] if q in support else road[verges[q][0]] if q in verges else H(q) for q in M]
  desired[r]=round(statistics.median(want))
  if lo[r]>hi[r]:errors.append({'root':r,'columns':len(M),'lower':lo[r],'upper':hi[r],'native_range':[min(H(q) for q in M),max(H(q) for q in M)]})
 # Actual edge constraints, zero for equality union, ≤1 for planned road
 # crosscut and first verge relation, else no steeper than original natural.
 graph={r:{} for r in members}
 for q,r in root.items():
  for t in ((q[0]+1,q[1]),(q[0],q[1]+1)):
   if t not in root:continue
   a=root[t]
   if a==r:continue
   cost=max(1,abs(H(q)-H(t)))
   if (q in road and t in road) or (q in road and t in verges) or (t in road and q in verges):cost=1
   if frozenset((q,t)) in guard_edges:cost=max(1,abs(H(q)-H(t)))
   if cost<graph[r].get(a,1e9):graph[r][a]=cost;graph[a][r]=cost
 def envelope(v):
  dist=dict(v);pq=[(y,r) for r,y in dist.items()];heapq.heapify(pq)
  while pq:
   y,r=heapq.heappop(pq)
   if y!=dist[r]:continue
   for a,w in graph[r].items():
    z=y+w
    if z<dist[a]:dist[a]=z;heapq.heappush(pq,(z,a))
  return dist
 upper=envelope(hi);lower={q:-v for q,v in envelope({q:-y for q,y in lo.items()}).items()}
 conflict=[r for r in members if lower[r]>upper[r]]
 report={'stage':'bounded exact support regrade feasibility, no structure emission','source_profile_sha256':S['digest'],'planned_max_cut_fill':max_delta,'transition_width':width,'support_columns':len(support),'grade_groups':len(members),'largest_support_equality_groups':sorted((len(v) for v in members.values()),reverse=True)[:8],'native_cliff_guard_reservations':cliff_guards,'impossible_local_group_count':len(errors),'impossible_local_group_examples':sorted(errors,key=lambda e:e['upper']-e['lower'])[:12],'global_incompatible_group_count':len(conflict),'global_incompatible_column_count':sum(len(members[r]) for r in conflict),'max_interval_gap':max((lower[r]-upper[r] for r in conflict),default=0),'globally_impossible_group_examples':[{'root':r,'columns':len(members[r]),'lower':lower[r],'upper':upper[r],'native_min':min(H(q) for q in members[r]),'native_max':max(H(q) for q in members[r])} for r in sorted(conflict,key=lambda q:upper[q]-lower[q])[:12]],'qualification':False}
 if conflict:return None,report
 # Midpoint is feasible because lower/upper envelopes individually satisfy
 # edge Lipschitz. Deterministic coordinate descent stays feasible and shifts
 # each grade group toward its original local desired elevation.
 grade={r:(lower[r]+upper[r])//2 for r in members};order=sorted(members,key=lambda r:(-len(members[r]),r));changes=[]
 for i in range(8):
  n=0
  for r in order if i%2==0 else reversed(order):
   l=max([lower[r]]+[grade[a]-c for a,c in graph[r].items()]);u=min([upper[r]]+[grade[a]+c for a,c in graph[r].items()]);assert l<=u
   y=max(l,min(desired[r],u));n+=y!=grade[r];grade[r]=y
  changes.append(n)
  if not n:break
 G={q:grade[r] for q,r in root.items()};assert all(abs(G[q]-H(q))<=max_delta and not wet(q) for q in G)
 assert all(abs(grade[q]-grade[t])<=c for q,l in graph.items() for t,c in l.items())
 stairs=[]
 for a,b in oldstairs.values():
  h,k=G[a],G[b]
  if h==k:continue
  assert abs(h-k)==1
  l,u=(a,b) if h<k else (b,a);dx,dz=u[0]-l[0],u[1]-l[1]
  stairs.append({'position':[l[0],min(h,k)+1,l[1]],'facing':{v:k for k,v in D.items()}[dx,dz]})
 newplots=[]
 for p in proof['plots']:
  ys={G[q] for q in rect(p['bounds'])};assert len(ys)==1;y=next(iter(ys));assert all(G[tuple(q)]==y for q in p['exterior_landing'])
  newplots.append({**p,'ground_y':y})
 report.update({'qualification':True,'stage':'bounded local dry regrade passed; walls/structures/native not confirmed','domain_columns':len(G),'max_native_delta':max(abs(G[q]-H(q)) for q in G),'changed_support_columns':sum(G[q]!=y for q,y in support.items()),'cut_blocks':sum(max(H(q)-y,0) for q,y in G.items()),'fill_blocks':sum(max(y-H(q),0) for q,y in G.items()),'stairs_recomputed':len(stairs),'coordinate_descent_changes':changes})
 return {'columns':[[x,z,y] for (x,z),y in sorted(G.items())],'plots':newplots,'road_columns':[[x,z,G[x,z]] for x,z in sorted(road)],'plaza':{**proof['plaza'],'ground_y':G[min(rect(proof['plaza']['bounds']))]},'stair_reservations':stairs,'bridge':proof['bridge'],'native_cliff_guard_reservations':cliff_guards,'stage':'local dry regrade passed, walls/structure/native not confirmed'},report
def main():
 p=argparse.ArgumentParser();p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--proof',type=pathlib.Path,required=True);p.add_argument('--out',type=pathlib.Path,required=True);p.add_argument('--transition-width',type=int,default=48);p.add_argument('--max-delta',type=int,default=16);a=p.parse_args()
 assert 16<=a.transition_width<=64 and 0<a.max_delta<=32
 S=read_profile(a.profile);d=json.loads(a.proof.read_text());assert S['digest']==d['source_profile_sha256']
 G,r=solve(S,d,width=a.transition_width,max_delta=a.max_delta);r['source_proof_sha256']=sha(a.proof.read_bytes());a.out.mkdir(exist_ok=False)
 (a.out/'audit.json').write_bytes(canonical(r));(a.out/'proof.json').write_bytes(canonical(d))
 if G:G.update(source_profile_sha256=S['digest'],source_proof_sha256=r['source_proof_sha256']);(a.out/'grade-proposal.json').write_bytes(canonical(G))
 print(json.dumps(r,indent=2))
 return 0 if G else 2
if __name__=='__main__':raise SystemExit(main())
