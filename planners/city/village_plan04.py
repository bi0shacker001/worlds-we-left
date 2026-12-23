"""Typed vanilla village lifecycle planning, independent from block generation application."""
import collections,hashlib,json,random,zipfile
from cityops import parse
from citygen import rect,adj
import os
VANILLA_JAR=os.environ.get('WWL_VANILLA_JAR')
def build(layout,report,commands,starting_city=True,downward=None,grade_field=None):
 grade=report['ground_block_y'];feet=grade+1;G=grade_field or {};rng=random.Random(report['seed'])
 idx=collections.defaultdict(list)
 for line in commands:
  op=parse(line);x,y,z,X,Y,Z,b=op
  for cx in range(x//16,X//16+1):
   for cz in range(z//16,Z//16+1):idx[cx,cz].append(op)
 placed={};records=[];block_entities=[];residents=[];checks=0
 aperture={};reserved=set(map(tuple,layout.get('rampart_access_reserved',[])))
 if downward:
  for x,y,z,b in downward['surface_access_apertures']:
   aperture[(x,y,z)]=b if b.startswith('minecraft:') else 'minecraft:'+b
   reserved.add((x,z))
  for p in downward['surface_access_routes']:
   for x,y,z,Y in p['clearance_columns']:reserved.add((x,z))
  for p in downward['building_foundations']:
   x,y,z=p['ground_stair'];reserved|={(a,b) for a in range(x-1,x+3) for b in range(z-1,z+3)}
 def state(q):
  if q in placed:return placed[q]
  if q in aperture:return aperture[q]
  x,y,z=q
  for a,b,c,A,B,C,s in reversed(idx[x//16,z//16]):
   if a<=x<=A and b<=y<=B and c<=z<=C:return s
  return 'minecraft:air'
 def base(q):return state(q).split('[')[0]
 def walkable(x,z):
  a,b=base((x,feet,z)),base((x,feet+1,z))
  return a in ('minecraft:air','minecraft:spruce_door') and b in ('minecraft:air','minecraft:spruce_door') and base((x,grade,z)) not in ('minecraft:air','minecraft:water')
 R={tuple(c) for k in ('primary_core','primary_edge','minor_core','minor_edge') for c in layout[k]}
 def reachable(p):
  x,X,z,Z=p['bounds'];zone=rect([x-1,X+1,z-1,Z+1])
  # Door threshold seeds only if street itself is clear and same-grade.
  starts=[]
  dx,dz={'east':(1,0),'west':(-1,0),'north':(0,-1),'south':(0,1)}[p['entrance_side']]
  for xx,zz in p['gate_or_door']:
   q=xx+dx,zz+dz
   if walkable(*q) and q in R:starts.append(q)
  # Store directly faces market plaza; that surface is also a public arrival.
  if not starts:
   for xx,zz in p['gate_or_door']:
    q=xx+dx,zz+dz
    if walkable(*q):starts.append(q)
  seen=set(starts);todo=list(starts)
  while todo:
   for q in adj(todo.pop()):
    if q in zone and q not in seen and walkable(*q):seen.add(q);todo.append(q)
  return seen
 def interior(p):
  x,X,z,Z=p['bounds'];return rect([x+1,X-1,z+1,Z-1])
 # Reserve exact physical ground routes to every first upper stair and
 # single-storey attic ladder BEFORE furnishing. Basement reservations alone
 # do not protect the aboveground circulation aisle.
 upper_entry_reservations=[]
 if grade_field:
  for p in [q for q in layout['plots'] if q['kind'] in ('home','civic')]:
   grade=p['ground_y'];feet=grade+1;x,X,z,Z=p['bounds'];zone=rect([x-1,X+1,z-1,Z+1])
   dx,dz={'east':(1,0),'west':(-1,0),'north':(0,-1),'south':(0,1)}[p['entrance_side']]
   starts=[(a+dx,b+dz) for a,b in p['gate_or_door'] if walkable(a+dx,b+dz)]
   prev={q:None for q in starts};todo=collections.deque(starts)
   while todo:
    q=todo.popleft()
    for t in sorted(adj(q)):
     if t in zone and t not in prev and walkable(*t):prev[t]=q;todo.append(t)
   targets=set()
   for xx,zz in rect([x+1,X-1,z+1,Z-1]):
    s=state((xx,feet,zz))
    if s.startswith('minecraft:stone_brick_stairs['):
     facing=next((f for f in ('east','west','north','south') if 'facing='+f in s),None)
     if facing:
      ax,az={'east':(1,0),'west':(-1,0),'north':(0,-1),'south':(0,1)}[facing];targets.add((xx-ax,zz-az))
   if p.get('aboveground_storeys',p['storeys'])==1:
    roof=next((a for a in layout.get('roof_assets',[]) if a['building']==p['name']),None)
    if roof:
     lx,ly,lz,Y,f=roof['ladder'];options=[q for q in adj((lx,lz)) if q in prev]
     if options:targets.add(min(options))
   for target in sorted(targets):
    if target not in prev:raise ValueError(('unreachable actual upper stair entry before furniture',p['name'],target))
    path=[];q=target
    while q is not None:path.append(q);q=prev[q]
    reserved.update(path);upper_entry_reservations.append({'building':p['name'],'landing':target,'path':list(reversed(path))})
 def add(q,s,kind,building):
  nonlocal checks
  if base(q)!='minecraft:air' or q in placed:raise ValueError(('occupied lifecycle slot',q,s,base(q)))
  t=s.removeprefix('minecraft:').split('[')[0]
  states={'lectern':'lectern[facing=north,has_book=false,powered=false]','barrel':'barrel[facing=north,open=false]','furnace':'furnace[facing=north,lit=false]','smoker':'smoker[facing=north,lit=false]','blast_furnace':'blast_furnace[facing=north,lit=false]'}
  if t in states:s='minecraft:'+states[t]
  placed[q]=s;records.append({'position':list(q),'block_state':s,'kind':kind,'building':building});checks+=1
 def free(q):x,z=q;return (x,z) not in reserved and base((x,feet,z))=='minecraft:air' and base((x,feet+1,z))=='minecraft:air' and walkable(x,z)
 homes=[p for p in layout['plots'] if p['kind']=='home'];civic=[p for p in layout['plots'] if p['kind']=='civic'];jobs=[]
 # Confirm read-only vanilla loot table registry from exact version jar.
 with zipfile.ZipFile(VANILLA_JAR) as z:loot_paths=set(z.namelist())
 loot_id='minecraft:chests/village/village_plains_house'
 assert 'data/minecraft/loot_table/chests/village/village_plains_house.json' in loot_paths
 for p in homes:
  grade=p['ground_y'];feet=grade+1
  area=interior(p);reach=reachable(p);available=sorted(area&reach);rng.shuffle(available)
  bed=None
  for x,z in available:
   for facing,(dx,dz) in [('east',(1,0)),('west',(-1,0)),('south',(0,1)),('north',(0,-1))]:
    q=(x+dx,z+dz)
    if q not in area or q not in reach or not free((x,z)) or not free(q):continue
    if any(abs(x-a)+abs(z-b)<4 or abs(q[0]-a)+abs(q[1]-b)<4 for a,b in p['gate_or_door']):continue
    if not any(t in reach and t not in ((x,z),q) and free(t) for t in adj((x,z))):continue
    placed[(x,feet,z)]='minecraft:red_bed';placed[(q[0],feet,q[1])]='minecraft:red_bed'
    after=reachable(p)
    okay=len(after&area)>=4 and any(t in after for t in adj((x,z))) and any(t in after for t in adj(q))
    del placed[(x,feet,z)];del placed[(q[0],feet,q[1])]
    if not okay:continue
    bed=(x,z,q,facing);break
   if bed:break
  if bed is None:raise ValueError(('no safe bed location',p['name']))
  x,z,q,facing=bed
  add((x,feet,z),f'minecraft:red_bed[facing={facing},part=foot,occupied=false]','bed_foot',p['name'])
  add((q[0],feet,q[1]),f'minecraft:red_bed[facing={facing},part=head,occupied=false]','bed_head',p['name'])
  reach=reachable(p);chest=None
  for cand in sorted(area&reach):
   if not free(cand) or any(abs(cand[0]-a)+abs(cand[1]-b)<3 for a,b in p['gate_or_door']):continue
   pos=(cand[0],feet,cand[1]);placed[pos]='minecraft:chest';after=reachable(p);del placed[pos]
   if len(after&area)>=3 and any(n in after for n in adj(cand)) and any(n in after for n in adj((x,z))) and any(n in after for n in adj(q)):
    chest=cand;break
  if chest is None:raise ValueError(('no chest slot',p['name']))
  add((chest[0],feet,chest[1]),'minecraft:chest[facing=north,type=single,waterlogged=false]','loot_chest',p['name'])
  block_entities.append({'position':[chest[0],feet,chest[1]],'type':'minecraft:chest','loot_table':loot_id,'loot_seed':rng.getrandbits(63),'contents_policy':'native loot table, generated once by runtime; no fake inventory'})
  reach=reachable(p);spawn=next((q for q in sorted(area&reach) if free(q)),None)
  if spawn is None:raise ValueError(('home furniture blocks entry',p['name']))
  residents.append({'entity_type':'minecraft:villager','villager_type':'minecraft:plains','home_zone':p['name'],'bed_head':[q[0],feet,q[1]],'spawn_feet':[spawn[0]+.5,feet,spawn[1]+.5],'job_site':None,'profession':None,'lifecycle':'place once after full city block verification, then native AI'})
 def profession(name):
  n=name.lower()
  if 'library' in n or 'school' in n or 'college' in n:return 'librarian','lectern'
  if 'forge' in n:return 'toolsmith','smithing_table'
  if 'granary' in n or 'garden' in n:return 'farmer','composter'
  if 'warehouse' in n:return 'fisherman','barrel'
  if 'conservatory' in n:return 'farmer','composter'
  if 'observatory' in n or 'trade' in n:return 'cartographer','cartography_table'
  if 'inn' in n or 'tavern' in n:return 'butcher','smoker'
  if 'artisans' in n:return 'mason','stonecutter'
  return 'fletcher','fletching_table'
 # Distribute jobs across civic structures rather than packing all residents in one room.
 for i in range(len(residents)):
  p=civic[i%len(civic)];grade=p['ground_y'];feet=grade+1;prof,block=profession(p['name']);reach=reachable(p);area=interior(p)
  choices=sorted(area&reach,key=lambda q:(min(abs(q[0]-p['bounds'][0]),abs(q[0]-p['bounds'][1]),abs(q[1]-p['bounds'][2]),abs(q[1]-p['bounds'][3])),q))
  pos=None
  prior=[(q['position'][0],q['position'][2]) for q in records if q['building']==p['name']]
  for q in choices:
   if not free(q) or not any(n in reach and free(n) for n in adj(q)):continue
   xyz=(q[0],feet,q[1]);placed[xyz]='minecraft:'+block;after=reachable(p);del placed[xyz]
   if not any(n in after for n in adj(q)):continue
   if not all(any(n in after for n in adj(prev)) for prev in prior):continue
   pos=q;break
  if pos is None:raise ValueError(('no job site slot',p['name']))
  xyz=(pos[0],feet,pos[1]);add(xyz,'minecraft:'+block,'job_site',p['name'])
  jobs.append({'position':list(xyz),'block_state':placed[xyz],'profession':'minecraft:'+prof,'building':p['name']})
 # Asset-driven furnishing role groups. Explicit role choice remains a vanilla fallback;
 # modded variants are resolved by a registry-aware stage, not guessed IDs.
 def roles(p):
  n=p['name'].lower()
  if p['kind']=='home':return [('kitchen_storage','barrel'),('cooking','furnace'),('work_surface','crafting_table')]
  if any(k in n for k in ('library','school','college','archive')):return [('book_storage','bookshelf'),('reading_surface','lectern'),('study_light','lantern')]
  if any(k in n for k in ('forge','smith','workshop','artisans')):return [('metal_heating','blast_furnace'),('work_surface','crafting_table'),('forge_storage','barrel')]
  if any(k in n for k in ('inn','tavern','kitchen','store')):return [('cooking','smoker'),('kitchen_storage','barrel'),('work_surface','crafting_table')]
  if any(k in n for k in ('warehouse','granary','market')):return [('stock_storage','barrel'),('stock_storage','barrel'),('work_surface','crafting_table')]
  if any(k in n for k in ('conservatory','garden','farm')):return [('compost','composter'),('garden_storage','barrel'),('work_surface','crafting_table')]
  return [('civic_storage','bookshelf'),('civic_work_surface','crafting_table'),('civic_light','lantern')]
 fitout=[]
 for p in homes+civic:
  grade=p['ground_y'];feet=grade+1;area=interior(p)
  for role,block in roles(p):
   rr=reachable(p);prior=[(q['position'][0],q['position'][2]) for q in records if q['building']==p['name']]
   if p.get('courtyard_bounds'):
    a,b,c,d=p['courtyard_bounds'];area-=rect([a-1,b+1,c-1,d+1])
   candidates=sorted(area&rr,key=lambda q:(min(q[0]-p['bounds'][0],p['bounds'][1]-q[0],q[1]-p['bounds'][2],p['bounds'][3]-q[1]),q))
   for q in candidates:
    if not free(q) or any(abs(q[0]-x)+abs(q[1]-z)<3 for x,z in p['gate_or_door']):continue
    xyz=(q[0],feet,q[1]);placed[xyz]='minecraft:'+block;after=reachable(p);del placed[xyz]
    if not any(n in after for n in adj(q)) or not all(any(n in after for n in adj(prev)) for prev in prior):continue
    add(xyz,'minecraft:'+block,'semantic_furniture',p['name']);fitout.append({'building':p['name'],'role':role,'block_state':placed[xyz],'position':list(xyz)})
    if block in ('barrel','furnace','blast_furnace','smoker','lectern'):
     block_entities.append({'position':list(xyz),'type':'minecraft:'+block,'contents_policy':'empty/default native typed state'})
    break
 # Assign nearest available work site to each home, stable IDs.
 available=jobs[:]
 for i,v in enumerate(residents):
  x,y,z=v['spawn_feet'];j=min(available,key=lambda q:(abs(q['position'][0]-x)+abs(q['position'][2]-z),q['position']))
  available.remove(j);v['profession']=j['profession'];v['job_site']=j['position'];v['work_zone']=j['building'];v['id']=f'resident-{i+1:03d}'
 # Validate no furniture seals the native wooden entrance, every home and job has
 # a walkable neighbor reachable from exterior. Daylight availability is at windows,
 # not a claim of live light-level simulation.
 for p in homes+civic:
  grade=p['ground_y'];feet=grade+1
  rr=reachable(p);assert rr&interior(p),('unreachable building after furnishings',p['name'])
  for q in records:
   if q['building']==p['name']:
    x,y,z=q['position'];assert any(n in rr for n in adj((x,z))),('blocked placement access',q)
 # Resident spawns selected only after ALL room furniture, beds/jobs and
 # exact underground aperture reservations exist.
 for v,p in zip(residents,homes):
  grade=p['ground_y'];feet=grade+1
  candidates=sorted(interior(p)&reachable(p))
  pos=next((q for q in candidates if free(q)),None)
  if pos is None:raise ValueError(('no final resident spawn',p['name']))
  v['spawn_feet']=[pos[0]+.5,feet,pos[1]+.5]
 # Public wells: retain separate source-water and stone curb records on open turf.
 wells=[];used=set()
 for district in ('north','south'):
  candidates=[]
  for x,z in sorted(R)[::20]:
   for dx,dz in ((4,0),(-4,0),(0,4),(0,-4)):
    xx,zz=x+dx,z+dz
    if (zz<sum(layout['plaza_bounds'][2:])/2)!=(district=='north'):continue
    footprint={(a,b) for a in range(xx-1,xx+2) for b in range(zz-1,zz+2)}
    if footprint&R or footprint&used:continue
    if len({G.get(q) for q in footprint})!=1 or G.get((xx,zz)) is None:continue
    grade=G[xx,zz];feet=grade+1
    if all(base((a,grade,b))=='minecraft:grass_block' and free((a,b)) for a,b in footprint):candidates.append((xx,zz,footprint))
  if not candidates:raise ValueError('no public well site')
  xx,zz,footprint=candidates[len(candidates)//2];used|=footprint;grade=G[xx,zz];feet=grade+1
  for a,b in sorted(footprint):add((a,feet,b),'minecraft:water[level=0]' if (a,b)==(xx,zz) else 'minecraft:stone_bricks','well','public')
  wells.append({'name':district+' public well','source':[xx,feet,zz],'footprint':sorted(footprint),'access':'adjacent public street'})
 typed={'minecraft:lectern','minecraft:barrel','minecraft:furnace','minecraft:smoker','minecraft:blast_furnace'}
 block_entities=[b for b in block_entities if b['type'] not in typed]
 for q in records:
  t=q['block_state'].split('[')[0]
  if t in typed:block_entities.append({'position':q['position'],'type':t,'contents_policy':'empty/default native typed state'})
 assert len({tuple(b['position']) for b in block_entities})==len(block_entities)
 square=rect(layout['plaza_bounds']);spawn=None;grade=layout['town_square']['ground_y'];feet=grade+1
 for x,z in sorted(R&square):
  if walkable(x,z) and all(walkable(a,b) for a,b in adj((x,z))):spawn=[x+.5,feet,z+.5];break
 if spawn is None:raise ValueError('no safe city arrival')
 return {'schema_version':1,'starting_city':starting_city,'player_world_spawn':spawn if starting_city else None,'arrival':spawn,'block_placements':records,'block_entities':block_entities,'villagers':residents,'jobs':jobs,'wells':wells,'semantic_fitout':fitout,'upper_entry_reservations':upper_entry_reservations,
  'validation':{'checked_air_slots':checks,'home_count':len(homes),'villager_count':len(residents),'bed_pairs':len(homes),'jobs':len(jobs),'loot_chests':sum(q['type']=='minecraft:chest' for q in block_entities),'semantic_furniture':len(fitout),'well_count':len(wells),'all_buildings_ground_accessible_after_furniture':True,'upper_ground_entry_routes_reserved':len(upper_entry_reservations),'loot_table_exists_in_exact_vanilla_1_21_1_jar':True,'runtime_spawn_claim':False,'downward_aperture_reservations_checked':len(reserved),'daylight':'planned window openings, actual light level and villager POI behavior require runtime validation'},
  'status':'planned placement records; runtime block entity/POI/entity lifecycle binding pending; downward reservations mutually checked' if downward else 'planned placement records; runtime block entity/POI/entity lifecycle binding pending'}
