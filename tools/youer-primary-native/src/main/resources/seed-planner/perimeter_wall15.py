#!/usr/bin/env python3
"""Generic terrain-aware continuous perimeter reservations and wall emission.

No live writes. A whole loop is admitted only if geometry, grade interval,
gate and deck connectivity checks pass. Native river crossings remain open
water beneath sparse supported bridge intervals; any missing authority
keeps the complete loop un-emitted.
"""
import argparse,collections,heapq,json,math
from pathlib import Path
from parcel_features11 import rect,nbr,stable,digest,FACING
from emit_parcels13 import canon,sha,pack
STEP=16
DIR=((1,0),(-1,0),(0,1),(0,-1))
def envelope(occupied,step=STEP,buffer=1):
 cells={(x//step,z//step) for x,z in occupied};rows=collections.defaultdict(list)
 for x,z in cells:
  for zz in range(z-buffer,z+buffer+1):rows[zz].append(x)
 lo,hi=min(rows),max(rows);inside=set();last=None
 for z in range(lo,hi+1):
  a,b=(min(rows[z])-buffer,max(rows[z])+buffer) if rows[z] else last
  # Adjacent rows must overlap by several macro-cells to prevent pinch
  # points/degree-four corners. Envelope follows district shoreline spread,
  # not a fixed world rectangle.
  if last:a=min(a,last[1]-2);b=max(b,last[0]+2)
  inside.update((x,z) for x in range(a,b+1));last=a,b
 return inside
def contour(inside,step=STEP):
 E=[]
 for x,z in inside:
  a,b=x*step,z*step
  for dx,dz,A,B in ((0,-1,(a,b),(a+step,b)),(1,0,(a+step,b),(a+step,b+step)),(0,1,(a+step,b+step),(a,b+step)),(-1,0,(a,b+step),(a,b))):
   if (x+dx,z+dz) not in inside:E.append((A,B))
 graph=collections.defaultdict(set)
 for a,b in E:graph[a].add(b);graph[b].add(a)
 assert graph and all(len(v)==2 for v in graph.values()),'nonmanifold contour'
 start=min(graph);q=start;prev=None;verts=[]
 while True:
  verts.append(q);v=min(graph[q]-({prev} if prev else set()));prev,q=q,v
  if q==start:break
  assert len(verts)<=len(graph)
 assert len(verts)==len(graph),'multiple contour components'
 line=[]
 for a,b in zip(verts,verts[1:]+verts[:1]):
  dx=(b[0]-a[0])//step;dz=(b[1]-a[1])//step
  line.extend((a[0]+i*dx,a[1]+i*dz) for i in range(step))
 assert len(line)==len(set(line)) and all(abs(a[0]-b[0])+abs(a[1]-b[1])==1 for a,b in zip(line,line[1:]+line[:1]))
 return line
def native_profile(path):
 d=json.loads(path.read_text());N={}
 for k,c in d['chunks'].items():
  cx,cz=map(int,k.split(','))
  wet=c.get('surface_wet_states',[None]*len(c['columns']));assert len(wet)==len(c['columns'])
  for (x,z,y,s,h,w,dep),wetstate in zip(c['columns'],wet):N[cx*16+x,cz*16+z]=(y,s,h,w,dep,wetstate)
 return d,N
def bounds_for(q,G,N,blocked,max_height=21):
 # 5-wide wall envelope around each point; natural water allowed only as
 # an elevated supported deck, not filled vertically into river.
 x,z=q;mask={(x+a,z+b) for a in range(-2,3) for b in range(-2,3)}
 if not mask<=G.keys() or not mask<=N.keys() or mask&blocked:return None
 dry=[G[t] for t in mask if N[t][3] is None];wet=[N[t][3] for t in mask if N[t][3] is not None]
 levels=dry+wet;lo=max(levels)+4;hi=min(levels)+max_height
 if lo>hi:return None
 return lo,hi,bool(wet)
def cyclic_grade(line,limits):
 # Find a height field within intervals with adjacent |delta|<=1 by
 # monotone lower-envelope propagation on a closed cycle.
 lo=[limits[q][0] for q in line];hi=[limits[q][1] for q in line];n=len(line);Q=collections.deque(range(n))
 while Q:
  i=Q.popleft()
  for j in ((i-1)%n,(i+1)%n):
   t=lo[i]-1
   if t>lo[j]:
    lo[j]=t
    Q.append(j)
 return lo if all(a<=b for a,b in zip(lo,hi)) else None
def grade_deficits(line,limits):
 lo=[limits[q][0] for q in line];hi=[limits[q][1] for q in line];n=len(line);Q=collections.deque(range(n))
 while Q:
  i=Q.popleft()
  for j in ((i-1)%n,(i+1)%n):
   if lo[i]-1>lo[j]:lo[j]=lo[i]-1;Q.append(j)
 return lo,[(i,q,lo[i]-hi[i]) for i,q in enumerate(line) if lo[i]>hi[i]]
def repair_line(line,limit,blocked,detour=24):
 # Replace only invalid contiguous runs, preserving all other ordered
 # contour vertices and preventing intersections. The loop is a unit.
 L=list(line);repaired=0;fails=[]
 for _ in range(200):
  bad=[i for i,q in enumerate(L) if limit(q) is None]
  if not bad:return L,repaired,fails
  # Rotate at a valid point so a run never wraps the list boundary.
  pivot=next((i for i,q in enumerate(L) if limit(q) is not None),None)
  if pivot is None:return L,repaired,['all cells invalid']
  L=L[pivot:]+L[:pivot];i=next(j for j,q in enumerate(L) if limit(q) is None);j=i
  while j+1<len(L) and limit(L[j+1]) is None:j+=1
  if j+1==len(L):L=L[-2:]+L[:-2];continue
  a=max(0,i-4);b=min(len(L)-1,j+4)
  while a>0 and limit(L[a]) is None:a-=1
  while b<len(L)-1 and limit(L[b]) is None:b+=1
  if limit(L[b]) is None:L=L[-20:]+L[:-20];continue
  start,end=L[a],L[b]
  old=L[a:b+1];keep=set(L[:a]+L[b+1:]);xmin=min(x for x,z in old)-detour;xmax=max(x for x,z in old)+detour;zmin=min(z for x,z in old)-detour;zmax=max(z for x,z in old)+detour
  def allowed(q):return xmin<=q[0]<=xmax and zmin<=q[1]<=zmax and q not in keep and limit(q) is not None
  Q=[(0,0,start)];prev={start:None};cost={start:0}
  while Q:
   _,c,q=heapq.heappop(Q)
   if c!=cost[q]:continue
   if q==end:break
   for t in nbr(q):
    if not allowed(t):continue
    # Prefer original route and dry land; do not invent fill.
    extra=1+(2 if limit(t)[2] else 0)
    nc=c+extra
    if nc>=cost.get(t,10**9):continue
    cost[t]=nc;prev[t]=q;heapq.heappush(Q,(nc+abs(t[0]-end[0])+abs(t[1]-end[1]),nc,t))
  if end not in prev:fails.append({'start':start,'end':end,'invalid_run':j-i+1});return L,repaired,fails
  path=[];q=end
  while q is not None:path.append(q);q=prev[q]
  L=L[:a]+list(reversed(path))+L[b+1:];repaired+=1
  assert len(L)==len(set(L)) and all(abs(a[0]-b[0])+abs(a[1]-b[1])==1 for a,b in zip(L,L[1:]+L[:1]))
 return L,repaired,['repair budget exceeded']

def contains_occupied(line,occupied):
 # Scanline parity of the true closed unit contour. Check cell centers
 # slightly inside integer grid; no occupied plot/road may be cut off.
 rows=collections.defaultdict(list)
 for a,b in zip(line,line[1:]+line[:1]):
  if a[0]==b[0]:rows[min(a[1],b[1])].append(a[0])
 bands={z:sorted(xs) for z,xs in rows.items()}
 import bisect
 for x,z in occupied:
  crossings=bands.get(z,[])
  if not (bisect.bisect_right(crossings,x)%2):return False
 return True

def retaining_solution(line,limits,expanded_limit,occupied,maxgap,maxcount):
 # Exact required local foundation increment, not a blanket raised wall.
 if not contains_occupied(line,occupied):return None,limits,{}
 required,deficits=grade_deficits(line,limits)
 if not deficits or len(deficits)>maxcount or any(gap>maxgap for _,q,gap in deficits):return None,limits,{}
 ext={}
 for i,q,gap in deficits:
  expanded=expanded_limit(q,gap)
  if expanded is None or expanded[1]<required[i]:return None,limits,{}
  ext[q]=gap
 exact={q:expanded_limit(q,ext.get(q,0)) for q in line}
 return cyclic_grade(line,exact),exact,ext

def repair_grade_cycle(line,limit,occupied,max_repairs=12):
 # Local grade-state A* replaces a narrow region of a closed loop only if
 # the actual supported deck heights transition <=1 per adjacent station.
 # This fixes global cyclic-grade deficits without taller arbitrary walls.
 L=list(line);repaired=0
 for _ in range(max_repairs):
  lim={q:limit(q) for q in L}
  if not all(lim.values()):return L,repaired
  needed,deficits=grade_deficits(L,lim)
  if not deficits:return L,repaired
  i,_,_=max(deficits,key=lambda e:(e[2],-e[0]))
  pivot=(i-len(L)//2)%len(L);L=L[pivot:]+L[:pivot];i=len(L)//2
  lim={q:limit(q) for q in L};needed,deficits=grade_deficits(L,lim)
  metric=(len(deficits),sum(e[2] for e in deficits));best=None
  for span in (8,16,24,36):
   a=max(0,i-span);b=min(len(L)-1,i+span);old=L[a:b+1]
   start,end=L[a],L[b];h0,h1=needed[a],needed[b]
   if h0>lim[start][1] or h1>lim[end][1]:continue
   keep=set(L[:a]+L[b+1:])
   for detour in (8,16,24):
    xmin=min(x for x,z in old)-detour;xmax=max(x for x,z in old)+detour
    zmin=min(z for x,z in old)-detour;zmax=max(z for x,z in old)+detour
    def legal(q):
     return xmin<=q[0]<=xmax and zmin<=q[1]<=zmax and q not in keep and limit(q) is not None
    def dist(q,h):return max(abs(q[0]-end[0])+abs(q[1]-end[1]),abs(h-h1))
    src=(start,h0);dst=(end,h1);Q=[(dist(*src),0,src)];cost={src:0};prev={src:None};seen=0
    while Q:
     _,c,state=heapq.heappop(Q)
     if c!=cost[state]:continue
     if state==dst:break
     seen+=1
     if seen>100000:break
     q,y=state
     for t in nbr(q):
      if not legal(t):continue
      lo,hi,wet=limit(t)
      for yy in (y,y-1,y+1):
       if not lo<=yy<=hi:continue
       k=(t,yy);nc=c+10+(6 if wet else 0)+abs(yy-y)
       if nc>=cost.get(k,10**12):continue
       cost[k]=nc;prev[k]=state;heapq.heappush(Q,(nc+10*dist(t,yy),nc,k))
    if dst not in prev:continue
    path=[];q=dst
    while q is not None:path.append(q[0]);q=prev[q]
    path=list(reversed(path))
    candidate=L[:a]+path+L[b+1:]
    if len(candidate)!=len(set(candidate)) or not contains_occupied(candidate,occupied):continue
    _,remaining=grade_deficits(candidate,{q:limit(q) for q in candidate})
    m=(len(remaining),sum(e[2] for e in remaining))
    if m<metric and (best is None or m<best[0]):best=m,candidate
    if not remaining:return candidate,repaired+1
  if best is None:return L,repaired
  L=best[1];repaired+=1
 return L,repaired

def run(layout,grade,profile,out,bridge_reservations=None):
 L=json.loads(layout.read_text());G0=json.loads(grade.read_text());N0,N=native_profile(profile)
 assert digest(profile)==L['terrain_source_sha256'] and G0['source_city_layout_sha256']==digest(layout)
 G={(x,z):y for x,z,y in G0['columns']};original_grade=set(G);G.update({q:v[0] for q,v in N.items() if q not in G});plots=set().union(*(rect(p['bounds']) for p in L['plots']));plaza=rect(L['plaza']['bounds']);roads={(x,z) for x,z,y in L['road_columns']};bridge=set(map(tuple,L.get('bridge',{}).get('deck_columns',[])))
 if bridge_reservations:bridge|=set(map(tuple,json.loads(bridge_reservations.read_text())['columns']))
 occupied=plots|plaza|roads|bridge
 blocked=occupied
 attempts=[];best=None;choices=[];cache={}
 def limit(q):
  if q not in cache:cache[q]=bounds_for(q,G,N,blocked,18)
  return cache[q]
 for step in (12,16,20,24):
  for buffer in (0,1,2):
   try:line=contour(envelope(occupied,step,buffer),step)
   except AssertionError as e:attempts.append({'step':step,'buffer':buffer,'error':str(e)});continue
   limits={q:limit(q) for q in line};bad=[q for q,v in limits.items() if v is None]
   rec={'step':step,'buffer':buffer,'length':len(line),'invalid_points':len(bad),'outside_previous_grade':sum(q not in original_grade for q in line),'wet_points':sum(bool(v and v[2]) for v in limits.values())}
   attempts.append(rec);choices.append((len(bad),line,rec))
   if best is None or len(bad)<len(best[2]):best=(line,limits,bad,rec)
   if not bad:
    heights=cyclic_grade(line,limits)
    if heights is not None:best=(line,limits,bad,rec);break
  if best and not best[2] and cyclic_grade(best[0],best[1]):break
 line,limits,bad,choice=best
 repair_reports=[];closest=None;support_extensions={};grade_cache={}
 def grade_limit(q):
  if q not in grade_cache:grade_cache[q]=bounds_for(q,G,N,blocked,21)
  return grade_cache[q]
 for _,cand,choice0 in sorted(choices,key=lambda v:v[0])[:5]:
  line0,count,fail=repair_line(cand,limit,blocked)
  lim={q:grade_limit(q) for q in line0};bad0=[q for q,v in lim.items() if v is None];h0=cyclic_grade(line0,lim) if not bad0 else None
  grade_repairs=0;extension0={}
  def retaining(L0,limits0,maxgap,maxcount):
   return retaining_solution(L0,limits0,lambda q,gap:bounds_for(q,G,N,blocked,21+gap),occupied,maxgap,maxcount)
  # A few one/two-block local foundations are less disruptive than
  # moving the whole wall. Keep actual ground and grade continuity.
  if h0 is None and not bad0:
   h0,lim,extension0=retaining(line0,lim,2,8)
  if h0 is None and not bad0:
   line0,grade_repairs=repair_grade_cycle(line0,grade_limit,occupied)
   lim={q:grade_limit(q) for q in line0};bad0=[q for q,v in lim.items() if v is None];h0=cyclic_grade(line0,lim) if not bad0 else None
  if h0 is not None and not contains_occupied(line0,occupied):h0=None
  # If a wider detour still cannot fit, allow modest physically supported
  # retaining foundations at exact local deficient stations only.
  if h0 is None and not bad0:
   h0,lim,extension0=retaining(line0,lim,4,max(8,len(line0)//20))
  if not bad0:
   needed,deficits=grade_deficits(line0,lim)
   if closest is None or len(deficits)<len(closest[3]):closest=(line0,lim,needed,deficits)
  repair_reports.append({'choice':choice0,'repaired_runs':count,'grade_reroutes':grade_repairs,'local_foundation_extensions':len(extension0),'remaining_invalid':len(bad0),'cyclic_grade':h0 is not None,'failures':fail})
  if h0 is not None:line,limits,bad,choice=line0,lim,bad0,choice0;support_extensions=extension0;break
 h=cyclic_grade(line,limits) if not bad and contains_occupied(line,occupied) else None
 if h is None and closest:
  line,limits,needed,deficits=closest;bad=[]
 else:needed=h;deficits=[]
 result={'schema_version':1,'source_layout_sha256':digest(layout),'source_grade_sha256':digest(grade),'source_profile_sha256':digest(profile),'source_bridge_reservations_sha256':digest(bridge_reservations) if bridge_reservations else None,'world_seed':L['world_seed'],'stage':'closed contour candidate; geometry not qualified until full grade, gate, water span, native support and traversal proof','attempts':attempts,'repair_attempts':repair_reports,'choice':choice,'centerline':line,'deck_y':h,'local_foundation_extensions':[[x,z,gap] for (x,z),gap in sorted(support_extensions.items())],'minimum_required_deck_y':needed,'grade_deficit_count':len(deficits),'grade_deficit_max':max((d[2] for d in deficits),default=0),'grade_deficit_samples':deficits[:100],'invalid_samples':[list(q) for q in bad[:100]],'cyclic_grade_pass':h is not None,'closed_topology':True,'native_eligibility':False}
 out.mkdir(exist_ok=False);(out/'wall-contour-analysis.json').write_bytes(canon(result));print({k:v for k,v in result.items() if k not in ('centerline','invalid_samples','minimum_required_deck_y','deck_y')})
if __name__=='__main__':
 a=argparse.ArgumentParser()
 for n in ('layout','grade','profile','out'):a.add_argument('--'+n,type=Path,required=True)
 a.add_argument('--bridge-reservations',type=Path);p=a.parse_args();run(p.layout,p.grade,p.profile,p.out,p.bridge_reservations)
