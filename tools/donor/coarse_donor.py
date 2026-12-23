#!/usr/bin/env python3
"""Explicit PARTIAL donor evidence for early planning only; never accepted as full frozen profile."""
import sys,pathlib,json,gzip,hashlib,collections,functools
sys.dont_write_bytecode=True
import os
if not os.environ.get('WWL_FOUNDATION_TOOLS'):raise RuntimeError('Set WWL_FOUNDATION_TOOLS to external foundation parser source path')
sys.path.insert(0,os.environ['WWL_FOUNDATION_TOOLS'])
import foundation as f
from donor_profile import isgeo,parse_state
world=pathlib.Path(sys.argv[1]);manifest=json.load(open(sys.argv[2]));output=pathlib.Path(sys.argv[3])
f.check_closed(world)
with f.offline_lock(world):
 level=(world/'level.dat').read_bytes();_,data=f.decode(gzip.decompress(level));gen=f.val(f.val(data,b'Data',10),b'WorldGenSettings',10)
 seed=f.scalar(gen,b'seed',4,'>q');assert seed==manifest['world_seed'] and not f.scalar(gen,b'generate_features',1,'>b')
 x0,x1,z0,z1=manifest['city_bounds'];w=manifest['rules']['transition_width'];x0-=w;x1+=w;z0-=w;z1+=w
 regions={};hashes={};chunks={};missing=[];points=[]
 for cx in range(x0//16,x1//16+1):
  for cz in range(z0//16,z1//16+1):
   rx,rz=f.region_key(cx,cz);name=f'r.{rx}.{rz}.mca'
   try:
    if name not in regions:
     file=world/'region'/name
     if not file.exists():regions[name]=None;raise FileNotFoundError
     raw=file.read_bytes();regions[name]=f.Region(raw);hashes[name]=hashlib.sha256(raw).hexdigest()
    if regions[name] is None:raise FileNotFoundError
    raw=regions[name].chunk(cx,cz);_,d=f.decode(raw)
    assert f.val(d,b'Status',8)==b'minecraft:full'
   except Exception: missing.append([cx,cz]);continue
   sec={}
   for s in f.val(d,b'sections',9)[1]:
    if b'block_states' not in s:continue
    p,seq=f.ids(f.val(s,b'block_states',10));sec[f.ybyte(s)]=([parse_state(v) for v in p],seq)
   def state(lx,y,lz):
    if y//16 not in sec:return 'air','minecraft:air',{}
    pa,seq=sec[y//16];return pa[seq[y%16*256+lz*16+lx]]
   for lx,lz in [(4,4),(12,4),(4,12),(12,12)]:
    x,z=cx*16+lx,cz*16+lz
    if not x0<=x<=x1 or not z0<=z<=z1:continue
    water=None;top=None
    for y in range(319,-65,-1):
     name,st,attrs=state(lx,y,lz)
     if top is None and name!='air':top=y
     if water is None and (name in {'water','kelp','kelp_plant','seagrass','tall_seagrass'} or attrs.get('waterlogged')=='true'):water=y
     if isgeo(name):points.append([x,z,y,st,top,water]);break
   chunks[f'{cx},{cz}']=hashlib.sha256(raw).hexdigest()
 if not missing:raise AssertionError('this exporter is specifically partial coarse evidence; use full profile instead')
 result={'coverage_scope':'partial-coarse-test-only','world_seed':seed,'generator':'Paper1.21.1-build133 native noise structures disabled','bounds':[x0,x1,z0,z1],'height_samples':['x','z','ground_y','ground_state','highest_non_air_y','water_surface_y_or_null'],
         'points':points,'full_chunks_sampled':len(chunks),'missing_chunks':missing,'native_level_dat_sha256':hashlib.sha256(level).hexdigest(),'source_chunk_sha256':chunks,'source_region_sha256':hashes}
 raw=(json.dumps(result,sort_keys=True,separators=(',',':'))+'\n').encode()
 with output.open('xb') as fd:fd.write(raw)
 print(len(points),'coarse points',len(chunks),'FULL chunks',len(missing),'missing',hashlib.sha256(raw).hexdigest())
