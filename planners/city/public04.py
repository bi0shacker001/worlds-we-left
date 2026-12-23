"""Purposeful planned public spaces: low fountain, stalls, planters, notices."""
import collections,random
from citygen import rect,cells,span
def plan(d,roads,central=False):
 p=d['town_square'];square=rect(d['plaza_bounds']);market=rect(p['market_bounds'])
 buildings=set().union(*(rect(q['bounds']) for q in d['plots'] if q['kind'] in ('home','civic')))
 used=set();features=[]
 def add(name,kind,b,zone,**extra):
  footprint=rect(b)
  blocked=(roads-square) if central else roads
  if not footprint<=zone or footprint&(blocked|buildings|used):raise ValueError(('public feature collision',name,b))
  used.update(footprint);features.append({'name':name,'kind':kind,'bounds':b,**extra})
 # The western square quadrant is deliberately left clear of the north-south
 # artery and diagonal plazas. Broad low octagonal fountain, no tall pillar.
 add('Firstlight fountain','fountain04',[-123,-107,-34,-22] if central else [-140,-124,-44,-32],square)
 if central:
  for name,b,accent in [('Builder portal monument',[-132,-126,-43,-40],'chiseled_stone_bricks'),('Hearthgrid portal monument',[-104,-98,-43,-40],'polished_andesite')]:add(name,'portal04',b,square,accent=accent)
 # Two facing ordered rows, three stalls each, with a continuous central aisle.
 for i,(name,color) in enumerate([('Produce','green'),('Books and paper','blue'),('Blacksmith','red'),('Wool and yarn','yellow'),('Fish','blue'),('Herbs','green')]):
  x=-74+(i%3)*12;z=-43 if i<3 else -33
  add(name,'market_stall04',[x,x+8,z,z+4],market,facing='south' if i<3 else 'north',stripe=color)
 # Knowledgeable placement in the actual free plaza quadrants.
 for name,b in [('Community notice board',[-128,-124,-13,-13] if central else [-140,-136,-18,-18]),('Market notice board',[-76,-73,-35,-35])]:
  add(name,'notice04',b,square|market)
 bed_bounds=[[-140,-134,-43,-37],[-96,-90,-43,-37],[-140,-134,-20,-14],[-96,-90,-20,-14]] if central else [[-101,-97,-43,-39],[-93,-89,-43,-39],[-141,-137,-13,-11],[-102,-98,-14,-12]]
 for i,b in enumerate(bed_bounds):
  if rect(b)<=square and not rect(b)&((roads-square if central else roads)|buildings|used):add('Planted civic bed '+str(i+1),'tree_planter04' if central else 'planter04',b,square)
 for i,b in enumerate([[-136,-131,-31,-31],[-99,-94,-31,-31],[-136,-131,-24,-24],[-99,-94,-24,-24]] if central else [[-138,-133,-30,-30],[-141,-136,-25,-25],[-103,-98,-33,-33],[-97,-92,-13,-13]]):
  if rect(b)<=square and not rect(b)&((roads-square if central else roads)|buildings|used):add('Civic seating '+str(i+1),'bench04',b,square)
 old=p['amenities'];p['amenities']=features
 return features
def build(d,G,W):
 typed=[];merchants=[];counts=collections.Counter()
 for p in d['town_square']['amenities']:
  x,X,z,Z=p['bounds'];h=G[x,z];kind=p['kind'];name=p['name'];counts[kind]+=1
  if kind=='fountain04':
   # Stepped low octagonal basin, broad central two-tier bowl. Explicit water
   # sources and falling states avoid a tall phallic cap; maximum height 3 blocks.
   basin=rect(p['bounds'])-{(a,b) for a in (x,X) for b in (z,Z)}
   rim={q for q in basin if any(n not in basin for n in ((q[0]+1,q[1]),(q[0]-1,q[1]),(q[0],q[1]+1),(q[0],q[1]-1)))}
   inside=basin-rim;W.plane(basin,h,'stone_bricks');W.plane(rim,h+1,'stone_brick_slab[type=top,waterlogged=false]')
   W.plane(inside,h+1,'water[level=0]')
   cx,cz=(x+X)//2,(z+Z)//2
   lower=rect([cx-3,cx+3,cz-2,cz+2]);W.plane(lower,h+1,'chiseled_stone_bricks')
   tier=rect([cx-2,cx+2,cz-1,cz+1]);W.plane(tier,h+2,'stone_bricks')
   # Broad shallow top, water emerges at four cardinal sides and spills into basin.
   W.plane(rect([cx-1,cx+1,cz,cz]),h+3,'water[level=0]')
   for xx,zz in [(cx-2,cz),(cx+2,cz),(cx,cz-1),(cx,cz+1)]:
    W.point(xx,h+2,zz,'water[level=1]')
    dx=0 if xx==cx else (1 if xx>cx else -1);dz=0 if zz==cz else (1 if zz>cz else -1)
    W.point(xx+dx,h+2,zz+dz,'water[level=8]')
  elif kind=='market_stall04':
   # Flush timber deck, actual counter and back-of-stall stock, merchant
   # gets explicit typed lifecycle reservation (not silently spawned).
   W.plane(rect(p['bounds']),h,'spruce_planks')
   for xx,zz in ((x,z),(X,z),(x,Z),(X,Z)):W.fill(xx,h+1,zz,xx,h+4,zz,'stripped_oak_log')
   for xx in range(x,X+1):W.fill(xx,h+5,z,xx,h+5,Z,('white' if (xx-x)%2 else p['stripe'])+'_wool')
   front=Z if p['facing']=='south' else z;back=z if p['facing']=='south' else Z
   # Counter centered, side access remains two blocks at either end.
   W.fill(x+2,h+1,front,x+6,h+1,front,'spruce_slab[type=top,waterlogged=false]')
   for xx in (x+2,X-2):W.point(xx,h+1,back,'barrel[facing=up,open=false]');typed.append({'type':'minecraft:barrel','position':[xx,h+1,back],'purpose':'market stock','inventory_policy':'native typed stage; not populated yet'})
   merchants.append({'entity':'minecraft:villager','profession':{'Produce':'farmer','Books and paper':'librarian','Blacksmith':'toolsmith','Wool and yarn':'shepherd','Fish':'fisherman','Herbs':'farmer'}[name],
    'stall':name,'feet':[x+4.5,h+1,(z+Z)/2+.5],'status':'typed planned merchant, runtime lifecycle pending'})
  elif kind=='notice04':
   for xx in (x,X):W.fill(xx,h+1,z,xx,h+3,z,'stripped_oak_log')
   W.fill(x,h+2,z,X,h+3,z,'spruce_planks')
   W.fill(x,h+4,z,X,h+4,z,'spruce_slab[type=bottom,waterlogged=false]')
   # Board text is a typed later stage; visually substantial physical backing now.
   for xx in range(x+1,X):typed.append({'type':'minecraft:sign','position':[xx,h+2,z+1],'state':'minecraft:oak_wall_sign[facing=south,waterlogged=false]','text':['Firstlight','Town square','',''], 'status':'typed BE placement pending'})
  elif kind=='portal04':
   zz=(z+Z)//2;W.plane(rect(p['bounds']),h,'stone_bricks')
   for xx in (x,X):W.fill(xx,h+1,zz,xx,h+7,zz,p['accent'])
   W.fill(x,h+7,zz,X,h+7,zz,p['accent'])
   W.fill(x+1,h+1,zz,X-1,h+1,zz,'obsidian');W.fill(x+1,h+6,zz,X-1,h+6,zz,'obsidian')
   for xx in (x+1,X-1):W.fill(xx,h+2,zz,xx,h+5,zz,'obsidian')
   for xx in (x,X):W.point(xx,h+1,zz+1,'lantern[hanging=false,waterlogged=false]')
   typed.append({'type':'portal_reservation','purpose':name,'bounds':p['bounds'],'runtime_linked':False})
  elif kind in ('planter04','tree_planter04'):
   a=rect(p['bounds']);inner=rect([x+1,X-1,z+1,Z-1]);W.plane(a-inner,h+1,'stone_bricks');W.plane(inner,h+1,'dirt')
   for i,(xx,zz) in enumerate(sorted(inner)):W.point(xx,h+2,zz,('poppy','dandelion','azure_bluet','flowering_azalea_leaves[persistent=true,distance=1,waterlogged=false]')[i%4])
   if kind=='tree_planter04':
    cx,cz=(x+X)//2,(z+Z)//2
    W.fill(cx,h+2,cz,cx,h+5,cz,'oak_log[axis=y]')
    W.plane(rect([cx-2,cx+2,cz-2,cz+2])-{(cx,cz)},h+5,'oak_leaves[persistent=true,distance=1,waterlogged=false]')
    W.plane(rect([cx-1,cx+1,cz-1,cz+1]),h+6,'oak_leaves[persistent=true,distance=1,waterlogged=false]')
  elif kind=='bench04':
   W.fill(x,h+1,z,X,h+1,Z,'spruce_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]')
 return {'counts':dict(counts),'market_aisle_width':5,'typed_block_entity_reservations':typed,'merchant_reservations':merchants,'runtime_spawn_claim':False}

def garden_endpoints(d,l,G,W):
 used=set();features=[];roads=set().union(*(l[k] for k in ('major','major_edge','minor','minor_edge')))
 available=l['grass']-l.get('rampart_access',set())-l['buildings']-l['wall']-l['tower_foundations']-roads-set().union(*(cells(p['cells']) for p in d['plots'] if 'cells' in p))
 for e in d['road_graph']['endpoint_features']:
  x,z=e['position'];q,r=e['toward'];dx=x-q;dz=z-r
  # Find a deliberate bench within three columns beyond terminal, not a new
  # redundant path. Same grade as terminal where possible.
  candidates=[(x+dx*i,z+dz*i) for i in (2,3,4)] + sorted(span((x,z),3),key=lambda p:(abs(p[0]-x)+abs(p[1]-z),p))
  pos=next((p for p in candidates if p in available and p not in used and G[p]==G[x,z]),None)
  if pos is None:continue
  xx,zz=pos;h=G[pos];W.point(xx,h+1,zz,'spruce_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]');used.add(pos)
  features.append({'route':e['route'],'bench':[xx,h+1,zz],'termination':[x,G[x,z],z]})
 l['public_endpoint_features']=used
 return features
