"""Rooted, connected trees and clustered planting; exact per-column elevations."""
import collections,random,math
from citygen import span,adj,cells,rect
FLOWERS=('poppy','dandelion','azure_bluet','oxeye_daisy','cornflower','allium')
def add_landscape(d,l,G,W,seed):
 rng=random.Random(seed^0x4f3a)
 roads=set().union(*(l[k] for k in ('major','major_edge','minor','minor_edge')))
 farms={p['name']:cells(p['cells']) for p in d['plots'] if 'cells' in p}
 field=set().union(*farms.values())
 obstacles=l['buildings']|l['wall']|l['tower_foundations']|l['plaza']|l['water']|roads|field|l.get('public_endpoint_features',set())|l.get('tower_landings',set())|l.get('rampart_access',set())
 safe=set(l['grass'])-obstacles
 # Clear footpaths and provide a small collar at all building/path edges.
 # Reserve protected gardens along the planned street network before trees.
 dist={p:0 for p in roads};front=set(roads)
 for step in range(1,10):
  front={q for p in front for q in adj(p) if q in G and q not in dist}
  for p in front:dist[p]=step
 garden_sites=[];garden_mask=set()
 candidates=[p for p in sorted(safe) if 4<=dist.get(p,999)<=8]
 rng.shuffle(candidates)
 for cx,cz in candidates:
  if len(garden_sites)>=16:break
  b=[cx-3,cx+3,cz-2,cz+2];a=rect(b)
  if not a<=safe or a&garden_mask or len({G[q] for q in a})>2:continue
  if any(dist.get(q,999)<3 for q in a):continue
  garden_sites.append({'name':'Rose garden '+str(len(garden_sites)+1),'bounds':b})
  garden_mask|=set().union(*(span(q,1) for q in a))
 safe-=garden_mask
 neighborhoods=set(safe)
 used=set();trees=[];plants=[];blocks={};orchard=next((p for p in d['plots'] if p['kind']=='orchard'),None)
 def block(p,b):
  if p in blocks:raise ValueError(('vegetation collision',p))
  blocks[p]=b;W.point(*p,b)
 def tree(x,z,species,h,radius,allowed):
  if (x,z) not in allowed:return False
  g=G[x,z];radius=radius if species!='spruce' else min(radius,2)
  # Allocate generous real crown space before placing rooted trunk/branches.
  envelope=span((x,z),radius+1)
  if not envelope<=allowed or envelope&used:return False
  log=species+'_log';leaf=species+'_leaves'
  roots=[(x,z)]
  if species=='dark_oak' and all(G.get(p)==g for p in ((x+1,z),(x,z+1),(x+1,z+1))):roots=[(x,z),(x+1,z),(x,z+1),(x+1,z+1)]
  logs={(xx,g+i,zz):'y' for xx,zz in roots for i in range(1,h+1)}
  stems=[]
  if species not in ('spruce','birch'):
   dirs=[(1,0),(0,1),(-1,0),(0,-1)];rng.shuffle(dirs)
   for dx,dz in dirs[:rng.randint(2,4)]:
    y=g+h-rng.randint(1,2);length=rng.randint(2,3) if species in ('oak','cherry','dark_oak') else 1
    for i in range(1,length+1):logs[x+dx*i,y,z+dz*i]='x' if dx else 'z'
    stems.append((x+dx*length,y,z+dz*length))
  leaf_candidates=set()
  if species=='spruce':
   for dy in range(-4,2):
    rr=1 if dy>=0 else radius if dy%2==0 else max(1,radius-1)
    for xx,zz in span((x,z),rr):
     if abs(xx-x)+abs(zz-z)<=rr+1:leaf_candidates.add((xx,g+h+dy,zz))
  else:
   centers=[(x,g+h-1,z)]+stems
   for cx,cy,cz in centers:
    rr=radius if (cx,cz)==(x,z) else 1
    for dy in range(-1,3):
     for xx,zz in span((cx,cz),rr):
      if (xx-cx)**2+(zz-cz)**2+(dy*1.2)**2<=rr*rr+1.8 and ((xx-cx)**2+(zz-cz)**2<rr*rr or rng.random()>.14):
       leaf_candidates.add((xx,cy+dy,zz))
  leaf_candidates-=logs.keys()
  # Flood from real logs. Any isolated procedural leaf island is discarded.
  def n6(p):
   x,y,z=p;return [(x+1,y,z),(x-1,y,z),(x,y+1,z),(x,y-1,z),(x,y,z+1),(x,y,z-1)]
  reached=set(logs);todo=list(logs)
  while todo:
   for q in n6(todo.pop()):
    if q in leaf_candidates and q not in reached:reached.add(q);todo.append(q)
  foliage=reached-set(logs)
  # Enforce actual ground support and ensure foliage has clearance from local terrain.
  if any((xx,zz) not in allowed or yy<=G[xx,zz]+1 for xx,yy,zz in foliage):return False
  if any(q in blocks for q in set(logs)|foliage):return False
  for q,axis in sorted(logs.items()):block(q,f'{log}[axis={axis}]')
  for q in sorted(foliage):block(q,f'{leaf}[persistent=true,distance=1,waterlogged=false]')
  used.update(envelope);trees.append({'species':species,'root':[x,g,z],'root_positions':[[xx,g,zz] for xx,zz in roots],'trunk_base':[x,g+1,z],'height':h,'log_positions':[list(q) for q in sorted(logs)],'leaf_positions':[list(q) for q in sorted(foliage)],'crown_radius':radius})
  return True
 # Purposeful orchard with straight cultivated spacing, no random clipping into crops.
 if orchard:
  allowed=cells(orchard['cells'])-l.get('rampart_access',set())-cells(orchard['fence_mask'])-cells(orchard['gate_or_door'])-span(tuple(orchard['shelter_center']),5)
  a,b,c,e=orchard['bounds']
  for x in range(a+5,b-4,8):
   for z in range(c+5,e-4,8):tree(x,z,rng.choice(('oak','cherry')),rng.randint(5,7),2,allowed)
 # Natural trees grouped near greens and gardens, with uneven spacing and shape.
 points=sorted(safe);centers=rng.sample(points,min(75,len(points)))
 candidates=[]
 for cx,cz in centers:
  for _ in range(45):
   angle=rng.random()*math.tau;distance=rng.uniform(2,22);candidates.append((round(cx+math.cos(angle)*distance),round(cz+math.sin(angle)*distance)))
 candidates+=rng.sample(points,min(2500,len(points)));rng.shuffle(candidates)
 for x,z in candidates:
  if len(trees)>=340:break
  species=rng.choices(['oak','birch','spruce','cherry','dark_oak'],[4,3,2,1,2])[0]
  height,radius={'oak':(rng.randint(4,7),rng.choice((3,3,4))),'dark_oak':(rng.randint(5,7),3),'cherry':(rng.randint(4,6),rng.choice((3,4))),'birch':(rng.randint(6,9),2),'spruce':(rng.randint(7,10),2)}[species]
  tree(x,z,species,height,radius,safe)
 # Cluster blooms and low shrubs around lawns, with definite living roots.
 # Exclude tree trunks/branches, crops, gates, all building/road clearances.
 plant_safe=safe-used
 plant_safe={p for p in plant_safe if all(q in safe for q in adj(p))}
 corridor=[p for p in sorted(plant_safe) if 3<=dist.get(p,999)<=8];patches=rng.sample(corridor,min(500,len(corridor)))
 planted=set()
 for cx,cz in patches:
  flower=rng.choice(FLOWERS)
  for _ in range(rng.randint(5,14)):
   x,z=cx+rng.randint(-3,3),cz+rng.randint(-3,3)
   if (x,z) not in plant_safe or (x,z) in planted:continue
   g=G[x,z];b=flower if rng.random()<.78 else 'short_grass'
   block((x,g+1,z),b);planted.add((x,z));plants.append({'kind':b,'root':[x,g,z]})
 berry_safe=sorted(p for p in plant_safe if 4<=dist.get(p,999)<=10)
 for cx,cz in rng.sample(berry_safe,min(260,len(berry_safe))):
  for x,z in [(cx,cz),(cx+1,cz),(cx,cz+1)]:
   if (x,z) not in plant_safe or (x,z) in planted:continue
   g=G[x,z];b=rng.choice(('azalea_leaves[persistent=true,distance=1,waterlogged=false]','flowering_azalea_leaves[persistent=true,distance=1,waterlogged=false]','sweet_berry_bush[age=3]'))
   block((x,g+1,z),b);planted.add((x,z));plants.append({'kind':b,'root':[x,g,z]})
 # Short clipped hedges on garden edges; no fence-like path barriers.
 for p in d['plots']:
  if p['kind']!='home' or rng.random()>.35:continue
  a,b,c,e=p['bounds'];z=c-3
  for x in range(a+2,min(b-1,a+8)):
   if (x,z) not in plant_safe or (x,z) in planted:continue
   g=G[x,z];block((x,g+1,z),'oak_leaves[persistent=true,distance=1,waterlogged=false]');planted.add((x,z));plants.append({'kind':'hedge','root':[x,g,z]})
 # Purposeful rose gardens: double-height flowering shrubs, hedged perimeter
 # with a deliberate two-block opening and low seasonal plantings.
 for garden in garden_sites:
  a,b,c,e=garden['bounds'];mx=(a+b)//2;zz0=c
  for x,z in sorted(rect(garden['bounds'])):
   g=G[x,z]
   if z==zz0 and x in (mx,mx+1):continue # open entrance
   if x in (a,b) or z in (c,e):
    block((x,g+1,z),'oak_leaves[persistent=true,distance=1,waterlogged=false]');plants.append({'kind':'hedge','root':[x,g,z]})
   elif x in (a+2,b-2) and z in (c+1,e-1):
    block((x,g+1,z),'rose_bush[half=lower]');block((x,g+2,z),'rose_bush[half=upper]');plants.append({'kind':'rose_bush','root':[x,g,z],'height':2})
   elif (x+z)%2==0:
    k=rng.choice(FLOWERS);block((x,g+1,z),k);plants.append({'kind':k,'root':[x,g,z]})
 # Mushrooms on real podzol substrate in shaded wooded micro-sites,
 # reserved after trees and the complete grade/structure layout.
 for t in trees:
  if t['species'] not in ('oak','dark_oak','spruce') or rng.random()>.45:continue
  x,y,z=t['root'];roots={tuple(q) for q in t['root_positions']}
  for xx,zz in [(x+2,z),(x-2,z+1),(x,z+2)]:
   if (xx,zz) not in safe or (xx,zz) in planted:continue
   g=G[xx,zz]
   if (xx,g,zz) in roots or (xx,g+1,zz) in blocks:continue
   W.point(xx,g,zz,'podzol[snowy=false]');kind=rng.choice(('brown_mushroom','red_mushroom'))
   block((xx,g+1,zz),kind);planted.add((xx,zz));plants.append({'kind':kind,'substrate':'minecraft:podzol','root':[xx,g,zz]})
 return {'trees':trees,'plants':plants,'garden_plans':garden_sites,'placed_blocks':len(blocks),'roots':len(trees)+len(plants)}
