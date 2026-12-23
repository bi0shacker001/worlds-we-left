#!/usr/bin/env python3
"""Iteration03 shared terrain/architecture/landscaping planning stage (no runtime writes)."""
import argparse,collections,json,math,random,pathlib
from citygen import generate,rect,cells,adj,rows,span
from cityops import parse,split
ROOT=pathlib.Path(__file__).parent
SEED=8397010567049089709
class Union:
 def __init__(self,points):self.parent={p:p for p in points};self.size={p:1 for p in points}
 def find(self,p):
  root=p
  while self.parent[root]!=root:root=self.parent[root]
  while self.parent[p]!=p:p,self.parent[p]=self.parent[p],root
  return root
 def merge(self,a,b):
  if a not in self.parent or b not in self.parent:return
  a,b=self.find(a),self.find(b)
  if a==b:return
  if self.size[a]<self.size[b]:a,b=b,a
  self.parent[b]=a;self.size[a]+=self.size[b]
 def group(self,v):
  v=[p for p in v if p in self.parent]
  if v:
   a=v[0]
   for b in v[1:]:self.merge(a,b)
class World:
 def __init__(self):self.ops=[]
 def fill(self,x,y,z,X,Y,Z,b):
  if x>X or y>Y or z>Z:raise ValueError((x,y,z,X,Y,Z,b))
  self.ops.append((x,y,z,X,Y,Z,'minecraft:'+b.removeprefix('minecraft:')))
 def point(self,x,y,z,b):self.fill(x,y,z,x,y,z,b)
 def plane(self,mask,y,b):
  for a,c,z in rows(mask):self.fill(a,y,z,c,y,z,b)
def solve(d,layers,report,donor=None):
 terrain=set().union(*layers.values());R=set().union(*(layers[k] for k in ('major','major_edge','minor','minor_edge')))
 U=Union(terrain);fixed=[]
 # Actual terrain is shared: solve on whole lawn + infrastructure column set.
 # This explicit planned model is deterministic and broad (no distance-to-road term).
 x0,X,z0,Z=d['bounds'];rng=random.Random(SEED)
 def target(p):
  x,z=p;u=(x-x0)/(X-x0);v=(z-z0)/(Z-z0)
  # Approved contour motif: center/west 72–73, both north and south
  # elevated to 74–76, and a localized harbor descent.
  broad=72+3.0*math.exp(-((v-.10)/.25)**2)+2.7*math.exp(-((v-.85)/.22)**2)+1.0*u*math.exp(-((v-.10)/.25)**2)
  # Exact native southeast is a dry hill, never excavate the old harbor basin.
  return broad+.65*math.sin(2*math.pi*u)*math.sin(math.pi*v)
 if donor:
  # Partial donor points only bias the broad trend, not force native cliffs into city.
  points=donor;coarse={}
  for x in range(x0//16,X//16+1):
   for z in range(z0//16,Z//16+1):
    xx=x*16+8;zz=z*16+8;near=sorted(points,key=lambda q:(q[0]-xx)**2+(q[1]-zz)**2)[:4]
    distance=math.sqrt((near[0][0]-xx)**2+(near[0][1]-zz)**2)
    weights=[1/max(25,(q[0]-xx)**2+(q[1]-zz)**2) for q in near]
    local=sum(w*q[2] for w,q in zip(weights,near))/sum(weights)
    coarse[x,z]=(max(69,min(77,local)),max(0,min(.25,.25*(1-distance/96))))
  def baseline(p):
   x,z=p;local,blend=coarse[x//16,z//16]
   return (1-blend)*target(p)+blend*local
 else:baseline=target
 # Every building/farm is a single flat pad. Its door threshold and near landing
 # are part of the same component, not a separately elevated path.
 for p in d['plots']:
  footprint=cells(p['cells']) if 'cells' in p else rect(p['bounds'])
  pads=set(footprint);dx,dz={'east':(1,0),'west':(-1,0),'north':(0,-1),'south':(0,1)}[p['entrance_side']]
  for x,z in p['gate_or_door']:
   for i in (1,2):
    q=x+dx*i,z+dz*i
    if q in R:pads.add(q)
  U.group(sorted(pads))
 # Street profile is a real transverse equal-height cross section.
 # Intersections/elbows union the swept 4-wide section, no separately graded edges.
 for route in d['paths']:
  path=list(map(tuple,route['anchors']))
  for i,(x,z) in enumerate(path):
   if len(path)<2:continue
   a=path[max(0,i-1)];b=path[min(len(path)-1,i+1)]
   transverse=set()
   if a[0]!=b[0]:transverse|={(x,z+j) for j in (-1,0,1,2)}
   if a[1]!=b[1]:transverse|={(x+j,z) for j in (-1,0,1,2)}
   U.group(sorted(transverse&R))
 # The plaza is owned by square paving (not trail) and forms a level central terrace.
 # Ramparts share a continuous walking datum, including tower access and stair landings.
 plaza=layers['plaza'];plaza_landing=plaza|{q for p in plaza for q in span(p,2) if q in R};U.group(sorted(plaza_landing));fixed.append((next(iter(plaza)),72))
 water=layers.get('water',set());U.group(sorted(water))
 if water:fixed.append((next(iter(water)),62))
 # Maintain continuous medieval wall deck; explicitly include all ramps/tower footprints.
 wall=layers['wall'];ramp_pad=set(wall)
 for x,z in report['towers']:ramp_pad|=span((x,z),4)
 for p in report['rampart_access']:
  x,z=p['landing'];dx,dz=p['ascent'];px,pz=-dz,dx
  ramp_pad|={(x-dx*i+px*j,z-dz*i+pz*j) for i in range(0,9) for j in range(2)}
 U.group(sorted(ramp_pad&terrain));fixed.append((next(iter(wall)),72))
 # No artificial southeastern basin or dock: genuine shoreline relocation pending.
 def resolve_components():
  groups=collections.defaultdict(list)
  for p in terrain:groups[U.find(p)].append(p)
  # Evaluate target only once per column, cached before the graph solve.
  heights={k:round(sum(baseline(p) for p in v)/len(v)) for k,v in groups.items()}
  pinned={}
  for p,h in fixed:
   k=U.find(p)
   if k in pinned and pinned[k]!=h:
    raise ValueError(('contradictory flat pad constraints',p,h,pinned[k]))
   pinned[k]=h;heights[k]=h
  # Build component adjacency; enforce Lipschitz envelope from fixed constraints.
  # Integer unit slope is a hard max for all shared terrain columns.
  neighbors=collections.defaultdict(set)
  for p in terrain:
   a=U.find(p)
   for q in ((p[0]+1,p[1]),(p[0],p[1]+1)):
    if q in terrain and ((p in water)==(q in water)):
     b=U.find(q)
     if a!=b:neighbors[a].add(b);neighbors[b].add(a)
  # Propagate high/low constraints by multi-source heap distance.
  import heapq
  lo={};hi={};hq=[]
  for k,h in pinned.items():lo[k]=h;heapq.heappush(hq,(-h,k))
  while hq:
   nh,a=heapq.heappop(hq);h=-nh
   if lo[a]!=h:continue
   for b in neighbors[a]:
    v=h-1
    if v>lo.get(b,-1000):lo[b]=v;heapq.heappush(hq,(-v,b))
  hq=[]
  for k,h in pinned.items():hi[k]=h;heapq.heappush(hq,(h,k))
  while hq:
   h,a=heapq.heappop(hq)
   if hi[a]!=h:continue
   for b in neighbors[a]:
    v=h+1
    if v<hi.get(b,1000):hi[b]=v;heapq.heappush(hq,(v,b))
  for k in heights:
   if lo.get(k,-99)>hi.get(k,999):raise ValueError(('incompatible adjacent pads',k))
   heights[k]=max(lo.get(k,-99),min(hi.get(k,999),heights[k]))
  # Propagate component max grade difference to adjacent lower groups; raises
  # only terrain globally, never a separate road deck. Fixed upper bounds hold.
  hq=[(-h,k) for k,h in heights.items()];heapq.heapify(hq)
  while hq:
   nh,a=heapq.heappop(hq);h=-nh
   if heights[a]!=h:continue
   for b in neighbors[a]:
    if heights[b]<h-1:
     if h-1>hi.get(b,999):raise ValueError('terrain pin infeasible')
     heights[b]=h-1;heapq.heappush(hq,(-(h-1),b))
  G={p:heights[U.find(p)] for p in terrain}
  for p in terrain:
   if any(abs(G[p]-G[q])>1 for q in adj(p) if q in G and ((p in water)==(q in water))):raise ValueError(('grade discontinuity',p))
  return G,groups,heights,lo,hi,pinned,neighbors
 G,groups,heights,lo,hi,pinned,neighbors=resolve_components()
 # Opposite high neighbors are a one-cell trough, not a corner. Raise the
 # entire shared terrain component (not just that road block) where feasible,
 # propagate the global one-block slope bound, and never change pinned grades.
 import heapq
 for iteration in range(32):
  bad=[]
  for p in R-plaza:
   ups=[q for q in adj(p) if q in R and G[q]==G[p]+1]
   if len(ups)>2 or len(ups)==2 and ups[0][0]+ups[1][0]==2*p[0] and ups[0][1]+ups[1][1]==2*p[1]:bad.append(p)
  if not bad:break
  changed=set();down=set()
  for p in sorted(bad):
   k=U.find(p);new=heights[k]+1
   if k in pinned or new>hi.get(k,999):
    # Pinned low terrace: instead lower surrounding high components into
    # the same shared contour, not into artificial roadway trenches.
    for q in adj(p):
     if q in R and G[q]==G[p]+1:
      b=U.find(q);v=heights[k]
      if b in pinned or v<lo.get(b,-999):raise ValueError(('opposed stair trough between fixed pads',p,q))
      heights[b]=v;down.add(b)
   else:heights[k]=new;changed.add(k)
  todo=[(-heights[k],k) for k in changed];heapq.heapify(todo)
  while todo:
   nh,k=heapq.heappop(todo);h=-nh
   if heights[k]!=h:continue
   for b in neighbors[k]:
    if heights[b]<h-1:
     if h-1>hi.get(b,999):raise ValueError('trough solution exceeds pinned envelope')
     heights[b]=h-1;changed.add(b);heapq.heappush(todo,(-(h-1),b))
  todo=[(heights[k],k) for k in down];heapq.heapify(todo)
  while todo:
   h,k=heapq.heappop(todo)
   if heights[k]!=h:continue
   for b in neighbors[k]:
    if heights[b]>h+1:
     if h+1<lo.get(b,-999):raise ValueError('trough solution violates minimum pinned envelope')
     heights[b]=h+1;down.add(b);heapq.heappush(todo,(h+1,b))
  for k in changed|down:
   for p in groups[k]:G[p]=heights[k]
 else:raise ValueError('opposed transition solve did not converge')
 for p in d['plots']:
  a=cells(p['cells']) if 'cells' in p else rect(p['bounds']);h={G[q] for q in a}
  if len(h)!=1:raise ValueError(('nonflat plot pad',p['name']))
  p['ground_y']=h.pop();p['feet_y']=p['ground_y']+1
 d['town_square']['ground_y']=72;d['town_square']['feet_y']=73;d['harbor']={'status':'southeast basin/pier disabled; exact native southeast survey proves dry hillside; genuine west/north shoreline relocation pending','water_y':None,'deck_y':None,'preserve_native_southeast':True}
 return G,groups
def shifted(base_commands,G):
 W=World()
 for cmd in base_commands:
  x,y,z,X,Y,Z,b=parse(cmd)
  for zz in range(z,Z+1):
   a=x;prev=G.get((x,zz),72)-72
   for xx in range(x+1,X+1):
    delta=G.get((xx,zz),72)-72
    if delta!=prev:
     W.fill(a,y+prev,zz,xx-1,Y+prev,zz,b);a=xx;prev=delta
   W.fill(a,y+prev,zz,X,Y+prev,zz,b)
 return W
def plan(seed=SEED,donor=None,layout=None,feature_seeds=None,nominal_grade=72):
 source=ROOT/'wwl-firstlight-02e-plains-native'/'city-layout.json';d=json.loads(json.dumps(layout)) if layout is not None else json.loads(source.read_text());d['status']='iteration03: organic shared graded terrain; explicit dock and landscaping'
 d['landscape']['trees']=[];d['landscape']['tree_target']=0
 # Farm rings use 8-neighbor boundary (orthogonally connected at diagonal corners),
 # then clear only the interior approach lane while explicit gate pair seals the edge.
 for p in d['plots']:
  if 'cells' not in p:continue
  a=cells(p['cells']);gates=cells(p['gate_or_door'])
  dx,dz={'east':(1,0),'west':(-1,0),'north':(0,-1),'south':(0,1)}[p['entrance_side']]
  others=set().union(*(cells(q['cells']) if 'cells' in q else rect(q['bounds']) for q in d['plots'] if q is not p))
  roads0=set().union(*(cells(d[k]) for k in ('primary_core','primary_edge','minor_core','minor_edge')))
  # Grow the inward garden landing if the historic polygon narrows beside its
  # selected gate. Keep a full two-lane first/second row with orthogonal side
  # fence support; never carve a genuine boundary cell into an animal escape.
  need=set()
  for x,z in gates:
   for i in (1,2):
    q=(x-dx*i,z-dz*i);need.add(q);need.update(adj(q))
  extra=need-a
  if extra&(others|roads0):raise ValueError(('farm landing cannot widen',p['name'],extra&(others|roads0)))
  a|=extra;p['cells']=sorted(a);p['bounds']=[min(x for x,z in a),max(x for x,z in a),min(z for x,z in a),max(z for x,z in a)]
  ring={q for q in a if any(n not in a for n in span(q,1))}
  boundary={q for q in a if any(n not in a for n in adj(q))}
  for x,z in gates:
   for i in (1,2):
    q=(x-dx*i,z-dz*i)
    if q in boundary:raise ValueError(('farm gate interior is boundary',p['name'],q))
    ring.discard(q)
  p['fence_mask']=sorted(ring-gates)
 feature_seeds=feature_seeds or {}
 from seed_contract import derive_seed
 archseed=feature_seeds.get('architecture',seed)
 for p in d['plots']:
  if p['kind'] in ('home','civic'):
   variant_rng=random.Random(derive_seed(archseed if archseed<2**63 else archseed-2**64,'minecraft:overworld',d.get('city_id','city'),p['name']))
   p['roof_max_rise']=variant_rng.randint(3,8);p['ridge_axis']=variant_rng.choice(('x','z'));p['window_step']=variant_rng.choice((4,5,6,7));p['window_symmetry']=True;p['timber_frame']=p['kind']=='home' and variant_rng.random()<.55
  if p.get('courtyard_bounds'):p['roof_style']='courtyard03'
  if p['name']=='Glass conservatory':p['roof_style']='conservatory03'
 wall_buffer=set().union(*(span(q,5) for q in cells(d['wall'])))
 d['water_cells']=[]
 # Extend existing harbor track across 3 dry blocks to the planned pier.
 # Preserve historic dry warehouse access; do not extend a road into a fake basin.
 # Run original global surface compiler, then resolve grade field and transform
 # every operation into exact absolute height before any chunk slices exist.
 r,commands,layers=generate(d,feature_seeds.get('architecture',seed),72)
 layers['tower_foundations']=set().union(*(span(tuple(t),4) for t in r['towers']))
 G,groups=solve(d,layers,r,donor);W=shifted(commands,G)
 plaza=layers['plaza'];roads=set().union(*(layers[k] for k in ('major','major_edge','minor','minor_edge')))
 # Plaza owns its surface completely, including all incoming route-mask cells.
 # No gravel/dirt stripes. Amenities remain on top.
 for a,b,z in rows(plaza):W.fill(a,72,z,b,72,z,'smooth_stone')
 # Real stairs rest ON the lower surface and meet adjacent upper ground;
 # no recessed stairs and no steps on equal-height road surfaces.
 stairs=[];blocked=[]
 for p in sorted(roads-plaza):
  h=G[p];ups=[q for q in adj(p) if q in roads and G[q]==h+1]
  if not ups:continue
  # At a level junction an ascending neighbor is a deliberate transition.
  # Multiple conflicting directions must be flagged, never silently built.
  q=ups[0];dx,dz=q[0]-p[0],q[1]-p[1];f={(1,0):'east',(-1,0):'west',(0,1):'south',(0,-1):'north'}[dx,dz];shape='straight'
  if len(ups)>1:
   if len(ups)!=2:blocked.append((p,ups));continue
   other=(ups[1][0]-p[0],ups[1][1]-p[1])
   if other== (dz,-dx):shape='inner_left'
   elif other==(-dz,dx):shape='inner_right'
   else:blocked.append((p,ups));continue
  W.point(p[0],h+1,p[1],f'stone_brick_stairs[facing={f},half=bottom,shape={shape},waterlogged=false]')
  stairs.append([p[0],h+1,p[1],f,shape])
 # Southeast artificial harbor has been deliberately removed from this iteration.
 # Towers: complete prepared footprint and solid floor at ground/rampart deck,
 # backed ladder, hatch, connected two-sided rampart doors and light.
 for tx,tz in r['towers']:
  t=span((tx,tz),4);h=G[(tx,tz)];W.plane(t,h,'stone_bricks')
  W.plane(t,h+7,'stone_bricks')
  # Ladder against east ring (backing x+4), from grade through deck to roof.
  for yy in range(h+1,h+13):
   W.point(tx+3,yy,tz,'ladder[facing=west,waterlogged=false]')
  W.point(tx+3,h+12,tz,'ladder[facing=west,waterlogged=false]')
  # Keep the backing wall solid except the ground/upper hatches.
  for yy in range(h+1,h+12):W.point(tx+4,yy,tz,'stone_bricks')
  # Entrance on inward-facing side with clear terrain approach.
  for dx,dz in ((1,0),(-1,0),(0,1),(0,-1)):
   if (dx,dz)==(1,0) or (tx+5*dx,tz+5*dz) not in layers['grass']:continue
   px,pz=-dz,dx
   for i in range(2):
    xx,zz=tx+4*dx+px*i,tz+4*dz+pz*i
    if xx==tx+4 and zz==tz:continue
    W.fill(xx,h+1,zz,xx,h+3,zz,'air')
   break
  # Two-wide deck portals on the existing rampart passage sides.
  for dx,dz in ((1,0),(-1,0),(0,1),(0,-1)):
   if (tx+5*dx,tz+5*dz) not in layers['wall']:continue
   px,pz=-dz,dx
   for i in range(2):
    xx,zz=tx+4*dx+px*i,tz+4*dz+pz*i
    if xx==tx+4 and zz==tz:continue
    W.fill(xx,h+8,zz,xx,h+10,zz,'air')
  W.point(tx-2,h+1,tz-2,'lantern[hanging=false,waterlogged=false]')
  W.point(tx-2,h+8,tz-2,'lantern[hanging=false,waterlogged=false]')
 # Complete connected fence states explicitly; gate axes match road approach.
 for p in d['plots']:
  if 'cells' not in p:continue
  fence=cells(p['fence_mask']);gates=cells(p['gate_or_door']);h=p['ground_y']
  for x,z in sorted(fence):
   props=[]
   for name,dx,dz in [('east',1,0),('north',0,-1),('south',0,1),('west',-1,0)]:
    q=(x+dx,z+dz);connected=q in fence
    if q in gates:connected=(p['entrance_side'] in ('north','south')) if dx else (p['entrance_side'] in ('east','west'))
    props.append(f'{name}={str(connected).lower()}')
   W.point(x,h+1,z,'oak_fence['+','.join(props)+',waterlogged=false]')
 from landscape03 import add_landscape
 landscape=add_landscape(d,layers,G,W,feature_seeds.get('landscape',seed));d['landscape_resolved']=landscape;r['tree_count']=len(landscape['trees']);r['plant_count']=len(landscape['plants'])
 if nominal_grade!=72:
  offset=nominal_grade-72
  G={p:h+offset for p,h in G.items()};W.ops=[(x,y+offset,z,X,Y+offset,Z,b) for x,y,z,X,Y,Z,b in W.ops];stairs=[[x,y+offset,z,f,shape] for x,y,z,f,shape in stairs]
  for p in d['plots']:p['ground_y']+=offset;p['feet_y']+=offset
  d['town_square']['ground_y']+=offset;d['town_square']['feet_y']+=offset
  for t in landscape['trees']:
   for k in ('root','trunk_base'):t[k][1]+=offset
   for k in ('log_positions','leaf_positions'):
    for p in t[k]:p[1]+=offset
  for p in landscape['plants']:p['root'][1]+=offset
  r['ground_block_y']=nominal_grade;r['feet_y']=nominal_grade+1
 return d,r,layers,G,W,stairs,blocked
if __name__=='__main__':
 p=argparse.ArgumentParser();p.add_argument('--donor',type=pathlib.Path,required=True);a=p.parse_args();d,r,l,G,W,stairs,blocked=plan(donor=json.loads(a.donor.read_text())['points'])
 print('heights',collections.Counter(G.values()),'stairs',len(stairs),'conflicting stair candidates',len(blocked),blocked[:5])
