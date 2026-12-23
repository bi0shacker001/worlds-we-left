"""Pristine exact seed donor vegetation footprint catalog.
Conservative connected clusters, not reconstructed Minecraft registry placement identities.
Unknown roots/shared foliage/typed bee nests are explicitly incomplete; no live writes.
"""
import pathlib,json,sys,collections,functools,itertools,hashlib,os,argparse
sys.dont_write_bytecode=True
if not os.environ.get('WWL_FOUNDATION_TOOLS'):raise RuntimeError('Set WWL_FOUNDATION_TOOLS to external foundation parser source path')
sys.path.insert(0,os.environ['WWL_FOUNDATION_TOOLS'])
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[2]/'tools'/'donor'))
import foundation as f
from donor_profile import parse_state
from feature_plan import Footprint,Cell
P=tuple[int,int,int]
D6=((1,0,0),(-1,0,0),(0,1,0),(0,-1,0),(0,0,1),(0,0,-1))
D26=tuple(v for v in itertools.product((-1,0,1),repeat=3) if v!=(0,0,0))
def around(p,dirs=D6):return ((p[0]+a,p[1]+b,p[2]+c) for a,b,c in dirs)
def comps(nodes,dirs=D26):
 rest=set(nodes)
 while rest:
  p=rest.pop();q=[p];group={p}
  while q:
   for n in around(q.pop(),dirs):
    if n in rest:rest.remove(n);group.add(n);q.append(n)
  yield group
def type_of(n):
 if n.endswith('_log') or n.endswith('_wood') or n in {'mangrove_roots','muddy_mangrove_roots'}:return 'log'
 if n.endswith('_leaves'):return 'leaf'
 if n=='mushroom_stem':return 'stem'
 if n in {'red_mushroom_block','brown_mushroom_block'}:return 'cap'
 if n=='bee_nest':return 'typed'
 if n in {'poppy','dandelion','blue_orchid','allium','azure_bluet','red_tulip','orange_tulip','white_tulip','pink_tulip','oxeye_daisy','cornflower','lily_of_the_valley','short_grass','tall_grass','fern','large_fern','dead_bush','sweet_berry_bush','sunflower','lilac','rose_bush','peony','brown_mushroom','red_mushroom','cactus','sugar_cane','bamboo','bamboo_sapling','vine','lily_pad','pink_petals'}:return 'plant'
 return None
parser=argparse.ArgumentParser();parser.add_argument('--profile',type=pathlib.Path,required=True);parser.add_argument('--world',type=pathlib.Path,required=True);parser.add_argument('--out',type=pathlib.Path,required=True);args=parser.parse_args()
profile_raw=args.profile.read_bytes();profile=json.loads(profile_raw);digest=hashlib.sha256(profile_raw).hexdigest();world=args.world;regions={};ground={};source={}
for k,v in profile['chunks'].items():
 cx,cz=map(int,k.split(','));source[cx,cz]=v['chunk_nbt_sha256']
 for x,z,g,*_ in v['columns']:ground[cx*16+x,cz*16+z]=g
features={k:{} for k in ['log','leaf','cap','stem','typed','plant']}
for idx,(cx,cz) in enumerate(sorted(source)):
 rk=f.region_key(cx,cz)
 if rk not in regions:regions[rk]=f.Region((world/'region'/f'r.{rk[0]}.{rk[1]}.mca').read_bytes())
 raw=regions[rk].chunk(cx,cz)
 if hashlib.sha256(raw).hexdigest()!=source[cx,cz]:raise ValueError('pristine donor chunk digest mismatch')
 _,doc=f.decode(raw)
 for s in f.val(doc,b'sections',9)[1]:
  if b'block_states' not in s:continue
  p,seq=f.ids(f.val(s,b'block_states',10));pal=[parse_state(a) for a in p];ids={i:type_of(v[0]) for i,v in enumerate(pal) if type_of(v[0])}
  if not ids:continue
  sy=f.ybyte(s)
  for i,v in enumerate(seq):
   if v in ids:
    pt=(cx*16+i%16,sy*16+i//256,cz*16+i//16%16)
    if (pt[0],pt[2]) in ground:features[ids[v]][pt]=pal[v]
 if idx%256==0:print('donor chunks scanned',idx,flush=True)
print('native states', {k:len(v) for k,v in features.items()},flush=True)
# Log components; assign leaf support using actual native distance property and face adjacency.
# New-generation native template reconstruction: each six-face leaf path is assigned
# to exactly one nearest connected log component, stable tie order from geometry.
# We do not claim original Minecraft feature identities for interlocking crowns.
logs=sorted(comps(features['log']),key=lambda g:min(g));owner={p:i for i,g in enumerate(logs) for p in g}
leaf_distance={};leaf_owner={};queue=collections.deque()
for i,g in enumerate(logs):
 for p in sorted(g):
  for q in around(p):
   if q in features['leaf'] and q not in leaf_distance:
    leaf_distance[q]=1;leaf_owner[q]=i;queue.append(q)
while queue:
 p=queue.popleft();d=leaf_distance[p]
 if d>=6:continue
 for q in around(p):
  if q in features['leaf'] and q not in leaf_distance:
   leaf_distance[q]=d+1;leaf_owner[q]=leaf_owner[p];queue.append(q)
groups={i:set(g) for i,g in enumerate(logs)}
unknown_leaves=set()
for p in features['leaf']:
 if p not in leaf_owner:unknown_leaves.add(p)
 else:groups[leaf_owner[p]].add(p)
# Associate exact native bee nest blocks with one adjacent log component; typed payload
# remains a separate future native writer concern. No unowned source feature is claimed.
typed_owner={}
for p in features['typed']:
 candidates=sorted({owner[q] for q in around(p,D26) if q in owner})
 if candidates:typed_owner[p]=candidates[0];groups[candidates[0]].add(p)
all_tree={**features['log'],**features['leaf'],**features['typed']};all_mush={**features['cap'],**features['stem']}
xmin,xmax,zmin,zmax=profile['profile_bounds']
out=[];classification=collections.Counter()
def emit(kind,group,states,rootkind,extra_incomplete=False):
 if not group:return
 roots=[]
 for x,y,z in group:
  p=x,y,z
  if p in rootkind and ground.get((x,z))==y-1:roots.append((x,y-1,z))
 complete=bool(roots) and not extra_incomplete and all(xmin+8<=x<=xmax-8 and zmin+8<=z<=zmax-8 for x,y,z in group)
 if kind=='tree':
  # A typed bee nest belongs to an uncertain native feature. Do not authorize removal
  # or relocation without a real typed placement adapter.
  if any(p in features['typed'] for p in group):extra_incomplete=True
 if kind=='plant':
  if any(states[p][0] in {'vine','lily_pad'} for p in group):complete=False
 states_list=[[x,y,z,states[x,y,z][1]] for x,y,z in sorted(group)]
 prov=hashlib.sha256(json.dumps([digest,kind,states_list,sorted(roots)],separators=(',',':')).encode()).hexdigest()
 out.append({'id':kind+':'+prov[:24],'registry_id':'wwl:inferred_native_'+kind+'_cluster','provenance_sha256':prov,'complete':complete,'coverage_complete':all(xmin+8<=x<=xmax-8 and zmin+8<=z<=zmax-8 for x,y,z in group),'requires_typed_adapter':any(p in features['typed'] for p in group),'supports':sorted(set(roots)),'cells':states_list})
 classification[(kind,complete)]+=1
for g in groups.values():emit('tree',g,all_tree,features['log'])
for g in comps(unknown_leaves):emit('tree_unknown',g,all_tree,{},True)
for g in comps(all_mush):emit('mushroom',g,all_mush,features['stem'])
# Single-column complete plant footprint, including paired tall plants and cane/cactus stacks.
for n,pts in itertools.groupby(sorted(features['plant'],key=lambda p:(p[0],p[2],features['plant'][p][0],p[1])),key=lambda p:(p[0],p[2],features['plant'][p][0])):
 group=[];prev=None
 for p in pts:
  if prev is not None and p[1]!=prev+1:emit('plant',set(group),features['plant'],features['plant']);group=[]
  group.append(p);prev=p[1]
 if group:emit('plant',set(group),features['plant'],features['plant'])
for p in features['typed']:
 if p not in typed_owner:emit('typed_unknown',{p},features['typed'],{},True)
out.sort(key=lambda f:f['id'])
doc={'schema_version':1,'world_seed':profile['world_seed'],'native_donor_profile_sha256':digest,'coverage_bounds':profile['profile_bounds'],'provenance':'structure-disabled exact native donor; inferred deterministic nearest-log supported template footprints, not original registry placement identity; incomplete typed/unresolved footprints require native adapter','features':out,'counts':{str(k):v for k,v in classification.items()}}
raw=(json.dumps(doc,separators=(',',':'),sort_keys=True)+'\n').encode();p=args.out;p.write_bytes(raw);print('features',len(out),'counts',doc['counts'],'sha',hashlib.sha256(raw).hexdigest())
