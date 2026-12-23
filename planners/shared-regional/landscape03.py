"""Rooted, connected trees and clustered planting; exact per-column elevations."""
import collections,random,math
from citygen import span,adj,cells,rect
FLOWERS=('poppy','dandelion','azure_bluet','oxeye_daisy','cornflower','allium')
def add_landscape(d,l,G,W,seed):
 rng=random.Random(seed^0x4f3a)
 roads=set().union(*(l[k] for k in ('major','major_edge','minor','minor_edge')))
 farms={p['name']:cells(p['cells']) for p in d['plots'] if 'cells' in p}
 field=set().union(*farms.values())
 obstacles=l['buildings']|l['wall']|l['tower_foundations']|l['plaza']|l['water']|roads|field
 safe=set(l['grass'])-obstacles
 # Clear footpaths and provide a small collar at all building/path edges.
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
  logs={(x,g+i,z):'y' for i in range(1,h+1)}
  stems=[]
  if species not in ('spruce','birch'):
   dirs=[(1,0),(0,1),(-1,0),(0,-1)];rng.shuffle(dirs)
   for dx,dz in dirs[:rng.randint(2,3)]:
    y=g+h-rng.randint(1,3);length=rng.randint(1,2)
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
  used.update(envelope);trees.append({'species':species,'root':[x,g,z],'trunk_base':[x,g+1,z],'height':h,'log_positions':[list(q) for q in sorted(logs)],'leaf_positions':[list(q) for q in sorted(foliage)],'crown_radius':radius})
  return True
 # Purposeful orchard with straight cultivated spacing, no random clipping into crops.
 if orchard:
  allowed=cells(orchard['cells'])-cells(orchard['fence_mask'])-cells(orchard['gate_or_door'])-span(tuple(orchard['shelter_center']),5)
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
  if len(trees)>=390:break
  species=rng.choices(['oak','birch','spruce','cherry','dark_oak'],[4,3,2,1,2])[0]
  tree(x,z,species,rng.randint(5,10),rng.choice((2,2,3)),safe)
 # Cluster blooms and low shrubs around lawns, with definite living roots.
 # Exclude tree trunks/branches, crops, gates, all building/road clearances.
 rng=random.Random(seed^0x83b127)
 plant_safe=safe-used
 plant_safe={p for p in plant_safe if all(q in safe for q in adj(p))}
 patches=rng.sample(sorted(plant_safe),min(260,len(plant_safe)))
 planted=set()
 for cx,cz in patches:
  flower=rng.choice(FLOWERS)
  for _ in range(rng.randint(3,10)):
   x,z=cx+rng.randint(-3,3),cz+rng.randint(-3,3)
   if (x,z) not in plant_safe or (x,z) in planted:continue
   g=G[x,z];b=flower if rng.random()<.78 else 'short_grass'
   block((x,g+1,z),b);planted.add((x,z));plants.append({'kind':b,'root':[x,g,z]})
 for cx,cz in rng.sample(sorted(plant_safe),min(160,len(plant_safe))):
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
 return {'trees':trees,'plants':plants,'placed_blocks':len(blocks),'roots':len(trees)+len(plants)}
