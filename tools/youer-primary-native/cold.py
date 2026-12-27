"""Minimal read-only Java Anvil/NBT verification for public two-chunk probe."""
import pathlib,io,struct,zlib,gzip,hashlib
def decode(data):
 f=io.BytesIO(data)
 def num(fmt):return struct.unpack('>'+fmt,f.read(struct.calcsize('>'+fmt)))[0]
 def string():return f.read(num('H')).decode()
 def val(t):
  if t==1:return num('b')
  if t==2:return num('h')
  if t==3:return num('i')
  if t==4:return num('q')
  if t==5:return num('f')
  if t==6:return num('d')
  if t==7:return f.read(num('i'))
  if t==8:return string()
  if t==9:
   k=num('B');return [val(k) for _ in range(num('i'))]
  if t==10:
   d={}
   while (k:=num('B')):
    key=string();d[key]=val(k)
   return d
  if t==11:return [num('i') for _ in range(num('i'))]
  if t==12:return [num('q') for _ in range(num('i'))]
  raise ValueError(t)
 assert num('B')==10;string();return val(10)
def chunk(world,cx,cz):
 path=world/'region'/f'r.{cx//32}.{cz//32}.mca';raw=path.read_bytes();idx=((cx&31)+32*(cz&31))*4
 off=int.from_bytes(raw[idx:idx+3],'big')*4096;assert off>=8192
 n=int.from_bytes(raw[off:off+4],'big');typ=raw[off+4];assert typ in (1,2,3)
 payload=raw[off+5:off+4+n];data=gzip.decompress(payload) if typ==1 else zlib.decompress(payload) if typ==2 else payload
 d=decode(data);assert d['Status']=='minecraft:full' and d['xPos']==cx and d['zPos']==cz
 return d,hashlib.sha256(data).hexdigest()
def state(d,x,y,z):
 for sec in d['sections']:
  if sec['Y']!=y//16:continue
  bs=sec.get('block_states')
  if not bs:return 'minecraft:air'
  pal=bs['palette']
  if len(pal)==1:return pal[0]['Name']
  n=max(4,(len(pal)-1).bit_length());per=64//n;i=(y&15)*256+z*16+x;word=bs['data'][i//per]&((1<<64)-1)
  return pal[(word>>(n*(i%per)))&((1<<n)-1)]['Name']
 return 'minecraft:air'
def check(world,plan):
 level=decode(gzip.decompress((world/'level.dat').read_bytes()))['Data'];assert level['WorldGenSettings']['seed']==123
 states={};hashes={}
 for key,c in plan['chunks'].items():
  cx,cz=map(int,key.split(','));d,sha=chunk(world,cx,cz);hashes[key]=sha;out={}
  for x,z,X,Z,y in c['grade_columns']:
   for a in range(x,X+1):
    for b in range(z,Z+1):
     s=state(d,a,y,b);assert s=='minecraft:polished_andesite',(key,a,y,b,s);out[f'{a},{y},{b}']=s
  for x,y,z,X,Y,Z,want in c['operations']:
   for a in range(x,X+1):
    for b in range(y,Y+1):
     for k in range(z,Z+1):
      s=state(d,a,b,k);assert s==want,(key,a,b,k,s,want);out[f'{a},{b},{k}']=s
  assert len(out)==27
  states[key]=out
 return {'full_chunks':len(states),'verified_blocks':sum(map(len,states.values())),'states':states,'native_chunk_nbt_sha256':hashes}
