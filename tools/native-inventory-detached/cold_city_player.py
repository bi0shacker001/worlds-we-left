"""Separate stopped-world decoder: exact authored protected cells + all biome quarts."""
import base64,gzip,hashlib,json,struct,re
import native_nbt as f
def token(h,s):
 b=s.encode();h.update(struct.pack('>i',len(b)));h.update(b)
def state_name(p):
 n=f.state_id(p).decode();props={k.decode():v.decode() for k,(_,v) in p.get(b'Properties',(10,{}))[1].items()}
 return n+('['+','.join(f'{k}={v}' for k,v in sorted(props.items()))+']' if props else '')
def protected_mask(pin,commit,coord,seed,plan_raw=None,journal_raw=None):
 """An empty mask is not a wildcard: it needs an explicit, independently
 pinned native-only apron proof; every authored scope remains nonempty."""
 raw=base64.b64decode(pin['mask'],validate=True)
 mask=int.from_bytes(raw,byteorder='little')
 assert mask.bit_length()<=98304 and len(raw)<=12288
 if mask:
  assert pin.get('native_only_apron',False) is False
  return raw
 assert raw==b'' and pin.get('native_only_apron') is True
 assert plan_raw is not None and journal_raw is not None
 plan=json.loads(plan_raw);assert plan['stage']=='coarse-reserved' and plan['world_seed']==seed
 # Only adapter-added apron slices may be empty; fixed/operation-bearing
 # plan chunks cannot become native-only. Ordinary demand target membership
 # was already verified against the exact whole plan before this cold pass.
 x,z=coord;assert f'{x},{z}' not in plan['chunks']
 expected=[hashlib.sha256(plan_raw).hexdigest(),pin['source_pin'],pin['prepared_semantic_digest'],pin['digest']]
 assert all(re.fullmatch(r'[0-9a-f]{64}',v) for v in expected)
 buf=journal_raw;rawjournal=buf[:-32]
 assert 48<=len(buf)<=2048 and hashlib.sha256(rawjournal).digest()==buf[-32:]
 assert struct.unpack_from('>iiii',rawjournal)==(0x57574c4a,1,x,z)
 at=16;fields=[]
 for _ in range(5):
  n=struct.unpack_from('>H',rawjournal,at)[0];at+=2;fields.append(rawjournal[at:at+n].decode('ascii'));at+=n
 assert len(rawjournal)-at==16 and fields==expected+['COMMITTED']
 assert pin['digest']==commit['scope']==commit['protected']
 if not any(commit[k] for k in ('marks','changes','ticks','gravity','falling')):
  assert pin['prepared_semantic_digest']==commit['actual']
 return raw

def verify(world,evidence,commits,seed):
 f.check_closed(world);regions={};rhash={};actual={};native_only=0;plan_raw=None
 with f.offline_lock(world):
  _,lv=f.decode(gzip.decompress((world/'level.dat').read_bytes()));g=f.val(f.val(lv,b'Data',10),b'WorldGenSettings',10)
  assert f.scalar(g,b'seed',4,'>q')==seed and not f.scalar(g,b'generate_features',1,'>b')
  for (x,z),c in sorted(commits.items()):
   pin=json.loads((evidence/f'c.{x}.{z}.json').read_text());assert pin['digest']==c['protected'] and pin['native_marks']==c['marks']
   if pin.get('native_only_apron') is True:
    if plan_raw is None:plan_raw=(world/'wwl-generated-city.json').read_bytes()
    journal_raw=(evidence.parent/'publication-ledger'/f'c.{x}.{z}.wwlj').read_bytes()
   else:journal_raw=None
   rawmask=protected_mask(pin,c,(x,z),seed,plan_raw,journal_raw)
   if not rawmask:native_only+=1
   name=f'r.{x//32}.{z//32}.mca'
   if name not in regions:
    raw=(world/'region'/name).read_bytes();regions[name]=f.Region(raw);rhash[name]=hashlib.sha256(raw).hexdigest()
   _,doc=f.decode(regions[name].chunk(x,z));assert f.val(doc,b'Status',8)==b'minecraft:full' and not f.val(doc,b'block_entities',9)[1]
   sec={};bio={}
   for sv in f.val(doc,b'sections',9)[1]:
    sy=f.ybyte(sv)
    if b'block_states' in sv:
     pa,seq=f.ids(f.val(sv,b'block_states',10));sec[sy]=([state_name(v) for v in pa],seq)
    if b'biomes' in sv:
     b=f.val(sv,b'biomes',10);typ,pal=f.val(b,b'palette',9);assert typ==8 and pal
     bp=[v.decode() for v in pal];seq=[0]*64 if len(bp)==1 else f.unpack(f.val(b,b'data',12),max(1,(len(bp)-1).bit_length()),64);bio[sy]=(bp,seq)
   def state(i):
    y=i//256-64;lx=i%16;lz=i//16%16
    if y//16 not in sec:return 'minecraft:air'
    pa,seq=sec[y//16];return pa[seq[(y%16)*256+lz*16+lx]]
   h=hashlib.sha256();h.update(struct.pack('>ii',x,z))
   # Iterate indices in increasing order matching Java BitSet.
   for off,v in enumerate(rawmask):
    if not v:continue
    for bit in range(8):
     if v&(1<<bit):
      i=off*8+bit;h.update(struct.pack('>i',i));token(h,state(i))
   for q in range(-16,80):
    bp,bs=bio[q//4]
    for lz in range(4):
     for lx in range(4):token(h,bp[bs[lx+4*lz+16*(q%4)]])
   actual[f'{x},{z}']=h.hexdigest();assert h.hexdigest()==pin['digest'],f'cold authored protected geometry/biome drift {(x,z)}'
  for n,h in rhash.items():assert hashlib.sha256((world/'region'/n).read_bytes()).hexdigest()==h
 assert len(actual)==len(commits)
 print("WWL COLD NATIVE-ONLY VERIFIED",native_only,"of",len(actual),"full scopes and all biome quarts",flush=True)
 return hashlib.sha256(json.dumps(actual,sort_keys=True).encode()).hexdigest()
