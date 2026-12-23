"""Loader-neutral deterministic world/city logical planner.

No server or region writes. A loader supplies authoritative settings, native
analytical height sampler or verified native-profile sample, and existing
boundary/registry evidence. Chunk arrival is not an input to city planning.
"""
import argparse,collections,fcntl,hashlib,json,math,os,pathlib,shutil,tempfile
from dataclasses import dataclass
from seed_contract import VERSION,derive_seed
from cityops import split,BLOCK
from plan_city import make_plan
from organic_city import make_plan as organic_plan
from graded_city import plan as graded_plan
from iteration03_export import compile03,audit03
from worldgen import canonical,sha
ROOT=pathlib.Path(__file__).parent
class ContextDrift(ValueError):pass
class CapacityError(RuntimeError):pass
class RegistryMismatch(ValueError):pass
@dataclass(frozen=True)
class City:
 city_id:str
 bounds:tuple
 seed:int
 starting:bool
 def overlaps(self,b):
  x,X,z,Z=self.bounds;a,A,c,C=b
  return x<=A and X>=a and z<=C and Z>=c
 def contains_chunk(self,cx,cz):
  return self.overlaps((cx*16,cx*16+15,cz*16,cz*16+15))
def validate_settings(s):
 if s.get('schema_version')!=1:raise ValueError('unsupported server settings schema')
 if type(s.get('world_seed'))!=int or not -(1<<63)<=s['world_seed']<(1<<63):raise ValueError('world seed is not signed Java long')
 if s.get('minecraft_version')!='1.21.1' or s.get('dimension')!='minecraft:overworld':raise ValueError('unqualified version/dimension')
 c=s['city'];size=c['size_blocks'];spacing=c['region_spacing_blocks']
 if type(size)!=int or not 240<=size<=512:raise ValueError('city size must be 240..512')
 if spacing<size*3:raise ValueError('city region spacing too small for invariant nonoverlap')
 if c['biome'] not in json.loads((ROOT/'vanilla-overworld-biomes-1.21.1.json').read_text()):raise ValueError('invalid Overworld biome')
 if c.get('style') not in ('organic-landmark','organic-districts'):raise ValueError('unknown city style')
 if c.get('style')=='organic-landmark' and size<480:raise ValueError('historic landmark graph requires ≥480 blocks; use organic-districts for smaller cities')
 if c.get('regular_city_probability',0)<0 or c.get('regular_city_probability',0)>1:raise ValueError('invalid city probability')
 if c.get('modded_materials',False):raise ValueError('modded architecture placement adapter not qualified in this prototype')
 return s
def box(center,size):
 x,z=center;return (x-size//2,x-size//2+size-1,z-size//2,z-size//2+size-1)
def starting_city(s):
 c=s['city'];x,z=c.get('starting_anchor',s['spawn_anchor'])
 cityid='starting-city'
 return City(cityid,box((x,z),c['size_blocks']),derive_seed(s['world_seed'],s['dimension'],cityid,'layout',signed=True),True)
def region_city(s,rx,rz):
 c=s['city'];S=c['region_spacing_blocks'];cityid=f'region:{rx},{rz}'
 value=derive_seed(s['world_seed'],s['dimension'],cityid,'exists')
 # Integer comparison, no floating PRNG across loaders.
 if value>=int(c.get('regular_city_probability',0)*(1<<64)):return None
 jitter=max(0,(S-c['size_blocks']*2)//2);width=2*jitter+1
 x=rx*S+S//2+(derive_seed(s['world_seed'],s['dimension'],cityid,'center-x')%width)-jitter
 z=rz*S+S//2+(derive_seed(s['world_seed'],s['dimension'],cityid,'center-z')%width)-jitter
 city=City(cityid,box((x,z),c['size_blocks']),derive_seed(s['world_seed'],s['dimension'],cityid,'layout',signed=True),False)
 return None if city.overlaps(starting_city(s).bounds) else city
def locate_chunk(settings,cx,cz):
 """Pure borders from inputs, never from the first chunk to arrive."""
 s=validate_settings(settings);start=starting_city(s)
 if start.contains_chunk(cx,cz):return start
 S=s['city']['region_spacing_blocks'];rx=cx*16//S;rz=cz*16//S
 for a in range(rx-1,rx+2):
  for b in range(rz-1,rz+2):
   c=region_city(s,a,b)
   if c and c.contains_chunk(cx,cz):return c
 return None
class TerrainSampler:
 """Adapter contract: immutable native analytic samples, no chunk writes as a prerequisite."""
 source_kind='abstract';source_digest=None;world_seed=None
 def sample(self,x,z):raise NotImplementedError
class NativeProfileSampler(TerrainSampler):
 """Exact native survey fixture. A live adapter can supply analytical queries instead."""
 source_kind='frozen-native-profile'
 def __init__(self,path):
  b=pathlib.Path(path).read_bytes();d=json.loads(b);self.source_digest=sha(b);self.world_seed=d['world_seed'];self.profile_metadata={k:d[k] for k in ('generator_identity','native_worldgen_nbt_sha256','minecraft_version','coverage_scope') if k in d}
  self.columns={}
  for key,v in d['chunks'].items():
   cx,cz=map(int,key.split(','))
   for q in v['columns']:
    x,z,y,state,highest,water,*_=q;self.columns[cx*16+x,cz*16+z]=(y,state,water)
 def sample(self,x,z):
  if (x,z) not in self.columns:raise ValueError(('authoritative donor sample missing',x,z))
  return self.columns[x,z]
class SyntheticSampler(TerrainSampler):
 """Test-only analytic function, never claimed as real vanilla.
 A real loader implementation must produce stable native pre-write height queries.
 """
 source_kind='synthetic-test-only'
 def __init__(self,seed):self.world_seed=seed;self.source_digest=sha(canonical({'fixture':'synthetic-v1','seed':seed}))
 def sample(self,x,z):
  coarse=derive_seed(self.world_seed,'minecraft:overworld',f'{x//64},{z//64}','synthetic-height')%5
  return 66+int(coarse),'minecraft:grass_block',None
def sample_city(city,sampler,step=16):
 x,X,z,Z=city.bounds
 coords={(a,c) for a in range(x,X+1,step) for c in range(z,Z+1,step)}
 coords|={(x,z),(x,Z),(X,z),(X,Z),((x+X)//2,(z+Z)//2)}
 records=[]
 for a,c in sorted(coords):
  y,material,water=sampler.sample(a,c)
  if not -64<=y<=319:raise ValueError('native sample outside dimension build range')
  records.append([a,c,y,material,water])
 return records
def context_check(s,city,context,registry,sampler):
 if context.get('schema_version')!=1 or context.get('world_seed')!=s['world_seed'] or context.get('dimension')!=s['dimension']:raise ValueError('authoritative context identity mismatch')
 if not context.get('world_uuid') or not context.get('generator_identity') or not context.get('worldgen_settings_sha256'):raise ValueError('missing authoritative native identity')
 if sampler.world_seed!=s['world_seed']:raise ValueError('sampler world seed mismatch')
 if context.get('terrain_source_sha256')!=sampler.source_digest:raise ValueError('native terrain source digest mismatch')
 if sampler.source_kind=='synthetic-test-only' and context.get('scope')!='synthetic-test-only':raise ValueError('synthetic terrain cannot qualify native generation')
 if registry.get('minecraft_version')!=s['minecraft_version']:raise ValueError('registry version mismatch')
 if s['city']['biome'] not in registry['biome_ids']:raise RegistryMismatch('selected biome missing from actual registry')
 for protected in context.get('protected_bounds',[]):
  if city.overlaps(protected):raise ValueError('city intersects authoritative protected region')
 scope=context.get('scope');x,X,z,Z=city.bounds
 if scope=='fresh-world':
  if context.get('pristine_proof') is not True:raise ValueError('fresh-world assertion not attested')
 elif scope=='existing-world':
  statuses=context.get('chunk_status',{})
  for cx in range(x//16,X//16+1):
   for cz in range(z//16,Z//16+1):
    if statuses.get(f'{cx},{cz}') not in ('absent','owned:'+city.city_id):raise ValueError(('candidate has existing/unknown chunk',cx,cz))
 elif scope!='synthetic-test-only':raise ValueError('unknown authoritative context scope')
 # Existing context proof is an immutable boundary authority snapshot, not
 # chunk arrival events from partially generated city. Loader must preserve it.
 if not context.get('boundary_authority_id'):raise ValueError('missing existing boundary authority provenance')
def input_record(settings,city,context,registry,sampler):
 context_check(settings,city,context,registry,sampler)
 samples=sample_city(city,sampler)
 authority=json.loads(json.dumps(context))
 if authority.get('scope')=='existing-world':
  x,X,z,Z=city.bounds;initial={}
  for cx in range(x//16,X//16+1):
   for cz in range(z//16,Z//16+1):
    key=f'{cx},{cz}';status=authority['chunk_status'][key]
    # Planner-owned writes are not new external boundary evidence.
    initial[key]='absent' if status=='owned:'+city.city_id else status
  authority['chunk_status']=initial
 descriptor={'schema_version':1,'planner_version':VERSION,'world_settings':settings,'city':{'city_id':city.city_id,'bounds':list(city.bounds),'seed':city.seed,'starting':city.starting},
 'context_sha256':sha(canonical(authority)),'registry_sha256':sha(canonical(registry)),'terrain_source':sampler.source_kind,'terrain_source_sha256':sampler.source_digest,'terrain_samples_sha256':sha(canonical(samples))}
 return descriptor,samples
def choose_layout(settings,city,feature_seeds):
 c=settings['city'];size=c['size_blocks'];last=None
 # Deterministic retries only for a geometrically infeasible first choice.
 # Attempt index derives solely from frozen input, not first requested chunk.
 for i in range(8):
  seed=derive_seed(city.seed,settings['dimension'],city.city_id,f'layout-attempt:{i}',signed=True)
  try:
   if c['style']=='organic-landmark':d=organic_plan(seed,city.bounds,72,'02e')
   else:
    radius=(size-10)//2;bands=6 if size>=440 else 4
    d=make_plan(seed,radius,True,c.get('density',.7),c.get('farm_fraction',.25),c.get('civic_fraction',.25),c.get('major_width',4),c.get('minor_width',4),72,c.get('name','Firstlight') if city.starting else city.city_id,bands,c.get('target_parcels'),city.bounds,False)
   d['city_id']=city.city_id
   return d,i
  except (ValueError,AssertionError) as e:last=e
 raise ValueError(f'no feasible deterministic city layout after 8 attempts: {last}')
def plan_logical(settings,city,context,registry,sampler):
 """Compute the global logical plan in memory, with no mandatory disk persistence."""
 desc,samples=input_record(settings,city,context,registry,sampler);c=settings['city']
 seeds={f:derive_seed(settings['world_seed'],settings['dimension'],city.city_id,f,signed=False) for f in ('architecture','landscape','utilities','furnishing','villagers','harbor')}
 native_heights=sorted(v[2] for v in samples);grade=c.get('nominal_grade')
 if grade is None:grade=max(64,min(120,native_heights[len(native_heights)//2]))
 if type(grade)!=int or not 48<=grade<=150:raise ValueError('invalid nominal city grade')
 last=None
 # Layout solvability includes grading and actual structure access, not just
 # 2D masks. Retries derive from stable seed and never mutate world.
 for attempt in range(8):
  derived=City(city.city_id,city.bounds,derive_seed(city.seed,settings['dimension'],city.city_id,f'whole-plan:{attempt}',signed=True),city.starting)
  try:
   layout,inner_attempt=choose_layout(settings,derived,seeds)
   d,r,l,G,W,stairs,blocked=graded_plan(settings['world_seed'],donor=samples,layout=layout,feature_seeds=seeds,nominal_grade=grade)
   if blocked:raise ValueError('ambiguous path transitions')
   by=compile03(d,r,l,G,W,stairs)
   # Audit generic variant: exact operation mask and building pad coherence,
   # road connectedness and registry state resolution. Detailed 03 fixtures
   # exercise full runtime-specific quality tests separately.
   allowed=set(registry['block_ids']);missing=sorted({op[-1].split('[')[0] for op in W.ops}-allowed)
   if missing:raise RegistryMismatch(('selected states absent from actual registry',missing))
   if any(not BLOCK.fullmatch(op[-1]) for op in W.ops):raise ValueError('invalid canonical block state')
   outside=0
   for key,v in by.items():
    coverage={(x,z) for x0,z0,X,Z,h in v['grade_columns'] for x in range(x0,X+1) for z in range(z0,Z+1)}
    for x,y,z,X,Y,Z,b in v['operations']:
     outside+=sum((a,c) not in coverage for a in range(x,X+1) for c in range(z,Z+1))
   if outside:raise ValueError(('native ops outside prepared grade mask',outside))
   detailed=audit03(d,r,l,G,W,stairs,by)
   if detailed['mismatches'] or detailed['out_of_mask_ops']:raise ValueError(('complete block-level plan audit failed',detailed['mismatches'][:5]))
   break
  except RegistryMismatch:raise
  except (ValueError,AssertionError,KeyError) as e:last=e
 else:raise ValueError(f'global plan constraints failed: {last}')
 lb=canonical(d);chunk_bytes={f'{cx},{cz}':canonical(v) for (cx,cz),v in sorted(by.items())}
 chunk_digests={k:sha(b) for k,b in chunk_bytes.items()}
 resolved={'schema_version':2,'planner_version':VERSION,'city':desc['city'],'district_layout_sha256':sha(lb),'terrain_columns':[[x,z,h] for (x,z),h in sorted(G.items())],'volume_operations':[list(op) for op in W.ops],'stairs':stairs,'plot_count':len(d['plots']),'tree_count':r['tree_count'],'plant_count':r['plant_count'],'chunk_digests':chunk_digests,'quality_audit':detailed,'feature_seeds':seeds,'nominal_grade':grade,'selected_biome':c['biome'],'biome_policy':'all vertical quarts intersecting prepared city mask; outside native','harbor_status':'separate context-resolved engineered shore planning, not silently excavated','belowground_status':'separate typed global module; not generated by this surface reference','lifecycle_status':'typed village placement adapter pending; starting_spawn eligible only for starting city'}
 rb=canonical(resolved)
 manifest={'schema_version':2,'generator_version':VERSION,'world_seed':settings['world_seed'],'city_id':city.city_id,'city_bounds':list(city.bounds),'city_grade_y':grade,'city_layout_sha256':sha(lb),'resolved_plan_sha256':sha(rb),'inputs_sha256':sha(canonical(desc)),'inputs':desc,'feature_seeds':seeds,'layout_attempt':attempt,'inner_attempt':inner_attempt,'rules':{'city':{'biome':c['biome'],'generation_policy':'preview','elevation_policy':'shared-graded-field-v1','starting_city':city.starting},'base_generator':'native-same-seed','lifecycle':{'enabled':False}},'chunk_digests':chunk_digests,'quality_audit':detailed,'qualification':'synthetic reference' if sampler.source_kind=='synthetic-test-only' else 'native donor fixture planning; runtime adapter separate'}
 return {'manifest':manifest,'layout':lb,'resolved':rb,'chunks':chunk_bytes}
def chunk_slice(plan,cx,cz):
 key=f'{cx},{cz}'
 if key not in plan['chunks']:return {'status':'native-exterior','chunk':key}
 b=plan['chunks'][key];assert sha(b)==plan['manifest']['chunk_digests'][key]
 return {'status':'planned-city','chunk':key,'sha256':sha(b),'operations':json.loads(b)}
class PlanCache:
 """Optional bounded disk cache; no mandatory full-plan storage."""
 def __init__(self,root,max_entries=4,max_bytes=128*1024*1024):
  self.root=pathlib.Path(root);self.max_entries=max_entries;self.max_bytes=max_bytes;self.root.mkdir(parents=True,exist_ok=True)
  (self.root/'bindings').mkdir(exist_ok=True);(self.root/'entries').mkdir(exist_ok=True)
 def binding_key(self,context,city):return sha(canonical([context['world_uuid'],context['dimension'],city.city_id]))
 def get_or_plan(self,s,city,context,registry,sampler):
  descriptor,_=input_record(s,city,context,registry,sampler);fingerprint=sha(canonical(descriptor));key=self.binding_key(context,city)
  with (self.root/'.lock').open('a+') as lock:
   fcntl.flock(lock,fcntl.LOCK_EX)
   binding=self.root/'bindings'/key
   if binding.exists() and json.loads(binding.read_bytes())['fingerprint']!=fingerprint:raise ContextDrift('frozen world/city inputs changed; explicit migration required, no automatic rebuild')
   entry=self.root/'entries'/fingerprint
   if entry.exists():return self._read(entry,fingerprint)
   entries=list((self.root/'entries').iterdir());size=sum(p.stat().st_size for e in entries for p in e.rglob('*') if p.is_file())
   if len(entries)>=self.max_entries:raise CapacityError('plan cache entry limit reached; do not evict bound worlds')
   plan=plan_logical(s,city,context,registry,sampler)
   if plan['manifest']['inputs_sha256']!=fingerprint:raise ContextDrift('authoritative source changed during plan computation')
   mb=canonical(plan['manifest']);addition=len(mb)+len(plan['layout'])+len(plan['resolved'])+sum(map(len,plan['chunks'].values()))
   if size+addition>self.max_bytes:raise CapacityError('plan cache byte limit reached; do not evict bound worlds')
   temp=pathlib.Path(tempfile.mkdtemp(prefix='.pending-',dir=self.root))
   try:
    (temp/'chunks').mkdir()
    (temp/'manifest.json').write_bytes(mb);(temp/'manifest.sha256').write_text(sha(mb)+'\n')
    (temp/'city-layout.json').write_bytes(plan['layout']);(temp/'resolved-plan.json').write_bytes(plan['resolved'])
    for k,b in plan['chunks'].items():(temp/'chunks'/f'{k}.json').write_bytes(b)
    os.rename(temp,entry)
    bt=binding.with_suffix('.pending');bt.write_bytes(canonical({'fingerprint':fingerprint,'world_uuid':context['world_uuid'],'city_id':city.city_id}));os.replace(bt,binding)
   finally:
    if temp.exists():shutil.rmtree(temp)
   return plan
 def get_chunk(self,s,city,context,registry,sampler,cx,cz):
  descriptor,_=input_record(s,city,context,registry,sampler);fingerprint=sha(canonical(descriptor));key=self.binding_key(context,city)
  binding=self.root/'bindings'/key;entry=self.root/'entries'/fingerprint
  with (self.root/'.lock').open('a+') as lock:
   fcntl.flock(lock,fcntl.LOCK_EX)
   if binding.exists() and json.loads(binding.read_bytes())['fingerprint']!=fingerprint:raise ContextDrift('frozen world/city inputs changed')
   if entry.exists():
    mb=(entry/'manifest.json').read_bytes();m=json.loads(mb)
    if sha(mb)!=(entry/'manifest.sha256').read_text().strip() or m['inputs_sha256']!=fingerprint:raise ContextDrift('corrupt cached manifest')
    k=f'{cx},{cz}'
    if k not in m['chunk_digests']:return m,{'status':'native-exterior','chunk':k}
    b=(entry/'chunks'/f'{k}.json').read_bytes()
    if sha(b)!=m['chunk_digests'][k]:raise ContextDrift('corrupt requested chunk')
    return m,{'status':'planned-city','chunk':k,'sha256':sha(b),'operations':json.loads(b)}
  plan=self.get_or_plan(s,city,context,registry,sampler)
  return plan['manifest'],chunk_slice(plan,cx,cz)
 def _read(self,entry,fingerprint):
  mb=(entry/'manifest.json').read_bytes();m=json.loads(mb)
  if sha(mb)!=(entry/'manifest.sha256').read_text().strip() or m['inputs_sha256']!=fingerprint:raise ContextDrift('corrupted cached manifest')
  lb=(entry/'city-layout.json').read_bytes();rb=(entry/'resolved-plan.json').read_bytes()
  if sha(lb)!=m['city_layout_sha256'] or sha(rb)!=m['resolved_plan_sha256']:raise ContextDrift('corrupted cached global plan')
  chunks={}
  for k,digest in m['chunk_digests'].items():
   b=(entry/'chunks'/f'{k}.json').read_bytes()
   if sha(b)!=digest:raise ContextDrift('corrupted cached chunk slice')
   chunks[k]=b
  return {'manifest':m,'layout':lb,'resolved':rb,'chunks':chunks}
def main():
 p=argparse.ArgumentParser();p.add_argument('--settings',type=pathlib.Path,required=True);p.add_argument('--context',type=pathlib.Path,required=True);p.add_argument('--registry',type=pathlib.Path,required=True);p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--cx',type=int,required=True);p.add_argument('--cz',type=int,required=True);p.add_argument('--cache',type=pathlib.Path)
 a=p.parse_args();s=json.loads(a.settings.read_bytes());ctx=json.loads(a.context.read_bytes());reg=json.loads(a.registry.read_bytes());city=locate_chunk(s,a.cx,a.cz)
 if not city:print(json.dumps({'status':'native-exterior','chunk':[a.cx,a.cz]}));return
 sampler=NativeProfileSampler(a.profile)
 if a.cache:manifest,chunk=PlanCache(a.cache).get_chunk(s,city,ctx,reg,sampler,a.cx,a.cz)
 else:
  plan=plan_logical(s,city,ctx,reg,sampler);manifest,chunk=plan['manifest'],chunk_slice(plan,a.cx,a.cz)
 print(json.dumps({'manifest':manifest,'chunk':chunk},separators=(',',':')))
if __name__=='__main__':main()
