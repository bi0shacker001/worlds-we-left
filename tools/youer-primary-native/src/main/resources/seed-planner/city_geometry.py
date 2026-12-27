"""Pure Python geometry and canonical serialization; no external/private paths."""
import hashlib,json
N=((1,0),(-1,0),(0,1),(0,-1))
D={'east':(1,0),'west':(-1,0),'north':(0,-1),'south':(0,1)}
def cells(v): return set(map(tuple,v))
def rect(b):
 x,X,z,Z=b
 return {(a,c) for a in range(x,X+1) for c in range(z,Z+1)}
def adj(p): return [(p[0]+a,p[1]+b) for a,b in N]
def span(c, r=1):
 x,z=c
 return {(x+a,z+b) for a in range(-r,r+1) for b in range(-r,r+1)}
def stable(seed,*parts):
 return int.from_bytes(hashlib.sha256(('wwl/curves/v1/'+str(seed)+'/'+ '/'.join(map(str,parts))).encode()).digest()[:8],'big')
def walk(a,b):
 """Balanced raster, not greedy axis-first. Four-connected by construction."""
 x,z=a;X,Z=b;dx=X-x;dz=Z-z;nx=abs(dx);nz=abs(dz);ix=iz=0;v=[a]
 while (ix,iz)!=(nx,nz):
  if ix<nx and (iz==nz or (ix+.5)/nx<=(iz+.5)/nz):
   x+=1 if dx>0 else -1;ix+=1
  else:z+=1 if dz>0 else -1;iz+=1
  v.append((x,z))
 return v
def brush(path):return {(x+i,z+j) for x,z in path for i in (0,1) for j in (0,1)}
def perimeter(core):return {q for p in core for q in adj(p) if q not in core}
def connected(c):
 seen={next(iter(c))};todo=list(seen)
 for p in todo:
  for q in adj(p):
   if q in c and q not in seen:seen.add(q);todo.append(q)
 return len(seen)==len(c)

def canonical(d):return (json.dumps(d,sort_keys=True,separators=(',',':'))+'\n').encode()
def sha(b):return hashlib.sha256(b).hexdigest()
