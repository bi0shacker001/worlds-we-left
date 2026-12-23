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
def solve(d,layers,report,donor=None,road_model=None):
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
 # Canonical road graph. Cross-section/turn/junction plateaus and adjoining
 # first verges share the city field; ONLY explicit longitudinal cross cuts
 # are permitted to differ by one elevation level.
 if road_model is None:raise ValueError('road graph required')
 from road04 import enforce
 enforce(U,road_model,terrain)
 # The plaza is owned by square paving (not trail) and forms a level central terrace.
 # Ramparts share a continuous walking datum, including tower access and stair landings.
 plaza=layers['plaza'];plaza_landing=plaza|{q for p in plaza for q in span(p,2) if q in R};U.group(sorted(plaza_landing));fixed.append((next(iter(plaza)),72))
 water=layers.get('water',set());U.group(sorted(water))
 if water:fixed.append((next(iter(water)),62))
 # Maintain continuous medieval wall deck; explicitly include all ramps/tower footprints.
 wall=layers['wall'];ramp_pad=set(wall)
 for x,z in report['towers']:ramp_pad|=span((x,z),4)
 # Choose real ground doors and level landings before terrain freeze. Avoid
 # the curtain wall column even if earlier grass masks included it.
 tower_entries={};cx=(d['bounds'][0]+d['bounds'][1])/2;cz=(d['bounds'][2]+d['bounds'][3])/2
 for tx,tz in report['towers']:
  directions=sorted(((1,0),(-1,0),(0,1),(0,-1)),key=lambda n:-(n[0]*(cx-tx)+n[1]*(cz-tz)))
  found=None
  for dx,dz in directions:
   px,pz=-dz,dx
   for offset in (-2,-1,1,2,-3,3,-4):
    doorway={(tx+4*dx+px*i,tz+4*dz+pz*i) for i in (offset,offset+1)}
    if (tx+4,tz) in doorway:continue
    landing={(tx*j*0+tx+dx*j+px*i,tz+dz*j+pz*i) for j in (5,6) for i in (offset,offset+1)}
    if landing<=terrain and not landing&(wall|layers['buildings']|layers['tower_foundations']|layers['water']):found=(dx,dz,offset,sorted(doorway),sorted(landing));break
   if found:break
  if not found:raise ValueError(('no tower ground entrance landing',tx,tz))
  tower_entries[f'{tx},{tz}']=found;ramp_pad.update(found[-1])
 d['tower_ground_entries']=tower_entries
 for p in report['rampart_access']:
  x,z=p['landing'];dx,dz=p['ascent'];px,pz=-dz,dx
  ramp_pad|={(x-dx*i+px*j,z-dz*i+pz*j) for i in range(0,9) for j in range(2)}
 ramp_pad|=layers.get('rampart_access',set())
 U.group(sorted(ramp_pad&terrain));fixed.append((next(iter(wall)),72))
 # A solid curtain wall is a structural retaining edge, not an ordinary lawn
 # slope constraint. Match the adjacent inward verge to its actual district
 # terrain rather than forcing a one-block-wide trench against a 72 wall datum.
 seam_exempt=set();wall_pairs=[];foundation_pairs=[]
 if layers.get('rampart_access'):
  gates=set().union(*(span(q,3) for g in d['gates'] for q in cells(g['opening'])))
  structural=wall-gates-R-layers['tower_foundations']-layers['rampart_access']
  lawn=terrain-wall-R-layers['buildings']-layers['tower_foundations']-layers['rampart_access']-layers['water']-layers['plaza']-layers.get('tower_landings',set())
  farm=set().union(*(cells(p['cells']) for p in d['plots'] if 'cells' in p))
  for a in sorted(structural):
   for q in adj(a):
    if q not in lawn:continue
    seam_exempt.add(frozenset((a,q)));foundation_pairs.append((a,q))
    # Existing farm pads are already flat; bare verge attaches to inward neighbor.
    if q in farm:continue
    dx,dz=q[0]-a[0],q[1]-a[1];b=(q[0]+dx,q[1]+dz)
    if b in lawn and b not in wall:
     wall_pairs.append((q,b));U.merge(q,b)
  d['wall_verge_pairs']=wall_pairs;d['wall_foundation_pairs']=foundation_pairs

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
    if q in terrain and ((p in water)==(q in water)) and frozenset((p,q)) not in seam_exempt:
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
   if any(abs(G[p]-G[q])>1 for q in adj(p) if q in G and ((p in water)==(q in water)) and frozenset((p,q)) not in seam_exempt):raise ValueError(('grade discontinuity',p))
  return G,groups,heights,lo,hi,pinned,neighbors
 G,groups,heights,lo,hi,pinned,neighbors=resolve_components()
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
def plan(seed=SEED,donor=None,interior_reservations=None,central_plaza=False,wider_courtyards=False,hollow_roofs=False,clear_floor_height=None,layout_path=None):
 if layout_path is None:raise ValueError('provide exact frozen base city layout')
 source=pathlib.Path(layout_path);d=json.loads(source.read_text());d['status']='iteration03: organic shared graded terrain; explicit dock and landscaping'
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
 variant_rng=random.Random(seed^0xcafe)
 for p in d['plots']:
  if p['kind'] in ('home','civic'):
   if clear_floor_height is not None:p['clear_floor_height']=clear_floor_height
   if p['kind']=='home':p['storeys']=min(p['storeys'],2)
   elif 'department store' not in p['name'].lower():p['storeys']=min(p['storeys'],2)
   p['roof_max_rise']=variant_rng.randint(2,5);p['ridge_axis']=variant_rng.choice(('x','z'));p['window_step']=variant_rng.choice((4,5,6,7));p['window_symmetry']=True;p['timber_frame']=p['kind']=='home' and variant_rng.random()<.55
  if p.get('courtyard_bounds'):
   p['roof_style']='courtyard04' if wider_courtyards else 'courtyard03'
   if wider_courtyards:
    x,X,z,Z=p['bounds'];a,b,c,e=p['courtyard_bounds'];p['courtyard_bounds']=[max(a,x+10),min(b,X-7),max(c,z+9),min(e,Z-7)]
  if p['name']=='Glass conservatory':p['roof_style']='conservatory03'
 wall_buffer=set().union(*(span(q,5) for q in cells(d['wall'])))
 d['water_cells']=[]
 # Extend existing harbor track across 3 dry blocks to the planned pier.
 # Preserve historic dry warehouse access; do not extend a road into a fake basin.
 # Run original global surface compiler, then resolve grade field and transform
 # every operation into exact absolute height before any chunk slices exist.
 from road04 import derive
 road_model=derive(d)
 for k in ('primary_core','primary_edge','minor_core','minor_edge'):d[k]=road_model[k]
 from public04 import plan as public_plan,build as public_build,garden_endpoints
 features=public_plan(d,road_model['road_cells'],central_plaza)
 d['town_square']['amenities']=[];d['town_square']['external_market_plan']=True
 r,commands,layers=generate(d,seed,72,interior_reservations,hollow_roofs,clear_floor_height)
 d['town_square']['amenities']=features
 layers['tower_foundations']=set().union(*(span(tuple(t),4) for t in r['towers']))
 if clear_floor_height is not None:
  from rampart_audit04 import reserve
  layers['rampart_access']=reserve(r);d['rampart_access_reserved']=sorted(layers['rampart_access'])
 G,groups=solve(d,layers,r,donor,road_model);W=shifted(commands,G)
 plaza=layers['plaza'];roads=set().union(*(layers[k] for k in ('major','major_edge','minor','minor_edge')))
 # Stone foundation follows the actual adjoining lawn height without changing deck.
 for a,q in d.get('wall_foundation_pairs',[]):
  x,z=a;h=G[a];neighbor=G[q]
  if abs(neighbor-h)>6:raise ValueError(('wall foundation height exceeds curtain',a,q,h,neighbor))
  W.fill(x,min(h,neighbor),z,x,h,z,'stone_bricks')
 # Plaza owns its surface completely, including all incoming route-mask cells.
 # No gravel/dirt stripes. Amenities remain on top.
 for a,b,z in rows(plaza):W.fill(a,72,z,b,72,z,'smooth_stone')
 from road04 import transitions
 runs,blocked=transitions(G,road_model);stairs=[]
 for run in runs:
  for x,y,z,f,shape in run['stairs']:
   W.point(x,y,z,f'stone_brick_stairs[facing={f},half=bottom,shape=straight,waterlogged=false]')
   stairs.append([x,y,z,f,'straight'])
 d['road_graph']={'junction_cells':road_model['junction_cells'],'grade_cuts':road_model['grade_cuts'],'active_transitions':runs,'endpoint_features':road_model['endpoint_features'],'first_verge_pairs':road_model['verge_pairs']}
 public=public_build(d,G,W);public['green_endpoint_features']=garden_endpoints(d,layers,G,W);d['public_space_lifecycle']=public;r['market_stalls']=public['counts'].get('market_stall04',0)
 # Southeast artificial harbor has been deliberately removed from this iteration.
 # Towers: complete prepared footprint and solid floor at ground/rampart deck,
 # backed ladder, hatch, connected two-sided rampart doors and light.
 for tx,tz in r['towers']:
  t=span((tx,tz),4);h=G[(tx,tz)];W.plane(t,h,'stone_bricks')
  W.plane(t,h+7,'stone_bricks')
  # Curtain-wall fill runs through some tower footprints. Explicitly hollow
  # the seven-by-seven real interior rooms, keeping both slabs and shell.
  W.fill(tx-3,h+1,tz-3,tx+3,h+6,tz+3,'air')
  W.fill(tx-3,h+8,tz-3,tx+3,h+11,tz+3,'air')
  # Ladder against east ring (backing x+4), from grade through deck to roof.
  for yy in range(h+1,h+13):
   W.point(tx+3,yy,tz,'ladder[facing=west,waterlogged=false]')
  W.point(tx+3,h+12,tz,'ladder[facing=west,waterlogged=false]')
  # Keep the backing wall solid except the ground/upper hatches.
  for yy in range(h+1,h+12):W.point(tx+4,yy,tz,'stone_bricks')
  # Exact planned inward doorway and clear flush landing.
  dx,dz,offset,doorway,landing=d['tower_ground_entries'][f'{tx},{tz}']
  for xx,zz in doorway:
   W.fill(xx,h+1,zz,xx,h+3,zz,'air');W.fill(xx-dx,h+1,zz-dz,xx-dx,h+3,zz-dz,'air')
  for xx,zz in landing:
   if (xx,zz) not in roads:W.point(xx,h,zz,'stone_bricks')
   W.fill(xx,h+1,zz,xx,h+3,zz,'air')
  # Two-wide deck portals where an actual rampart strip meets a tower.
  for dx,dz in ((1,0),(-1,0),(0,1),(0,-1)):
   px,pz=-dz,dx
   for off in (-1,0,-2):
    doorway={(tx+4*dx+px*i,tz+4*dz+pz*i) for i in (off,off+1)}
    outside={(tx+5*dx+px*i,tz+5*dz+pz*i) for i in (off,off+1)}
    if (tx+4,tz) in doorway or not outside<=layers['wall']:continue
    for xx,zz in doorway|outside:W.fill(xx,h+8,zz,xx,h+10,zz,'air')
    break
  W.point(tx-2,h+1,tz-2,'lantern[hanging=false,waterlogged=false]')
  W.point(tx-2,h+8,tz-2,'lantern[hanging=false,waterlogged=false]')
 # Complete connected fence states explicitly; gate axes match road approach.
 animals=[]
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
  dx,dz={'east':(1,0),'west':(-1,0),'north':(0,-1),'south':(0,1)}[p['entrance_side']];inside_lane=set()
  for x,z in gates:
   W.point(x,h,z,'coarse_dirt')
   for i in (1,2):
    q=x-dx*i,z-dz*i
    if q in fence or q not in cells(p['cells']):raise ValueError(('gate landing obstructed',p['name'],q))
    inside_lane.add(q);W.point(q[0],h,q[1],'coarse_dirt');W.fill(q[0],h+1,q[1],q[0],h+2,q[1],'air')
  p['gate_landing_cells']=sorted(inside_lane)
  if p['kind']=='pasture':
   species=next((v for k,v in [('sheep','sheep'),('rabbit','rabbit'),('chicken','chicken'),('horse','horse'),('cow','cow'),('pig','pig')] if k in p['name'].lower()),'sheep')
   options=sorted(cells(p['cells'])-fence-gates-inside_lane-span(tuple(p['shelter_center']),4));rng_anim=random.Random(seed^sum(map(ord,p['name'])))
   for xx,zz in rng_anim.sample(options,min(5,len(options))):animals.append({'entity':'minecraft:'+species,'feet':[xx+.5,h+1,zz+.5],'enclosure':p['name'],'status':'typed planned animal; runtime not spawned'})
 d['farm_lifecycle']={'animals':animals,'runtime_spawn_claim':False}
 layers['tower_landings']=set().union(*(set(map(tuple,v[-1])) for v in d['tower_ground_entries'].values()))
 from landscape04 import add_landscape
 landscape=add_landscape(d,layers,G,W,seed);d['landscape_resolved']=landscape;r['tree_count']=len(landscape['trees']);r['plant_count']=len(landscape['plants'])
 if hollow_roofs:
  from roof_asset04 import apply_roofs
  d['roof_assets']=apply_roofs(d,layers,G,W,seed,interior_reservations)
 return d,r,layers,G,W,stairs,blocked
if __name__=='__main__':
 p=argparse.ArgumentParser();p.add_argument('--donor',type=pathlib.Path,required=True);p.add_argument('--base-layout',type=pathlib.Path,required=True);a=p.parse_args();d,r,l,G,W,stairs,blocked=plan(donor=json.loads(a.donor.read_text())['points'],layout_path=a.base_layout)
 print('heights',collections.Counter(G.values()),'stairs',len(stairs),'conflicting stair candidates',len(blocked),blocked[:5])
