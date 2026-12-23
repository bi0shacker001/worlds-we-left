"""Global grade feasibility prototype for seed-derived preliminary reservations.
Exact parcel supports, real door approach pads, longitudinal road crosscuts,
1-Lipschitz road component graph, localized terrain adaptation. No structure,
wall, harbor or native write claim; input plan must be site-budget qualified.
"""
import argparse,collections,heapq,json,math,pathlib,statistics
from city_geometry import rect,adj,span,brush,perimeter,canonical,sha
from site_search12 import read_profile,world_point
class Union:
 def __init__(self,p):self.p={q:q for q in p};self.n={q:1 for q in p}
 def root(self,p):
  while self.p[p]!=p:self.p[p]=self.p[self.p[p]];p=self.p[p]
  return p
 def merge(self,a,b):
  a,b=self.root(a),self.root(b)
  if a==b:return
  if (self.n[a],a)<(self.n[b],b):a,b=b,a
  self.p[b]=a;self.n[a]+=self.n[b]
def fields(plan,profile):
 H0=profile['H'];depth=profile['depth'];W=profile['width'];x,_,z,_=profile['bounds']
 B=rect(plan['bounds']);H={};wet={}
 for a,b in B:
  idx=(b-z)*W+a-x;H[a,b]=H0[idx]
  if depth[idx]:wet[a,b]=H0[idx]+depth[idx]
 return H,wet
def envelopes(target,graph):
 def lower(t):
  dist=dict(t);pq=[(y,q) for q,y in dist.items()];heapq.heapify(pq)
  while pq:
   d,p=heapq.heappop(pq)
   if dist[p]!=d:continue
   for q in graph[p]:
    if dist[q]>d+1:dist[q]=d+1;heapq.heappush(pq,(d+1,q))
  return dist
 l=lower(target);u={q:-v for q,v in lower({q:-y for q,y in target.items()}).items()}
 return {q:(l[q]+u[q]+1)//2 for q in target}
def choose_grades(plan,H,wet):
 R=set(map(tuple,plan['road_cells']));plaza=rect(plan['plaza_bounds']);parks=set().union(*(rect(p['bounds']) for p in plan['parks']))
 masks={p['name']:rect(p['bounds']) for p in plan['plots']};P=set().union(*masks.values());assert not P&R
 C=set().union(*(brush(p['anchors']) for p in plan['paths']));E=R-C;G=R|P|plaza
 # Park ground is terrain-adaptive, not forced flat; reserve no hard grade
 # except where road/verge interaction requires it.
 verge={q for p in E for q in adj(p) if q in H and q not in G}
 U=Union(G|verge)
 # Flat, footprint-wide parcel supports; no global flatten.
 for name,m in masks.items():
  a=min(m)
  for q in m:U.merge(a,q)
 anchor=min(plaza)
 for q in plaza:U.merge(anchor,q)
 # Door locations from real 2-wide centerline entrance anchor; grade support
 # equal for both leaf positions and immediately exterior path columns.
 dirs={'north':(0,-1),'south':(0,1),'east':(1,0),'west':(-1,0)}
 door_records=[];door_protect=set();missing=[]
 for p in plan['plots']:
  x,X,z,Z=p['bounds'];a,b=p['approach_anchor'];side=p['entrance_side'];dx,dz=dirs[side]
  if dx:door=[(x if dx<0 else X,b+i) for i in (0,1)]
  else:door=[(a+i,z if dz<0 else Z) for i in (0,1)]
  outside=[(u+dx,v+dz) for u,v in door]
  if not set(door)<=masks[p['name']] or not set(outside)<=R|plaza:
   missing.append((p['name'],door,outside));continue
  for q,t in zip(door,outside):U.merge(q,t)
  door_records.append({'name':p['name'],'door_columns':door,'exterior_landing_columns':outside,'facing':side});door_protect|=set().union(*(span(q,5) for q in outside))
 # A robust crosscut is perpendicular to actual straight run, full 4 columns
 # on both consecutive cross sections, outside all junction/door/plaza zones.
 names=collections.defaultdict(set)
 for p in plan['paths']:
  for q in map(tuple,p['anchors']):names[q].add(p['name'])
 junction=set()
 for q,n in names.items():
  if len(n)>1 or any(len(n|names.get(t,set()))>1 for t in adj(q)):junction.update(span(q,4))
 protected=junction|door_protect|plaza
 cuts=[];cut_edges=set()
 for p in plan['paths']:
  a=list(map(tuple,p['anchors']));last=-999
  for i in range(4,len(a)-4):
   if i-last<7:continue
   q,t=a[i:i+2];dx=t[0]-q[0];dz=t[1]-q[1]
   if abs(dx)+abs(dz)!=1 or any((a[j+1][0]-a[j][0],a[j+1][1]-a[j][1])!=(dx,dz) for j in range(i-3,i+4)):continue
   tx,tz=(0,1) if dx else (1,0)
   l=[(q[0]+k*tx,q[1]+k*tz) for k in (-1,0,1,2)];r=[(t[0]+k*tx,t[1]+k*tz) for k in (-1,0,1,2)]
   if not set(l+r)<=R or set(l+r)&protected:continue
   # Full width and no unexpected adjacent lateral road strips.
   if any((q[0]+k*tx,q[1]+k*tz) in R or (t[0]+k*tx,t[1]+k*tz) in R for k in (-2,3)):continue
   edges={frozenset((x,y)) for x,y in zip(l,r)}
   if edges&cut_edges:continue
   cut_edges|=edges;cuts.append({'route':p['name'],'left':l,'right':r});last=i
 for q in R:
  for t in adj(q):
   if t in R and frozenset((q,t)) not in cut_edges:U.merge(q,t)
 # Each verge column attached to one deterministically chosen adjacent road
 # edge, never merges neighboring slices across road cuts.
 for q in sorted(verge):
  nearby=[t for t in adj(q) if t in E]
  if nearby:U.merge(q,min(nearby))
 roots=collections.defaultdict(list)
 for q in G|verge:roots[U.root(q)].append(q)
 graph={q:set() for q in roots}
 for edge in cut_edges:
  a,b=edge;a,b=U.root(a),U.root(b)
  if a!=b:graph[a].add(b);graph[b].add(a)
 target={k:round(statistics.median(H[q] for q in m)) for k,m in roots.items()}
 floor={k:max((wet.get(q,-64) for q in m),default=-64) for k,m in roots.items()}
 target={q:max(y,floor[q]) for q,y in target.items()};hh=envelopes(target,graph)
 # Lower bound water safety independently propagated; graph max of two
 # 1-Lipschitz fields stays 1-Lipschitz. No water crossing without final cut/fill budget.
 pq=[(-floor[q],q) for q in floor];heapq.heapify(pq);lower=dict(floor)
 while pq:
  m,q=heapq.heappop(pq);m=-m
  if m!=lower[q]:continue
  for t in graph[q]:
   if lower[t]<m-1:lower[t]=m-1;heapq.heappush(pq,(-m+1,t))
 hh={q:max(y,lower[q]) for q,y in hh.items()};grade={q:hh[U.root(q)] for q in G|verge}
 assert all(abs(hh[q]-hh[t])<=1 for q in graph for t in graph[q])
 active=[];bad=[]
 for c in cuts:
  l,r=c['left'],c['right'];a={grade[q] for q in l};b={grade[q] for q in r}
  if len(a)!=1 or len(b)!=1:bad.append(('nonlevel cross section',c));continue
  a,b=next(iter(a)),next(iter(b));dh=b-a
  if abs(dh)>1:bad.append(('steep cut',c,dh))
  elif dh:
   low,high=(l,r) if dh>0 else (r,l)
   for q,t in zip(low,high):
    dx,dz=t[0]-q[0],t[1]-q[1]
    active.append([q[0],min(a,b)+1,q[1],{(1,0):'east',(-1,0):'west',(0,1):'south',(0,-1):'north'}[dx,dz]])
 assert all(frozenset((q,t)) in cut_edges or grade[q]==grade[t] for q in R for t in adj(q) if t in R)
 # Local blend of unallocated terrain (not global flatten). Nearest support
 # and cubic falloff; report unresolved transitions, don't emit structures.
 distance={q:0 for q in grade};owner={q:q for q in grade};todo=collections.deque(sorted(grade));width=16
 while todo:
  q=todo.popleft()
  if distance[q]>=width:continue
  for t in adj(q):
   if t in H and t not in distance:distance[t]=distance[q]+1;owner[t]=owner[q];todo.append(t)
 final=dict(grade);wet_touched=0
 for q,dist in distance.items():
  if q in grade:continue
  if q in wet:continue # preserve unallocated native water, require explicit shoreline plan
  u=dist/width;s=u*u*(3-2*u);final[q]=round((1-s)*grade[owner[q]]+s*H[q])
 # No native water reclaimed silently outside reservations; detect terrain lips.
 for p in door_records:p['ground_y']=grade[tuple(p['door_columns'][0])]
 for p in plan['plots']:
  heights={grade[q] for q in masks[p['name']]};assert len(heights)==1
 root_sizes=sorted((len(v) for v in roots.values()),reverse=True)
 abs_changes=[abs(final[q]-H[q]) for q in final];road_changes=[abs(grade[q]-H[q]) for q in R];parcel_changes=[abs(grade[q]-H[q]) for q in P]
 cliffs=[]
 for q in final:
  for t in ((q[0]+1,q[1]),(q[0],q[1]+1)):
   if t not in H:continue
   dy=abs(final[q]-final.get(t,H[t]));native=abs(H[q]-H[t])
   if dy>max(2,native):cliffs.append((q,t,dy,native))
 report={'equal_grade_groups':len(roots),'largest_equal_grade_groups':root_sizes[:5],'road_grade_levels':sorted(set(grade[q] for q in R)),'road_crosscuts':len(cuts),'active_crosscut_stair_blocks':len(active),'crosscut_errors':bad,'door_approaches_confirmed':len(door_records),'door_approach_missing':missing,'parcel_support_columns':len(P),'grade_columns':len(final),'grade_cut_blocks':sum(max(H[q]-y,0) for q,y in final.items()),'grade_fill_blocks':sum(max(y-H[q],0) for q,y in final.items()),'max_grade_delta':max(abs_changes),'max_road_delta':max(road_changes),'max_parcel_delta':max(parcel_changes),'parcel_columns_over_8_delta':sum(v>8 for v in parcel_changes),'road_columns_over_8_delta':sum(v>8 for v in road_changes),'artificial_cliff_faces':len(cliffs),'example_cliffs':cliffs[:10],'native_water_columns_preserved_outside_support':sum(q in wet and q not in grade for q in distance),'stage':'grade feasibility only; shore, wall, buildings, actual stair emission and native checks pending'}
 return final,door_records,active,report
def logicalize(plan,H,W):
 site=plan['site'];x,z=site['origin'];o=site['orientation']//90
 a,b,c,e=plan['bounds'];ww=b-a+1;hh=e-c+1;w,h=(ww,hh) if o%2==0 else (hh,ww)
 def inv(p):
  a,b=p;a-=x;b-=z
  return (a,b) if o==0 else (b,h-1-a) if o==1 else (w-1-a,h-1-b) if o==2 else (w-1-b,a)
 def box(v):
  a,A,b,B=v;q=[inv((u,t)) for u in (a,A) for t in (b,B)]
  return [min(p[0] for p in q),max(p[0] for p in q),min(p[1] for p in q),max(p[1] for p in q)]
 dirs=['north','east','south','west'];d=dict(plan)
 for k in ('bounds','main_zone','rural_zone','plaza_bounds'):d[k]=box(d[k])
 d['plots']=[{**p,'bounds':box(p['bounds']),'approach_anchor':inv(p['approach_anchor']),'entrance_side':dirs[(dirs.index(p['entrance_side'])-o)%4]} for p in d['plots']]
 d['parks']=[{**p,'bounds':box(p['bounds'])} for p in d['parks']]
 d['paths']=[{**p,'anchors':[inv(v) for v in p['anchors']]} for p in d['paths']]
 for k in ('road_cells','primary_core','primary_edge'):d[k]=sorted(inv(v) for v in d[k])
 f=lambda q:world_point(*q,x,z,w,h,o)
 return d,{inv(q):y for q,y in H.items()},{inv(q):y for q,y in W.items()},f,o
def main():
 p=argparse.ArgumentParser();p.add_argument('--plan',type=pathlib.Path,required=True);p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
 plan=json.loads(a.plan.read_text());S=read_profile(a.profile);assert S['digest']==plan['terrain_source_sha256']
 H,W=fields(plan,S);lp,LH,LW,f,o=logicalize(plan,H,W);G,doors,stairs,r=choose_grades(lp,LH,LW)
 dirs=['north','east','south','west'];G={f(q):y for q,y in G.items()}
 for q in doors:
  for k in ('door_columns','exterior_landing_columns'):q[k]=[f(p) for p in q[k]]
  q['facing']=dirs[(dirs.index(q['facing'])+o)%4]
 stairs=[[*f((x,z))[:1],y,f((x,z))[1],dirs[(dirs.index(direction)+o)%4]] for x,y,z,direction in stairs]
 r.update(source_plan_sha256=sha(a.plan.read_bytes()),source_profile_sha256=S['digest'])
 # Conservative current engineering policy: no substantial hidden grade cuts,
 # no unresolved artificial cliff, all entrances. Report rather than emit.
 r['qualified']=not r['door_approach_missing'] and not r['crosscut_errors'] and not r['artificial_cliff_faces'] and r['max_road_delta']<=12 and r['max_parcel_delta']<=12
 a.out.mkdir(exist_ok=False,parents=True);(a.out/'grade-proposal.json').write_bytes(canonical({'columns':[[x,z,y] for (x,z),y in sorted(G.items())],'door_reservations':doors,'road_stairs':stairs,'status':'proposal only, not native qualification','source_plan_sha256':r['source_plan_sha256'],'source_profile_sha256':r['source_profile_sha256']}));(a.out/'grade-audit.json').write_bytes(canonical(r));print(json.dumps(r,indent=2))
if __name__=='__main__':main()
