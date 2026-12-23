"""Hollow, accessible roof assets with exact 1.21.1 stair corner quarter geometry.

Vanilla bottom-half stair model: straight upper half = facing side; outer_left/
right = facing side intersection left/right; inner_left/right = union.
Verified against installed 1.21.1 client blockstates and models.
"""
import collections,hashlib
from citygen import rect,adj
from cityops import split
from audit04 import States
from interior_stairs04 import choose
D={(1,0):'east',(-1,0):'west',(0,1):'south',(0,-1):'north'}
DIR={v:k for k,v in D.items()}
QUADS={(a,b) for a in (-1,1) for b in (-1,1)}
PALETTE={'stone':('stone_bricks','stone_brick_stairs','stone_brick_slab'),'spruce':('spruce_planks','spruce_stairs','spruce_slab'),'deepslate':('deepslate_tiles','deepslate_tile_stairs','deepslate_tile_slab')}
def side(d):return {q for q in QUADS if sum(a*b for a,b in zip(q,d))>0}
def left(d):return (d[1],-d[0])
def stair_upper(d,shape):
 a=side(d)
 if shape=='straight':return a
 b=side(left(d) if shape.endswith('left') else tuple(-v for v in left(d)))
 return a&b if shape.startswith('outer') else a|b
def state_shape(q,field,stair,solid):
 x,z=q;y=field[q];up=[d for d in D if field.get((x+d[0],z+d[1]),-999)==y+1]
 if len(up)==1:face=up[0];shape='straight'
 elif len(up)==2 and sum(a*b for a,b in zip(*up))==0:
  face=up[0];shape='inner_left' if left(face)==up[1] else 'inner_right'
 elif not up:
  # Convex corner: both cardinal inward neighbors share the eave height;
  # the diagonal rises one. The upper quarter is their intersection.
  diagonals=[d for d in sorted(QUADS) if field.get((x+d[0],z+d[1]),-999)==y+1 and field.get((x+d[0],z),-999)==field.get((x,z+d[1]),-998)==y]
  if len(diagonals)!=1:return solid,QUADS
  dx,dz=diagonals[0];face=(dx,0);other=(0,dz);shape='outer_left' if left(face)==other else 'outer_right'
 else:return solid,QUADS
 return f'{stair}[facing={D[face]},half=bottom,shape={shape},waterlogged=false]',stair_upper(face,shape)
def choose_type(p,seed):
 if 'courtyard_bounds' in p:return 'courtyard_hip'
 if p['name']=='Home and shop 10':return 'hip'
 n=int.from_bytes(hashlib.sha256(f'{seed}/roof/{p["name"]}'.encode()).digest()[:4],'big')
 return 'hip' if n%4!=0 else 'gable'
def profile(p,typ,overhang):
 x,X,z,Z=p['bounds'];pad=int(overhang);x0,X0,z0,Z0=x-pad,X+pad,z-pad,Z+pad
 court=rect(p['courtyard_bounds']) if 'courtyard_bounds' in p else set()
 outer=rect([x0,X0,z0,Z0]);mask=outer-court
 roof=p['ground_y']+p.get('aboveground_storeys',p['storeys'])*(p.get('clear_floor_height',5)+1)
 # Long roofs have a stable ridge; short buildings get proportional pitch.
 # Courtyard wings meet a common, connected ridge across all quadrants.
 cap=4 if typ=='courtyard_hip' else min(8,max(3,(min(X0-x0,Z0-z0))//2))
 ridge_axis='x' if X0-x0>=Z0-z0 else 'z'
 field={}
 for xx,zz in mask:
  dx=min(xx-x0,X0-xx);dz=min(zz-z0,Z0-zz)
  rise=(dz if ridge_axis=='x' else dx) if typ=='gable' else min(dx,dz)
  if court:
   a,b,c,e=p['courtyard_bounds'];di=max(a-xx,0,xx-b)+max(c-zz,0,zz-e)-1
   rise=min(rise,di)
  field[xx,zz]=roof+1+min(cap,rise)
 return field,roof,ridge_axis,outer,court
def _index(W):
 by=collections.defaultdict(lambda:{'operations':[]})
 for op in W.ops:
  for key,v in split(op):by[key]['operations'].append(v)
 return States(by)
def flood(starts,area):
 seen=set(starts)&area;todo=list(seen)
 while todo:
  for q in adj(todo.pop()):
   if q in area and q not in seen:seen.add(q);todo.append(q)
 return seen
def apply_roofs(d,l,G,W,seed,reservations):
 S=_index(W);plots=[p for p in d['plots'] if p['kind'] in ('home','civic')];occupied=set().union(*(rect(p['bounds']) for p in plots));protected=l['wall']|l['tower_foundations']|l.get('tower_landings',set())|l.get('rampart_access',set())|l['water']|l['plaza']
 features=[];roof_reserved=set()
 for p in plots:
  if p.get('roof_style') in ('conservatory03','tower') or p.get('roof_palette')=='glass':continue
  x,X,z,Z=p['bounds'];floor_area=rect(p['bounds']);typ=choose_type(p,seed);roof_y=p['ground_y']+p.get('aboveground_storeys',p['storeys'])*(p.get('clear_floor_height',5)+1)
  extra=rect([x-1,X+1,z-1,Z+1])-floor_area
  overhang=typ!='courtyard_hip' and extra<=G.keys() and not extra&(occupied|protected|roof_reserved) and all(S.base((a,roof_y+1,b))=='minecraft:air' and S.base((a,roof_y+2,b))=='minecraft:air' for a,b in extra)
  F,roof,axis,outer,court=profile(p,typ,overhang)
  if overhang:roof_reserved.update(extra)
  solid,stair,slab=PALETTE[p.get('roof_palette','stone')]
  wall=set()
  if typ=='gable':wall={(xx,zz) for xx,zz in floor_area if (xx in (x,X) if axis=='x' else zz in (z,Z))}
  # Gable closed ends occur on the real building façade, not free overhang.
  for xx,zz in sorted(wall):
   if F[xx,zz]>roof+1:W.fill(xx,roof+1,zz,xx,F[xx,zz]-1,zz,solid)
  shell={};quarter={};low=set()
  for q,y in sorted(F.items()):
   b,m=state_shape(q,F,stair,solid);shell[q]=b;quarter[q]=m
   W.point(q[0],y,q[1],b)
   if q in floor_area and q not in court and y==roof+2:
    # One-block crawl gap is structurally filled as a deliberate knee wall;
    # only usable 2+ high attic remains open.
    W.point(q[0],roof+1,q[1],solid);low.add(q)
  edge_checks=0
  for q,y in F.items():
   for k in adj(q):
    if k not in F:continue
    delta=F[k]-y
    if abs(delta)>1:raise ValueError(('roof slope gap',p['name'],q,k,delta))
    if delta==1:
     direction=(k[0]-q[0],k[1]-q[1]);edge_checks+=1
     if not side(direction)<=quarter[q]:raise ValueError(('roof upper seam gap',p['name'],q,k,shell[q]))
  # Visible eave trim along the real outside perimeter under the shell.
  border={q for q in floor_area if any(k not in floor_area for k in adj(q))}
  # Attic floor is wood, except perimeter and inward courtyard rim retained as roof trim.
  walk_floor=floor_area-court
  inward={q for q in walk_floor if any(k in court for k in adj(q))}
  W.plane(walk_floor-border-inward,roof,'spruce_planks')
  attic={q for q in walk_floor if F[q]>=roof+3 and q not in wall}
  n=p.get('aboveground_storeys',p['storeys']);stride=p.get('clear_floor_height',5)+1;last=roof-stride;feet=last+1
  reservation=set(reservations.get(p['name'],set())) if reservations else set()
  floor_walk={q for q in walk_floor if S.base((q[0],feet,q[1])) in ('minecraft:air','minecraft:spruce_door') and S.base((q[0],feet+1,q[1])) in ('minecraft:air','minecraft:spruce_door') and S.base((q[0],last,q[1])) not in ('minecraft:air','minecraft:water')}
  flight_columns=set()
  if n>1:
   run=choose(p,n,reservation,stride)[-1];flight_columns={(xx,zz) for xx,zz,k in run[0]};dx,dz=DIR[run[2]];starts={(xx+dx,zz+dz) for xx,zz,k in run[0] if k==stride-1}
  else:
   dx,dz=DIR[p['entrance_side']];starts={(a-dx,b-dz) for a,b in p['gate_or_door']}
  reach=flood(starts,floor_walk)
  # Ladder hatch on a legal, reachable upper floor. Backing occupies one
  # adjacent high attic column, and both levels retain all functional aisles.
  choices=[]
  for q in sorted(attic&reach-reservation-flight_columns):
   if q in border or q in inward:continue
   for t in adj(q):
    if t not in attic&reach-reservation-flight_columns or t in border|inward:continue
    if not all(S.base((t[0],yy,t[1]))=='minecraft:air' for yy in range(feet,roof)):continue
    if not all(S.base((q[0],yy,q[1]))=='minecraft:air' for yy in range(feet,roof)):continue
    if t in starts or q in starts:continue
    a=attic-{t};a_reach=flood([q],a);room=flood(starts,floor_walk-{t})
    if a_reach!=a or q not in room or room!=reach-{t}:continue
    # Favor near-center ladders and no interference with upper floor windows.
    score=abs(q[0]-(x+X)/2)+abs(q[1]-(z+Z)/2)
    choices.append((score,q,t,a))
  if not choices:raise ValueError(('no full reachable attic hatch',p['name'],typ,len(attic),len(reach),sorted(starts)))
  _,q,t,usable=min(choices,key=lambda v:v[:3]);dx,dz=t[0]-q[0],t[1]-q[1];face=D[-dx,-dz]
  W.fill(t[0],feet,t[1],t[0],roof+2,t[1],'stripped_oak_log[axis=y]')
  for yy in range(feet,roof+3):W.point(q[0],yy,q[1],f'ladder[facing={face},waterlogged=false]')
  # A side-floor lantern, never obstructing sole attic approach.
  lamp=None
  for pos in sorted(usable-{q}):
   if pos in adj(q) or len(flood([q],usable-{pos}))<len(usable)-1:continue
   W.point(pos[0],roof+1,pos[1],'lantern[hanging=false,waterlogged=false]');lamp=pos;break
  # Exact explicit assertions consume real final state later.
  features.append({'building':p['name'],'roof_style':typ,'overhang':overhang,'roof_y':roof,'ridge_axis':axis,'roof_columns':[[a,b,F[a,b],shell[a,b]] for a,b in sorted(F)],'edge_seal_checks':edge_checks,'corner_stairs':sum('shape=outer_' in b or 'shape=inner_' in b for b in shell.values()),'gable_end_cells':sorted(wall),'knee_wall_columns':sorted(low),'ladder':[q[0],feet,q[1],roof+2,face],'backing':[t[0],feet,t[1],roof+2],'attic_walk_columns':sorted(usable-({lamp} if lamp else set())),'attic_lantern':list(lamp) if lamp else None,'upper_landing_starts':sorted(starts)})
 return features
def audit_roofs(d,by):
 S=States(by);errors=[];checks=collections.Counter()
 for a in d.get('roof_assets',[]):
  for x,z,y,b in a['roof_columns']:
   checks['roof_states']+=1
   if S.get((x,y,z))!='minecraft:'+b:errors.append(('roof block mismatch',a['building'],x,y,z,b,S.get((x,y,z))))
  x,y,z,Y,f=a['ladder'];xx,yy,zz,YY=a['backing']
  for y0 in range(y,Y+1):
   checks['ladder_backing']+=1
   if S.get((x,y0,z))!=f'minecraft:ladder[facing={f},waterlogged=false]' or S.base((xx,y0,zz))!='minecraft:stripped_oak_log':errors.append(('invalid attic ladder',a['building'],x,y0,z))
  h=a['roof_y'];walk=set(map(tuple,a['attic_walk_columns']));walk_actual=set()
  for q in walk:
   st=[S.base((q[0],u,q[1])) for u in (h,h+1,h+2)]
   if st[0] not in ('minecraft:air','minecraft:water') and st[1] in ('minecraft:air','minecraft:ladder') and st[2] in ('minecraft:air','minecraft:ladder'):walk_actual.add(q)
   checks['attic_floor_headroom']+=1
  if walk_actual!=walk or flood([(x,z)],walk_actual)!=walk:errors.append(('attic route/headroom',a['building'],len(walk-walk_actual),len(walk-flood([(x,z)],walk_actual))))
  checks['sealed_edges']+=a['edge_seal_checks'];checks['corner_stairs']+=a['corner_stairs']
 return {'checks':dict(checks),'errors':errors,'accessible_attics':len(d.get('roof_assets',[]))}
