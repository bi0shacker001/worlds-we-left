"""Cold independent actual saved city and baseline context map, no world export."""
import base64,gzip,hashlib,json,struct
import native_nbt as f
def token(h,s):
 b=s.encode();h.update(struct.pack('>i',len(b)));h.update(b)
def state_name(p):
 n=f.state_id(p).decode();props={k.decode():v.decode() for k,(_,v) in p.get(b'Properties',(10,{}))[1].items()}
 return n+('['+','.join(f'{k}={v}' for k,v in sorted(props.items()))+']' if props else '')
def verify(world,observed,seed,preflight,physical_drift):
 expected={tuple(map(int,k.split(','))):v['block_digest'] for k,v in preflight['chunks'].items()};assert set(observed)==set(expected)
 cold_expected_drift=[];cold_observed_drift=[];cold_protected_drift=[];unexpected_be=[];
 f.check_closed(world);regions={};rhash={};top={};verified={}
 X0=min(x for x,z in expected);X1=max(x for x,z in expected);Z0=min(z for x,z in expected);Z1=max(z for x,z in expected)
 with f.offline_lock(world):
  _,lv=f.decode(gzip.decompress((world/'level.dat').read_bytes()))
  g=f.val(f.val(lv,b'Data',10),b'WorldGenSettings',10);assert f.scalar(g,b'seed',4,'>q')==seed and not f.scalar(g,b'generate_features',1,'>b')
  for z in range(Z0,Z1+1):
   for x in range(X0,X1+1):
    rx,rz=f.region_key(x,z);name=f'r.{rx}.{rz}.mca'
    if name not in regions:
     raw=(world/'region'/name).read_bytes();regions[name]=f.Region(raw);rhash[name]=hashlib.sha256(raw).hexdigest()
    _,doc=f.decode(regions[name].chunk(x,z))
    assert f.val(doc,b'Status',8)==b'minecraft:full'
    if f.val(doc,b'block_entities',9)[1]:unexpected_be.append([x,z])
    sec={};bio={}
    for sv in f.val(doc,b'sections',9)[1]:
     sy=f.ybyte(sv)
     if b'block_states' in sv:
      p,seq=f.ids(f.val(sv,b'block_states',10));sec[sy]=([state_name(v) for v in p],seq)
     if b'biomes' in sv:
      b=f.val(sv,b'biomes',10);typ,pal=f.val(b,b'palette',9);assert typ==8 and pal
      bp=[v.decode() for v in pal];seq=[0]*64 if len(bp)==1 else f.unpack(f.val(b,b'data',12),max(1,(len(bp)-1).bit_length()),64);bio[sy]=(bp,seq)
    def state(lx,y,lz):
     if y//16 not in sec:return 'minecraft:air'
     pa,seq=sec[y//16];return pa[seq[(y%16)*256+lz*16+lx]]
    if (x,z) in expected:
     h=hashlib.sha256();h.update(struct.pack('>ii',x,z))
     for y in range(-64,320):
      for lz in range(16):
       for lx in range(16):token(h,state(lx,y,lz))
     for q in range(-16,80):
      bp,bs=bio[q//4]
      for lz in range(4):
       for lx in range(4):token(h,bp[bs[lx+4*lz+16*(q%4)]])
     digest=h.hexdigest();verified[f'{x},{z}']=digest
     if digest!=expected[x,z]:cold_expected_drift.append([x,z])
     if digest!=observed[x,z]:cold_observed_drift.append([x,z])
     v=preflight['chunks'][f'{x},{z}'];p=hashlib.sha256();p.update(struct.pack('>ii',x,z))
     for off,byte in enumerate(base64.b64decode(v['protected_mask'])):
      if not byte:continue
      for bit in range(8):
       if byte&(1<<bit):
        i=off*8+bit;p.update(struct.pack('>i',i));token(p,state(i%16,i//256-64,i//16%16))
     for q in range(-16,80):
      bp,bs=bio[q//4]
      for lz in range(4):
       for lx in range(4):token(p,bp[bs[lx+4*lz+16*(q%4)]])
     if p.hexdigest()!=v['protected_digest']:cold_protected_drift.append([x,z])
    cols=[]
    for lz in range(16):
     for lx in range(16):
      for y in range(319,-65,-1):
       s=state(lx,y,lz)
       if s not in ('minecraft:air','minecraft:cave_air','minecraft:void_air'):
        cols.append([lx,lz,y,s]);break
    assert len(cols)==256
    top[f'{x},{z}']={'columns':cols,'city_managed':(x,z) in expected}
  for name,h in rhash.items():assert hashlib.sha256((world/'region'/name).read_bytes()).hexdigest()==h
 assert len(verified)==len(expected)
 audit={'physical_drift_chunks':len(physical_drift),'physical_drift_blocks':sum(v['blocks'] for v in physical_drift.values()),'physical_authored_drift_blocks':sum(v['authored'] for v in physical_drift.values()),'physical_biome_drift_samples':sum(v['biomes'] for v in physical_drift.values()),'physical_unclassified_drift_blocks':sum(v['unsupported'] for v in physical_drift.values()),'cold_expected_drift_chunks':cold_expected_drift,'cold_observed_drift_chunks':cold_observed_drift,'cold_protected_drift_chunks':cold_protected_drift,'unexpected_BE_chunks':unexpected_be}
 exact=not cold_expected_drift and not cold_observed_drift and not cold_protected_drift and not unexpected_be and not physical_drift
 audit['cold_exact']=exact;audit['cold_protected_exact']=not cold_protected_drift and not unexpected_be and not audit['physical_authored_drift_blocks'] and not audit['physical_biome_drift_samples']
 result={'schema_version':1,'world_seed':seed,'source_kind':'actual-native-wwl-surface-city-offline' if exact else 'actual-native-wwl-surface-city-rejected-diagnostic','profile_bounds':[X0*16,X1*16+15,Z0*16,Z1*16+15],
  'top_block_map_provenance':('Actual cold saved public WWL surface city; exact cold accepted pre-publication, no gameplay' if exact else 'Actual cold saved public WWL surface city diagnostic — REJECTED exact native state acceptance; NOT deployable')+'; native feature-disabled context, no typed block entities or player admission',
  'snapshot_sha256':hashlib.sha256(json.dumps(verified,sort_keys=True).encode()).hexdigest(),'sampled_columns':len(top)*256,'chunks':top}
 return result,audit
