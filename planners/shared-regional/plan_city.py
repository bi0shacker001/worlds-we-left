#!/usr/bin/env python3
"""Seeded new-layout generator (no existing world access). Produces compiler-compatible plans."""
import argparse, json, random
from pathlib import Path
from citygen import rect,adj,cells

def make_plan(seed=1, radius=128, organic=False, density=1.0, farm_fraction=None, civic_fraction=None, major_width=4, minor_width=4, grade=72, city_name=None, bands=4, target_parcels=None, city_bounds=None, preserve_landmarks=False):
 if city_name is not None and (not isinstance(city_name,str) or not city_name.strip() or len(city_name)>80):raise ValueError('city name must be 1..80 characters')
 if bands not in (4,6):raise ValueError('district bands must be 4 or 6')
 if target_parcels is not None and type(target_parcels)!=int:raise ValueError('target parcels must be integer')
 if radius<112 or radius>256:raise ValueError('radius must be 112..256 blocks')
 for width in (major_width,minor_width):
  if width not in (4,6,8,10):raise ValueError('road widths must be even 4, 6, 8, or 10')
 if not 0.25<=density<=1:raise ValueError('density must be 0.25..1')
 if farm_fraction is not None and not 0<=farm_fraction<=0.6:raise ValueError('farm proportion must be 0..0.6')
 if civic_fraction is not None and not 0<=civic_fraction<=0.8:raise ValueError('civic proportion must be 0..0.8')
 if not 40<=grade<=230:raise ValueError('grade must be 40..230 for greenfield fixture')
 rng=random.Random(seed);x0,z0=-radius,-radius;x1,z1=radius,radius
 rail=radius-16
 majors=(0,0)
 if bands==4:
  xs=[-rail,-radius//2+rng.randint(-7,7),0,radius//2+rng.randint(-7,7),rail]
  zs=[-rail,-radius//2+rng.randint(-7,7),0,radius//2+rng.randint(-7,7),rail]
 else:
  def knots():return [-rail]+[round(-rail+2*rail*i/bands)+(0 if i==bands//2 else rng.randint(-7,7)) for i in range(1,bands)]+[rail]
  xs=knots();zs=knots()
 mid=bands//2;plaza_block=(mid,mid-1);market_block=(mid+1,mid-1)
 core0=set();edge0=set();core1=set();edge1=set();route_paths=[]
 def line(c,axis,major,start,end):
  C,E=(core0,edge0) if major else (core1,edge1)
  route_paths.append({'name':('major' if major else 'minor')+'-segment-'+str(len(route_paths)),'anchors':[(c,t) if axis=='z' else (t,c) for t in range(start,end+1)]})
  width=major_width if major else minor_width;lo=1-width//2;hi=width//2
  for t in range(start,end+1):
   for off in range(lo,hi+1):
    q=(c+off,t) if axis=='z' else (t,c+off)
    (C if lo<off<hi else E).add(q)
 def bent(c,axis,knots):
  line(c,axis,False,knots[0]-1,knots[0]+1)
  line(c,axis,False,knots[-1]-1,knots[-1]+2)
  for u,v in zip(knots,knots[1:]):
   A=u+(v-u)//3;B=u+2*(v-u)//3
   shift=rng.choice([-3,-2,2,3])
   line(c,axis,False,u,A)
   line(c+shift,axis,False,A,B)
   line(c,axis,False,B,v)
   # Two right-angle elbows with full four-block cross sections.
   for t in (A,B):line(t,'x' if axis=='z' else 'z',False,min(c,c+shift)-1,max(c,c+shift)+2)
 for x in xs:
  if organic and x not in (-rail,0,rail):bent(x,'z',zs)
  else:line(x,'z',x==0,z0 if x==0 else -rail-1,z1 if x==0 else rail+2)
 for z in zs:
  if organic and z not in (-rail,0,rail):bent(z,'x',xs)
  else:line(z,'x',z==0,x0 if z==0 else -rail-1,x1 if z==0 else rail+2)
 R=core0|edge0|core1|edge1
 wall={(x,z) for x in range(x0,x1+1) for z in (z0,z1)}|{(x,z) for z in range(z0,z1+1) for x in (x0,x1)}
 gates=[]
 offsets=range(1-major_width//2,major_width//2+1)
 for name,point,opening in [('North',(0,z0),[(i,z0) for i in offsets]),('South',(0,z1),[(i,z1) for i in offsets]),('West',(x0,0),[(x0,i) for i in offsets]),('East',(x1,0),[(x1,i) for i in offsets])]:
  gates.append({'name':name+' gate','coord':point,'opening':opening});wall-=set(opening)
 district_candidates=[(ix,iz) for ix in range(len(xs)-1) for iz in range(len(zs)-1) if (ix,iz) not in (plaza_block,market_block)]
 farm_locations={(0,0),(0,bands-1),(bands-1,0),(bands-1,bands-1)} if farm_fraction is None else set(rng.sample(district_candidates,round(len(district_candidates)*farm_fraction)))
 building_blocks=[q for q in district_candidates if q not in farm_locations]
 densities={}
 if target_parcels is not None:
  target=target_parcels-len(farm_locations)-1
  if not len(building_blocks)<=target<=4*len(building_blocks):raise ValueError('requested plot count outside feasible district range')
  densities={q:1 for q in building_blocks};remaining=target-len(building_blocks)
  order=building_blocks[:];rng.shuffle(order)
  while remaining:
   for q in order:
    if remaining and densities[q]<4:densities[q]+=1;remaining-=1
 reference=None
 if preserve_landmarks:
  reference=json.loads(Path(__file__).with_name('approved-layout.json').read_text())
  farm_specs=[q for q in reference['plots'] if q['kind'] in ('crop','pasture','orchard')]
  if len(farm_specs)!=len(farm_locations):raise ValueError('landmark replay requires exactly ten farms')
  farm_by_loc=dict(zip(sorted(farm_locations),farm_specs))
 plots=[];amenities=[];plaza=None;market=None;store=None;portal=None
 def new_plot(name,kind,b,side,storeys=2,**kwargs):
  x,X,z,Z=b
  if kind in ('home','civic') and (X-x<8 or Z-z<7):
   if 'department store' in name.lower():raise ValueError('department store too small for staircase')
   storeys=1
  if side in ('north','south'):c=(x+X)//2;door=[(c,z if side=='north' else Z),(c+1,z if side=='north' else Z)]
  else:c=(z+Z)//2;door=[(x if side=='west' else X,c),(x if side=='west' else X,c+1)]
  p={'name':name,'kind':kind,'bounds':b,'entrance_side':side,'storeys':storeys,'gate_or_door':door,'label':name[:2],'style':'Seed-derived medieval block'}
  p.update(kwargs)
  if kind in ('pasture','orchard','crop'):
   a=rect(b);p['cells']=sorted(a);p['fence_mask']=sorted({q for q in a if any(n not in a for n in adj(q))}-set(door))
   p['shelter_center']=[(x+X)//2,z+6 if side=='south' else Z-6]
  assert not rect(b)&R,(name,b)
  plots.append(p);return p
 for ix in range(len(xs)-1):
  for iz in range(len(zs)-1):
   inset=4 if organic else 0
   a,b=xs[ix]+(major_width if xs[ix]==0 else minor_width)//2+1+inset,xs[ix+1]-(major_width if xs[ix+1]==0 else minor_width)//2-inset
   c,e=zs[iz]+(major_width if zs[iz]==0 else minor_width)//2+1+inset,zs[iz+1]-(major_width if zs[iz+1]==0 else minor_width)//2-inset
   if (ix,iz)==plaza_block:
    # Plaza and market across the center axis, with store immediately on its east edge.
    plaza=[a,b,c,e];portal=[a+10,c+12]
    continue
   if (ix,iz)==market_block:
    market=[a,b-15,c,e]
    store=new_plot((city_name or 'Firstlight')+' department store','civic',[b-14,b,c,e],'west',8,aboveground_storeys=6,belowground_storeys=2)
    xx=(b-14+b)//2
    store['catacomb_link']={'start':[xx,grade-11,e],'end_wall':[xx,grade-45,e+20],'status':'anchor reservation; fresh network not generated'}
    continue
   if (ix,iz) in farm_locations:
    kind='crop' if iz==0 else ('orchard' if ix%2==0 else 'pasture')
    farm_name=f'{kind.title()} commons {ix}-{iz}'
    if reference:
     f=farm_by_loc[ix,iz];kind=f['kind'];farm_name=f['name']
    new_plot(farm_name,kind,[a,b,c,e],'north',1)
    continue
   # Split neighborhood block into four independent road-facing parcels.
   midx=(a+b)//2+rng.randint(-3,3);midz=(c+e)//2+rng.randint(-3,3)
   n=densities.get((ix,iz))
   zparcels=[(c,midz-2,'north'),(midz+2,e,'south')] if (n>=2 if n is not None else density>=0.5) else [(c,e,'north')]
   for j,(za,zb,side) in enumerate(zparcels):
    divide=(n==4 or (n==3 and j==0)) if n is not None else density>=0.75
    xparcels=[(a,midx-2),(midx+2,b)] if divide else [(a,b)]
    for k,(xa,xb) in enumerate(xparcels):
     kind='civic' if ((j==k==0 and (ix+iz)%2==0) if civic_fraction is None else rng.random()<civic_fraction) else 'home'
     name=f'{"Guild hall" if kind=="civic" else "Home"} {ix}-{iz}-{j}-{k}'
     new_plot(name,kind,[xa,xb,za,zb],side,rng.randint(2,3))
 assert plaza and market and store
 if reference:
  specs=[q for q in reference['plots'] if q['kind']=='civic' and q['name']!='Firstlight department store']
  homes=[q for q in reference['plots'] if q['kind']=='home']
  candidates=[q for q in plots if q is not store and q['kind'] in ('home','civic')]
  if len(candidates)!=len(specs)+len(homes):raise ValueError('landmark replay needs exact civic/home count')
  rng.shuffle(candidates)
  for q,spec in zip(candidates,specs+homes):
   q.update(name=spec['name'],kind=spec['kind'],style=spec['style'],label=spec.get('label',spec['name'][:2]),storeys=spec['storeys'])
 if organic:
  # Setback means actual doors are connected to the real bent streets with
  # short two-wide approaches. Find the next occupied road, never run through
  # a different plot. They augment the minor network with paired gravel edges.
  occupied=set().union(*(rect(p['bounds']) for p in plots))
  towards={'east':(1,0),'west':(-1,0),'north':(0,-1),'south':(0,1)}
  for p in plots:
   if p is store:continue # direct market plaza doorway
   dx,dz=towards[p['entrance_side']]
   doors=p['gate_or_door']
   approach=[]
   for i in range(1,15):
    cross={(x+dx*i,z+dz*i) for x,z in doors}
    approach.append(min(cross))
    if cross<=R:break
    assert not cross&occupied,(p['name'],'approach cuts a parcel')
    core1|=cross
    # Door pair sorted by coordinate; extend one side each, avoid collision.
    if dx:
     zz=sorted(z for x,z in cross);xx=next(iter(cross))[0];edges={(xx,zz[0]-1),(xx,zz[-1]+1)}
    else:
     xx=sorted(x for x,z in cross);zz=next(iter(cross))[1];edges={(xx[0]-1,zz),(xx[-1]+1,zz)}
    edge1|=edges-occupied
   else:raise ValueError((p['name'],'no street access'))
   route_paths.append({'name':p['name']+' entry','anchors':approach})
  R=core0|edge0|core1|edge1
 # Six stalls, always geometrically distinct and clear of both road and store.
 a,b,c,e=market
 for i in range(6):
  pitch=(b-a+1)//2;stall_width=min(7,pitch-2)
  if stall_width<3:raise ValueError('market district too narrow for stalls; enlarge radius or lower street widths')
  xx=a+1+(i%2)*pitch;zz=c+2+(i//2)*8
  amenities.append({'name':f'Market stall {i+1}','kind':'market_stall','bounds':[xx,xx+stall_width-1,zz,zz+4]})
 a,b,c,e=plaza
 for name,kind,bb in [('Fountain','fountain',[a+4,a+10,e-12,e-6]),('Community notice board','notice',[b-7,b-4,e-8,e-8]),('Welcome bench','bench',[a+2,a+6,c+3,c+3]),('Shade planter','tree_planter',[b-8,b-5,c+5,c+8])]:
  amenities.append({'name':name,'kind':kind,'bounds':bb})
 # Tree candidates sampled reproducibly, spacing enforced by surface compiler.
 trees=[[rng.randint(x0+4,x1-4),rng.randint(z0+4,z1-4),rng.choice(['birch','oak','spruce','dark_oak','cherry']),rng.randint(5,10)] for _ in range(radius*3)]
 def sort(v):return sorted(v)
 result={'status':'seeded greenfield horizontal plan; not the approved live layout','bounds':[x0-4,x1+4,z0-4,z1+4],
  'primary_core':sort(core0),'primary_edge':sort(edge0),'minor_core':sort(core1),'minor_edge':sort(edge1),'plots':plots,
  'plaza_bounds':plaza,'portal_anchors':[portal],'shafts':[],'wall':sort(wall),'gates':gates,'paths':route_paths,
  'home_relocations':[],'stats':{'seed':seed,'organic':organic,'density':density,'farm_fraction':farm_fraction,'civic_fraction':civic_fraction,'major_width':major_width,'minor_width':minor_width,'grade':grade,'plots':len(plots)},'landscape':{'trees':trees,'berry_bushes':[],'flower_patches':[],'shrubs':[],'hedges':[]},'new_minor_loops':[],
  'town_square':{'market_bounds':market,'amenities':amenities,'promenade':[],'department_store':store,'market_stall_count':6}}
 if city_bounds is not None:
  a,b,c,e=city_bounds;old=result['bounds'];dx=(a+b+1)//2;dz=(c+e+1)//2
  if a>old[0]+dx or b<old[1]+dx or c>old[2]+dz or e<old[3]+dz:raise ValueError('specified city bounds smaller than generated wall and buffer')
  def point(q):return [q[0]+dx,q[1]+dz]
  def box(q):return [q[0]+dx,q[1]+dx,q[2]+dz,q[3]+dz]
  result['bounds']=list(city_bounds)
  for k in ('primary_core','primary_edge','minor_core','minor_edge','wall','portal_anchors'):result[k]=[point(q) for q in result[k]]
  for g in gates:g['coord']=point(g['coord']);g['opening']=[point(q) for q in g['opening']]
  for path in route_paths:path['anchors']=[point(q) for q in path['anchors']]
  for q in plots:
   q['bounds']=box(q['bounds'])
   q['gate_or_door']=[point(p) for p in q['gate_or_door']]
   if q['kind'] in ('crop','pasture','orchard'):
    for k in ('cells','fence_mask'):q[k]=[point(p) for p in q[k]]
    q['shelter_center']=point(q['shelter_center'])
  for k in ('start','end_wall'):
   v=store['catacomb_link'][k];store['catacomb_link'][k]=[v[0]+dx,v[1],v[2]+dz]
  result['plaza_bounds']=box(plaza);result['town_square']['market_bounds']=box(market)
  for q in amenities:q['bounds']=box(q['bounds'])
  result['landscape']['trees']=[[x+dx,z+dz,*rest] for x,z,*rest in trees]
 return result
def validate(plan):
 R={tuple(q) for k in ('primary_core','primary_edge','minor_core','minor_edge') for q in plan[k]}
 seen={next(iter(R))};todo=list(seen)
 while todo:
  for n in adj(todo.pop()):
   if n in R and n not in seen:seen.add(n);todo.append(n)
 assert seen==R,('disconnected roads',len(R-seen))
 used=set()
 for p in plan['plots']:
  a=rect(p['bounds']);assert not a&used and not a&R,p['name'];used|=a
 return {'roads':len(R),'plot_count':len(plan['plots']),'connected':True,'nonoverlap':True}
if __name__=='__main__':
 p=argparse.ArgumentParser();p.add_argument('--seed',type=int,required=True);p.add_argument('--radius',type=int,default=128);p.add_argument('--out',type=Path,required=True);p.add_argument('--organic',action='store_true');p.add_argument('--density',type=float,default=1);p.add_argument('--farm-fraction',type=float);p.add_argument('--civic-fraction',type=float);p.add_argument('--major-width',type=int,default=4);p.add_argument('--minor-width',type=int,default=4);p.add_argument('--grade',type=int,default=72);p.add_argument('--city-name',default=None);a=p.parse_args()
 d=make_plan(a.seed,a.radius,a.organic,a.density,a.farm_fraction,a.civic_fraction,a.major_width,a.minor_width,a.grade,a.city_name);print(validate(d));a.out.write_text(json.dumps(d,sort_keys=True,separators=(',',':'))+'\n')
