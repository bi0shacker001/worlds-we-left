import hashlib,struct,pathlib
import native_nbt as f
def token(h,s):
 b=s.encode();h.update(struct.pack('>i',len(b)));h.update(b)
def state_name(p):
 n=f.state_id(p).decode();props={k.decode():v.decode() for k,(_,v) in p.get(b'Properties',(10,{}))[1].items()}
 return n+('['+','.join(f'{k}={v}' for k,v in sorted(props.items()))+']' if props else '')
def hash_full(world,cx,cz):
 name=f'r.{cx//32}.{cz//32}.mca';path=world/'region'/name;raw=path.read_bytes();region=f.Region(raw);_,d=f.decode(region.chunk(cx,cz))
 assert f.val(d,b'Status',8)==b'minecraft:full'
 h=hashlib.sha256();h.update(struct.pack('>ii',cx,cz));sec={};bio={}
 for sv in f.val(d,b'sections',9)[1]:
  sy=f.ybyte(sv)
  if b'block_states' in sv:
   p,seq=f.ids(f.val(sv,b'block_states',10));sec[sy]=([state_name(v) for v in p],seq)
  if b'biomes' in sv:
   b=f.val(sv,b'biomes',10);typ,pal=f.val(b,b'palette',9);assert typ==8 and pal
   bp=[v.decode() for v in pal];seq=[0]*64 if len(bp)==1 else f.unpack(f.val(b,b'data',12),max(1,(len(bp)-1).bit_length()),64);bio[sy]=(bp,seq)
 for y in range(-64,320):
  for z in range(16):
   for x in range(16):
    if y//16 not in sec:token(h,'minecraft:air')
    else:
     pa,seq=sec[y//16];token(h,pa[seq[(y%16)*256+z*16+x]])
 for q in range(-16,80):
  bp,bs=bio[q//4]
  for z in range(4):
   for x in range(4):token(h,bp[bs[x+4*z+16*(q%4)]])
 assert path.read_bytes()==raw
 return h.hexdigest()
def verify(donor,target,target_hash):
 f.check_closed(donor);f.check_closed(target)
 with f.offline_lock(donor),f.offline_lock(target):
  for z in range(151,154):
   for x in range(63,66):
    if (x,z)==(64,152):continue
    a=hash_full(donor,x,z);b=hash_full(target,x,z);assert a==b,f'old cold semantic changed {(x,z)}'
  assert hash_full(target,64,152)==target_hash,'target cold semantic differs from actual FULL'
 print('Independent post-stop old8 and conditioned target block/biome semantics exact')
