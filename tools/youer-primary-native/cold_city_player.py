"""Separate stopped-world decoder: exact authored protected cells + all biome quarts."""
import base64,gzip,hashlib,json,struct
import native_nbt as f
def token(h,s):
 b=s.encode();h.update(struct.pack('>i',len(b)));h.update(b)
def state_name(p):
 n=f.state_id(p).decode();props={k.decode():v.decode() for k,(_,v) in p.get(b'Properties',(10,{}))[1].items()}
 return n+('['+','.join(f'{k}={v}' for k,v in sorted(props.items()))+']' if props else '')
def verify(world,evidence,commits,seed):
 f.check_closed(world);regions={};rhash={};actual={}
 with f.offline_lock(world):
  _,lv=f.decode(gzip.decompress((world/'level.dat').read_bytes()));g=f.val(f.val(lv,b'Data',10),b'WorldGenSettings',10)
  assert f.scalar(g,b'seed',4,'>q')==seed and not f.scalar(g,b'generate_features',1,'>b')
  for (x,z),c in sorted(commits.items()):
   pin=json.loads((evidence/f'c.{x}.{z}.json').read_text());assert pin['digest']==c['protected'] and pin['native_marks']==c['marks']
   mask=int.from_bytes(base64.b64decode(pin['mask']),byteorder='little');assert mask and mask.bit_length()<=98304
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
   rawmask=base64.b64decode(pin['mask'])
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
 return hashlib.sha256(json.dumps(actual,sort_keys=True).encode()).hexdigest()
