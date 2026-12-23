"""Read exact saved public scratch target semantic states after stop; no playerdata reads."""
import gzip,hashlib,json,pathlib,struct
import native_nbt as f
def token(h,s):
 b=s.encode();h.update(struct.pack('>i',len(b)));h.update(b)
def parse_state(p):
 name=f.state_id(p).decode()
 props={k.decode():v.decode() for k,(_,v) in p.get(b'Properties',(10,{}))[1].items()}
 return name+('['+','.join(f'{k}={v}' for k,v in sorted(props.items()))+']' if props else '')
def verify_cold(world,expected,seed):
 f.check_closed(world)
 regions={};rhash={};semantics={};top={}
 with f.offline_lock(world):
  _,lv=f.decode(gzip.decompress((world/'level.dat').read_bytes()))
  g=f.val(f.val(lv,b'Data',10),b'WorldGenSettings',10)
  assert f.scalar(g,b'seed',4,'>q')==seed
  assert not f.scalar(g,b'generate_features',1,'>b')
  for (cx,cz),digest in sorted(expected.items()):
   rx,rz=f.region_key(cx,cz);name=f'r.{rx}.{rz}.mca'
   if name not in regions:
    raw=(world/'region'/name).read_bytes();regions[name]=f.Region(raw);rhash[name]=hashlib.sha256(raw).hexdigest()
   data=regions[name].chunk(cx,cz);_,doc=f.decode(data);assert f.val(doc,b'Status',8)==b'minecraft:full'
   assert not f.val(doc,b'block_entities',9)[1], 'unsupported saved BE'
   sec={};bio={}
   for sv in f.val(doc,b'sections',9)[1]:
    sy=f.ybyte(sv)
    if b'block_states' in sv:
     p,seq=f.ids(f.val(sv,b'block_states',10));sec[sy]=([parse_state(v) for v in p],seq)
    if b'biomes' in sv:
     b=f.val(sv,b'biomes',10);typ,pal=f.val(b,b'palette',9);assert typ==8 and pal
     bp=[v.decode() for v in pal];bseq=[0]*64 if len(bp)==1 else f.unpack(f.val(b,b'data',12),max(1,(len(bp)-1).bit_length()),64)
     assert max(bseq)<len(bp);bio[sy]=(bp,bseq)
   def state(x,y,z):
    if y//16 not in sec:return 'minecraft:air'
    pa,seq=sec[y//16];return pa[seq[(y%16)*256+z*16+x]]
   h=hashlib.sha256();token(h,'wwl-semantic-chunk/v1');token(h,'minecraft:overworld');h.update(struct.pack('>iiii',cx,cz,-64,319))
   for y in range(-64,320):
    for z in range(16):
     for x in range(16):token(h,state(x,y,z))
   for q in range(-16,80):
    bp,bs=bio[q//4]
    for z in range(4):
     for x in range(4):token(h,bp[bs[x+4*z+16*(q%4)]])
   h.update(struct.pack('>i',0));actual=h.hexdigest()
   assert actual==digest, f'cold FULL states/biomes changed after publication {(cx,cz)} expected={digest} actual={actual}'
   semantics[f'{cx},{cz}']=actual
   if cz==22 and cx in (-21,-20):
    cols=[]
    for z in range(16):
     for x in range(16):
      for y in range(319,-65,-1):
       st=state(x,y,z)
       if st not in ('minecraft:air','minecraft:cave_air','minecraft:void_air'):
        cols.append([x,z,y,st]);break
    assert len(cols)==256;top[f'{cx},{cz}']={'columns':cols}
  for name,h in rhash.items():assert hashlib.sha256((world/'region'/name).read_bytes()).hexdigest()==h
 assert len(top)==2 and len(semantics)==3
 print('Cold exact full semantic hashes after actual client publication and later exploration:',semantics)
 return {'schema_version':1,'world_seed':seed,'profile_bounds':[-336,-305,352,367],
  'top_block_map_provenance':'Actual cold FULL public WWL two-chunk fixture, nonzero terrain grade, confirmed pavilion and native registered spruce with exact retained leaf tick group, player-view generated; not full Firstlight city',
  'snapshot_sha256':hashlib.sha256(json.dumps(semantics,sort_keys=True).encode()).hexdigest(),'sampled_columns':512,'chunks':top}
