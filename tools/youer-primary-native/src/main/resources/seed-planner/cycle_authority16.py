#!/usr/bin/env python3
"""Exact Cycle protection authority/trail binding.

Legacy Cycles masks 3D blocks, not chunks. Projection is configuration-only
unless a live server-side adapter explicitly exports actual authority. New
WWL chunk protection must use the same authoritative mask as reset writes.
No live reads, changes or invented city radius.
"""
import argparse,collections,hashlib,json,re
from pathlib import Path
def canon(a):return (json.dumps(a,sort_keys=True,separators=(',',':'))+'\n').encode()
def sha(a):return hashlib.sha256(a).hexdigest()
def digest(p):return sha(p.read_bytes())
WORLD_LIMIT=1_875_000
def normalize_box(values,min_y,max_y):
 if len(values)!=6:raise ValueError('legacy box needs six inclusive coordinates')
 a,b,c,d,e,f=values;v=(min(a,d),min(b,e),min(c,f),max(a,d),max(b,e),max(c,f))
 if v[0]<-30_000_000 or v[3]>30_000_000 or v[2]<-30_000_000 or v[5]>30_000_000 or v[1]<min_y or v[4]>max_y:raise ValueError('legacy box outside actual dimension')
 if (v[3]-v[0]+1)*(v[4]-v[1]+1)*(v[5]-v[2]+1)>262144:raise ValueError('legacy protected box volume cap')
 return v
def overlaps(a,b):return all(a[i]<=b[i+3] and a[i+3]>=b[i] for i in range(3))
def legacy_projection(boxes,min_y=-64,max_y=319):
 if len(boxes)>64:raise ValueError('legacy protected box count cap')
 B=[normalize_box(list(v),min_y,max_y) for v in boxes]
 if any(overlaps(a,b) for i,a in enumerate(B) for b in B[i+1:]):raise ValueError('overlapping legacy protected boxes')
 counts=collections.Counter()
 for x,y,z,X,Y,Z in B:
  for cx in range(x//16,X//16+1):
   for cz in range(z//16,Z//16+1):
    dx=min(X,cx*16+15)-max(x,cx*16)+1;dz=min(Z,cz*16+15)-max(z,cz*16)+1
    counts[cx,cz]+=dx*dz*(Y-y+1)
 full_volume=256*(max_y-min_y+1)
 assert all(v<=full_volume for v in counts.values())
 return sorted(q for q,v in counts.items() if v==full_volume),sorted(q for q,v in counts.items() if v!=full_volume)
def read_legacy(path,min_y,max_y):
 # Narrow conservative reader for the exact documented simple protected.*
 # properties. Reject ambiguous escaped/continued protection keys rather
 # than claiming equivalence with all Java Properties grammar.
 text=path.read_text(encoding='latin-1');values={};boxes={}
 for raw in text.splitlines():
  s=raw.strip()
  if not s or s[0] in '#!':continue
  if '\\' in s:raise ValueError('escaped/continued properties require direct Java runtime export')
  m=re.fullmatch(r'([^\s:=]+)\s*(?:[=:]\s*|\s+)(.*)',s)
  if not m:raise ValueError('unsupported properties line')
  key,value=m.groups()
  if key in values:raise ValueError('duplicate property; require direct Java runtime export')
  values[key]=value.strip()
  if key.startswith('protected.'):
   name=key[len('protected.'):]
   if not re.fullmatch(r'[a-z0-9_-]{1,48}',name):raise ValueError('bad legacy protected area ID')
   boxes[name]=normalize_box([int(t.strip()) for t in value.split(',')],min_y,max_y)
 full,partial=legacy_projection(boxes.values(),min_y,max_y)
 return {'schema_version':1,'authority_status':'configuration-only; not active runtime export','provider':'legacy-block-cuboids','source_config_sha256':digest(path),'enabled_in_config':values.get('enabled','false').lower()=='true','mode':values.get('mode','protective'),'dimension_build_y':[min_y,max_y],'protected_chunks':full,'partial_chunks_not_authorized':partial,'protected_box_count':len(boxes),'legacy_full_chunk_max_cap_upper_bound':(64*262144)//(256*(max_y-min_y+1)),'native_authority':False}
def chunklist(value):
 if not isinstance(value,list):raise ValueError('expected exact protected chunk list')
 mask=[]
 for q in value:
  if not isinstance(q,(list,tuple)) or len(q)!=2 or any(type(v)!=int or abs(v)>WORLD_LIMIT for v in q):raise ValueError('invalid signed chunk coordinate')
  mask.append(tuple(q))
 if len(mask)!=len(set(mask)):raise ValueError('duplicate protected chunk')
 return sorted(mask)
def revision(runtime):
 # Digest exact snapshot semantic fields, not a user-facing certificate or
 # prebuilt plan. Runtime owns validity and revision consistency.
 essential={'schema_version':1,'provider':runtime['provider'],'dimension':runtime['dimension'],'world_uid':runtime['world_uid'],'world_seed':runtime['world_seed'],'rules_sha256':runtime['rules_sha256'],'region_revision':runtime['region_revision'],'dimension_build_y':runtime['dimension_build_y'],'protected_chunks':chunklist(runtime['protected_chunks'])}
 return sha(canon(essential))
def validate(runtime,allow_proposal=False):
 allowed={'active-runtime'}|({'proposed-runtime'} if allow_proposal else set())
 if runtime.get('schema_version')!=1 or runtime.get('authority_status') not in allowed:raise ValueError('no active Cycle authority; configuration/plan previews forbidden')
 if runtime.get('provider') not in ('wwl-cycle-chunks-v1','legacy-full-chunk-projection-v1'):raise ValueError('unknown protection provider')
 if runtime.get('dimension')!='minecraft:overworld':raise ValueError('trail authority must be actual Overworld')
 seed=runtime.get('world_seed')
 if type(seed)!=int or not -(1<<63)<=seed<(1<<63):raise ValueError('bad signed world seed')
 if not isinstance(runtime.get('world_uid'),str) or not runtime['world_uid']:raise ValueError('missing actual world identity')
 if not re.fullmatch('[0-9a-f]{64}',runtime.get('rules_sha256','')):raise ValueError('missing active rules digest')
 if type(runtime.get('region_revision'))!=int or runtime['region_revision']<0:raise ValueError('bad active region revision')
 if runtime.get('dimension_build_y')!=[-64,319]:raise ValueError('unqualified 1.21.1 Overworld dimension height')
 mask=chunklist(runtime.get('protected_chunks'))
 if not mask:raise ValueError('empty active protected region')
 if runtime.get('cycle_region_revision_sha256')!=revision(runtime):raise ValueError('protection snapshot revision mismatch')
 return set(mask)
def bind(runtime,gates,wallcols,world_seed,allow_proposal=False):
 mask=validate(runtime,allow_proposal=allow_proposal)
 if runtime['world_seed']!=world_seed:raise ValueError('Cycle protection seed mismatch')
 owns=lambda q:(q[0]//16,q[1]//16) in mask
 outside_wall=[q for q in wallcols if not owns(q)]
 if outside_wall:raise ValueError(('wall exceeds actual Cycle protected extent',len(outside_wall),outside_wall[:5]))
 for gate in gates:
  if not all(owns(q) for q in gate['exterior_landing']):raise ValueError(('gate outside actual protected extent',gate['id']))
 return {'schema_version':1,'world_seed':world_seed,'cycle_region_revision_sha256':runtime['cycle_region_revision_sha256'],'protected_chunks':sorted(mask),'gates':gates,'wall_reservations':wallcols,'authority_source':{'provider':runtime['provider'],'dimension':runtime['dimension'],'world_uid':runtime['world_uid'],'rules_sha256':runtime['rules_sha256'],'region_revision':runtime['region_revision']},'status':'runtime snapshot bound for planning only; re-read authority before publication; changed revision triggers replan'}
def geometry_capacity(wall_path,layout_path):
 W=json.loads(wall_path.read_text());L=json.loads(layout_path.read_text())
 if W['source_layout_sha256']!=digest(layout_path):raise ValueError('wall/layout source mismatch')
 cells=set()
 for key,c in W['chunks'].items():
  cx,cz=map(int,key.split(','));cells.add((cx,cz))
 for key,c in W.get('gate_approach_chunks',{}).items():cells.add(tuple(map(int,key.split(','))))
 for p in L['plots']:
  x,X,z,Z=p['bounds'];cells|={(a,b) for a in range(x//16,X//16+1) for b in range(z//16,Z//16+1)}
 for x,z,y in L['road_columns']:cells.add((x//16,z//16))
 return {'status':'minimum geometry chunk footprint only; NOT Cycle authority; trails extra','world_seed':L['world_seed'],'geometry_chunk_count':len(cells),'legacy_full_chunk_cap_upper_bound':(64*262144)//(16*16*384),'minimum_fullheight_blocks':len(cells)*16*16*384,'legacy_protected_box_count_lower_bound':(len(cells)*16*16*384+262143)//262144,'legacy_supported':len(cells)<=(64*262144)//(16*16*384),'gate_count':len(W['gate_records'])}
if __name__=='__main__':
 p=argparse.ArgumentParser();sub=p.add_subparsers(dest='cmd',required=True)
 q=sub.add_parser('legacy-diagnostic');q.add_argument('--config',type=Path,required=True);q.add_argument('--min-y',type=int,default=-64);q.add_argument('--max-y',type=int,default=319)
 q=sub.add_parser('geometry-capacity');q.add_argument('--wall',type=Path,required=True);q.add_argument('--layout',type=Path,required=True)
 a=p.parse_args();print(json.dumps(read_legacy(a.config,a.min_y,a.max_y) if a.cmd=='legacy-diagnostic' else geometry_capacity(a.wall,a.layout),indent=2))
