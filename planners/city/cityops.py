#!/usr/bin/env python3
"""WWL native city operation export; no commands are executed or server accessed."""
import argparse,collections,json,pathlib,os,re,shutil,tempfile
from citygen import generate,rows
from plan_city import make_plan
from worldgen import canonical,sha,VERSION,defaults,verify

BLOCK=re.compile(r'^minecraft:[a-z0-9_]+(?:\[[a-z0-9_]+=[a-z0-9_]+(?:,[a-z0-9_]+=[a-z0-9_]+)*\])?$')
def parse(cmd):
 p=cmd.split()
 if p[0]=='setblock':
  x,y,z=map(int,p[1:4]);X,Y,Z=x,y,z;b=p[4]
 elif p[0]=='fill':
  x,y,z,X,Y,Z=map(int,p[1:7]);b=p[7]
 else:raise ValueError('unsupported plan operation')
 if not BLOCK.fullmatch(b) or not (x<=X and y<=Y and z<=Z and -64<=y<=Y<=319):raise ValueError(cmd)
 return (x,y,z,X,Y,Z,b)
def clip(op,bounds):
 x,y,z,X,Y,Z,b=op;a,A,c,C=bounds
 x,X=max(x,a),min(X,A);z,Z=max(z,c),min(Z,C)
 return (x,y,z,X,Y,Z,b) if x<=X and z<=Z else None
def split(op):
 x,y,z,X,Y,Z,b=op
 for cx in range(x//16,X//16+1):
  for cz in range(z//16,Z//16+1):
   ax,az=cx*16,cz*16
   yield (cx,cz),[max(x,ax)-ax,y,max(z,az)-az,min(X,ax+15)-ax,Y,min(Z,az+15)-az,b]
def prepared_columns(grade):
 # Stored surface layer rows are inclusive [x1,x2,z]. Their union defines
 # all city columns prepared by the shared terrain policy.
 result=set()
 for layer in grade['layers'].values():
  for a,b,z in layer:result.update((x,z) for x in range(a,b+1))
 return result
def build_ops(manifest,layout_bytes,commands,grade_columns,bounds=None,fixture=False):
 bounds=list(bounds or manifest['city_bounds']);a,A,c,C=bounds
 grade=manifest['city_grade_y'];data=collections.defaultdict(lambda:{'grade_mask':[],'operations':[]})
 terrain={(x,z) for x,z in grade_columns if a<=x<=A and c<=z<=C}
 for x0,x1,z in rows(terrain):
  for (cx,cz),op in split((x0,grade,z,x1,grade,z,'minecraft:grass_block')):
   if fixture:
    # Small test fixture assumes same-seed flat donor already supported at grade.
    # Explicit air clearance is bounded to the maximum structure height in this fixture.
    continue
   data[cx,cz]['grade_mask'].append([op[0],op[2],op[3],op[5]])
 clipped=[q for cmd in commands if (q:=clip(parse(cmd),bounds))]
 if fixture:
  roof=max(q[4] for q in clipped)
  for x0,x1,z in rows(terrain):
   for k,op in split((x0,grade+1,z,x1,roof,z,'minecraft:air')):
    data[k]['operations'].append(op)
 for q in clipped:
  for k,op in split(q):data[k]['operations'].append(op)
 # Resolve fence connectivity explicitly from final planned same-height states.
 # Minecraft command neighbor updates normally set these; native generation won't.
 fence_points={}
 for (cx,cz),v in data.items():
  for q in v['operations']:
   x,y,z,X,Y,Z,b=q
   if b in ('minecraft:oak_fence','minecraft:spruce_fence'):
    for xx in range(x,X+1):
     for yy in range(y,Y+1):
      for zz in range(z,Z+1):fence_points[xx+cx*16,yy,zz+cz*16]=b
 def final(x,y,z):
  v=data.get((x//16,z//16));x%=16;z%=16
  if v:
   for ax,ay,az,bx,by,bz,b in reversed(v['operations']):
    if ax<=x<=bx and ay<=y<=by and az<=z<=bz:return b
  return 'minecraft:air'
 patches=[]
 for (x,y,z),b in sorted(fence_points.items()):
  if final(x,y,z)!=b:continue
  props=[]
  for direction,dx,dz in [('east',1,0),('north',0,-1),('south',0,1),('west',-1,0)]:
   other=final(x+dx,y,z+dz);base=other.split('[')[0]
   conn=base in ('minecraft:oak_fence','minecraft:spruce_fence')
   if base.endswith('_fence_gate'):
    conn=('facing=north' in other or 'facing=south' in other) if dx else ('facing=east' in other or 'facing=west' in other)
   props.append(direction+'='+str(conn).lower())
  patches.append((x,y,z,x,y,z,b+'['+','.join(props)+',waterlogged=false]'))
 for q in patches:
  for k,op in split(q):data[k]['operations'].append(op)
 result={'schema_version':1,'generator_version':VERSION,'world_seed':manifest['world_seed'],'city_layout_sha256':sha(layout_bytes),'ground_block_y':grade,
  'bounds':bounds,'chunks':{f'{x},{z}':v for (x,z),v in sorted(data.items())},
  'terrain_preparation':'explicit-fixture-clearance' if fixture else 'grade-mask-native-preparation-before-operations',
  'precedence':'native terrain -> grade_mask preparation -> ordered local ops (last writer wins) -> explicit fence connection states',
  'fixture':fixture}
 return result
def audit_chunk_ops(ops,raw_commands,grade_columns):
 """Independent command replay of exact clipped result (synthetic flat no-op air)."""
 bounds=ops['bounds'];grade=ops['ground_block_y'];a,A,c,C=bounds
 raw=[q for line in raw_commands if (q:=clip(parse(line),bounds))]
 # Compare actual operation stream block-state final maps independently of splitter.
 mismatch=[];checked=0;fence=0;volume=0
 raw_index=collections.defaultdict(list);mask_index=collections.defaultdict(set)
 for op in raw:
  x,y,z,X,Y,Z,b=op
  for cx in range(x//16,X//16+1):
   for cz in range(z//16,Z//16+1):raw_index[cx,cz].append(op)
 for x,z in grade_columns:
  if a<=x<=A and c<=z<=C:mask_index[x//16,z//16].add((x%16,z%16))
 for key,chunk in ops['chunks'].items():
  cx,cz=map(int,key.split(','));ax,az=cx*16,cz*16
  local_bounds=[ax,ax+15,az,az+15]
  expected={};actual={}
  for q in raw_index[cx,cz]:
   clipped=clip(q,local_bounds)
   if not clipped:continue
   x,y,z,X,Y,Z,b=clipped
   for xx in range(x,X+1):
    for yy in range(y,Y+1):
     for zz in range(z,Z+1):expected[xx-ax,yy,zz-az]=b
  for x,y,z,X,Y,Z,b in chunk['operations']:
   if not (0<=x<=X<16 and 0<=z<=Z<16 and -64<=y<=Y<=319 and BLOCK.fullmatch(b)):raise ValueError((key,'invalid native op'))
   volume+=(X-x+1)*(Y-y+1)*(Z-z+1)
   for xx in range(x,X+1):
    for yy in range(y,Y+1):
     for zz in range(z,Z+1):actual[xx,yy,zz]=b
  for p in set(expected)|set(actual):
   e=expected.get(p,'minecraft:air');g=actual.get(p,'minecraft:air');checked+=1
   # Only explicitly resolved fence connectivity is allowed to differ.
   if e in ('minecraft:oak_fence','minecraft:spruce_fence') and g.startswith(e+'['):fence+=1;continue
   if e!=g:mismatch.append((key,p,e,g))
  required=mask_index[cx,cz]
  actual_mask={(x,z) for x0,z0,x1,z1 in chunk['grade_mask'] for x in range(x0,x1+1) for z in range(z0,z1+1)}
  if not ops['fixture'] and required!=actual_mask:raise ValueError((key,'mask mismatch',len(required),len(actual_mask)))
 return {'chunks':len(ops['chunks']),'checked_final_states':checked,'resolved_fence_states':fence,'native_write_volume':volume,'mismatches':mismatch}
def emit(out,manifest,layout_bytes,ops,result,generation_policy="preview",resolved_bytes=None):
 out=pathlib.Path(out)
 if out.exists():raise FileExistsError(out)
 if result['mismatches']:raise ValueError('native operations differ from command replay')
 b=canonical(ops);m=json.loads(json.dumps(manifest));m['city_operations_sha256']=sha(b);m['rules']['city']['generation_policy']=generation_policy
 m['city_layout_sha256']=sha(layout_bytes)
 out.parent.mkdir(parents=True,exist_ok=True);temp=pathlib.Path(tempfile.mkdtemp(prefix='.wwl-native-',dir=out.parent))
 try:
  (temp/'city-operations.json').write_bytes(b);(temp/'city-layout.json').write_bytes(layout_bytes)
  if resolved_bytes is not None:(temp/'resolved-plan.json').write_bytes(resolved_bytes)
  mb=canonical(m);(temp/'manifest.json').write_bytes(mb);(temp/'manifest.sha256').write_text(sha(mb)+'\n')
  (temp/'native-audit.json').write_bytes(canonical(result))
  if out.exists():raise FileExistsError(out)
  os.rename(temp,out)
 finally:
  if temp.exists():shutil.rmtree(temp)
 return m
def fixture(out):
 seed=42;p=make_plan(seed,organic=True);r,commands,layers=generate(p,seed,72)
 # Exact 2x2 runtime fixture includes major road, door halves, stone stairs,
 # windows and roof stairs. Boundaries deliberately clip a generated building.
 bounds=[0,31,0,31]
 source=canonical(p);lb=canonical({'schema_version':1,'kind':'runtime-fixture-clipped-city','world_seed':seed,'bounds':bounds,'source_layout_sha256':sha(source),'ground_block_y':72})
 s=defaults(seed);s['city']['mode']='greenfield';s['city']['fixture']='clipped-runtime-test-do-not-deploy'
 m={'schema_version':1,'generator_version':VERSION,'world_seed':seed,'city_bounds':bounds,'city_grade_y':72,'city_layout_sha256':sha(lb),'rules':{'base_generator':'vanilla-seeded','transition_width':s['transition_width'],'seam':s['seam'],'city':s['city'],'catacombs':s['catacombs'],'lifecycle':s['lifecycle']},'anchor_reservations':{}}
 terrain=set().union(*layers.values());ops=build_ops(m,lb,commands,terrain,bounds,True);result=audit_chunk_ops(ops,commands,terrain)
 return emit(out,m,lb,ops,result),result
def export(source,out,generation_policy="preview"):
 source=pathlib.Path(source);verify(source)
 manifest=json.loads((source/'manifest.json').read_text());layout_bytes=(source/'city-layout.json').read_bytes();commands=(source/'surface.mcfunction').read_text().splitlines()
 grade=json.loads((source/'surface-grade.json').read_text());terrain=prepared_columns(grade)
 ops=build_ops(manifest,layout_bytes,commands,terrain);result=audit_chunk_ops(ops,commands,terrain)
 resolved_bytes=(source/'resolved-plan.json').read_bytes() if 'resolved_plan_sha256' in manifest else None
 if resolved_bytes:
  planned=json.loads(resolved_bytes)['volume_operations']
  if [list(parse(line)) for line in commands]!=planned:raise ValueError('chunk source differs from frozen global 3D volume plan')
 return emit(out,manifest,layout_bytes,ops,result,generation_policy,resolved_bytes),result
def verify_native(out):
 out=pathlib.Path(out);mb=(out/'manifest.json').read_bytes();m=json.loads(mb)
 if sha(mb)!=(out/'manifest.sha256').read_text().strip():raise ValueError('manifest digest mismatch')
 lb=(out/'city-layout.json').read_bytes();ob=(out/'city-operations.json').read_bytes();o=json.loads(ob)
 if sha(lb)!=m['city_layout_sha256'] or sha(lb)!=o['city_layout_sha256']:raise ValueError('native layout digest mismatch')
 if sha(ob)!=m['city_operations_sha256']:raise ValueError('native operations digest mismatch')
 if 'resolved_plan_sha256' in m and sha((out/'resolved-plan.json').read_bytes())!=m['resolved_plan_sha256']:raise ValueError('resolved 3D plan digest mismatch')
 if o['schema_version']!=1 or o['generator_version']!=VERSION or m['generator_version']!=VERSION:raise ValueError('unsupported native version')
 if o['world_seed']!=m['world_seed'] or o['bounds']!=m['city_bounds'] or o['ground_block_y']!=m['city_grade_y']:raise ValueError('native world binding mismatch')
 for key,v in o['chunks'].items():
  cx,cz=map(int,key.split(','))
  if key!=f'{cx},{cz}':raise ValueError('noncanonical chunk key')
  for x,z,X,Z in v['grade_mask']:
   if not (0<=x<=X<16 and 0<=z<=Z<16):raise ValueError('invalid grade rectangle')
  for x,y,z,X,Y,Z,b in v['operations']:
   if not (0<=x<=X<16 and 0<=z<=Z<16 and -64<=y<=Y<=319 and BLOCK.fullmatch(b)):raise ValueError('invalid native block operation')
 return {'verified':True,'chunks':len(o['chunks']),'operations_sha256':sha(ob)}
def main():
 p=argparse.ArgumentParser();sub=p.add_subparsers(dest='action',required=True)
 f=sub.add_parser('fixture');f.add_argument('--out',type=pathlib.Path,required=True)
 e=sub.add_parser('export');e.add_argument('--source',type=pathlib.Path,required=True);e.add_argument('--out',type=pathlib.Path,required=True);e.add_argument('--generation-policy',choices=('preview','fresh-test'),default='preview')
 v=sub.add_parser('verify');v.add_argument('--out',type=pathlib.Path,required=True)
 a=p.parse_args()
 if a.action=='verify':print(json.dumps(verify_native(a.out),indent=2));return
 m,r=fixture(a.out) if a.action=='fixture' else export(a.source,a.out,a.generation_policy)
 print(json.dumps({'manifest':str(a.out/'manifest.json'),'operations_sha256':m['city_operations_sha256'],'audit':r},indent=2))
if __name__=='__main__':main()
