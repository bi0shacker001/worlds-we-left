"""Disposable same-seed native boundary proof fixture: read-only source capture; only target slot trimmed in clone."""
import sys,pathlib,functools,uuid,json,struct,hashlib,gzip,math
sys.dont_write_bytecode=True
import os
if not os.environ.get('WWL_FOUNDATION_TOOLS'):raise RuntimeError('Set WWL_FOUNDATION_TOOLS to external foundation parser source path')
sys.path.insert(0,os.environ['WWL_FOUNDATION_TOOLS'])
import foundation as f
root=pathlib.Path(__file__).parent
source=pathlib.Path(sys.argv[1]);clone=pathlib.Path(sys.argv[2])
geo=set('stone deepslate granite diorite andesite tuff calcite dripstone_block dirt grass_block coarse_dirt rooted_dirt podzol mycelium sand red_sand sandstone red_sandstone gravel clay mud packed_mud moss_block bedrock netherrack basalt blackstone magma_block smooth_basalt mossy_cobblestone raw_iron_block raw_copper_block'.split())
def isgeo(n):
 n=n.split(':')[-1];return n in geo or n.endswith('_ore') or n.endswith('_terracotta')
class Reader:
 def __init__(self,world):self.world=world;self.reg={}
 @functools.lru_cache(None)
 def chunk(self,cx,cz):
  k=f.region_key(cx,cz)
  if k not in self.reg:self.reg[k]=f.Region((self.world/'region'/f'r.{k[0]}.{k[1]}.mca').read_bytes())
  raw=self.reg[k].chunk(cx,cz);_,d=f.decode(raw)
  assert f.val(d,b'Status',8)==b'minecraft:full'
  return {f.ybyte(s):s for s in f.val(d,b'sections',9)[1] if b'block_states' in s}
 @functools.lru_cache(None)
 def sec(self,cx,cz,sy):
  ss=self.chunk(cx,cz)
  if sy not in ss:return [('minecraft:air',{})],[0]*4096
  pa,seq=f.ids(f.val(ss[sy],b'block_states',10));return [(f.state_id(a).decode(),{k.decode():v.decode() for k,(t,v) in a.get(b'Properties',(10,{}))[1].items()}) for a in pa],seq
 def state(self,x,y,z):
  pa,seq=self.sec(x//16,z//16,y//16);return pa[seq[(y%16)*256+(z%16)*16+x%16]]
 @functools.lru_cache(None)
 def height(self,x,z):
  return next(y for y in range(319,-65,-1) if isgeo(self.state(x,y,z)[0]))
 def digest(self,cx,cz):
  h=hashlib.sha256()
  for sy in range(-4,20):
   pa,seq=self.sec(cx,cz,sy);p=[json.dumps(s,separators=(',',':'),sort_keys=True).encode()+b'\0' for s in pa]
   for i in seq:h.update(p[i])
  return h.hexdigest()
def fingerprint(vals):return hashlib.sha256(struct.pack('>'+str(len(vals))+'i',*vals)).hexdigest()
def dprofile(heights,slopes):return fingerprint([len(heights)]+heights+[len(slopes)]+slopes) if slopes else fingerprint(heights)
r=Reader(source)
# Choose a complete two-chunk halo, dry native ground, nonflat target. No invented heights.
best=None
for cx in range(-6,-1):
 for cz in range(-4,3):
  if (cx,cz)==(-4,-2):continue
  try:
   for dx in range(-2,3):
    for dz in range(-2,3):r.chunk(cx+dx,cz+dz)
  except Exception:continue
  donor=[r.height(cx*16+x,cz*16+z) for z in range(16) for x in range(16)]
  boundary=[r.height(x,z) for z in range(cz*16-1,cz*16+17) for x in range(cx*16-1,cx*16+17) if x in (cx*16-1,cx*16+16) or z in(cz*16-1,cz*16+16)]
  if min(donor+boundary)<64 or max(donor)-min(donor)<1:continue
  score=(max(donor)-min(donor),min(donor))
  if best is None or score>best[0]:best=score,cx,cz,donor
assert best,'no dry native complete halo fixture'
_,cx,cz,donor=best
x0,z0=cx*16,cz*16
positions={
 'NORTH':(-0,-1,[(x0+i,z0-1,x0+i,z0-2) for i in range(16)]),
 'SOUTH':(0,1,[(x0+i,z0+16,x0+i,z0+17) for i in range(16)]),
 'WEST':(-1,0,[(x0-1,z0+i,x0-2,z0+i) for i in range(16)]),
 'EAST':(1,0,[(x0+16,z0+i,x0+17,z0+i) for i in range(16)]),
 'NORTH_WEST':(-1,-1,[(x0-1,z0-1,x0-2,z0-2)]),
 'NORTH_EAST':(1,-1,[(x0+16,z0-1,x0+17,z0-2)]),
 'SOUTH_WEST':(-1,1,[(x0-1,z0+16,x0-2,z0+17)]),
 'SOUTH_EAST':(1,1,[(x0+16,z0+16,x0+17,z0+17)])}
neighbors=[]
for side,(dx,dz,ps) in positions.items():
 hs=[r.height(x,z) for x,z,ix,iz in ps];slopes=[r.height(x,z)-r.height(ix,iz) for x,z,ix,iz in ps]
 neighbors.append({'side':side,'cx':cx+dx,'cz':cz+dz,'presence':'EXISTING','heights':hs,'slopes':slopes,'digest':dprofile(hs,slopes)})
_,ld=f.decode(gzip.decompress((source/'level.dat').read_bytes()));g=f.val(f.val(ld,b'Data',10),b'WorldGenSettings',10);seed=f.scalar(g,b'seed',4,'>q')
assert not f.scalar(g,b'generate_features',1,'>b')
document={'authorized_disposable_test':True,'world_name':'seamtest','world_uuid':str(uuid.UUID(bytes=(source/'uid.dat').read_bytes())),'world_seed':seed,'generator_fingerprint':'Paper1.21.1-133/native-noise/structures-disabled/'+hashlib.sha256(f.encode(b'',g)).hexdigest(),'target':[cx,cz],'all_target_halo_full_before_trim':True,'donor_heights':donor,'donor_digest':fingerprint(donor),'neighbors':neighbors}
halo={f'{cx+dx},{cz+dz}':r.digest(cx+dx,cz+dz) for dx in range(-2,3) for dz in range(-2,3) if (dx,dz)!=(0,0)}
p=clone/'plugins/WWLBoundaryProbe';p.mkdir(parents=True,exist_ok=True)
(p/'probe.json').write_text(json.dumps(document,sort_keys=True,separators=(',',':'))+'\n')
(clone/'frozen-neighbor-hashes.json').write_text(json.dumps(halo,indent=2)+'\n')
# Only the designated disposable clone changes; source retained in full.
for sub in ('region','entities','poi'):
 p=clone/'seamtest'/sub/f'r.{cx//32}.{cz//32}.mca'
 if p.exists():
  with p.open('r+b') as fp:
   i=f.index(cx,cz);fp.seek(i*4);old=fp.read(4)
   if sub=='region':assert old!=b'\0'*4
   fp.seek(i*4);fp.write(b'\0'*4);fp.seek(4096+i*4);fp.write(b'\0'*4)
print('Target',cx,cz,'actual seed',seed,'native donor height range',min(donor),max(donor),'all 24 old halo chunk block images captured')
