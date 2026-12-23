"""Physical paired-door and variable clear-height storey route checks against exact slices."""
import collections
from citygen import rect,adj
from audit04 import States
from interior_stairs04 import choose
from roof_asset04 import flood,DIR
def audit(d,by,reservations):
 S=States(by);err=[];counts=collections.Counter()
 def check(ok,msg,key):
  counts[key]+=1
  if not ok:err.append(msg)
 for p in d['plots']:
  if p['kind'] not in ('home','civic'):continue
  h=p['ground_y'];clear=p['clear_floor_height'];stride=clear+1;n=p.get('aboveground_storeys',p['storeys']);name=p['name'];dx,dz=DIR[p['entrance_side']];ld=(dz,-dx)
  ds=sorted(map(tuple,p['gate_or_door']),key=lambda q:-(q[0]*ld[0]+q[1]*ld[1]))
  for i,(x,z) in enumerate(ds):
   hinge=('left','right')[i]
   for off,half in ((1,'lower'),(2,'upper')):
    expected=f'minecraft:spruce_door[facing={p["entrance_side"]},half={half},hinge={hinge},open=false,powered=false]'
    check(S.get((x,h+off,z))==expected,('French door mirrored hinge or counterpart',name,x,z,off,S.get((x,h+off,z)),expected),'door_halves')
   for xx,zz in ((x+dx,z+dz),(x-dx,z-dz)):
    check(S.base((xx,h+1,zz))==S.base((xx,h+2,zz))=='minecraft:air',('door approach not clear',name,xx,zz),'door_approach')
  reserved=(reservations or {}).get(name,set());flights=choose(p,n,reserved,stride)
  outer=rect(p['bounds']);x,X,z,Z=p['bounds'];room=rect([x+1,X-1,z+1,Z-1]);court=rect(p['courtyard_bounds']) if 'courtyard_bounds' in p else set()
  room-=court
  # The upper-floor stair lane at each level must have correct treads and
  # real two-block ascending headroom, not merely matching floor heights.
  for i,(run,ends,facing) in enumerate(flights):
   by0=h+i*stride
   if clear==2:
    dx0,dz0=DIR[facing]
    for xx,zz,k in run:
     if k==0:check(S.base((xx-dx0,by0+stride,zz-dz0))=='minecraft:air',('two-clear ascent approach ceiling',name,i,xx-dx0,zz-dz0),'ascent_approach_clearance')
   for xx,zz,k in run:
    y=by0+k+1;expected=f'minecraft:stone_brick_stairs[facing={facing},half=bottom,shape=straight,waterlogged=false]'
    check(S.get((xx,y,zz))==expected,('storey stair tread',name,i,xx,y,zz,S.get((xx,y,zz))),'treads')
    check(S.base((xx,y+1,zz))==S.base((xx,y+2,zz))=='minecraft:air',('stair headroom blocked',name,i,xx,y,zz,S.get((xx,y+1,zz)),S.get((xx,y+2,zz))),'tread_headroom')
  def start_of(run):
   pts,ends,f=run;dx,dz=DIR[f];return {(x-dx,z-dz) for x,z,k in pts if k==0}
  def end_of(run):
   pts,ends,f=run;dx,dz=DIR[f];return {(x+dx,z+dz) for x,z,k in pts if k==stride-1}
  roof_asset=next((a for a in d.get('roof_assets',[]) if a['building']==name),None)
  for i in range(n):
   fy=h+i*stride
   walk={q for q in room if S.base((q[0],fy,q[1])) not in ('minecraft:air','minecraft:water') and all(S.base((q[0],fy+k,q[1])) in ('minecraft:air','minecraft:ladder') for k in (1,2))}
   starts={(a-dx,b-dz) for a,b in ds} if i==0 else end_of(flights[i-1])
   reached=flood(starts,walk)
   check(bool(reached),('storey arrival disconnected',name,i,sorted(starts),len(walk)),'floor_arrivals')
   targets=start_of(flights[i]) if i<len(flights) else set()
   if i==n-1 and roof_asset:
    a,b,c,Y,f=roof_asset['ladder'];targets={(a,c)}
   check(targets<=reached,('storey onward route disconnected',name,i,sorted(targets-reached)),'floor_routes')
   # At least one normal usable cell must actually have exactly the clear-height
   # ceiling separation (stairs/openings intentionally exempt).
   clear_cells={q for q in walk if all(S.base((q[0],fy+k,q[1]))=='minecraft:air' for k in range(1,clear+1)) and S.base((q[0],fy+stride,q[1])) not in ('minecraft:air','minecraft:water')}
   check(len(clear_cells)>=4,('no usable configured clear-height room',name,i,len(clear_cells),clear),'storey_clear_height')
   counts['clear_floor_cells']+=len(clear_cells)
 return {'checks':dict(counts),'errors':err}
