"""Frozen exact city grade -> organic terrain apron, independent of chunk arrival.
Optional shoreline masks are protected; shore bank solve owns its exact planned terrain.
No writes or live sampling. The final field feeds feature locator before placements.
"""
import json,math,sys,pathlib,hashlib,collections,argparse
from array import array
from feature_plan import organic_weight
INF=1_000_000_000
def edt(w,h,anchors):
 horizontal=array('i',[INF])*(w*h);hi=array('i',[-1])*(w*h)
 for z in range(h):
  last=-1
  for x in range(w):
   i=z*w+x
   if i in anchors:last=x
   if last>=0:horizontal[i]=(x-last)**2;hi[i]=z*w+last
  last=w
  for x in range(w-1,-1,-1):
   i=z*w+x
   if i in anchors:last=x
   if last<w and (last-x)**2<horizontal[i]:horizontal[i]=(last-x)**2;hi[i]=z*w+last
 dist=array('i',[INF])*(w*h);nearest=array('i',[-1])*(w*h)
 for x in range(w):
  v=[];br=[]
  for q in range(h):
   fq=horizontal[q*w+x]
   if fq>=INF:continue
   while v:
    p=v[-1];s=(fq+q*q-horizontal[p*w+x]-p*p)/(2*(q-p))
    if s>br[-1]:break
    v.pop();br.pop()
   v.append(q);br.append(s if len(v)>1 else -math.inf)
  if not v:continue
  p=0
  for z in range(h):
   while p+1<len(v) and br[p+1]<z:p+=1
   q=v[p];dist[z*w+x]=horizontal[q*w+x]+(z-q)**2;nearest[z*w+x]=hi[q*w+x]
 return dist,nearest
def field(manifest,city,donor,shore=None):
 bounds=manifest['city_bounds'];width=manifest['rules']['transition_width'];seed=manifest['world_seed'];x0,x1,z0,z1=bounds
 xmin,xmax,zmin,zmax=x0-width,x1+width,z0-width,z1+width;w=xmax-xmin+1;h=zmax-zmin+1
 idx=lambda x,z:(z-zmin)*w+x-xmin
 xy=lambda i:(xmin+i%w,zmin+i//w)
 anchor={};protected=set();wet=set()
 for k,c in city['chunks'].items():
  cx,cz=map(int,k.split(','))
  for x,z,X,Z,y in c['grade_columns']:
   for a in range(x,X+1):
    for b in range(z,Z+1):anchor[idx(cx*16+a,cz*16+b)]=y
  for x,y,z,X,Y,Z,state in c['operations']:
   for a in range(x,X+1):
    for b in range(z,Z+1):
     p=idx(cx*16+a,cz*16+b);protected.add(p)
     if state.startswith('minecraft:water') and y<=manifest['city_grade_y']:wet.add(p)
 protected.update(anchor)
 anchors=set(anchor)-wet
 shoregrade={}
 if shore is not None:
  for k,c in shore.items():
   cx,cz=map(int,k.split(','))
   for x,z,X,Z,y in c['grade_columns']:
    for a in range(x,X+1):
     for b in range(z,Z+1):
      p=cx*16+a,cz*16+b;shoregrade[p]=y
      if xmin<=p[0]<=xmax and zmin<=p[1]<=zmax:protected.add(idx(*p))
   for x,y,z,X,Y,Z,state in c['operations']:
    for a in range(x,X+1):
     for b in range(z,Z+1):
      xx,zz=cx*16+a,cz*16+b
      if xmin<=xx<=xmax and zmin<=zz<=zmax:protected.add(idx(xx,zz))
 # Same exterior flood semantics as current Paper mask, no enclosed ungraded holes.
 external=bytearray(w*h);q=collections.deque()
 for i in list(range(w))+list(range((h-1)*w,h*w))+[z*w+k for z in range(1,h-1) for k in (0,w-1)]:
  if i not in anchors and not external[i]:external[i]=1;q.append(i)
 while q:
  i=q.popleft();x=i%w;z=i//w
  for n in (i-1 if x else -1,i+1 if x+1<w else -1,i-w if z else -1,i+w if z+1<h else -1):
   if n>=0 and n not in anchors and not external[n]:external[n]=1;q.append(n)
 dist,nearest=edt(w,h,anchors)
 dg={}
 for k,c in donor['chunks'].items():
  cx,cz=map(int,k.split(','))
  for x,z,y,*_ in c['columns']:dg[cx*16+x,cz*16+z]=y
 target={};dists={}
 for i in range(w*h):
  if not external[i] or i in protected or not 0<dist[i]<width*width:continue
  x,z=xy(i);native=dg.get((x,z))
  if native is None:raise ValueError('missing exact native donor height')
  d=math.sqrt(dist[i]);weight=organic_weight(seed,x,z,d,width)
  target[i]=math.floor(anchor[nearest[i]]+(native-anchor[nearest[i]])*weight+0.5);dists[i]=d
 # Deterministic slope relaxation on mutable apron cells only; city, shore, outer native anchors immutable.
 def known(i):
  if i in target:return target[i]
  if i in anchor:return anchor[i]
  p=xy(i);return shoregrade.get(p,dg[p])
 def edge_limit(i,n):
  # Near the true native edge preserve pre-existing geological relief, rather than
  # forcing an artificial smooth strip beside an unchanged natural cliff.
  di=dists.get(i,width if i not in anchor else 0);dn=dists.get(n,width if n not in anchor else 0)
  native=abs(dg[xy(i)]-dg[xy(n)])
  if xy(i) in shoregrade or xy(n) in shoregrade:return max(2,min(3,native))
  return max(2,native) if min(di,dn)>=width*.75 else 2
 passes=0
 for _ in range(48):
  changed=0
  for i in sorted(target):
   x=i%w;z=i//w
   for n in (i-1 if x else -1,i+1 if x+1<w else -1,i-w if z else -1,i+w if z+1<h else -1):
    if n<0:continue
    v,u=target[i],known(n);delta=v-u
    limit=edge_limit(i,n)
    if abs(delta)<=limit:continue
    if n in target:
     shift=(abs(delta)-limit+1)//2;sign=1 if delta>0 else -1
     target[i]-=sign*shift;target[n]+=sign*shift
    else:target[i]=u+(limit if delta>0 else -limit)
    changed+=1
  passes+=1
  if not changed:break
 # Report rather than hide impossible fixed-anchor constraints.
 failures=[]
 for i,v in target.items():
  x=i%w;z=i//w
  for n in (i-1 if x else -1,i+1 if x+1<w else -1,i-w if z else -1,i+w if z+1<h else -1):
   if n>=0 and abs(v-known(n))>edge_limit(i,n) and (n not in target or i<n):failures.append([*xy(i),v,*xy(n),known(n)])
 cols=[[x,z,dg[x,z],target[i],round(dists[i],6)] for i in sorted(target) for x,z in [xy(i)]]
 return {'schema_version':1,'world_seed':seed,'city_bounds':bounds,'transition_width':width,'profile_bounds':donor['profile_bounds'],'column_schema':['x','z','native_ground_y','final_ground_y','distance_to_city_anchor'],'columns':cols,'audit':{'apron_columns':len(cols),'changed_columns':sum(a[2]!=a[3] for a in cols),'city_overlap':sum(i in anchor for i in target),'shore_overlap':sum(xy(i) in shoregrade for i in target),'outer_unchanged':all(d<width for d in dists.values()),'slope_relaxation_passes':passes,'remaining_artificial_face_jumps_over_allowed_native_relief':len(failures),'jump_examples':failures[:20]}}
def main():
 ap=argparse.ArgumentParser();ap.add_argument('manifest',type=pathlib.Path);ap.add_argument('city_ops',type=pathlib.Path);ap.add_argument('donor',type=pathlib.Path);ap.add_argument('output',type=pathlib.Path);ap.add_argument('--shore',type=pathlib.Path);a=ap.parse_args()
 def load(p):return json.loads(p.read_bytes())
 def digest(p):return hashlib.sha256(p.read_bytes()).hexdigest()
 m=load(a.manifest);c=load(a.city_ops);d=load(a.donor);shore=load(a.shore) if a.shore else None
 if m['world_seed']!=d['world_seed'] or m['city_operations_sha256']!=digest(a.city_ops):raise ValueError('pin mismatch')
 out=field(m,c,d,shore);out.update({'manifest_sha256':digest(a.manifest),'city_ops_sha256':digest(a.city_ops),'donor_profile_sha256':digest(a.donor),'shoreline_chunks_sha256':digest(a.shore) if a.shore else None})
 raw=(json.dumps(out,separators=(',',':'),sort_keys=True)+'\n').encode();a.output.write_bytes(raw);print(out['audit'],'sha',hashlib.sha256(raw).hexdigest())
if __name__=='__main__':main()
