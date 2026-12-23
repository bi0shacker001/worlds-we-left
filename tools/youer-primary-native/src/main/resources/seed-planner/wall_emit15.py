#!/usr/bin/env python3
"""Emit full closed planned wall from an admitted contour, with exact gate
reservations, stair approaches, aligned parapets and water-open spans.
No native eligibility or live writes. Exterior trail planner consumes
gate landing records plus authoritative Cycle mask separately.
"""
import argparse,collections,json,heapq
from pathlib import Path
from perimeter_wall15 import *
from parcel_features11 import conn
AIR='minecraft:air'
def sq(q,r):return {(q[0]+a,q[1]+b) for a in range(-r,r+1) for b in range(-r,r+1)}
def pairpath(start,R,free,G,maxlen=160):
 start=tuple(sorted(start))
 if not set(start)<=free:return None
 def height(p):
  a,b=p;return G[a] if G[a]==G[b] else None
 if height(start) is None:return None
 Q=collections.deque([start]);prev={start:None};sweep={};dist={start:0};target=None
 while Q:
  q=Q.popleft()
  if set(q)<=R:target=q;break
  if dist[q]>=maxlen:continue
  a,b=q;vx,vz=b[0]-a[0],b[1]-a[1];h=height(q)
  for dx,dz in DIR:
   n=tuple(sorted(((a[0]+dx,a[1]+dz),(b[0]+dx,b[1]+dz))))
   if n in prev or not set(n)<=free or height(n) is None or abs(height(n)-h)>1:continue
   prev[n]=q;sweep[n]=set(q)|set(n);dist[n]=dist[q]+1;Q.append(n)
  for dx,dz in ((-vz,vx),(vz,-vx)):
   sw={(a[0]+dx,a[1]+dz),(b[0]+dx,b[1]+dz),a,b}
   if not sw<=free or any(G[t]!=h for t in sw):continue
   for p in q:
    n=tuple(sorted((p,(p[0]+dx,p[1]+dz))))
    if n not in prev:prev[n]=q;sweep[n]=sw;dist[n]=dist[q]+1;Q.append(n)
 if target is None:return None
 path=[];q=target
 while q is not None:path.append(q);q=prev[q]
 path=list(reversed(path));mask=set(v for p in path for v in p)|set().union(*(sweep.get(p,set()) for p in path))
 return path,mask
def gate_grade_options(mask,G,roof,local_cut=2):
 # Exact paired landing/tunnel grade options. Prefer no change; permit
 # only a small local threshold grading, not a wholesale new terrain.
 vals=[G[q] for q in mask]
 lo=max(vals)-local_cut;hi=min(vals)+local_cut
 if roof:hi=min(hi,min(roof)-4)
 return sorted(range(lo,hi+1),key=lambda y:(sum(abs(y-v) for v in vals),max(abs(y-v) for v in vals),y))

def run(layout,grade,profile,contour,out,bridge_reservations=None):
 L=json.loads(layout.read_text());G0=json.loads(grade.read_text());N0,N=native_profile(profile);D=json.loads(contour.read_text())
 assert D['source_layout_sha256']==digest(layout) and D['source_grade_sha256']==digest(grade) and D['source_profile_sha256']==digest(profile)
 G={(x,z):y for x,z,y in G0['columns']};oldG=set(G);G.update({q:a[0] for q,a in N.items() if q not in G})
 plots=set().union(*(rect(p['bounds']) for p in L['plots']));plaza=rect(L['plaza']['bounds']);roads={(x,z) for x,z,y in L['road_columns']};bridge=set(map(tuple,L.get('bridge',{}).get('deck_columns',[])))
 if bridge_reservations:bridge|=set(map(tuple,json.loads(bridge_reservations.read_text())['columns']))
 assert D.get('source_bridge_reservations_sha256')==(digest(bridge_reservations) if bridge_reservations else None)
 blocked=plots|plaza|bridge|roads
 line=list(map(tuple,D['centerline']));
 assert contains_occupied(line,blocked),'wall does not enclose actual city roads/parcels'
 n=len(line);extensions={(x,z):gap for x,z,gap in D.get('local_foundation_extensions',[])}
 assert set(extensions)<=set(line) and all(1<=gap<=4 for gap in extensions.values())
 lim={q:bounds_for(q,G,N,blocked,21+extensions.get(q,0)) for q in line};assert all(lim.values())
 H=cyclic_grade(line,lim);assert H is not None,'no complete deck grade'
 # A one-block isolated summit would require a single stair to face two
 # opposite approaches. Extend the summit by one station where the exact
 # support interval allows, propagating ±1 around the closed loop.
 for _ in range(n):
  peaks=[i for i in range(n) if H[i]>H[(i-1)%n] and H[i]>H[(i+1)%n]]
  if not peaks:break
  i=peaks[0];accepted=False
  for j in ((i-1)%n,(i+1)%n):
   trial=H.copy();trial[j]=H[i];Q=collections.deque([j]);ok=True
   while Q:
    k=Q.popleft()
    if trial[k]>lim[line[k]][1]:ok=False;break
    for t in ((k-1)%n,(k+1)%n):
     if trial[t]<trial[k]-1:trial[t]=trial[k]-1;Q.append(t)
   if ok:H=trial;accepted=True;break
  if not accepted:raise ValueError(('isolated stair summit requires local support replan',line[i]))
 assert not any(H[i]>H[(i-1)%n] and H[i]>H[(i+1)%n] for i in range(n))
 # 3-wide walk band and 5-wide outer boundary. Resolve each column to its
 # nearest centerline station; explicit centerline ownership always wins.
 owner={};outer={}
 for i,q in enumerate(line):
  for p in sq(q,2):
   key=(abs(q[0]-p[0])+abs(q[1]-p[1]),i)
   if p not in outer or key<outer[p]:outer[p]=key
  for p in sq(q,1):
   key=(abs(q[0]-p[0])+abs(q[1]-p[1]),i)
   if p not in owner or key<owner[p]:owner[p]=key
 walk=set(owner);rim=set(outer)-walk;wallmask=set(outer)
 assert not wallmask&blocked
 area=sum(a[0]*b[1]-b[0]*a[1] for a,b in zip(line,line[1:]+line[:1]))
 dry={q for q in G if q in N and N[q][3] is None and N[q][4]>=1}
 free=dry-(blocked|wallmask);free|=roads&dry
 # Road distance on dry compatible grade, bounded to160 cells.
 dist={q:0 for q in roads&free};Q=collections.deque(dist)
 while Q:
  q=Q.popleft();d=dist[q]
  if d>=140:continue
  for t in nbr(q):
   if t in free and t not in dist and abs(G[t]-G[q])<=1:dist[t]=d+1;Q.append(t)
 candidates=[]
 for i,q in enumerate(line):
  a=line[(i-1)%n];b=line[(i+1)%n];dx,dz=b[0]-q[0],b[1]-q[1]
  if (q[0]-a[0],q[1]-a[1])!=(dx,dz):continue
  if any(line[(i+j)%n]!=(q[0]+dx*j,q[1]+dz*j) for j in range(-3,5)):continue
  ox,oz=(dz,-dx) if area>0 else (-dz,dx)
  rows=[(q[0]+dx*j,q[1]+dz*j) for j in (0,1)]
  mask={(x+ox*k,z+oz*k) for x,z in rows for k in range(-3,4)}
  if not mask<=dry or not mask<=G.keys() or mask&blocked:continue
  roof=[H[outer[t][1]] for t in mask&wallmask]
  grades=gate_grade_options(mask,G,roof)
  if not grades:continue
  inner=[(x-3*ox,z-3*oz) for x,z in rows];ext=[(x+3*ox,z+3*oz) for x,z in rows]
  # Prefer existing connected approaches, but local gate grading can make
  # the last short segment feasible where its old native level was off.
  estimate=max(dist.get(t,140) for t in inner)
  for gy in grades:
   earth=sum(abs(G[t]-gy) for t in mask)
   candidates.append((estimate+earth,i,q,rows,inner,ext,(ox,oz),gy,mask))
 # Prefer one gate facing each cardinal side, aligned to actual road path.
 gates=[];gatecols=set();approaches=set();gate_grade_overrides={}
 for direction in DIR:
  for _,i,q,rows,inner,ext,D0,gy,mask in sorted(candidates):
   if D0!=direction or any(abs(q[0]-g['center'][0])+abs(q[1]-g['center'][1])<48 for g in gates):continue
   if mask&(set(gate_grade_overrides)|gatecols|approaches):continue
   previous={t:G[t] for t in mask};G.update({t:gy for t in mask})
   result=pairpath(inner,roads,free,G,140)
   if not result:G.update(previous);continue
   path,track=result
   if track&approaches:G.update(previous);continue
   gate_grade_overrides.update({t:gy for t in mask if previous[t]!=gy})
   gates.append({'id':f'gate-{FACING[direction]}','center':q,'facing':FACING[direction],'ground_y':gy,'exterior_landing':ext,'inside_landing':inner,'road_connection_pair':list(path[-1]),'two_wide_approach_pairs':path,'two_wide_approach_columns':sorted(track),'tunnel_columns':sorted(mask&wallmask),'trail_policy':'requires authoritative Cycle protected extent; branching biome-aware trails clamp at last owned full-width row, >=100 when owned extent allows'})
   gatecols|=mask&wallmask;approaches|=track;break
 if len(gates)<2:print('gate candidates',len(candidates),'selected',len(gates));raise ValueError('closed loop cannot emit without at least two verified connected gates')
 # Continuous two-lane rampart access shafts/stairs. Ground supports on dry
 # native columns, no land cut; target wall centerline and ±1 side lane.
 tower_sites=[];stairs=[];staircols=set()
 for j,g in enumerate(gates):
  qi=next(i for i,q in enumerate(line) if q==tuple(g['center']));outward=next(d for d,s in FACING.items() if s==g['facing']);ox,oz=outward
  for offset in sorted(range(-45,46),key=lambda a:(abs(a-9),a)):
   if abs(offset)<5:continue
   i=(qi+offset)%n;q=line[i];prev=line[(i-1)%n];nxt=line[(i+1)%n]
   tangent=(q[0]-prev[0],q[1]-prev[1]);dx,dz=tangent
   if nxt!=(q[0]+dx,q[1]+dz) or dx*ox+dz*oz:continue
   top=[q,(q[0]+dx,q[1]+dz)]
   if H[i]!=H[(i+1)%n]:continue
   ytop=H[i];found=None
   for count in range(4,22):
    low=[(x-ox*count,z-oz*count) for x,z in top]
    if not set(low)<=dry or len({G[t] for t in low})!=1 or G[low[0]]+count!=ytop:continue
    cols={(x-ox*k,z-oz*k) for x,z in top for k in range(1,count+1)}
    if not cols<=dry or cols&(blocked|gatecols|approaches|staircols):continue
    if any(G[x-ox*k,z-oz*k]>ytop-k for x,z in top for k in range(1,count+1)):continue
    found=(count,low,cols);break
   if not found:continue
   count,low,cols=found;staircols|=cols
   stairs.append({'gate':g['id'],'wall_landing':top,'ground_landing':low,'height':count,'direction':outward,'top_y':ytop,'columns':sorted(cols)})
   tower_sites.append((i,q));break
 if not stairs:raise ValueError('no actual ground-to-wall stair access')
 # Build explicit structural voxel map. No terrain edit outside actual wall
 # supports; wet spans emit deck+parapet only, sparse piers support them.
 M={};deckY={q:H[i] for q,(_,i) in owner.items()};wet_points={i for i,q in enumerate(line) if N[q][3] is not None}
 piercols=set();water={q for q,v in N.items() if v[3] is not None};pier_stations=[];pier_shifts=0
 def preserve_water(q):
  # Local removal is accepted only if the four neighboring water nodes
  # remain connected without this or prior pier cells. Reject singleton
  # deletion and actual articulation points; no compensating splits.
  available=water-piercols-{q};near=set(nbr(q))&available
  if not near:return False
  if len(near)==1:return True
  start=min(near);seen={start};Q=[start]
  while Q and not near<=seen:
   t=Q.pop()
   for a in nbr(t):
    if a in available and a not in seen:seen.add(a);Q.append(a)
  return near<=seen
 for i,q in enumerate(line):
  if i not in wet_points or i%12:continue
  candidates=[]
  for j in range(-4,5):
   k=(i+j)%n
   if k not in wet_points:continue
   for t in sq(line[k],1):
    if t in water and t in wallmask and t not in piercols and N[t][4]>=2 and (N[t][5] is None or N[t][5].startswith("minecraft:water[")):candidates.append((abs(j),abs(t[0]-line[k][0])+abs(t[1]-line[k][1]),k,t))
  for _,__,k,t in sorted(candidates):
   if preserve_water(t):
    piercols.add(t);pier_stations.append(k);pier_shifts+=t!=q;break
 # Require every wet station within bounded 16 longitudinal blocks of a
 # dry bank or actual sparse pier; no unsupported long over-water deck.
 supports0={i for i in range(n) if i not in wet_points}|set(pier_stations)
 if any(min(min((i-j)%n,(j-i)%n) for j in supports0)>16 for i in wet_points):raise ValueError('wet span unsupported after water-preserving pier selection')
 # Every wet-column support is a single isolated pier, not an underwater
 # curtain, and all other native liquid columns remain unfilled.
 def put(q,s):M[q]='minecraft:'+s.removeprefix('minecraft:')
 for q,(_,i) in sorted(outer.items()):
  x,z=q;y=H[i];native_y=N[q][0];wet=N[q][3]
  if wet is None:
   for yy in range(G[q]+1,y+1):
    if q in gatecols and yy<=G[q]+3:continue
    put((x,yy,z),'stone_bricks')
  else:
   if q in piercols:
    for yy in range(native_y+1,y+1):put((x,yy,z),'stone_bricks')
   else:put((x,y,z),'stone_bricks')
  if q in rim:
   put((x,y+1,z),'stone_bricks')
   if i%3==0:put((x,y+2,z),'chiseled_stone_bricks')
  else:
   # Clear only explicitly authored deck air cells (no native feature
   # removal without outer admission guard).
   put((x,y+1,z),AIR);put((x,y+2,z),AIR)
 # The gate tunnel itself has an actual two-wide paved threshold at
 # exactly its confirmed grade, rather than an unpaved gap between paths.
 for q in sorted(gatecols):
  put((q[0],G[q],q[1]),'stone_bricks')
 # Purposeful 7x7 corner towers at real aligned direction changes.
 # Flat shared deck platform, continuous wall entrances, symmetric corner
 # merlons. No terrain cut and no corner floating over water.
 towers=[];towercols=set()
 for i,q in enumerate(line):
  a=line[(i-1)%n];b=line[(i+1)%n]
  if (q[0]-a[0],q[1]-a[1])==(b[0]-q[0],b[1]-q[1]):continue
  if any(H[(i+j)%n]!=H[i] for j in range(-4,5)):continue
  area=sq(q,3)
  if not area<=dry or area&(blocked|gatecols|approaches|staircols|towercols):continue
  if max(G[t] for t in area)-min(G[t] for t in area)>3 or any(H[i]-G[t]<4 or H[i]-G[t]>21 for t in area):continue
  if any(abs(q[0]-t['center'][0])+abs(q[1]-t['center'][1])<16 for t in towers):continue
  # Tower platform merges actual wall walk on both incoming directions.
  y=H[i];inner=sq(q,2);border=area-inner
  for x,z in sorted(area):
   for yy in range(G[x,z]+1,y+1):put((x,yy,z),'stone_bricks')
   if (x,z) in inner or (x,z) in walk:
    put((x,y+1,z),AIR);put((x,y+2,z),AIR)
   else:
    put((x,y+1,z),'stone_bricks')
    if abs(x-q[0])==3 and abs(z-q[1])==3 or (abs(x-q[0])+abs(z-q[1]))%2==0:put((x,y+2,z),'chiseled_stone_bricks')
  towercols|=area;towers.append({'center':q,'deck_y':y,'bounds':[q[0]-3,q[0]+3,q[1]-3,q[1]+3],'shared_walk_cells':sorted(area&walk),'corner_merlon_policy':'mirrored opposite edge parity, solid corner caps','scope':'dry shared platform tower; lower guardroom not claimed'})
 # Correct actual centerline steps and cross-section adjacent height cells:
 # higher support block gets stair facing uphill. At conflicting axes retain
 # full block and require the independent centerline traversal below.
 for i,q in enumerate(line):
  y=H[i];prev=line[(i-1)%n];nxt=line[(i+1)%n]
  lower=[t for t,j in ((prev,(i-1)%n),(nxt,(i+1)%n)) if H[j]==y-1]
  if lower:
   t=lower[0];f=FACING[q[0]-t[0],q[1]-t[1]]
   put((q[0],y,q[1]),f'stone_brick_stairs[facing={f},half=bottom,shape=straight,waterlogged=false]')
 # Match uphill stair states across the side lanes as well as centerline,
 # then prove actual connected walking graph. Keep tower walk platforms.
 for q in sorted(walk-set(line)):
  y=deckY[q]
  lower=[t for t in nbr(q) if t in deckY and deckY[t]==y-1]
  if lower and M.get((q[0],y,q[1]),AIR)!='minecraft:air':
   t=min(lower);f=FACING[q[0]-t[0],q[1]-t[1]]
   put((q[0],y,q[1]),f'stone_brick_stairs[facing={f},half=bottom,shape=straight,waterlogged=false]')
 for s in stairs:
  ox,oz=s['direction'];top_y=s['top_y'];top=s['wall_landing']
  for x,z in top:
   for k in range(1,s['height']):
    q=(x-ox*k,z-oz*k);y=top_y-k
    for yy in range(G[q]+1,y):put((q[0],yy,q[1]),'stone_bricks')
    put((q[0],y,q[1]),f'stone_brick_stairs[facing={FACING[ox,oz]},half=bottom,shape=straight,waterlogged=false]')
    put((q[0],y+1,q[1]),AIR);put((q[0],y+2,q[1]),AIR)
 # Author exact gate-to-road path floor states on already reserved dry
 # grade. No cut/fill and no changes to existing road supports. Outer
 # exploration network remains separate until authoritative Cycle mask.
 approach_ops={}
 for gate in gates:
  pairs=[list(map(tuple,p)) for p in gate['two_wide_approach_pairs']]
  for q in map(tuple,gate['two_wide_approach_columns']):
   if q in roads:continue
   approach_ops[q[0],G[q],q[1]]='minecraft:polished_andesite'
  for pair0,pair1 in zip(pairs,pairs[1:]):
   if G[pair0[0]]==G[pair1[0]]:continue
   high,low=(pair1,pair0) if G[pair1[0]]>G[pair0[0]] else (pair0,pair1)
   for q in high:
    if q in roads:continue
    candidates0=[t for t in low if abs(q[0]-t[0])+abs(q[1]-t[1])==1]
    if not candidates0:raise ValueError(('gate route stair direction',gate['id'],q))
    t=candidates0[0];face=FACING[q[0]-t[0],q[1]-t[1]]
    state=f'minecraft:stone_brick_stairs[facing={face},half=bottom,shape=straight,waterlogged=false]'
    pos=q[0],G[q],q[1]
    if '_stairs[' in approach_ops.get(pos,'') and approach_ops[pos]!=state:raise ValueError(('gate route isolated peak requires replan',gate['id'],pos))
    approach_ops[pos]=state
 # Independent centerline physical walk: every support block, headroom,
 # orientation at one-block rise and same-height turns. Reject any gap.
 failures=[]
 for i,q in enumerate(line):
  y=H[i];nxt=line[(i+1)%n];yy=H[(i+1)%n]
  if M.get((q[0],y,q[1]),AIR)==AIR or any(M.get((q[0],y+k,q[1]),AIR)!='minecraft:air' for k in (1,2)):failures.append([i,q,'headroom'])
  if yy!=y:
   high=nxt if yy>y else q;low=q if yy>y else nxt;hy=max(y,yy);f=FACING[high[0]-low[0],high[1]-low[1]]
   if 'facing='+f+',' not in M.get((high[0],hy,high[1]),''):failures.append([i,q,'stairs'])
 assert not failures,failures[:10]
 # Exact physical walk graph: every declared side-lane cell must be
 # reachable by same-level movement or correctly faced uphill stairs.
 W={q for q in walk if M.get((q[0],deckY[q],q[1]),AIR)!=AIR and all(M.get((q[0],deckY[q]+k,q[1]),AIR)==AIR for k in (1,2))}
 visited={line[0]};Q=collections.deque(visited)
 while Q:
  q=Q.popleft()
  for t in nbr(q):
   if t not in W or t in visited:continue
   y,yy=deckY[q],deckY[t]
   if abs(yy-y)>1:continue
   if y!=yy:
    hi,lo=(t,q) if yy>y else (q,t);f=FACING[hi[0]-lo[0],hi[1]-lo[1]]
    if 'facing='+f+',' not in M.get((hi[0],max(y,yy),hi[1]),''):continue
   visited.add(t);Q.append(t)
 if len(visited)!=len(W):raise ValueError(('side lane physical connectivity failed',len(W),len(visited)))
 line_set=set(line);two_lane=sum(any(t in visited and t not in line_set and deckY[t]==H[i] for t in nbr(q)) for i,q in enumerate(line))
 # Gate tunnel feet/head cells must be clear in actual planned structural M.
 for g in gates:
  for x,z in g['tunnel_columns']:
   assert M.get((x,g['ground_y'],z))=='minecraft:stone_bricks',('gate floor missing',g['id'],x,z)
   for y in range(g['ground_y']+1,g['ground_y']+4):assert M.get((x,y,z),AIR)==AIR,('gate blocked',g['id'],x,y,z)
 water={q for q,v in N.items() if v[3] is not None}
 def sizes(cells):
  remain=set(cells);out=[]
  while remain:
   got=conn(remain,{next(iter(remain))});out.append(len(got));remain-=got
  return sorted(out,reverse=True)
 before=sizes(water);after=sizes(water-piercols)
 assert len(before)==len(after),'water component split'
 result={'schema_version':1,'source_layout_sha256':digest(layout),'source_grade_sha256':digest(grade),'source_profile_sha256':digest(profile),'source_bridge_reservations_sha256':digest(bridge_reservations) if bridge_reservations else None,'source_contour_sha256':digest(contour),'world_seed':L['world_seed'],'scope':'emit-ready structural wall geometry for separate candidate; native feature/volume and Cycle extent admission pending','centerline':line,'deck_y':H,'gate_records':gates,'gate_grade_overrides':[[x,z,y] for (x,z),y in sorted(gate_grade_overrides.items())],'stair_access':stairs,'corner_towers':towers,'water_pier_columns':sorted(piercols),'native_water_policy':'open deck spans, single sparse pier columns only; exact native water connectivity and whole support volume must be certified before publication','chunks':{k:{'operations':v} for k,v in pack(M).items()},'gate_approach_chunks':{k:{'operations':v} for k,v in pack(approach_ops).items()},'audit':{'closed_loop':True,'centerline_cells':len(line),'deck_walk_columns':len(walk),'actual_connected_deck_walk_columns':len(visited),'centerline_stations_with_parallel_same_height_lane':two_lane,'nonwalk_side_columns':len(walk)-len(W),'authored_gate_approach_voxels':len(approach_ops),'wall_width':5,'gates':len(gates),'locally_graded_gate_columns':len(gate_grade_overrides),'two_wide_road_approaches':len(gates),'stair_accesses':len(stairs),'native_water_pier_columns':len(piercols),'water_preserving_pier_shifts':pier_shifts,'native_water_components_before':len(before),'native_water_components_after':len(after),'corner_towers':len(towers),'planned_voxels':len(M),'centerline_walk_failures':0,'local_foundation_extensions':len(extensions),'native_eligibility':False,'outside_old_grade_columns':len(wallmask-oldG),'trail_emission':False}}
 out.mkdir(exist_ok=False);(out/'wall-operations.json').write_bytes(canon(result));(out/'gate-records.json').write_bytes(canon({'source_wall_ops_sha256':sha(canon(result)),'gate_records':gates}));print(result['audit'])
if __name__=='__main__':
 p=argparse.ArgumentParser()
 for n in ('layout','grade','profile','contour','out'):p.add_argument('--'+n,type=Path,required=True)
 p.add_argument('--bridge-reservations',type=Path);a=p.parse_args();run(a.layout,a.grade,a.profile,a.contour,a.out,a.bridge_reservations)
