"""Unified city + engineered shore connector terrain solve, exact outer donor.
Global fixed-anchor Lipschitz envelope, never independent chunk/path smoothing.
"""
import json,math,sys,pathlib,hashlib,collections,argparse,heapq
from array import array
from global_apron import edt
from feature_plan import organic_weight
def solve(m,city,donor,shore,shore_bounds,feature_pins=()):
 x0,x1,z0,z1=m['city_bounds'];width=m['rules']['transition_width'];seed=m['world_seed']
 sx0,sx1,sz0,sz1=shore_bounds if shore else (x0,x1,z0,z1)
 xmin,xmax,zmin,zmax=min(x0-width,sx0),max(x1+width,sx1),min(z0-width,sz0),max(z1+width,sz1)
 w=xmax-xmin+1;h=zmax-zmin+1
 idx=lambda x,z:(z-zmin)*w+x-xmin
 xy=lambda i:(xmin+i%w,zmin+i//w)
 def adj(i):
  x=i%w;z=i//w
  return tuple(n for n in (i-1 if x else -1,i+1 if x+1<w else -1,i-w if z else -1,i+w if z+1<h else -1) if n>=0)
 def raster(chunks):
  g={};protected=set();wet=set()
  for k,c in chunks.items():
   cx,cz=map(int,k.split(','))
   for x,z,X,Z,y in c['grade_columns']:
    for xx in range(x,X+1):
     for zz in range(z,Z+1):g[idx(cx*16+xx,cz*16+zz)]=y
   for x,y,z,X,Y,Z,state in c['operations']:
    for xx in range(x,X+1):
     for zz in range(z,Z+1):
      i=idx(cx*16+xx,cz*16+zz);protected.add(i)
      if state.startswith('minecraft:water'):wet.add(i)
  protected.update(g);return g,protected,wet
 cg,cp,cw=raster(city['chunks']);sg,sp,sw=raster(shore)
 if set(cg)&set(sg):raise ValueError('city and shore grade ownership overlaps')
 protected=cp|sp;ca=set(cg)-cw;sa=set(sg)-sw
 if not ca:raise ValueError('no city dry anchor')
 cd,cn=edt(w,h,ca);sd,sn=edt(w,h,sa) if sa else (None,None)
 # Enclosed natural pockets remain unchanged; city flood ignores separately planned shoreline.
 external=bytearray(w*h);q=collections.deque()
 for i in list(range(w))+list(range((h-1)*w,h*w))+[z*w+k for z in range(1,h-1) for k in (0,w-1)]:
  if i not in ca and not external[i]:external[i]=1;q.append(i)
 while q:
  i=q.popleft()
  for n in adj(i):
   if n not in ca and not external[n]:external[n]=1;q.append(n)
 native={}
 for k,c in donor['chunks'].items():
  cx,cz=map(int,k.split(','))
  for x,z,y,*_ in c['columns']:
   X,Z=cx*16+x,cz*16+z
   if xmin<=X<=xmax and zmin<=Z<=zmax:native[idx(X,Z)]=y
 if len(native)!=w*h:raise ValueError('donor does not cover combined domain')
 reserve=m['rules']['city'].get('natural_reserve_bounds')
 def inreserve(x,z):return reserve and reserve[0]<=x<=reserve[1] and reserve[2]<=z<=reserve[3]
 target={};dists={};shore_only=set();fixed={**cg,**sg}
 for i in range(w*h):
  if i in protected:continue
  x,z=xy(i);n=native[i];dc=math.sqrt(cd[i]);wc=0;ws=0;ds=math.inf
  if external[i] and 0<dc<width:wc=1-organic_weight(seed,x,z,dc,width)
  if sa and sx0<x<sx1 and sz0<z<sz1 and not inreserve(x,z):
   ds=math.sqrt(sd[i])
   if 0<ds<24:
    edge=min(x-sx0,sx1-x,z-sz0,sz1-z)
    e=min(1,edge/12);edge_fade=e*e*(3-2*e)
    ws=(1-organic_weight(seed^0x53484F5245,x,z,ds,24))*edge_fade
  if wc<=0 and ws<=0:continue
  # Strongest influence sets amount of deviation from original natural terrain;
  # weighted city/shore anchors choose one coherent desired grade where both meet.
  a=cg[cn[i]] if wc else 0;b=sg[sn[i]] if ws else 0
  strength=max(wc,ws);anchor=(wc*a+ws*b)/(wc+ws)
  target[i]=math.floor(n+(anchor-n)*strength+0.5)
  # Aesthetic distance is city-wall distance only, not the shore connector influence.
  dists[i]=min(width,dc)
  if not wc:shore_only.add(i)
 # Existing stable native feature reservation columns at outer apron are fixed
 # donor terrain anchors, not additional writes. Terrain remains authorized only
 # in the original approved domain; any conflicts are reported by global solve.
 pinned=[]
 for x,z,y in feature_pins:
  if not(xmin<=x<=xmax and zmin<=z<=zmax):raise ValueError("native feature pin outside approved envelope")
  i=idx(x,z)
  if i in fixed or i not in target or native[i]!=y:raise ValueError("native feature pin overlaps fixed plan or wrong donor")
  target.pop(i);fixed[i]=y;pinned.append(i)
 def val(i):return fixed.get(i,native[i])
 def limit(i,j):
  orig=abs(native[i]-native[j])
  # Native relief at fixed envelope boundaries is not artificially flattened.
  if i not in target or j not in target:
   f=j if i in target else i
   if f in sg:return max(2,min(4,orig))
   if f not in fixed:return max(2,orig)
  if min(dists.get(i,0),dists.get(j,0))>=width*.75:return max(2,orig)
  return 2
 # Fixed source values bound every reachable mutable node by graph shortest distance.
 def envelope(seeds,upper):
  v={};heap=[]
  def push(i,y):
   if i not in v or (y<v[i] if upper else y>v[i]):
    v[i]=y;heapq.heappush(heap,(y if upper else -y,i))
  for i,y in seeds:push(i,y)
  while heap:
   q,i=heapq.heappop(heap);y=q if upper else -q
   if v[i]!=y:continue
   for j in adj(i):
    if j in target:push(j,y+limit(i,j) if upper else y-limit(i,j))
  return v
 loSeeds=[];hiSeeds=[]
 for i in target:
  for j in adj(i):
   if j not in target:loSeeds.append((i,val(j)-limit(i,j)));hiSeeds.append((i,val(j)+limit(i,j)))
 lo=envelope(loSeeds,False);hi=envelope(hiSeeds,True)
 conflicts={i for i in target if lo.get(i,-10000)>hi.get(i,10000)}
 desired={i:(math.floor((lo[i]+hi[i])/2+0.5) if i in lo and i in hi and lo[i]>hi[i] else max(lo.get(i,-10000),min(hi.get(i,10000),y))) for i,y in target.items()}
 # Project desired field using both global Lipschitz envelopes; average remains Lipschitz.
 lower=envelope(desired.items(),False);upper=envelope(desired.items(),True)
 target={i:max(lo.get(i,-10000),min(hi.get(i,10000),math.floor((lower[i]+upper[i])/2+0.5))) if i not in conflicts else math.floor((lower[i]+upper[i])/2+0.5) for i in desired}
 failures=[]
 for i,v in target.items():
  for j in adj(i):
   z=target.get(j,val(j))
   if abs(v-z)>limit(i,j) and (j not in target or i<j):failures.append([*xy(i),v,*xy(j),z,limit(i,j)])
 cols=[[x,z,native[i],target[i],round(dists[i],6)] for i in sorted(target) for x,z in [xy(i)]]
 return {'schema_version':2,'world_seed':seed,'city_bounds':m['city_bounds'],'shoreline_bounds':list(shore_bounds) if shore else None,'transition_width':width,'profile_bounds':donor['profile_bounds'],'column_schema':['x','z','native_ground_y','final_ground_y','distance_to_city_anchor'],'columns':cols,'audit':{'apron_columns':len(cols),'native_feature_pinned_columns':len(pinned),'shore_connector_columns':len(shore_only),'changed_columns':sum(v[2]!=v[3] for v in cols),'city_overlap':sum(i in cg for i in target),'shore_overlap':sum(i in sg for i in target),'outer_unchanged':True,'fixed_anchor_conflicts':len(conflicts),'conflict_examples':[[*xy(i),lo[i],hi[i]] for i in sorted(conflicts)[:20]],'remaining_artificial_face_jumps_over_allowed_native_relief':len(failures),'jump_examples':failures[:20]}}
def main():
 a=argparse.ArgumentParser();a.add_argument('manifest',type=pathlib.Path);a.add_argument('city_ops',type=pathlib.Path);a.add_argument('donor',type=pathlib.Path);a.add_argument('output',type=pathlib.Path);a.add_argument('--shore',type=pathlib.Path,required=True);a.add_argument('--shore-resolved',type=pathlib.Path,required=True);a.add_argument('--feature-pins',type=pathlib.Path);p=a.parse_args()
 def load(q):return json.loads(q.read_bytes())
 def sha(q):return hashlib.sha256(q.read_bytes()).hexdigest()
 m=load(p.manifest);city=load(p.city_ops);d=load(p.donor);shore=load(p.shore);s=load(p.shore_resolved)
 if m['world_seed']!=d['world_seed'] or m['world_seed']!=s['world_seed'] or m['city_operations_sha256']!=sha(p.city_ops) or s['source_city_ops_sha256']!=sha(p.city_ops) or s['donor_profile_sha256']!=sha(p.donor):raise ValueError('source digest mismatch')
 pin_doc=load(p.feature_pins) if p.feature_pins else {};pins=pin_doc.get('columns',[]);out=solve(m,city,d,shore,s['shoreline_bounds'],pins);out['native_preserved_feature_ids']=pin_doc.get('qualified_features',[]);out.update({'manifest_sha256':sha(p.manifest),'city_ops_sha256':sha(p.city_ops),'donor_profile_sha256':sha(p.donor),'shoreline_chunks_sha256':sha(p.shore),'shoreline_resolved_sha256':sha(p.shore_resolved),'feature_anchor_pins_sha256':sha(p.feature_pins) if p.feature_pins else None})
 raw=(json.dumps(out,separators=(',',':'),sort_keys=True)+'\n').encode();p.output.write_bytes(raw);print(out['audit'],'sha',hashlib.sha256(raw).hexdigest())
if __name__=='__main__':main()
