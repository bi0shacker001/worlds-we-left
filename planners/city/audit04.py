"""Iteration04 full road/vegetation/fence/public-space/tower block-state checks."""
import collections
from citygen import cells,rect,adj
class States:
 def __init__(self,by):self.by=by
 def get(self,q):
  x,y,z=q;v=self.by.get((x//16,z//16),{});x%=16;z%=16
  for a,b,c,A,B,C,s in reversed(v.get('operations',[])):
   if a<=x<=A and b<=y<=B and c<=z<=C:return s
  return 'minecraft:air'
 def base(self,q):return self.get(q).split('[')[0]
def audit(d,r,l,G,W,stairs,by):
 S=States(by);R=set().union(*(l[k] for k in ('major','major_edge','minor','minor_edge')));plaza=l['plaza'];err=[];checks=collections.Counter()
 def check(ok,msg):
  if not ok:err.append(msg)
 stair_map={(x,y,z):f for x,y,z,f,_ in stairs}
 civic_occupied=set().union(*(rect(p['bounds'])&plaza for p in d['town_square']['amenities']))
 central=any(p['kind']=='portal04' for p in d['town_square']['amenities'])
 if not central:civic_occupied=set()
 # Every road column and both headroom cells, material ownership and stair
 # directions derived from actual frozen graph crosscuts.
 for x,z in R-civic_occupied:
  h=G[x,z];expected='smooth_stone' if (x,z) in plaza else 'polished_andesite' if (x,z) in l['major'] else 'stone_bricks' if (x,z) in l['major_edge'] else 'coarse_dirt' if (x,z) in l['minor'] else 'gravel'
  check(S.base((x,h,z))=='minecraft:'+expected,('road material',x,z,S.get((x,h,z)),expected));checks['road_surface']+=1
  if (x,h+1,z) in stair_map:
   f=stair_map[x,h+1,z];check(S.get((x,h+1,z))==f'minecraft:stone_brick_stairs[facing={f},half=bottom,shape=straight,waterlogged=false]',('stair material',x,z))
  else:check(S.base((x,h+1,z))=='minecraft:air',('road feet clearance',x,z,S.get((x,h+1,z))))
  check(S.base((x,h+2,z))=='minecraft:air',('road head clearance',x,z));checks['road_clearance']+=2
 # Four-wide longitudinal transitions; every adjacent unequal road grade is
 # exactly one of these interfaces, never lateral curb or incomplete stair.
 cuts=set()
 for run in d['road_graph']['active_transitions']:
  check(len(run['stairs'])==4,('incomplete ramp',run));checks['four_wide_runs']+=1
  for x,y,z,f,shape in run['stairs']:
   dx,dz={'east':(1,0),'west':(-1,0),'north':(0,-1),'south':(0,1)}[f];q=x+dx,z+dz
   check(G[x,z]==y-1 and G[q]==y,('stair wrong elevation/facing',x,y,z,q));cuts.add(frozenset(((x,z),q)))
 for p in R:
  for q in ((p[0]+1,p[1]),(p[0],p[1]+1)):
   if q in R and G[p]!=G[q]:check(frozenset((p,q)) in cuts,('unplanned longitudinal/lateral difference',p,q))
 for a,b in d['road_graph']['first_verge_pairs']:
  a,b=tuple(a),tuple(b)
  if a in G and b in G:check(G[a]==G[b],('raised/recessed first verge',a,b));checks['flush_verges']+=1
 for p in d['paths']:
  path=list(map(tuple,p['anchors']))
  for i in range(1,len(path)-1):
   a,q,b=path[i-1:i+2];dx=q[0]-a[0];dz=q[1]-a[1]
   if (b[0]-q[0],b[1]-q[1])!=(dx,dz):continue
   x,z=q;section={(x+j,z) for j in (-1,0,1,2)} if dz else {(x,z+j) for j in (-1,0,1,2)}
   check(section<=R,('missing route cross section',p['name'],q));checks['route_cross_sections']+=1
 # Junction neighborhoods are level within directly touching cells.
 J=cells(d['road_graph']['junction_cells'])
 for p in J:
  for q in adj(p):
   if q in J:check(G[q]==G[p],('junction grade discontinuity',p,q))
 # No disconnected road cells and no trapped single-cell islands.
 walk=R
 if central:
  walk=(R-plaza)|{(x,z) for x,z in plaza if S.base((x,G[x,z]+1,z))==S.base((x,G[x,z]+2,z))=='minecraft:air' and S.base((x,G[x,z],z)) not in ('minecraft:air','minecraft:water')}
  arrivals={q for q in R-plaza if any(n in plaza for n in adj(q))}
  check(all(any(n in walk&plaza for n in adj(q)) for q in arrivals),('plaza arrival blocked',len(arrivals)))
 seen={next(iter(walk))};todo=list(seen)
 while todo:
  for q in adj(todo.pop()):
   if q in walk and q not in seen:seen.add(q);todo.append(q)
 check(seen==walk,('disconnected road/plaza cells',len(walk-seen)))
 holes={q for p in R for q in adj(p) if q not in R and all(a in R for a in adj(q))}
 check(not holes,('grass island',list(holes)[:8]))
 # Ground entry and fully connected physical fence posts.
 for p in d['plots']:
  h=p['ground_y'];dx,dz={'east':(1,0),'west':(-1,0),'north':(0,-1),'south':(0,1)}[p['entrance_side']]
  for x,z in p['gate_or_door']:
   check(G[x+dx,z+dz]==h,('door/gate grade mismatch',p['name'],x,z))
   if 'cells' not in p:
    for yy,half in ((h+1,'lower'),(h+2,'upper')):check(S.get((x,yy,z)).startswith('minecraft:spruce_door[') and 'half='+half in S.get((x,yy,z)),('door half',p['name'],x,yy,z))
   else:
    b=S.get((x,h+1,z));check(b.startswith('minecraft:oak_fence_gate[') and 'facing='+p['entrance_side'] in b and 'open=false' in b,('gate state',p['name'],x,z,b))
    for i in (1,2):
     xx,zz=x-dx*i,z-dz*i
     check(G[xx,zz]==h and S.base((xx,h,zz))=='minecraft:coarse_dirt' and S.base((xx,h+1,zz))==S.base((xx,h+2,zz))=='minecraft:air',('blocked inside gate landing',p['name'],xx,zz));checks['gate_access_steps']+=1
    check(S.base((x+dx,h+1,z+dz))=='minecraft:air' and S.base((x+dx,h+2,z+dz))=='minecraft:air',('blocked outside gate',p['name'],x,z))

  if 'cells' not in p:continue
  a=cells(p['cells']);f=cells(p['fence_mask']);g=cells(p['gate_or_door']);x,X,z,Z=p['bounds'];outside={(x-1,z-1)};todo=list(outside);outer=rect([x-1,X+1,z-1,Z+1])
  while todo:
   for q in adj(todo.pop()):
    if q in outer and q not in f|g and q not in outside:outside.add(q);todo.append(q)
  check(not outside&(a-f-g),('farm escape',p['name']))
  for x,z in f:
   b=S.get((x,h+1,z));check(b.startswith('minecraft:oak_fence['),('fence absent',p['name'],x,z,b))
   for face,dx,dz in [('east',1,0),('north',0,-1),('south',0,1),('west',-1,0)]:
    q=x+dx,z+dz;connected=q in f or q in g and ((p['entrance_side'] in ('north','south')) if dx else (p['entrance_side'] in ('east','west')))
    check(face+'='+str(connected).lower() in b,('fence physical connection mismatch',p['name'],x,z,face,b));checks['fence_direction_checks']+=1
 # Every planted feature must have exact support and final block, no floating roots.
 for t in d['landscape_resolved']['trees']:
  for x,y,z in t['root_positions']:check(S.base((x,y,z))=='minecraft:grass_block',('tree root',x,y,z))
  for q in t['log_positions']:check(S.base(tuple(q))=='minecraft:'+t['species']+'_log',('tree trunk/branch missing',q));checks['tree_blocks']+=1
  for q in t['leaf_positions']:check(S.base(tuple(q))=='minecraft:'+t['species']+'_leaves',('tree leaf missing',q));checks['tree_blocks']+=1
 for p in d['landscape_resolved']['plants']:
  x,y,z=p['root'];ground=p.get('substrate','minecraft:grass_block');check(S.base((x,y,z))==ground,('plant support',p,S.get((x,y,z))))
  check(S.base((x,y+1,z))!='minecraft:air',('plant absent',p));checks['plants']+=1
  if p.get('height')==2:check('half=upper' in S.get((x,y+2,z)),('missing upper rose half',p))
 # Exact tower floor, hatch and backed ladder. Verify actual walkable
 # ground/deck approach to ladder through a physical open doorway.
 for tx,tz in r['towers']:
  h=G[tx,tz];tower=rect([tx-4,tx+4,tz-4,tz+4])
  for y in range(h+1,h+13):
   check(S.base((tx+3,y,tz))=='minecraft:ladder',('ladder missing',tx,y,tz))
   check(S.base((tx+4,y,tz))=='minecraft:stone_bricks',('ladder backing missing',tx,y,tz));checks['ladder_checks']+=2
  for y in (h+1,h+8):
   def walkable(q):
    x,z=q;return S.base((x,y,z)) in ('minecraft:air','minecraft:ladder') and S.base((x,y+1,z)) in ('minecraft:air','minecraft:ladder') and S.base((x,y-1,z)) not in ('minecraft:air','minecraft:water')
   # Ladder hatch cell itself has no floor; approach adjacent landing.
   starts=[q for q in tower if any(n not in tower for n in adj(q)) and walkable(q)]
   reached=set(starts);todo=list(starts)
   while todo:
    for q in adj(todo.pop()):
     if q in tower and q not in reached and walkable(q):reached.add(q);todo.append(q)
   check(any(q in reached for q in adj((tx+3,tz))),('tower ladder unreachable',tx,tz,y,starts[:4]))
 # Public market geometry independent of exact state digest.
 for p in d['town_square']['amenities']:
  x,X,z,Z=p['bounds'];h=G[x,z];kind=p['kind']
  if kind=='market_stall04':
   for xx,zz in ((x,z),(X,z),(x,Z),(X,Z)):check(S.base((xx,h+1,zz))=='minecraft:stripped_oak_log',('missing market leg',p['name']))
   front=Z if p['facing']=='south' else z
   for xx in range(x+2,x+7):check(S.base((xx,h+1,front))=='minecraft:spruce_slab',('missing counter',p['name']))
   check(S.base((x+4,h,z+2))=='minecraft:spruce_planks',('missing market timber floor',p['name']))
  if kind=='fountain04':
   cx,cz=(x+X)//2,(z+Z)//2
   check(S.base((cx,h+3,cz))=='minecraft:water',('fountain source missing',p['name']))
   check(S.base((cx,h+4,cz))=='minecraft:air',('fountain too tall',p['name']))
   check(S.base((x+2,h+1,z+2))=='minecraft:water',('basin water missing',p['name']))
  if kind in ('planter04','tree_planter04'):
   check(S.base((x+1,h+1,z+1))=='minecraft:dirt' and S.base((x+1,h+2,z+1))!='minecraft:air',('empty planter',p['name']))
 # Final complete grade-mask containment.
 outside=0
 for k,v in by.items():
  mask={(a,c) for x,z,X,Z,h in v['grade_columns'] for a in range(x,X+1) for c in range(z,Z+1)}
  for x,y,z,X,Y,Z,b in v['operations']:outside+=sum((a,c) not in mask for a in range(x,X+1) for c in range(z,Z+1))
 check(outside==0,('out of mask ops',outside))
 return {'checks':dict(checks),'errors':err,'road_columns':len(R),'active_full_width_transitions':len(d['road_graph']['active_transitions']),'trees':len(d['landscape_resolved']['trees']),'plants':len(d['landscape_resolved']['plants']),'gardens':len(d['landscape_resolved']['garden_plans']),'public_features':d['public_space_lifecycle']['counts'],'green_endpoint_features':len(d['public_space_lifecycle']['green_endpoint_features'])}
