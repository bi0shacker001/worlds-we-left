#!/usr/bin/env python3
"""Seed/parcel-driven reservations; no live/native writes.

Preliminary layouts produce relative-Y logical assets *only*. Absolute
plans require exact authoritative grade + actual door records. A native
adapter must validate all owned volume and existing native features before
emitting operations; this is not a chunk lifecycle implementation.
"""
import argparse,collections,hashlib,json,random,math
from pathlib import Path

VERSION='wwl-parcel-features-v1'
DIR=((1,0),(-1,0),(0,1),(0,-1))
FACING={(1,0):'east',(-1,0):'west',(0,1):'south',(0,-1):'north'}
SIDE={v:k for k,v in FACING.items()}
SOLID='minecraft:stone_bricks'
AIR='minecraft:air'
def base_state(s):return s.split('[')[0]
def digest(path):return hashlib.sha256(path.read_bytes()).hexdigest()
def stable(seed,*p):return int.from_bytes(hashlib.sha256(json.dumps([VERSION,seed,*p],separators=(',',':')).encode()).digest()[:8],'big')
def rect(b):
 x,X,z,Z=b;return {(a,c) for a in range(x,X+1) for c in range(z,Z+1)}
def interior(b):
 x,X,z,Z=b;return rect((x+1,X-1,z+1,Z-1))
def nbr(q):return [(q[0]+dx,q[1]+dz) for dx,dz in DIR]
def conn(c,start):
 seen=set(start)&c;todo=list(seen);remaining=set(c);remaining.difference_update(seen)
 while todo:
  x,z=todo.pop()
  for t in ((x+1,z),(x-1,z),(x,z+1),(x,z-1)):
   if t in remaining:remaining.remove(t);seen.add(t);todo.append(t)
 return seen
def walk(a,b,axis):
 x,z=a;X,Z=b;out=[a]
 for ax in (axis,1-axis):
  while (x,z)[ax]!=(X,Z)[ax]:
   if ax==0:x+=1 if X>x else -1
   else:z+=1 if Z>z else -1
   out.append((x,z))
 return out

def door_candidates(p):
 b=p['bounds'];x,X,z,Z=b;side=p['entrance_side'];dx,dz=SIDE[side]
 if p.get('gate_or_door'):
  # Actual resolved exterior double-door threshold required in confirmed mode.
  doors=sorted(map(tuple,p['gate_or_door']))
 else:
  anchor=p.get('approach_anchor') or [(x+X)//2,(z+Z)//2]
  if dx:
   c=max(z+1,min(Z-2,anchor[1]));doors=[(X if dx>0 else x,c),(X if dx>0 else x,c+1)]
  else:
   c=max(x+1,min(X-2,anchor[0]));doors=[(c,Z if dz>0 else z),(c+1,Z if dz>0 else z)]
 if len(doors)!=2 or sum(abs(a-b) for a,b in zip(*doors))!=1:raise ValueError(('not exact adjacent double-door',p['name'],doors))
 if not all((a-dx,c-dz) in interior(b) and (a+dx,c+dz) not in rect(b) for a,c in doors):raise ValueError(('door geometry',p['name'],doors))
 return doors,[(a-dx,c-dz) for a,c in doors]

def flights(C,H):
 """Each flight has two parallel treads; low/high landings inside shell."""
 cand=[]
 for q in sorted(C):
  for d in DIR:
   dx,dz=d;px,pz=-dz,dx
   lane=[[(q[0]+i*dx+j*px,q[1]+i*dz+j*pz) for j in range(2)] for i in range(-1,H+1)]
   flat={p for row in lane for p in row}
   if flat<=C:
    cand.append({'direction':d,'low':lane[0],'treads':lane[1:-1],'high':lane[-1],'columns':flat})
 return cand

def flight_geometry(f,lo,H):
 """Exact conceptual block/air reservation for two-wide supported tread run."""
 assert len(f['treads'])==H
 stairs={};clear=set();path=[]
 for q in f['low']:
  p=q[0],lo+1,q[1];path.append(p);clear.update((p[0],p[1]+k,p[2]) for k in range(3))
 for i,row in enumerate(f['treads'],1):
  for x,z in row:
   stair=(x,lo+i,z);stairs[stair]='minecraft:stone_brick_stairs[facing='+FACING[f['direction']]+',half=bottom,shape=straight,waterlogged=false]'
   path.append((x,lo+i+1,z));clear.update((x,lo+i+1+k,z) for k in range(3))
 for x,z in f['high']:
  path.append((x,lo+H+1,z));clear.update((x,lo+H+1+k,z) for k in range(2))
 assert not set(stairs)&clear
 return stairs,clear,path

def room_profile(p,lev,seed):
 name=p['name'].lower()
 if p['kind']=='home':return ('shop','kitchen','living') if lev==0 else ('bedroom','living','storage')
 # Named civic roles when present; untyped new civic parcels get
 # deterministic archetype assignment (not an arbitrary generic furniture row).
 roles=[('library',('reading','archive','study')),('school',('study','reading','storage')),('forge',('workshop','storage','counter')),('hall',('meeting','counter','storage')),('inn',('dining','kitchen','guestroom')),('clinic',('treatment','counter','storage')),('market',('shop','counter','storage')),('warehouse',('storage','storage','workshop'))]
 for key,value in roles:
  if key in name or key in p.get('style','').lower():return value
 return roles[stable(seed,p['name'],'archetype')%len(roles)][1]
MODELS={'shop':('spruce_planks','spruce_planks','barrel'),'kitchen':('furnace','smooth_stone','barrel'),'living':('bench','bench'),'bedroom':('bed_foot','bed_head','barrel'),'guestroom':('bed_foot','bed_head','barrel'),'storage':('barrel','barrel'),'archive':('bookshelf','bookshelf','bookshelf'),'reading':('bookshelf','bookshelf','bench'),'study':('bookshelf','spruce_planks'),'workshop':('crafting_table','furnace','barrel'),'counter':('spruce_planks','spruce_planks'),'dining':('bench','spruce_planks','bench'),'meeting':('bench','bench'),'treatment':('white_wool','smooth_stone')}
def fixture_states(model,d):
 facing=FACING[d];out=[]
 for s in model:
  if s.startswith('bed_'):s=f'red_bed[facing={facing},part={s[4:]},occupied=false]'
  elif s=='bench':s=f'spruce_stairs[facing={facing},half=bottom,shape=straight,waterlogged=false]'
  elif s=='barrel':s='barrel[facing=up,open=false]'
  elif s=='furnace':s=f'furnace[facing={facing},lit=false]'
  out.append('minecraft:'+s)
 return out

def fit_floor(C,walkable,reserved,p,lev,seed,y,clearheight,stair_supports):
 """Add privacy walls/paired door and real typed fixtures only when all
 remaining flat walking area and protected circulation remain connected."""
 blocked=set();fixtures=[];partitions=[];rooms=[];types=[];skips=[]
 protected=set(reserved)
 starts=protected&walkable
 if not starts:starts={min(walkable)}
 def legal(extra):
  rem=walkable-blocked-extra
  return bool(rem) and starts<=rem and conn(rem,{min(starts)})==rem
 usable=walkable-protected
 # Real room divider, with two adjacent door columns. Candidate line is
 # constrained to floor headroom; never place on a stair or protected aisle.
 if len(usable)>=30:
  xvals,zvals=[sorted({q[i] for q in usable}) for i in (0,1)]
  for ax,vals in enumerate((xvals,zvals)):
   if not vals:continue
   mid=(vals[0]+vals[-1])//2
   for n in sorted(vals,key=lambda a:(abs(a-mid),a)):
    line=sorted((q for q in usable if q[ax]==n),key=lambda q:q[1-ax])
    if len(line)<6 or line[-1][1-ax]-line[0][1-ax]+1!=len(line):continue
    j=len(line)//2-1;door=line[j:j+2];walls=set(line)-set(door)
    if not legal(walls):continue
    facing='east' if ax==0 else 'south'
    for q in sorted(walls):
     for h in range(clearheight):partitions.append([q[0],y+h,q[1],'minecraft:spruce_planks'])
    for i,q in enumerate(door):
     for h,half in ((0,'lower'),(1,'upper')):partitions.append([q[0],y+h,q[1],f'minecraft:spruce_door[facing={facing},half={half},hinge={"left" if i==0 else "right"},open=false,powered=false]'])
     for h in range(2,clearheight):partitions.append([q[0],y+h,q[1],'minecraft:spruce_planks'])
    blocked|=walls;usable-=set(line);break
   if partitions:break
 roles=room_profile(p,lev,seed) if lev>=0 else ('storage','workshop')
 for tag in roles:
  model=MODELS[tag];chosen=None
  # Seed-deterministic candidate order; prefer wall-facing occupied furniture
  # runs, with a separate accessible aisle for every fixture.
  cand=[];available=usable-blocked;open_walk=walkable-blocked
  for q in sorted(available):
   for d in DIR:
    seq=[(q[0]+i*d[0],q[1]+i*d[1]) for i in range(len(model))];occupied_seq=set(seq)
    if occupied_seq<=available and all(any(a not in open_walk for a in nbr(t)) for t in seq):
     if all(any(a in open_walk and a not in occupied_seq for a in nbr(t)) for t in seq):
      cand.append((stable(seed,p['name'],lev,tag,seq),seq,d))
  for _,seq,d in sorted(cand):
   if legal(set(seq)):chosen=seq,d;break
  if chosen is None:skips.append(tag);continue
  seq,d=chosen
  for (x,z),s in zip(seq,fixture_states(model,d)):
   fixtures.append([x,y,z,s])
   if s.startswith(('minecraft:barrel[','minecraft:furnace[')):types.append({'position':[x,y,z],'id':s.split('[')[0],'block_state':s,'nbt':{'Items':[]}})
  blocked|=set(seq);rooms.append({'role':tag,'fixture_columns':seq})
 remaining=walkable-blocked;assert conn(remaining,{min(starts)})==remaining
 # Inset full-block light at ordinary walk floor, fallback near the wall.
 # Conservative no-sky planar air propagation through known circulation.
 lit={};lights=[];door_columns={(x,z) for x,y0,z,s in partitions if "_door[" in s};light_walk=remaining-door_columns
 def spread(q,level):
  Q=collections.deque([(q,level)])
  while Q:
   t,n=Q.popleft()
   if t not in light_walk or n<=lit.get(t,0):continue
   lit[t]=n
   if n>1:Q.extend((a,n-1) for a in nbr(t))
 for q in sorted(light_walk):
  if lit.get(q,0)>=1:continue
  safe=[t for t in [q]+nbr(q) if t in light_walk and (t[0],y-1,t[1]) not in stair_supports]
  if not safe:continue
  t=safe[0];lights.append([t[0],y-1,t[1],'minecraft:glowstone']);spread(t,14)
 return {'feet_y':y,'zones':rooms,'skipped_zones':skips,'partition_blocks':partitions,'fixture_blocks':fixtures,'typed_block_entities':types,'inset_lights':lights,'walk_count':len(remaining),'modeled_dark_targets':sum(lit.get(q,0)==0 for q in light_walk),'walkable_after':sorted(remaining)}

def building(p,seed,clearheight,n,grade):
 C=interior(p['bounds']);doors,entry=door_candidates(p);H=clearheight+1
 if not set(entry)<=C or len(C)<20:raise ValueError(('insufficient interior',p['name']))
 # Reserve a two-cell foyer before the actual entrance. Basement and
 # repeated upper stair shafts must be disjoint with at least one-cell
 # contiguous circulation around them.
 foyer=set(entry)|{q for a in entry for q in nbr(a) if q in C}
 cand=[f for f in flights(C,H) if not f['columns']&foyer]
 ordered=sorted(cand,key=lambda f:(min(abs(a[0]-b[0])+abs(a[1]-b[1]) for a in f['low'] for b in entry),stable(seed,p['name'],sorted(f['columns']),f['direction'])))
 match=None
 # Prefer near-door basement, upper stair away; bounded shortlist supports
 # small parcels with no fit by returning rejection (never narrow route).
 for down in ordered[:min(150,len(ordered))]:
  for up in reversed(ordered) if n>1 else [None]:
   if up and down['columns']&up['columns']:continue
   reserve=foyer|down['columns']|(up['columns'] if up else set())
   free=C-reserve;land=set(down['high'])|(set(up['low']) if up else set())
   # Floor area not blocked by subsequent slab openings must reach both.
   if not free or not all(any(t in free|foyer for t in nbr(q)) for q in land):continue
   # Check actual per-level slab/air reservation geometry.
   F={i:grade+i*H for i in range(-1,n+1)};stairs={};clear=set();paths=[]
   for i,flight in [(-1,down)]+[(i,up) for i in range(n-1)]:
    S,A,P=flight_geometry(flight,F[i],H)
    if set(S)&clear or A&set(stairs):break
    stairs.update(S);clear|=A;paths.extend(P)
   else:
    walk_by={};reserved_by={};ok=True
    for i in range(-1,n):
     fy=F[i];walkable={q for q in C if (q[0],fy,q[1]) not in clear and all((q[0],fy+j,q[1]) not in stairs for j in (1,2))}
     # Preserve treads and full stair headroom columns as reservations,
     # only regular flat walking cells are eligible for furniture.
     prot=reserve&walkable
     starts=(set(down['low']) if i==-1 else set(entry) if i==0 else set(up['high']))&walkable
     targets=(set(down['high']) if i==0 else set())|(set(up['low']) if up and 0<=i<n-1 else set())
     reach=conn(walkable,starts) if starts else set()
     if not starts or not targets<=reach or reach!=walkable:ok=False;break
     walk_by[i]=walkable;reserved_by[i]=prot
    if ok:match=(down,up,stairs,clear,paths,walk_by,reserved_by);break
  if match:break
 if not match:raise ValueError(('two-wide circulation infeasible',p['name'],p['bounds'],clearheight,n))
 down,up,stairs,clear,paths,walk_by,reserved_by=match
 # Stair path voxel checks: no reserved headroom collides; every tread
 # has correct two-lane facing/run and transitions match exact floor stride.
 assert not set(stairs)&clear
 slab_levels={grade+i*H for i in range(-1,n+1)}
 for x,y,z in paths:
  assert (x,y,z) in clear and (x,y+1,z) in clear
  support=x,y-1,z
  assert support in stairs or (y-1 in slab_levels and support not in clear),('stair landing support absent',p['name'],support)
 for i,flight in [(-1,down)]+[(i,up) for i in range(n-1)]:
  for row in flight['treads']:assert len(row)==2 and sum(abs(a-b) for a,b in zip(*row))==1
 # Optional attic ladder reservation: keep actual shaft beside interior
 # shell and clear three blocks of top landing approach; roof geometry
 # needs confirmation before placement. Clear-floor2 retains ladder hatch.
 top=grade+(n-1)*H;attic_candidates=[]
 topwalk=walk_by[n-1];keep=reserved_by[n-1]
 for q in sorted(topwalk-keep):
  if not any(a not in C for a in nbr(q)):continue
  for support in nbr(q):
   if support not in topwalk-keep:continue
   if any((a,yy,b) in stairs or (a,yy,b) in clear for a,b in (q,support) for yy in range(top+1,top+H+2)):continue
   remaining=topwalk-{q,support}
   if not remaining or conn(remaining,{min(remaining)})!=remaining or not keep<=remaining:continue
   approach=sorted(set(nbr(q))&remaining)
   if not approach:continue
   # Roof landing pair lies outside shaft/backing and is reserved before
   # roof/courtyard/attic assets. Actual roof clearance must match later.
   exits=[(a,b) for a in approach for b in nbr(a) if b in remaining and b!=q]
   if not exits:continue
   attic_candidates.append((stable(seed,p['name'],'attic',q,support),q,support,approach,min(exits)))
 attic=None
 if attic_candidates:
  _,q,support,approach,exits=min(attic_candidates)
  walk_by[n-1]-={q,support};reserved_by[n-1].update(set(approach)|set(exits))
  dx=q[0]-support[0];dz=q[1]-support[1];facing=FACING[dx,dz]
  ladder=[[q[0],yy,q[1],f'minecraft:ladder[facing={facing},waterlogged=false]'] for yy in range(top+1,top+H+2)]
  backing=[[support[0],yy,support[1],'minecraft:spruce_planks'] for yy in range(top+1,top+H+2)]
  attic={'shaft_column':list(q),'backing_column':list(support),'ladder_bottom_y':top+1,'ladder_top_y':top+H+1,'roof_floor_hatch_y':top+H,'ladder_blocks':ladder,'backing_blocks':backing,'upper_approach_columns':approach,'roof_exit_pair':exits,'roof_exit_clearance':[[a,top+H+k,b] for a,b in exits for k in (1,2)],'status':'reservation only; roof enclosure, hatch and backing must be confirmed before block emission'}
 floors=[]
 for i in range(-1,n):
  f=fit_floor(C,walk_by[i],reserved_by[i],p,i,seed,grade+i*H+1,clearheight,stairs);floors.append(f)
 # No fixtures may collide with stair/headroom reservations; all block
 # coordinates have floor-relative height and remain in parcel.
 for f in floors:
  for q in f['fixture_blocks']+f['partition_blocks']:
   assert tuple(q[:3]) not in stairs and tuple(q[:3]) not in clear
 return {'name':p['name'],'bounds':p['bounds'],'kind':p['kind'],'grade':grade,'clear_floor_height':clearheight,'storeys':n,'door_thresholds':doors,'basement':{'feet_y':grade-H+1,'foundation_floor_y':grade-H,'two_wide_flight':down['treads']},'upper_stairs':up['treads'] if up else [],'stair_blocks':[[*p,s] for p,s in sorted(stairs.items())],'stair_headroom_air':[list(p) for p in sorted(clear)],'stair_walk_path':paths,'slab_openings':[list(q) for q in sorted(clear) if q[1] in slab_levels],'floors':floors,'attic_reservation':attic}

def deep_room_assets(room,seed,compact=False):
 """Explicit utility/loot room fixture reservations within room perimeter.
 Every physical inventory has typed empty/loot metadata (no arbitrary NBT)."""
 x,X,z,Z=room['bounds'];y=room['floor_y'];role=room['role'];blocks=[];typed=[];occupied=set()
 def put(dx,dy,dz,state):
  p=x+dx,y+dy,z+dz
  assert x<p[0]<X and z<p[2]<Z and y<=p[1]<room['ceiling_y']
  assert not any(tuple(a[:3])==p for a in blocks)
  blocks.append([*p,'minecraft:'+state]);return p
 def storage(dx,dy,dz,state):
  p=put(dx,dy,dz,state);typed.append({'position':list(p),'id':'minecraft:'+state.split('[')[0],'block_state':'minecraft:'+state,'nbt':{'Items':[]}})
  return p
 if role=='autosmelter':
  # Two actual vanilla hopper chains, separate side-fed fuel and output.
  # Room has taller ceiling reserved for input barrel top.
  for dx in ((2,) if compact else (2,5)):
   storage(dx,1,2,'barrel[facing=south,open=false]')
   storage(dx,2,2,'hopper[facing=down,enabled=true]')
   storage(dx,3,2,'furnace[facing=south,lit=false]')
   storage(dx,4,2,'hopper[facing=down,enabled=true]')
   storage(dx,5,2,'barrel[facing=up,open=false]')
   storage(dx+1,3,2,'hopper[facing=west,enabled=true]')
   storage(dx+1,4,2,'barrel[facing=up,open=false]')
 elif role=='protected_garden':
  for dx in range(2,5):
   for dz in range(2,5):
    if (dx,dz)==(3,3):put(dx,0,dz,'water[level=0]')
    else:
     put(dx,0,dz,'farmland[moisture=7]');put(dx,1,dz,'carrots[age=7]' if (dx+dz)%2 else 'wheat[age=7]')
  # Actual irrigation and supported adjacent visible grow lights outside crops.
  put(1,0,2,'glowstone');put(5,0,4,'glowstone')
 elif role in ('public_library','historical_archive','ruined_archive'):
  for dx in range(2,min(4 if compact else 6,X-x-1)):
   for dy in (1,2):put(dx,dy,2,'bookshelf')
  put(2,1,4,'spruce_planks')
 elif role in ('storage','utility','workshop'):
  for dx in range(2,min(4 if compact else 6,X-x-1)):storage(dx,1,2,'barrel[facing=up,open=false]')
  if role=='workshop':put(2,1,4,'crafting_table')
 elif role=='prison':
  # Accessible open-front cells, no fake locked gates or active traps.
  for dx in ((2,4) if compact else (2,4,6)):
   for dz in (2,3,4):
    put(dx,1,dz,'iron_bars');put(dx,2,dz,'iron_bars')
 elif role in ('guarded_loot','crypt'):
  state='chest[facing=west,type=single,waterlogged=false]';p0=put(2,1,2,state);v=stable(seed,room['id'],'loot');typed.append({'position':list(p0),'id':'minecraft:chest','block_state':'minecraft:'+state,'nbt':{'LootTable':'minecraft:chests/simple_dungeon','LootTableSeed':v if v<(1<<63) else v-(1<<64)}})
 elif role=='rest_area':
  for dx in (2,4):put(dx,1,2,'spruce_stairs[facing=south,half=bottom,shape=straight,waterlogged=false]')
 # Public utility levels include visible full-block lights in floor corners,
 # deep dungeon atmosphere retains intentional dark zones.
 if role not in ('crypt','guarded_loot','burial_chamber','collapsed_gallery','ruined_archive'):
  used={tuple(p[:3]) for p in blocks}
  for dx,dz in ((1,1),(X-x-1,Z-z-1)):
   if (x+dx,y,z+dz) not in used:put(dx,0,dz,'glowstone')
 return {'blocks':blocks,'typed_block_entities':typed,'status':'exact fixture reservation; native states and all room aisles require compiled voxel audit'}

def catacomb_plan(layout,seed,min_grade,confirmed,grades=None,max_levels=3):
 """Seeded public shaft and deterministic underground room graph.
 Reservation-only: no native cave/lava/ore/block entity claims."""
 b=layout['bounds'];city=rect(b);plaza=layout['plaza_bounds'];P=rect(plaza)
 # Shaft is allocated BEFORE surface architecture. Deep entrance is a full
 # straight two-lane descent entirely within the dedicated plaza envelope.
 # Absolute-grade confirmation needs shaft grade parity, not just a city mean.
 if not isinstance(max_levels,int) or not 1<=max_levels<=6:raise ValueError("catacomb levels must be 1..6")
 depths=[24+i*18 for i in range(max_levels)]
 if confirmed:depths=[d for d in depths if min_grade-d>=-55]
 if not depths:return {'status':'rejected: bedrock clearance insufficient','rooms':[]}
 plaza_grade=min_grade
 if confirmed:
  if not P<=grades.keys():return {'status':'rejected: incomplete actual plaza grade','rooms':[]}
  plaza_grade=collections.Counter(grades[q] for q in P).most_common(1)[0][0]
  P={q for q in P if grades[q]==plaza_grade}
 span=plaza_grade-(min_grade-depths[0])
 if span<=0 or span>40:return {'status':'rejected: incompatible actual shaft depth','rooms':[]}
 # Candidate entrance path near plaza perimeter, with exact adjacent
 # landings at each end. Root plan does not emit if plaza source cannot fit.
 candidates=flights(P,span)
 if not candidates:return {'status':'rejected: no two-wide public shaft span; switchback or relocated reserved plaza required','rooms':[]}
 f=min(candidates,key=lambda f:(min(abs(x-plaza[0])+abs(z-plaza[2]) for x,z in f['high']),stable(seed,'catacomb-shaft',sorted(f['columns']))))
 # Downstream levels span 18 blocks; nested columns within same public shaft
 # envelope, choose actual adjacent landings. Keep each stair stage's exact
 # block and headroom reservation; no accidental stair/air overlap.
 layers=[];stairs_all={};air_all=set();prev=plaza_grade
 for i,depth in enumerate(depths):
  floor=min_grade-depth;H=prev-floor
  if i==0:flight=f
  else:
   halo={q for x,z in last['columns'] for dx in range(-3,4) for dz in range(-3,4) for q in [(x+dx,z+dz)]};subset=[v for v in flights(P,H) if not v['columns']&halo]
   if not subset:return {'status':'rejected: vertical shaft continuity','rooms':[]}
   flight=min(subset,key=lambda v:(min(abs(a[0]-b[0])+abs(a[1]-b[1]) for a in v['high'] for b in last['low']),stable(seed,'shaft-level',i,sorted(v['columns']))))
  S,A,path=flight_geometry(flight,floor,H)
  if set(S)&air_all or A&set(stairs_all):
   # Reorientation candidate: preserve both consecutive headroom volumes.
   options=[]
   for v in flights(P,H):
    if v['columns']&halo:continue
    s0,a0,p0=flight_geometry(v,floor,H)
    if not set(s0)&air_all and not a0&set(stairs_all):options.append((v,s0,a0,p0))
   if not options:return {'status':'rejected: stair shaft 3D overlap','rooms':[]}
   flight,S,A,path=min(options,key=lambda v:(min(abs(a[0]-b[0])+abs(a[1]-b[1]) for a in v[0]['high'] for b in last['low']),stable(seed,'shaft-alt',i,sorted(v[0]['columns']))))
  stairs_all.update(S);air_all|=A
  layers.append({'floor_y':floor,'feet_y':floor+1,'flight_span':H,'direction':flight['direction'],'upper_landing':flight['high'],'lower_landing':flight['low'],'stair_walk_path':path})
  prev=floor;last=flight
 rooms=[];edges=[];corridors=[];typed=[]
 x,X,z,Z=b;pad=18
 # Bounded 3x3 local lattice gives broadly distributed chambers and branched
 # corridors. Use seed-derived center jitter, sized rooms and degree loops.
 for i,L in enumerate(layers):
  y=L['floor_y'];rng=random.Random(stable(seed,'catacomb-layout',i));R={}
  for a in range(3):
   for c in range(3):
    xx=x+pad+(X-x-2*pad)*(a+1)//4+rng.randint(-4,4);zz=z+pad+(Z-z-2*pad)*(c+1)//4+rng.randint(-4,4)
    w=rng.randint(4,6);h=rng.randint(4,6);box=[xx-w,xx+w,zz-h,zz+h];foot=rect(box)
    assert foot<=city
    if any(foot&other['foot'] for other in R.values()):raise ValueError('room overlap')
    role=(('public_library','storage','autosmelter','historical_archive','protected_garden','utility','workshop','prison','rest_area') if i==0 else ('crypt','guarded_loot','ruined_archive','burial_chamber','crypt','collapsed_gallery','crypt','burial_chamber','crypt'))[(a*3+c+i)%9]
    key=f'L{i}:{a},{c}';room={'id':key,'bounds':box,'center':(xx,zz),'floor_y':y,'ceiling_y':y+(7 if role=='autosmelter' else 5),'role':role,'foot':foot};R[a,c]=room
  # Grid spanning tree seeded randomized Prim, plus optional loops.
  candidates=[(a,b) for a in R for b in ((a[0]+1,a[1]),(a[0],a[1]+1)) if b in R]
  rng.shuffle(candidates);parent={a:a for a in R}
  def root(a):
   while parent[a]!=a:a=parent[a]
   return a
  selected=[]
  for a,b0 in candidates:
   aa,bb=root(a),root(b0)
   if aa!=bb:parent[bb]=aa;selected.append((a,b0))
  leftovers=[e for e in candidates if e not in selected];selected+=leftovers[:2]
  assert len({root(a) for a in R})==1
  for a,b0 in selected:
   A,B=R[a],R[b0];path=walk(A['center'],B['center'],rng.randrange(2));mask={(xx+dx,zz+dz) for xx,zz in path for dx,dz in ((0,0),(1,0),(0,1),(1,1))}
   assert mask<=city
   edges.append([A['id'],B['id']]);corridors.append({'level':i,'floor_y':y,'clear_height':3,'width':2,'centerline':path,'footprint':sorted(mask)})
  # Both lower landing of incoming flight and upper landing of outgoing
  # descent attach to network at each level. Distinct room connection IDs.
  landings=[L['lower_landing']]
  if i+1<len(layers):landings.append(layers[i+1]['upper_landing'])
  forbidden={ (xx,zz) for xx,yy,zz in air_all if yy==y }|{(xx,zz) for xx,yy,zz in stairs_all if yy in (y+1,y+2)}
  for j,landing in enumerate(landings):
   # The lower approach exits *away from* the ascending treads; upper
   # approach exits in the ascending direction. Reserve both lanes through
   # three clear approach cells before turning toward the nearest room.
   direction=L['direction'] if j==0 else layers[i+1]['direction']
   dx,dz=direction;sgn=-1 if j==0 else 1
   forced={(q[0]+sgn*dx*k,q[1]+sgn*dz*k) for q in landing for k in range(4)}
   if forced&forbidden or not forced<=city:return {'status':'rejected: public stair landing approach blocked','rooms':[],'diagnostic':{'level':i,'landing':j,'forced_blocked':sorted(forced&forbidden)}}
   q=tuple(landing[0]);end=(q[0]+sgn*dx*3,q[1]+sgn*dz*3)
   dest=min(R.values(),key=lambda rr:abs(end[0]-rr['center'][0])+abs(end[1]-rr['center'][1]))
   # Two-column corridor search. If default orientation would cross a
   # shaft opening, route the center around it and widen with a safe side.
   target=dest['center'];prev={end:None};Q=collections.deque([end])
   def wide(t):
    x,z=t
    return next((set((x+a,z+b) for a,b in ((0,0),(dx,0),(0,dz),(dx,dz))) for dx,dz in ((1,1),(-1,1),(1,-1),(-1,-1)) if all((x+a,z+b) in city and (x+a,z+b) not in forbidden for a,b in ((0,0),(dx,0),(0,dz),(dx,dz)))),None)
   # Prefer Manhattan routes; bounded BFS avoids every reserved floor hole.
   while Q and target not in prev:
    t=Q.popleft()
    for v in sorted(nbr(t),key=lambda a:(abs(a[0]-target[0])+abs(a[1]-target[1]),a)):
     if v not in prev and v in city and v not in forbidden and wide(v):prev[v]=t;Q.append(v)
   if target not in prev:return {'status':'rejected: two-wide shaft route unavailable','rooms':[]}
   path=[];t=target
   while t is not None:path.append(t);t=prev[t]
   path=list(reversed(path));mask=set(forced)
   for q0 in path:
    w=wide(q0)
    if w:mask|=w
   assert mask<=city and not mask&forbidden
   edges.append([f'L{i}:shaft:{j}',dest['id']]);corridors.append({'level':i,'floor_y':y,'clear_height':3,'width':2,'centerline':path,'footprint':sorted(mask)})
  # Independent same-level floor graph over reserved rooms and corridor
  # voxels, excluding shaft headroom/slab holes and stair occupied feet.
  level_cells=set().union(*(rr['foot'] for rr in R.values()),*(set(map(tuple,c['footprint'])) for c in corridors if c['level']==i))
  level_cells|={tuple(q) for landing in landings for q in landing}
  floor_exclusions={q for q in level_cells if (q[0],y,q[1]) in air_all or any((q[0],y+k,q[1]) in stairs_all for k in (1,2))}
  floor_cells=level_cells-floor_exclusions
  start=tuple(landings[0][0]);reach=conn(floor_cells,{start})
  if not all(rr['center'] in reach for rr in R.values()) or not all(tuple(q) in reach for landing in landings for q in landing):
   return {'status':'rejected: shaft-to-room carved-floor connectivity failed','rooms':[],'diagnostic':{'level':i,'start':start,'floor_exclusions_in_landings':[q for landing0 in landings for q in landing0 if tuple(q) in floor_exclusions],'unreached_landings':[q for landing0 in landings for q in landing0 if tuple(q) not in reach],'unreached_rooms':[rr['center'] for rr in R.values() if rr['center'] not in reach]}}
  L['floor_exclusions']=sorted(floor_exclusions);L['connected_room_centers']=len(R);L['reachable_floor_cells']=len(reach)
  for rr in R.values():
   reserved_corridors=set().union(*(set(map(tuple,c['footprint'])) for c in corridors if c['level']==i))
   # Translate whole functional fixture group without altering directional
   # states; compact variants preserve useful functions on tight chambers.
   asset=None
   for compact in (False,True):
    candidate=deep_room_assets(rr,seed,compact)
    if not candidate['blocks']:asset=candidate;break
    keep_lights=[q for q in candidate['blocks'] if q[3]=='minecraft:glowstone'];candidate['blocks']=[q for q in candidate['blocks'] if q[3]!='minecraft:glowstone']
    x0,X0,z0,Z0=rr['bounds']
    minx=min((q[0] for q in candidate['blocks']),default=x0+1);maxx=max((q[0] for q in candidate['blocks']),default=x0+1)
    minz=min((q[2] for q in candidate['blocks']),default=z0+1);maxz=max((q[2] for q in candidate['blocks']),default=z0+1)
    candidates=[]
    for dx in range(x0+1-minx,X0-maxx):
     for dz in range(z0+1-minz,Z0-maxz):
      occupied={(xx+dx,zz+dz) for xx,yy,zz,s in candidate['blocks']}
      if not occupied&reserved_corridors:candidates.append((abs(dx)+abs(dz),stable(seed,rr['id'],'fixture-offset',dx,dz),dx,dz))
    if candidates:
     _,_,dx,dz=min(candidates)
     for q in candidate['blocks']:q[0]+=dx;q[2]+=dz
     for t in candidate['typed_block_entities']:t['position'][0]+=dx;t['position'][2]+=dz
     occupied_xyz={tuple(q[:3]) for q in candidate['blocks']};candidate['blocks'].extend(q for q in keep_lights if tuple(q[:3]) not in occupied_xyz)
     candidate['compact_variant']=compact;asset=candidate;break
   if asset is None:asset={'blocks':keep_lights,'typed_block_entities':[],'status':'fixture omitted: no safe space outside reserved circulation'}
   rr['fitout']=asset;typed.extend(asset['typed_block_entities'])
   # Public room fixtures must not occupy its center entry corridor and
   # all ordinary walking cells still connect to the room center.
   occupied={(xx,zz) for xx,yy,zz,s in asset['blocks'] if yy in (y+1,y+2) and not s.startswith(('minecraft:carrots','minecraft:wheat'))}
   walk0=interior(rr['bounds'])-occupied
   assert rr['center'] in walk0 and conn(walk0,{rr['center']})==walk0,('utility room access',rr['id'])
   rooms.append({k:v for k,v in rr.items() if k!='foot'})
 return {'status':'reservation only; public plaza/shaft clearance, native volumetric ownership and feature exclusion must be confirmed','relative_or_absolute_y':'absolute' if confirmed else 'relative-to-future-min-grade','plaza_surface_shaft_columns':sorted(f['columns']),'stair_blocks':[[*p,s] for p,s in sorted(stairs_all.items())],'stair_headroom_air':sorted(air_all),'levels':layers,'rooms':rooms,'corridors':corridors,'edges':edges,'typed_block_entities':typed,'deep_floors':len(layers),'room_graph_connected_each_level':True,'bedrock_reserved_through':-60,'public_floor_light_policy':'visible supported fixtures at later actual voxel phase; lower crypt gameplay separate'}

def plan(layout,seed,clearheight,grades=None,confirmed=False,fixture=False):
 if clearheight not in (2,3,4):raise ValueError('clear height must be 2..4')
 if grades and not confirmed:raise ValueError('absolute grade supplied without confirmed mode')
 if confirmed and (not grades or layout.get('stage')!='terrain-confirmed' or not layout.get('terrain_source_sha256')):raise ValueError('authoritative terrain-confirmed layout and full grade required')
 buildings=[];rejected=[];min_grade=999;surface_reserved=set()
 for p in layout['plots']:
  if p['kind'] not in ('home','civic'):continue
  if grades:
   mask=rect(p['bounds'])
   if not mask<=grades.keys():rejected.append([p['name'],'missing exact pad grade']);continue
   heights={grades[q] for q in mask}
   if len(heights)!=1:rejected.append([p['name'],'nonflat actual parcel pad']);continue
   grade=next(iter(heights))
   if not p.get('gate_or_door'):rejected.append([p['name'],'actual double-door threshold not confirmed']);continue
   dx,dz=SIDE[p['entrance_side']]
   if any(grades.get((x+dx,z+dz))!=grade for x,z in p['gate_or_door']):rejected.append([p['name'],'door approach grade mismatch']);continue
  else:grade=0
  min_grade=min(min_grade,grade);n=p.get('aboveground_storeys',p.get('storeys',2 if p['kind']=='home' else 2))
  if not isinstance(n,int) or not 1<=n<=8:rejected.append([p['name'],'unsupported storey count']);continue
  if grades and (grade-(clearheight+1)<-55 or grade+n*(clearheight+1)+10>319):rejected.append([p['name'],'world-height bound']);continue
  try:rec=building(p,seed,clearheight,n,grade)
  except ValueError as e:rejected.append([p['name'],str(e)]);continue
  mask=rect(p['bounds']);assert not surface_reserved&mask;surface_reserved|=mask
  buildings.append(rec)
 if confirmed:min_grade=min(grades.values())
 cat=catacomb_plan(layout,seed,min_grade if min_grade!=999 else 0,confirmed,grades)
 totals={'buildings':len(buildings),'rejected_buildings':len(rejected),'floors':sum(len(a['floors']) for a in buildings),'zones':sum(len(f['zones']) for a in buildings for f in a['floors']),'skipped_zones':sum(len(f['skipped_zones']) for a in buildings for f in a['floors']),'typed_storage':sum(len(f['typed_block_entities']) for a in buildings for f in a['floors']),'modeled_dark_floor_cells':sum(f['modeled_dark_targets'] for a in buildings for f in a['floors']),'attic_candidate_reservations':sum(a['attic_reservation'] is not None for a in buildings),'deep_rooms':len(cat.get('rooms',[])),'deep_levels':cat.get('deep_floors',0)}
 return {'schema_version':1,'generator_version':VERSION,'world_seed':seed,'source_stage':layout.get('stage',layout.get('status')),'mode':'absolute-reservation-only' if confirmed else 'relative-y-preliminary-reservation-only','native_volume_eligibility':False,'fixture_test_only':fixture,'clear_floor_height':clearheight,'buildings':buildings,'catacomb':cat,'rejected':rejected,'totals':totals,'activation_requirements':['exact native terrain and pad/door confirmation','full covered chunk plan immutable ownership and native feature/BE conflicts checked','roof/attic enclosure and shaft reservation accepted by surface architecture compiler','exact compiled integrated block/lighting/POI audit and native CI','no old chunks modified without separate explicit authority']}

if __name__=='__main__':
 a=argparse.ArgumentParser();a.add_argument('--layout',type=Path,required=True);a.add_argument('--seed',type=int,required=True);a.add_argument('--clear-floor-height',type=int,default=3);a.add_argument('--grade-field',type=Path);a.add_argument('--confirmed',action='store_true');a.add_argument('--out',type=Path,required=True);args=a.parse_args()
 layout=json.loads(args.layout.read_text());G=None
 if args.grade_field:
  gf=json.loads(args.grade_field.read_text())
  if args.confirmed and gf.get('source_city_layout_sha256')!=digest(args.layout):raise ValueError('grade source layout digest mismatch')
  G={(x,z):y for x,z,y in gf['columns']}
 doc=plan(layout,args.seed,args.clear_floor_height,G,args.confirmed);doc['source_layout_sha256']=digest(args.layout);doc['source_grade_sha256']=digest(args.grade_field) if args.grade_field else None
 args.out.mkdir(exist_ok=False);(args.out/'feature-reservations.json').write_text(json.dumps(doc,sort_keys=True,separators=(',',':'))+'\n');print(json.dumps({'totals':doc['totals'],'rejected':doc['rejected'],'catacomb_status':doc['catacomb']['status']},indent=2))
