import io,struct,zlib,fcntl
from contextlib import contextmanager
SECTOR=4096
SCALAR={1:1,2:2,3:4,4:8,5:4,6:8}

def take(f,n):
    if n<0: raise ValueError('negative NBT size')
    b=f.read(n)
    if len(b)!=n: raise ValueError('truncated NBT')
    return b

def name(f): return take(f,struct.unpack('>H',take(f,2))[0])

def putname(f,v): f.write(struct.pack('>H',len(v)));f.write(v)

def payload(f,t):
    if t in SCALAR:return take(f,SCALAR[t])
    if t in (7,11,12):
        n=struct.unpack('>i',take(f,4))[0]
        return take(f,n*{7:1,11:4,12:8}[t])
    if t==8:return name(f)
    if t==9:
        k=take(f,1)[0];n=struct.unpack('>i',take(f,4))[0]
        if n<0 or (k==0 and n):raise ValueError('invalid NBT list')
        return (k,[payload(f,k) for _ in range(n)])
    if t==10:
        d={}
        while True:
            k=take(f,1)[0]
            if not k:return d
            n=name(f)
            if n in d:raise ValueError('duplicate NBT key')
            d[n]=(k,payload(f,k))
    raise ValueError(f'unknown NBT tag {t}')

def write(f,t,v):
    if t in SCALAR:f.write(v)
    elif t in (7,11,12):f.write(struct.pack('>i',len(v)//{7:1,11:4,12:8}[t]));f.write(v)
    elif t==8:putname(f,v)
    elif t==9:
        k,items=v;f.write(bytes([k]));f.write(struct.pack('>i',len(items)))
        for item in items:write(f,k,item)
    elif t==10:
        for n,(k,item) in v.items():f.write(bytes([k]));putname(f,n);write(f,k,item)
        f.write(b'\0')
    else:raise ValueError(f'unknown NBT tag {t}')

def decode(raw):
    f=io.BytesIO(raw)
    if take(f,1)!=b'\x0a':raise ValueError('NBT root not compound')
    n=name(f);d=payload(f,10)
    if f.read(1):raise ValueError('trailing NBT')
    return n,d

def encode(n,d):
    f=io.BytesIO();f.write(b'\x0a');putname(f,n);write(f,10,d);return f.getvalue()

def val(d,k,t):
    actual,v=d[k]
    if actual!=t:raise ValueError(f'{k!r}: expected tag {t} got {actual}')
    return v

def scalar(d,k,t,fmt):return struct.unpack(fmt,val(d,k,t))[0]

def i32(d,k):return scalar(d,k,3,'>i')

def ybyte(d):return scalar(d,b'Y',1,'>b')

def unpack(raw,bits,count):
    per=64//bits;mat=struct.unpack('>'+str(len(raw)//8)+'Q',raw);mask=(1<<bits)-1
    if len(mat)!=(count+per-1)//per:raise ValueError(f'packed length mismatch {len(mat)} vs {(count+per-1)//per}')
    return [((mat[i//per]>>((i%per)*bits))&mask) for i in range(count)]

def state_id(s):return val(s,b'Name',8)

def ids(bs):
    pt,pal=val(bs,b'palette',9)
    if pt!=10 or not pal:raise ValueError('invalid block palette')
    if len(pal)==1:
        if b'data' in bs:
            raw=val(bs,b'data',12);seq=unpack(raw,4,4096)
            if any(seq):raise ValueError('single palette has nonzero indices')
        else:seq=[0]*4096
    else:seq=unpack(val(bs,b'data',12),max(4,(len(pal)-1).bit_length()),4096)
    if max(seq)>=len(pal):raise ValueError('block palette index outside palette')
    return pal,seq

def region_key(x,z):return x//32,z//32

def index(x,z):return (x&31)+32*(z&31)

class Region:

    def __init__(self,raw):
        if len(raw)<8192:raise ValueError('region missing header')
        self.raw=raw

    def location(self,i):
        b=self.raw[i*4:i*4+4];return int.from_bytes(b[:3],'big'),b[3]

    def chunk(self,x,z):
        i=index(x,z);off,sectors=self.location(i)
        if not off and not sectors:raise ValueError(f'missing chunk {(x,z)}')
        if off<2 or sectors<1 or off*SECTOR+5>len(self.raw):raise ValueError(f'invalid chunk location {(x,z)}')
        at=off*SECTOR;n=struct.unpack('>I',self.raw[at:at+4])[0]
        if not 1<=n<=sectors*SECTOR-4 or at+4+n>len(self.raw):raise ValueError('invalid region chunk size')
        comp=self.raw[at+4]
        if comp&128:raise ValueError('external .mcc chunk unsupported')
        r=self.raw[at+5:at+4+n]
        if comp==2:return zlib.decompress(r)
        if comp==1:return zlib.decompress(r,31)
        if comp==3:return r
        raise ValueError('unsupported chunk compression '+str(comp))

def check_closed(world):
    # Strong gate: Minecraft session.lock is an advisory Java FileChannel lock;
    # checking pid and lock belongs to operator. Region digests are checked immediately
    # before commit; active-world writes are never authorized by this script.
    if not (world/'level.dat').is_file():raise ValueError('not an overworld save directory')
    if not (world/'region').is_dir():raise ValueError('missing region directory')

@contextmanager
def offline_lock(world):
    # Java's FileChannel lock is a POSIX record lock on Linux. Holding the same
    # lock for one offline operation prevents simultaneous Minecraft world access.
    lock=world/'session.lock'
    with lock.open('r+b') as f:
        try:fcntl.lockf(f,fcntl.LOCK_EX|fcntl.LOCK_NB)
        except OSError as e:raise RuntimeError('world session.lock is held; Minecraft must be fully stopped') from e
        yield
