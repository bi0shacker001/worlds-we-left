#!/usr/bin/env python3
"""Cold read-only native donor profile. Full coverage required by default; no world load/generation/edit.
Exact source region/chunk hashes, seed/generator config provenance, canonical surface samples.
"""
import argparse,collections,gzip,hashlib,json,pathlib,sys
sys.dont_write_bytecode=True
import native_nbt as f

GEO=set('stone deepslate granite diorite andesite tuff calcite dripstone_block dirt grass_block coarse_dirt rooted_dirt podzol mycelium sand red_sand sandstone red_sandstone gravel clay mud packed_mud moss_block terracotta bedrock netherrack basalt blackstone magma_block smooth_basalt mossy_cobblestone raw_iron_block raw_copper_block'.split())
WET=set('water kelp kelp_plant seagrass tall_seagrass'.split())
def hash_bytes(b):return hashlib.sha256(b).hexdigest()
def canonical(obj):return (json.dumps(obj,sort_keys=True,separators=(',',':'))+'\n').encode()
def isgeo(name):return name in GEO or name.endswith('_ore') or name.endswith('_terracotta')
def parse_state(p):
 name=f.state_id(p).decode()
 props={k.decode():v.decode() for k,(_,v) in p.get(b'Properties',(10,{}))[1].items()}
 state=name+('['+','.join(f'{k}={v}' for k,v in sorted(props.items()))+']' if props else '')
 return name.split(':')[-1],state,props
def main():
 ap=argparse.ArgumentParser()
 ap.add_argument('world',type=pathlib.Path);ap.add_argument('manifest',type=pathlib.Path);ap.add_argument('output',type=pathlib.Path)
 ap.add_argument('--top-map-label',default='independently generated public-seed native vanilla donor, cold FULL saved highest nonair state; NOT a generated WWL city')
 ap.add_argument('--top-map',type=pathlib.Path,help='Optional exact public cold top-visible block state map')
 ap.add_argument('--paper-build',required=True,help='Exact pinned native donor implementation/version, independently attested')
 ap.add_argument('--test-bounds',type=int,nargs=4,metavar=('XMIN','XMAX','ZMIN','ZMAX'),help='Explicit partial sample only; not valid production profile')
 ap.add_argument('--survey-bounds',type=int,nargs=4,metavar=('XMIN','XMAX','ZMIN','ZMAX'),help='Explicit expanded research extent covering whole city+ring; does not authorize generation edits')
 a=ap.parse_args();m=json.loads(a.manifest.read_text());city=m['city_bounds'];width=m['rules']['transition_width']
 full=[city[0]-width,city[1]+width,city[2]-width,city[3]+width]
 if a.test_bounds and a.survey_bounds:raise ValueError('choose one survey mode')
 bounds=a.survey_bounds or a.test_bounds or full
 x0,x1,z0,z1=bounds
 if a.survey_bounds:
  if not(x0<=full[0]<=full[1]<=x1 and z0<=full[2]<=full[3]<=z1) or (x1-x0+1)*(z1-z0+1)>2_000_000:raise ValueError('expanded survey must contain the complete bounded city and ring')
 elif not(full[0]<=x0<=x1<=full[1] and full[2]<=z0<=z1<=full[3]):raise ValueError('sample bounds outside declared city+ring')
 if a.output.exists():raise ValueError('refusing to replace existing profile')
 f.check_closed(a.world)
 with f.offline_lock(a.world):
  # The operator must choose an independently verified native disposable donor with no city edits.
  if any((a.world/d).exists() and any((a.world/d).iterdir()) for d in ('playerdata','advancements','stats')):
   raise ValueError('player records present; refusing purported pristine donor')
  level=(a.world/'level.dat').read_bytes();_,data=f.decode(gzip.decompress(level));data=f.val(data,b'Data',10);g=f.val(data,b'WorldGenSettings',10)
  seed=f.scalar(g,b'seed',4,'>q');structures=bool(f.scalar(g,b'generate_features',1,'>b'))
  ov=f.val(f.val(g,b'dimensions',10),b'minecraft:overworld',10);generator=f.val(ov,b'generator',10)
  generator_type=f.val(generator,b'type',8).decode()
  if seed!=m['world_seed'] or generator_type!='minecraft:noise':raise ValueError('native donor seed/generator mismatch')
  # Current structure-disabled native test contract; production structure-enabled provenance remains unsupported.
  if structures:raise ValueError('donor has structures enabled; current test profile cannot certify feature/structure provenance')
  regions={};region_hashes={};chunks={};top_chunks={};sampled=0
  for cx in range(x0//16,x1//16+1):
   for cz in range(z0//16,z1//16+1):
    rx,rz=f.region_key(cx,cz);name=f'r.{rx}.{rz}.mca'
    if name not in regions:
     raw=(a.world/'region'/name).read_bytes();regions[name]=f.Region(raw);region_hashes[name]=hash_bytes(raw)
    raw=regions[name].chunk(cx,cz);_,d=f.decode(raw)
    if f.val(d,b'Status',8)!=b'minecraft:full':raise ValueError(f'donor chunk {cx},{cz} not FULL')
    sec={};bio={}
    for s in f.val(d,b'sections',9)[1]:
     if b'block_states' not in s:continue
     p,seq=f.ids(f.val(s,b'block_states',10));palette=[parse_state(v) for v in p];sec[f.ybyte(s)]=(palette,seq)
     if b'biomes' in s:
      b=f.val(s,b'biomes',10); typ,pal=f.val(b,b'palette',9)
      if typ!=8 or not pal:raise ValueError('invalid biome palette')
      bp=[v.decode() for v in pal]; bseq=[0]*64 if len(bp)==1 else f.unpack(f.val(b,b'data',12),max(1,(len(bp)-1).bit_length()),64)
      if max(bseq)>=len(bp):raise ValueError('biome index')
      bio[f.ybyte(s)]=(bp,bseq)
    def state(lx,y,lz):
     if y//16 not in sec:return 'air','minecraft:air',{}
     pa,seq=sec[y//16];return pa[seq[(y%16)*256+lz*16+lx]]
    rows=[];surface_biomes=[];top_rows=[]
    # Native saved heightmap provides an upper start; all samples then inspect exact block states.
    hm=f.unpack(f.val(f.val(d,b'Heightmaps',10),b'WORLD_SURFACE',12),9,256)
    for lx in range(16):
     for lz in range(16):
      x,z=cx*16+lx,cz*16+lz
      if not x0<=x<=x1 or not z0<=z<=z1:continue
      ground=top=water=None;groundstate=None;top_state=None
      start=min(319,max(-64,-64+hm[lx+16*lz]))
      for y in range(start,-65,-1):
       name,st,attrs=state(lx,y,lz)
       if top is None and name not in ('air','cave_air','void_air'):top=y;top_state=st
       if water is None and (name in WET or attrs.get('waterlogged')=='true'):water=y
       if isgeo(name):ground=y;groundstate=st;break
      if ground is None or top is None:raise ValueError(f'unresolved geological driver at {x},{z}')
      # ground support depth is informational, never a blanket permission to fill.
      support=0
      for yy in range(ground,max(-65,ground-16),-1):
       if isgeo(state(lx,yy,lz)[0]):support+=1
       else:break
      rows.append([lx,lz,ground,groundstate,top,water,support]);sampled+=1
      if a.top_map:top_rows.append([lx,lz,top,top_state])
      bp,bs=bio[ground//16];surface_biomes.append(bp[bs[lx//4+4*(lz//4)+16*((ground%16)//4)]])
    chunks[f'{cx},{cz}']={'chunk_nbt_sha256':hash_bytes(raw),'columns':rows,'surface_biomes':surface_biomes}
    if a.top_map:top_chunks[f'{cx},{cz}']={'columns':top_rows}
  expected=(x1-x0+1)*(z1-z0+1)
  if sampled!=expected:raise AssertionError('profile coverage mismatch')
  for n,hsh in region_hashes.items():
   if hash_bytes((a.world/'region'/n).read_bytes())!=hsh:raise ValueError('donor region changed during read')
  if (a.world/'level.dat').read_bytes()!=level:raise ValueError('donor level metadata changed during read')
  out={'schema_version':1,'coverage_scope':'expanded-native-research-survey' if a.survey_bounds else 'full-city-and-ring' if bounds==full else 'partial-test-only','world_seed':seed,
       'minecraft_version':'1.21.1','generator_identity':a.paper_build,'generator_type':generator_type,
       'generate_structures':structures,'native_worldgen_nbt_sha256':hash_bytes(f.encode(b'',g)),
       'native_level_dat_sha256':hash_bytes(level),'city_bounds':city,'transition_width':width,'profile_bounds':bounds,
       'origin_manifest_sha256':hash_bytes(a.manifest.read_bytes()),'donor_region_sha256':region_hashes,
       'column_schema':['local_x','local_z','ground_y','ground_state','highest_non_air_y','water_surface_y_or_null','support_depth_16cap'],
       'surface_biome_schema':'one native biome ID at ground quart per columns row, aligned in row order','sampled_columns':sampled,'chunks':chunks}
  data=canonical(out);a.output.parent.mkdir(parents=True,exist_ok=True)
  with a.output.open('xb') as fd:fd.write(data)
  if a.top_map:
   tm={'schema_version':1,'world_seed':seed,'profile_bounds':bounds,
    'top_block_map_provenance':a.top_map_label,
    'snapshot_sha256':hash_bytes(data),'generator_identity':a.paper_build,'column_schema':['local_x','local_z','top_y','top_block_state'],
    'sampled_columns':sampled,'chunks':top_chunks}
   with a.top_map.open('xb') as fd:fd.write(canonical(tm))
  print(f'{sampled} columns; {len(chunks)} FULL chunks; {out["coverage_scope"]}; sha256 {hash_bytes(data)}')
if __name__=='__main__':main()
