#!/usr/bin/env python3
"""Firstlight surface compiler: deterministic approved-plan fixture, vanilla 1.21.1."""
import argparse, collections, hashlib, json, random
from pathlib import Path
N=((1,0),(-1,0),(0,1),(0,-1))
D={'east':(1,0),'west':(-1,0),'north':(0,-1),'south':(0,1)}
def cells(v): return set(map(tuple,v))
def rect(b):
 x,X,z,Z=b
 return {(a,c) for a in range(x,X+1) for c in range(z,Z+1)}
def adj(p): return [(p[0]+a,p[1]+b) for a,b in N]
def span(c, r=1):
 x,z=c
 return {(x+a,z+b) for a in range(-r,r+1) for b in range(-r,r+1)}
def rows(mask):
 by=collections.defaultdict(list)
 for x,z in mask: by[z].append(x)
 for z,xs in sorted(by.items()):
  xs=sorted(xs); a=b=xs[0]
  for x in xs[1:]:
   if x!=b+1: yield a,b,z; a=x
   b=x
  yield a,b,z
class Writer:
 def __init__(self): self.commands=[]
 def fill(self,x,y,z,X,Y,Z,block):
  assert x<=X and y<=Y and z<=Z,(x,y,z,X,Y,Z)
  assert -64<=y<=Y<=319 and not ':' in block
  # Vanilla command limit, independent of server gamerules.
  if (X-x+1)*(Y-y+1)*(Z-z+1)>32768:
   ranges=[X-x,Y-y,Z-z]; k=max(range(3),key=ranges.__getitem__)
   a=[x,y,z]; b=[X,Y,Z]; m=(a[k]+b[k])//2
   q=b.copy(); q[k]=m; self.fill(*a,*q,block)
   p=a.copy(); p[k]=m+1; self.fill(*p,*b,block)
  else: self.commands.append(f'fill {x} {y} {z} {X} {Y} {Z} minecraft:{block}')
 def point(self,x,y,z,b): self.commands.append(f'setblock {x} {y} {z} minecraft:{b}')
 def plane(self,mask,y,block):
  for a,b,z in rows(mask): self.fill(a,y,z,b,y,z,block)
 def prism(self,mask,y,Y,block):
  for a,b,z in rows(mask): self.fill(a,y,z,b,Y,z,block)

def generate(d, seed=1, grade=72, interior_reservations=None,hollow_roofs=False,clear_floor_height=None):
 if clear_floor_height is not None and clear_floor_height not in (2,3,4):raise ValueError('clear floor height must be 2–4')
 stride=6 if clear_floor_height is None else clear_floor_height+1
 window_bottom=3 if clear_floor_height is None else max(1,clear_floor_height-1);window_top=window_bottom+1
 rng=random.Random(seed); w=Writer()
 area=rect(d['bounds'])
 obstacles=set(); footprint={}
 road0=cells(d['primary_core'])|cells(d['primary_edge'])
 road1=cells(d['minor_core'])|cells(d['minor_edge'])
 # Fixed plan: paved hierarchy on one uninterrupted surface; intersections are merged.
 major_core=cells(d['primary_core']); major_edge=cells(d['primary_edge'])-major_core
 minor_core=cells(d['minor_core'])-road0
 minor_edge=cells(d['minor_edge'])-road0-minor_core
 roads=major_core|major_edge|minor_core|minor_edge
 plots=[p for p in d['plots'] if p['kind'] in ('home','civic')]
 for p in plots:
  a=rect(p['bounds']); assert not a&obstacles,p['name']; assert not a&roads,p['name']
  obstacles|=a; footprint[p['name']]=a
 square=rect(d['plaza_bounds']); market=rect(d['town_square']['market_bounds'])
 plaza=(square|market|cells(d['town_square']['promenade']))-obstacles
 gateopen=set().union(*(cells(g['opening']) for g in d['gates']))
 wall=cells(d['wall'])
 # Interior of closed city perimeter, then add the road approaches.
 closed=wall|gateopen
 origin=tuple(d['portal_anchors'][0]); inside={origin}; todo=[origin]
 while todo:
  for n in adj(todo.pop()):
   if n in area and n not in closed and n not in inside: inside.add(n);todo.append(n)
 assert inside and len(inside)<len(area), 'invalid city enclosure'
 water=cells(d.get('water_cells',[]))-roads-plaza-obstacles-closed
 terrain=inside|closed|roads|plaza|obstacles|water
 assert terrain<=area
 # Fresh empty target only: no clear or write to an existing save.
 w.prism(terrain,grade-3,grade-1,'dirt'); w.plane(terrain,grade,'grass_block')
 if water:
  w.prism(water,grade-1,grade,'water')
 w.plane(major_core,grade,'polished_andesite');w.plane(major_edge,grade,'stone_bricks')
 # Coarse dirt is intentionally full-height just like neighboring grass and stone.
 w.plane(minor_core,grade,'coarse_dirt');w.plane(minor_edge,grade,'gravel')
 w.plane(plaza,grade,'smooth_stone');w.plane(roads&plaza,grade,'polished_andesite')
 stair_count=0
 # Rectangular parcel geometry, floors at every six blocks, alternating masonry palettes.
 doors=[]; materials={}
 for p in plots:
  name=p['name'];x,X,z,Z=p['bounds'];a=footprint[name]; side=p['entrance_side'];dx,dz=D[side]
  ds=cells(p['gate_or_door']); assert len(ds)==2 and ds<=a and len(set(ds)&set(adj(next(iter(ds)))))==1,name
  for c in ds:
   q=(c[0]+dx,c[1]+dz)
   assert q not in obstacles and q in (roads|plaza), (name,c,q)
  wall_material=rng.choice(['stone_bricks','bricks','white_terracotta','spruce_planks']) if p['kind']=='home' else 'stone_bricks'
  materials[name]=wall_material
  n=p.get('aboveground_storeys',p['storeys'])
  floor=grade; roof=grade+n*stride
  w.fill(x,floor,z,X,floor,Z,'stone_bricks')
  for xa,za,xb,zb in [(x,z,X,z),(x,Z,X,Z),(x,z,x,Z),(X,z,X,Z)]:
   w.fill(xa,floor+1,za,xb,roof-1,zb,wall_material)
  for s in range(1,n):
   w.fill(x+1,floor+s*stride,z+1,X-1,floor+s*stride,Z-1,'spruce_planks')
  if p.get('timber_frame'):
   # Medieval timber frame on masonry/infill, including floor bands and corner posts.
   for xx,zz in ((x,z),(X,z),(x,Z),(X,Z)):w.fill(xx,grade+1,zz,xx,roof-1,zz,'stripped_oak_log[axis=y]')
   for floor in range(1,n):
    yy=grade+floor*stride
    for zz in (z,Z):w.fill(x,yy,zz,X,yy,zz,'stripped_oak_log[axis=x]')
    for xx in (x,X):w.fill(xx,yy,z,xx,yy,Z,'stripped_oak_log[axis=z]')
  # Locally balanced window rhythm on each facade for selected archetypes;
  # mirroring is within a building, never town-wide grid symmetry.
  def windows(lo,hi):
   step=p.get('window_step',5);raw=list(range(lo+3,hi-2,step))
   if not p.get('window_symmetry'):return raw
   result=set()
   for a in raw:
    b=lo+hi-1-a
    if lo+2<=b<=hi-2:result.update((a,b))
   return sorted(result)
  # Each upper storey receives actual 2-high window openings; omit corners.
  for s in range(n):
   fy=grade+s*stride
   for xx in windows(x,X):
    for zz in (z,Z): w.fill(xx,fy+window_bottom,zz,xx+1,fy+window_top,zz,'glass')
   for zz in windows(z,Z):
    for xx in (x,X): w.fill(xx,fy+window_bottom,zz,xx,fy+window_top,zz+1,'glass')
  # Switchback staircase: every tread sits one block above the lower floor,
  # rises into the next floor, with two clear blocks of headroom.
  if interior_reservations is not None or clear_floor_height is not None:
   from interior_stairs04 import choose
   for s,(run,ends,facing) in enumerate(choose(p,n,(interior_reservations or {}).get(name,set()),stride)):
    by=grade+s*stride
    if stride==3:
     # Two clear blocks permit normal walking but the first ascending half-
     # stair requires its approach column's third block clear. Open only the
     # actual paired predecessor cells at the upper slab; do not carve whole room.
     ax,az=D[facing]
     for xx,zz,step in run:
      if step==0:w.point(xx-ax,by+stride,zz-az,'air')
    for xx,zz,step in run:
     yy=by+step+1
     w.fill(xx,yy+1,zz,xx,yy+2,zz,'air')
     if step>=stride-4:w.point(xx,by+stride,zz,'air')
     w.point(xx,yy,zz,f'stone_brick_stairs[facing={facing},half=bottom,shape=straight,waterlogged=false]')
  else:
   for s in range(n-1):
    by=grade+s*stride; forward=s%2==0; zz=z+2 if forward else z+5
    for step in range(6):
     xx=x+2+step if forward else x+7-step
     yy=by+step+1
     assert xx<X and zz+1<Z,(name,'stairs do not fit')
     w.fill(xx,yy+1,zz,xx,yy+2,zz+1,'air')
     if step>=3: w.fill(xx,by+6,zz,xx,by+6,zz+1,'air')
     w.fill(xx,yy,zz,xx,yy,zz+1,f'stone_brick_stairs[facing={"east" if forward else "west"},half=bottom,shape=straight,waterlogged=false]')
    # Adjacent landing is on the upper floor, no isolated tread.
  roof_palette=p.get('roof_palette','deepslate')
  roof_block,roof_stair={'deepslate':('deepslate_tiles','deepslate_tile_stairs'),'stone':('stone_bricks','stone_brick_stairs'),'spruce':('spruce_planks','spruce_stairs'),'glass':('glass',None)}[roof_palette]
  w.fill(x,roof,z,X,roof,Z,roof_block)
  # Pitched stepped roof, use stairs ascending inward, capped with ridge.
  axis=p.get('ridge_axis','x' if X-x<Z-z else 'z'); half=min((X-x)//2 if axis=='x' else (Z-z)//2,p.get('roof_max_rise',8))
  for off in range(half if roof_stair and not hollow_roofs and p.get('roof_style') not in ('tower','courtyard','courtyard03','courtyard04','conservatory03') else 0):
   yy=roof+off+1
   if axis=='x':
    w.fill(x+off,yy,z,X-off,yy,Z,roof_block)
    w.fill(x+off,yy,z,x+off,yy,Z,f'{roof_stair}[facing=east,half=bottom,shape=straight,waterlogged=false]')
    w.fill(X-off,yy,z,X-off,yy,Z,f'{roof_stair}[facing=west,half=bottom,shape=straight,waterlogged=false]')
   else:
    w.fill(x,yy,z+off,X,yy,Z-off,roof_block)
    w.fill(x,yy,z+off,X,yy,z+off,f'{roof_stair}[facing=south,half=bottom,shape=straight,waterlogged=false]')
    w.fill(x,yy,Z-off,X,yy,Z-off,f'{roof_stair}[facing=north,half=bottom,shape=straight,waterlogged=false]')
  if p.get('courtyard_bounds'):
   a,b,c,e=p['courtyard_bounds']
   # Leave stairwell and ring intact (courtyard opening starts behind stairs).
   a=max(a,x+10);c=max(c,z+9)
   if a<=b and c<=e:
    w.fill(a,grade,c,b,grade,e,'grass_block')
    w.fill(a,grade+1,c,b,roof+half+1,e,'air')
    for xa,za,xb,zb in [(a-1,c-1,b+1,c-1),(a-1,e+1,b+1,e+1),(a-1,c-1,a-1,e+1),(b+1,c-1,b+1,e+1)]:
     w.fill(xa,grade+1,za,xb,roof-1,zb,wall_material)
    # Archway at grade from building ring into open-air court.
    xx=(a+b)//2;w.fill(xx,grade+1,c-1,xx+1,grade+2,c-1,'air')
    if p.get('roof_style') in ('courtyard03','courtyard04'):
     # The four actual roof wings wrap the open-air court. Each has its own
     # ridge direction and roof height determined by width, not a square cutout.
     if hollow_roofs:pass
     elif p.get('roof_style')=='courtyard04':
      from courtyard_asset04 import propose
      asset=propose({**p,'ground_y':grade})
      for xa,ya,za,xb,yb,zb,state in asset['roof_volume_operations']:w.fill(xa,ya,za,xb,yb,zb,state.removeprefix('minecraft:'))
     else:
      for xa,xb,za,zb in [(x,X,z,c-1),(x,X,e+1,Z),(x,a-1,c,e),(b+1,X,c,e)]:
       if xa>xb or za>zb:continue
       ridge_axis='x' if xb-xa<zb-za else 'z'
       rise=max(1,min(5,(xb-xa if ridge_axis=='x' else zb-za)//2))
       for off in range(rise):
        yy=roof+off+1
        if ridge_axis=='x':
         w.fill(xa+off,yy,za,xb-off,yy,zb,roof_block)
         w.fill(xa+off,yy,za,xa+off,yy,zb,f'{roof_stair}[facing=east,half=bottom,shape=straight,waterlogged=false]')
         w.fill(xb-off,yy,za,xb-off,yy,zb,f'{roof_stair}[facing=west,half=bottom,shape=straight,waterlogged=false]')
        else:
         w.fill(xa,yy,za+off,xb,yy,zb-off,roof_block)
         w.fill(xa,yy,za+off,xb,yy,za+off,f'{roof_stair}[facing=south,half=bottom,shape=straight,waterlogged=false]')
         w.fill(xa,yy,zb-off,xb,yy,zb-off,f'{roof_stair}[facing=north,half=bottom,shape=straight,waterlogged=false]')
     # Inward-facing daylight and access on all storeys, stone trim between openings.
     for j in range(n):
      yy=grade+j*stride
      for xx in range(a+1,b-1,4):
       for zz in (c-1,e+1):w.fill(xx,yy+window_bottom,zz,xx+1,yy+window_top,zz,'glass')
      for zz in range(c+1,e-1,4):
       for xx in (a-1,b+1):w.fill(xx,yy+window_bottom,zz,xx,yy+window_top,zz+1,'glass')
     xx=(a+b)//2;zz=(c+e)//2
     w.fill(xx,grade+1,e+1,xx+1,grade+2,e+1,'air')
     w.fill(a-1,grade+1,zz,a-1,grade+2,zz+1,'air')
     w.fill(b+1,grade+1,zz,b+1,grade+2,zz+1,'air')
     w.fill(xx,grade,c,xx+1,grade,e,'smooth_stone')
     w.fill(a,grade,zz,b,grade,zz+1,'smooth_stone')
     for xxx,zzz in [(a+1,c+1),(b-1,c+1),(a+1,e-1),(b-1,e-1)]:
      if (xxx not in (xx,xx+1) and zzz not in (zz,zz+1)):
       w.point(xxx,grade+1,zzz,'flowering_azalea_leaves[persistent=true,distance=1,waterlogged=false]')
  if p.get('roof_style')=='conservatory03' and clear_floor_height is not None:
   # Preserve the user's glass pavilion: thick vertical piers and solid
   # horizontal slab-level masonry bands, not a generic small-window façade.
   for s0 in range(n):
    fy=grade+s0*stride
    for xx in range(x+2,X-1):
     if (xx-x)%5!=0:
      w.fill(xx,fy+1,z,xx,fy+stride-1,z,'glass');w.fill(xx,fy+1,Z,xx,fy+stride-1,Z,'glass')
    for zz in range(z+2,Z-1):
     if (zz-z)%5!=0:
      w.fill(x,fy+1,zz,x,fy+stride-1,zz,'glass');w.fill(X,fy+1,zz,X,fy+stride-1,zz,'glass')
   for xx in range(x+1,X,5):w.fill(xx,roof,z,xx,roof,Z,'stone_bricks')
  elif p.get('roof_style')=='conservatory03':
   for xx in range(x+2,X-1):
    if (xx-x)%5!=0:
     w.fill(xx,grade+window_bottom,z,xx,max(grade+window_bottom,roof-2),z,'glass');w.fill(xx,grade+window_bottom,Z,xx,max(grade+window_bottom,roof-2),Z,'glass')
   for zz in range(z+2,Z-1):
    if (zz-z)%5!=0:
     w.fill(x,grade+window_bottom,zz,x,max(grade+window_bottom,roof-2),zz,'glass');w.fill(X,grade+window_bottom,zz,X,max(grade+window_bottom,roof-2),zz,'glass')
   for xx in range(x+1,X,5):w.fill(xx,roof,z,xx,roof,Z,'stone_bricks')
  if p.get('roof_style')=='tower':
   cx,cz=(x+X)//2,(z+Z)//2
   for xx,zz in span((cx,cz),3)-span((cx,cz),2):w.fill(xx,roof+1,zz,xx,roof+6,zz,'stone_bricks')
   w.plane(span((cx,cz),3),roof+7,'stone_bricks')
  # Door hinges are relative to facing (not raw x/z sort): both hinge on the
  # outside of the paired opening and handles face each other. Preserve old
  # replay only when clear floor settings absent.
  ld=(dz,-dx);ordered=sorted(ds,key=lambda q:-(q[0]*ld[0]+q[1]*ld[1])) if clear_floor_height is not None else sorted(ds)
  for i,(xx,zz) in enumerate(ordered):
   hinge=('left','right')[i]
   for off,half in [(1,'lower'),(2,'upper')]:
    w.point(xx,grade+off,zz,f'spruce_door[facing={side},half={half},hinge={hinge},open=false,powered=false]')
   doors.append([xx,grade+1,zz,side])
 # Boundary is symmetric in width, with gate opening and clear passage.
 expanded=set().union(*(span(c,2) for c in wall))
 openings=set().union(*(span(c,3) for c in gateopen))
 rampart=expanded-openings-obstacles
 # Keep any distant roads adjacent to the wall free at ground level.
 w.prism(rampart-roads,grade+1,grade+6,'stone_bricks')
 w.plane(rampart,grade+7,'stone_bricks')
 # Bridge the gate overhead, maintaining four blocks clearance.
 w.prism(expanded&openings,grade+5,grade+7,'stone_bricks')
 walkway=expanded
 merlons={p for p in walkway if any(n not in walkway for n in adj(p)) and (sum(p)%3!=0)}
 w.plane(merlons,grade+8,'stone_bricks')
 # Towers at approved wall extrema and regular interval with accessible ladders.
 towers=[]; selected=[]
 for x,z in sorted(wall):
  if any(abs(x-a)+abs(z-b)<24 for a,b in gateopen) or any(abs(x-a)+abs(z-b)<48 for a,b in selected): continue
  t=span((x,z),4)
  if t&obstacles or (t-roads)!=t:continue
  selected.append((x,z)); towers.append([x,z])
  ring=t-span((x,z),3)
  w.prism(ring,grade+1,grade+11,'stone_bricks')
  w.plane(t,grade+12,'stone_bricks')
  w.plane({p for p in ring if sum(p)%3!=0},grade+13,'stone_bricks')
  # Carve connection to parapet at deck, use ladders from rampart deck onto tower roof.
  for a,b in N:
   for h in (8,9):
    w.point(x+4*a,grade+h,z+4*b,'air')
  for h in range(8,13): w.point(x+3,grade+h,z,'ladder[facing=west,waterlogged=false]')
  w.point(x+3,grade+12,z,'air')
 # Rampart access: choose a straight interior-facing section for each
 # compass side. These stair runs are attached to the SAME ground/roof datum.
 ramps=[]; ramp_forbidden=roads|obstacles|plaza|walkway
 for sx,sz in N:
  faces={(1,0):'east',(-1,0):'west',(0,1):'south',(0,-1):'north'}
  candidates=[]
  for x,z in sorted(walkway):
   # (sx,sz) indicates the direction of ascent toward the wall.
   if (x-sx,z-sz) in walkway or (x-sx,z-sz) not in inside: continue
   px,pz=-sz,sx
   landing={(x,z),(x+px,z+pz)}
   if not landing<=walkway or (x+px-sx,z+pz-sz) in walkway:continue
   run={(x-sx*i+px*j,z-sz*i+pz*j) for i in range(1,8) for j in range(2)}
   if not run<=inside or run&ramp_forbidden:continue
   if any(abs(x-a)+abs(z-b)<14 for a,b in selected):continue
   if any(abs(x-a)+abs(z-b)<14 for a,b in gateopen):continue
   if any(abs(x-a)+abs(z-b)<30 for a,b in ramps):continue
   candidates.append((x,z))
  if not candidates: raise ValueError(f'No rampart access for {sx,sz}')
  x,z=candidates[len(candidates)//2]; ramps.append((x,z))
  px,pz=-sz,sx
  for i in range(7,0,-1):
   yy=grade+8-i
   for j in range(2):
    xx=x-sx*i+px*j;zz=z-sz*i+pz*j
    if yy>grade+1:w.fill(xx,grade+1,zz,xx,yy-1,zz,'stone_bricks')
    w.point(xx,yy,zz,f'stone_brick_stairs[facing={faces[sx,sz]},half=bottom,shape=straight,waterlogged=false]')
    w.fill(xx,yy+1,zz,xx,yy+2,zz,'air')
  # Final high tread is level with walkway deck. Remove merlon at landing.
  for j in range(2):
   xx=x+px*j;zz=z+pz*j
   w.fill(xx,grade+8,zz,xx,grade+9,zz,'air')
 ramp_run=set()
 for (x,z),(sx,sz) in zip(ramps,N):
  px,pz=-sz,sx
  ramp_run|={(x-sx*i+px*j,z-sz*i+pz*j) for i in range(1,8) for j in range(2)}
 # Use the actual fenced polygon, not a rectangular bounding-box approximation.
 farms=[]
 for p in d['plots']:
  if p['kind'] not in ('crop','pasture','orchard'):continue
  a=cells(p['cells']); fence=cells(p['fence_mask']); gates=cells(p['gate_or_door'])
  assert not a&roads and not fence&roads and not gates&fence,p['name']
  w.plane(fence,grade+1,'oak_fence')
  for xx,zz in sorted(gates):w.point(xx,grade+1,zz,f'oak_fence_gate[facing={p["entrance_side"]},open=false,powered=false,in_wall=false]')
  sx,sz=p['shelter_center'];hut=span((sx,sz),3)
  assert hut<=a and not hut&fence,p['name']
  for xx,zz in [(sx-3,sz-3),(sx-3,sz+3),(sx+3,sz-3),(sx+3,sz+3)]:
   w.fill(xx,grade+1,zz,xx,grade+4,zz,'stripped_oak_log')
  w.plane(hut,grade+5,'spruce_planks')
  plots_made=0
  if p['kind']=='crop':
   x,X,z,Z=p['bounds']
   # 9x9 hydrated beds, two-block walkways between beds and alternating
   # rows of crops: no same-species crop diagonally adjacent.
   safe=a-fence-gates-span((sx,sz),5)
   for gx in range(x+2,X-7,11):
    for gz in range(z+2,Z-7,11):
     bed=rect([gx,gx+8,gz,gz+8])
     if not bed<=safe:continue
     source=(gx+4,gz+4); w.plane(bed-{source},grade,'farmland[moisture=7]')
     w.point(source[0],grade,source[1],'water')
     w.point(source[0],grade+1,source[1],'oak_trapdoor[half=bottom,facing=north,open=false,powered=false,waterlogged=false]')
     for zz in range(gz,gz+9):
      crop='wheat[age=7]' if (zz-gz)%2==0 else 'carrots[age=7]'
      w.plane({(xx,zz) for xx in range(gx,gx+9)}-{source},grade+1,crop)
     plots_made+=1
  farms.append({'name':p['name'],'kind':p['kind'],'gate_count':len(gates),'crop_beds':plots_made})
 # Plant only on ground that is neither paved nor occupied, with two blocks of clearance from road.
 trees=[]; occupied=obstacles|roads|plaza|rampart|set().union(*(span(t,4) for t in selected)) if selected else obstacles|roads|plaza|rampart
 protected=occupied|water|ramp_run|set().union(*(cells(p['cells']) for p in d['plots'] if p['kind'] in ('crop','pasture')))|set().union(*(span(tuple(p['shelter_center']),4)|cells(p['fence_mask'])|cells(p['gate_or_door']) for p in d['plots'] if p['kind'] in ('crop','pasture','orchard')))
 for x,z,species,height in d['landscape']['trees']:
  if len(trees)>=d["landscape"].get("tree_target",1000000):break
  crown=span((x,z),2)
  # Orchard is intentionally preserved; pasture/crop is not used as random forest.
  if not crown<=inside or crown&protected: continue
  height=max(5,min(height,10)); log=f'{species}_log'; leaf=f'{species}_leaves[persistent=true,distance=1,waterlogged=false]'
  for h in range(1,height+1): w.point(x,grade+h,z,log)
  for h in range(height-2,height+2):
   rad=1 if h==height+1 else 2
   m=span((x,z),rad)-{(x,z)} if h<=height else span((x,z),rad)
   w.plane(m,grade+h,leaf)
  protected|=crown;trees.append([x,grade+1,z,species,height])
 amenities=[]
 for p in d['town_square']['amenities']:
  x,X,z,Z=p['bounds'];a=rect(p['bounds']); kind=p['kind']
  if a&obstacles: raise ValueError(f'amenity overlaps building: {p["name"]}')
  if kind=='market_stall':
   for xx,zz in [(x,z),(X,z),(x,Z),(X,Z)]:w.fill(xx,grade+1,zz,xx,grade+4,zz,'spruce_log')
   color=rng.choice(['red','blue','yellow','green'])
   for xx in range(x,X+1):w.fill(xx,grade+5,z,xx,grade+5,Z,('white' if (xx-x)%2 else color)+'_wool')
   w.fill(x,grade+1,Z,X,grade+1,Z,'spruce_planks')
  elif kind=='fountain':
   interior=rect([x+1,X-1,z+1,Z-1]);w.plane(a-interior,grade+1,'stone_bricks')
   w.plane(interior,grade+1,'water');cx,cz=(x+X)//2,(z+Z)//2
   w.fill(cx,grade+1,cz,cx,grade+4,cz,'chiseled_stone_bricks')
   w.point(cx,grade+5,cz,'water')
  elif kind=='notice':
   w.fill(x,grade+1,z,x,grade+3,z,'spruce_fence')
   w.fill(X,grade+1,z,X,grade+3,z,'spruce_fence')
   w.fill(x,grade+3,z,X,grade+3,z,'spruce_planks')
  elif kind=='bench':w.fill(x,grade+1,z,X,grade+1,Z,'spruce_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]')
  elif kind=='tree_planter':
   inset=rect([x+1,X-1,z+1,Z-1]);w.plane(a-inset,grade+1,'stone_bricks');w.plane(inset,grade,'grass_block')
  amenities.append({'kind':kind,'name':p['name'],'bounds':p['bounds']})
 # Terrain/artifact is intentionally separate from underground and existing live changes.
 layers={'grass':terrain-roads-plaza-obstacles-water,'water':water,'major':major_core,'major_edge':major_edge,'minor':minor_core,'minor_edge':minor_edge,'plaza':plaza,'buildings':obstacles,'wall':walkway}
 result={'schema':1,'seed':seed,'ground_block_y':grade,'feet_y':grade+1,'bounds':d['bounds'],
 'plot_count':len(d['plots']),'building_count':len(plots),'building_door_count':len(doors),'doors':doors,'materials':materials,
 'road_cells':len(roads),'road_lawn_delta_blocks':0,'surface_stairs':stair_count,'tree_count':len(trees),'trees':trees,'towers':towers,'rampart_access':[{'landing':list(p),'ascent':list(n),'steps':7} for p,n in zip(ramps,N)],
 'farms':farms,'amenities':amenities,'market_stalls':sum(a['kind']=='market_stall' for a in amenities),
 'store':{'aboveground':6,'belowground':2,'existing_catacomb_link':d['town_square']['department_store']['catacomb_link']},
 'qualification':{'horizontal_layout':'approved-layout template (not a new road router)','surface_grade':'single common datum','underground':'separate component','interior_circulation':'upper-floor switchback stairs, not furnished or playtested','unverified':'actual Minecraft load/render and full gate/rampart access, farm functionality and path width'}}
 assert (result['market_stalls']==6 or d['town_square'].get('external_market_plan')) and len(doors)==2*len(plots)
 return result,w.commands,layers

def preview_svg(layers,d,out):
 x,X,z,Z=d['bounds']; colors={'grass':'#88a56e','major':'#b8bcbf','major_edge':'#63686d','minor':'#c6a06e','minor_edge':'#a2a3a3','plaza':'#d6d8d8','buildings':'#a05f4b','wall':'#40434c'}
 with out.open('w') as f:
  f.write(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{x} {z} {X-x+1} {Z-z+1}">\n<rect x="{x}" y="{z}" width="{X-x+1}" height="{Z-z+1}" fill="#f0eadf"/>\n')
  for k in colors:
   path=' '.join(f'M{a},{zz+.5}h{b-a+1}' for a,b,zz in rows(layers[k]))
   f.write(f'<path d="{path}" stroke="{colors[k]}" stroke-width="1" fill="none"/>\n')
  f.write('</svg>')
def main():
 ap=argparse.ArgumentParser();ap.add_argument('--layout',type=Path,default=Path(__file__).with_name('approved-layout.json'));ap.add_argument('--seed',type=int,default=1);ap.add_argument('--grade',type=int,default=72);ap.add_argument('--out',type=Path,required=True)
 a=ap.parse_args();a.out.mkdir(parents=True,exist_ok=True)
 d=json.loads(a.layout.read_text());r,commands,layers=generate(d,a.seed,a.grade)
 r['source_sha256']=hashlib.sha256(a.layout.read_bytes()).hexdigest();r['command_count']=len(commands)
 (a.out/'report.json').write_text(json.dumps(r,indent=2,sort_keys=True)+'\n')
 # Explicit, compact same-datum ground/material plan separate from executable block commands.
 (a.out/'surface-grade.json').write_text(json.dumps({'ground_block_y':a.grade,'feet_y':a.grade+1,'layers':{k:list(rows(v)) for k,v in layers.items()},'source':'approved horizontal fixture; flat fresh-target design, not an existing-world grading operation'},sort_keys=True)+'\n')
 (a.out/'surface.mcfunction').write_text('\n'.join(commands)+'\n')
 preview_svg(layers,d,a.out/'preview.svg')
 print(json.dumps({k:r[k] for k in ('plot_count','building_count','building_door_count','road_cells','road_lawn_delta_blocks','tree_count','market_stalls','command_count')},indent=2))
if __name__=='__main__':main()
