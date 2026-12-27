"""WWL preliminary terrain-aware city planner (not native generation).
No reference layout coordinates or road topology imported. Seed and sampled
terrain choose a civic center, gateways, district nodes, route graph and
largest-first parcels. Revision14: explicit interior district spine, stronger grade/water routing costs, per-parcel wet/relief guard. No final terrain confirmation.
"""
import argparse,collections,heapq,json,math,pathlib,random,statistics
from city_geometry import rect,adj,span
from city_geometry import stable,walk,brush,perimeter,connected
from city_geometry import canonical,sha
def profile(path,bounds,seed):
 raw=path.read_bytes();d=json.loads(raw);assert d['world_seed']==seed, 'donor seed mismatch'
 assert d.get('schema_version')==1,'unknown donor profile schema'
 assert d.get('generator_identity') and d.get('native_worldgen_nbt_sha256'),'missing native donor provenance'
 assert d.get('generator_type')=='minecraft:noise','not a native noise profile'
 assert not d.get('generate_structures',True),'structure-enabled donor not qualified'
 x,X,z,Z=bounds;H={};W=set()
 for k,c in d['chunks'].items():
  cx,cz=map(int,k.split(','))
  for lx,lz,h,state,highest,water,*rest in c['columns']:
   q=cx*16+lx,cz*16+lz
   if x<=q[0]<=X and z<=q[1]<=Z:
    assert q not in H,"duplicate donor column"
    H[q]=h
    if water is not None and water>h:W.add(q)
 assert len(H)==(X-x+1)*(Z-z+1),'incomplete donor'
 return H,W,sha(raw),'actual-native-profile'
def synthetic(bounds,seed):
 r=random.Random(seed);x,X,z,Z=bounds;ph=[r.random()*6.28 for _ in range(4)];H={};W=set()
 for xx in range(x,X+1):
  for zz in range(z,Z+1):
   h=round(71+9*math.sin(xx/67+ph[0])+6*math.cos(zz/89+ph[1])+3*math.sin((xx+zz)/29+ph[2]));H[xx,zz]=h
   if h<62:W.add((xx,zz))
 return H,W,'synthetic-not-native','synthetic-fixture'
def choose(bounds,seed,H,W,rural_depth):
 x,X,z,Z=bounds;split=Z-rural_depth;area=rect(bounds);r=random.Random(stable(seed,'geometry'))
 # Candidate nodes in local spatial sectors, assessed on terrain roughness,
 # elevation, dry land. All spatial coordinates derive from bounds only.
 def terrain_cost(q,radius=10):
  samples=[H[p] for p in ((q[0]+i,q[1]+j) for i in (-radius,0,radius) for j in (-radius,0,radius)) if p in H]
  wet=sum(p in W for p in ((q[0]+i,q[1]+j) for i in (-radius,0,radius) for j in (-radius,0,radius)))
  return max(samples)-min(samples)+wet*5
 def node(fx,fz,rx=32,rz=32):
  target=(round(x+fx*(X-x)),round(z+fz*(Z-z)))
  cand=[(a,b) for a in range(max(x+12,target[0]-rx),min(X-12,target[0]+rx)+1,4) for b in range(max(z+12,target[1]-rz),min(Z-12,target[1]+rz)+1,4)]
  return min(cand,key=lambda q:terrain_cost(q)*1.7+math.dist(q,target)*.13+(stable(seed,'node',q)%1000)/1000)
 fraction=(split-z)/(Z-z);nodes={'center':node(.50,fraction*.50),'nw':node(.24,fraction*.24),'ne':node(.76,fraction*.20),'sw':node(.23,fraction*.76),'se':node(.77,fraction*.78),'rural_w':node(.23,fraction+.65*(1-fraction)),'rural_e':node(.76,fraction+.66*(1-fraction))}
 # Gate anchors chosen by terrain and seed along respective sides, not fixed corners.
 nodes.update({'inner_n':node(.47,fraction*.24,44,38),'inner_s':node(.49,fraction*.77,44,38),'north':node(.50,.035,40,0),'west':node(.028,fraction*.5,0,42),'east':node(.972,fraction*.5,0,42),'south':node(.50,.965,55,0)})
 square_c=nodes['center'];sq=(square_c[0]-24,square_c[0]+24,square_c[1]-22,square_c[1]+22);square=rect(sq)
 links=[('north','nw'),('north','ne'),('nw','center'),('ne','center'),('west','nw'),('west','sw'),('east','ne'),('east','se'),('sw','center'),('se','center'),('sw','rural_w'),('se','rural_e'),('rural_w','south'),('rural_e','south'),('rural_w','rural_e'),('center','inner_n'),('inner_n','nw'),('inner_n','ne'),('center','inner_s'),('inner_s','sw'),('inner_s','se'),('inner_s','rural_w')]
 # a terrain-aware 8-block coarse navigation lattice; first choose low-cost
 # relief-following guides, then raster with balanced cardinal steps.
 stride=8;gx=list(range(x+12,X-11,stride));gz=list(range(z+12,Z-11,stride));grid={(a,b) for a in gx for b in gz}
 def snap(p):return min(grid,key=lambda q:(math.dist(p,q),q))
 def nav(a,b):
  s,t=snap(a),snap(b);pq=[(math.dist(s,t),0,s)];cost={s:0};prev={}
  while pq:
   _,g,p=heapq.heappop(pq)
   if g!=cost[p]:continue
   if p==t:break
   for dx in (-stride,0,stride):
    for dz in (-stride,0,stride):
     q=p[0]+dx,p[1]+dz
     if q==p or q not in grid:continue
     rise=abs(H[p]-H[q]);w=math.hypot(dx,dz)+4.0*rise+8*max(0,rise-4)+(8*stride if q in W else 0)+terrain_cost(q,4)*.4
     g2=g+w+(stable(seed,'edge',min(p,q),max(p,q))%100)*.004
     if g2<cost.get(q,1e12):cost[q]=g2;prev[q]=p;heapq.heappush(pq,(g2+math.dist(q,t),g2,q))
  assert t in cost
  q=t;line=[q]
  while q!=s:q=prev[q];line.append(q)
  guides=[a]+line[::-1]+[b];guides=list(dict.fromkeys(guides))
  # Smooth turns with quadratic corner trimming; small radius near landmarks.
  pts=[guides[0]]
  for A,B,C in zip(guides,guides[1:],guides[2:]):
   def lerp(p,q,t):return tuple(p[i]*(1-t)+q[i]*t for i in (0,1))
   p=lerp(B,A,.30);q=lerp(B,C,.30)
   pts.extend(tuple(round((1-t)**2*p[i]+2*t*(1-t)*B[i]+t*t*q[i]) for i in (0,1)) for t in (0,.25,.5,.75,1))
  pts.append(guides[-1]);res=[pts[0]]
  for q in pts[1:]:res.extend(walk(res[-1],q)[1:])
  # remove short loopbacks only, retain true curvature.
  clean=[]
  for q in res:
   if q in clean:clean=clean[:clean.index(q)+1]
   else:clean.append(q)
  return clean
 routes=[];core=set()
 for a,b in links:
  p=nav(nodes[a],nodes[b]);routes.append({'name':a+' to '+b,'anchors':p,'class':'major'});core|=brush(p)
 C=core;E=perimeter(C);road=C|E
 # Keep six deliberate public garden reservations, one in each main
 # neighborhood and two rural, by selected points off the roads.
 parks=[];occupied=set(square);parcel=[]
 for n in ('nw','ne','sw','se','rural_w','rural_e'):
  xx,zz=nodes[n];cands=[(xx+dx,zz+dz) for dx in range(-34,35,8) for dz in range(-34,35,8)]
  for p in sorted(cands,key=lambda p:(terrain_cost(p) if p in H else 999,math.dist(p,(xx,zz)),stable(seed,'park',p))):
   box=(p[0]-9,p[0]+9,p[1]-7,p[1]+7);mask=rect(box)
   if mask<=area and not mask&(road|occupied):
    parks.append({'name':n+' green','bounds':box});occupied|=mask;break
 # Largest-first designed program, with rural footprint proportions based on
 # area allocation, not template locations. Reserve fields before houses.
 program=[('pasture',4,True,(47,58),(43,55)),('pasture',2,False,(36,47),(34,44)),('crop',3,False,(30,40),(26,36)),('orchard',1,False,(36,46),(32,42)),('civic',8,True,(22,35),(19,30)),('civic',16,False,(24,36),(20,31)),('home',9,True,(15,23),(14,20)),('home',49,False,(15,23),(14,20))]
 # Candidate frontage nearest road cells scored against local relief, enclosure
 # reservations and spacing. Connector uses actual 4-wide sweep, straight
 # approach to chosen edge of parcel, not arbitrary disconnected path.
 def place(kind,n,rural,wr,dr):
  nonlocal road,occupied
  for i in range(n):
   w=r.randint(*wr);h=r.randint(*dr);lo=split+8 if rural else z+12;hi=Z-12 if rural else split-8
   # seed-selected positions over geographic zone; large fields get greater
   # setbacks while homes cluster around actual local street frontage.
   options=[];buckets=collections.defaultdict(list)
   for q in road:buckets[q[0]//16,q[1]//16].append(q)
   def nearby(q):
    return (p for i in range((q[0]-28)//16,(q[0]+28)//16+1) for j in range((q[1]-28)//16,(q[1]+28)//16+1) for p in buckets[i,j] if abs(p[0]-q[0])<=28 and abs(p[1]-q[1])<=28)
   for _ in range(3200):
    xx=r.randrange(x+16+w//2,X-16-w//2);zz=r.randrange(lo+h//2,hi-h//2)
    b=(xx-w//2,xx-w//2+w-1,zz-h//2,zz-h//2+h-1)
    # cheap clearance samples before exact mask
    if any(q in occupied or q in road for q in ((b[0],b[2]),(b[1],b[3]),(b[0],b[3]),(b[1],b[2]),(xx,zz))):continue
    candidates=[('north',(xx,b[2]-2)),('south',(xx,b[3]+1)),('west',(b[0]-2,zz)),('east',(b[1]+1,zz))]
    near=min(((math.dist(q,p),side,q,p) for side,q in candidates for p in nearby(q)),default=None)
    if near is None:continue
    score=near[0]+terrain_cost((xx,zz),max(4,min(w,h)//3))*.75+(stable(seed,'parcel',kind,rural,i,(xx,zz))%1000)/1000
    options.append((score,b,near))
    if len(options)>=260:break
   for _,b,(_,side,entry,target) in sorted(options):
    mask=rect(b);buf=rect((b[0]-3,b[1]+3,b[2]-3,b[3]+3))
    if mask&road or buf&occupied:continue
    ys=[H[q] for q in mask];limit=24 if kind in ('pasture','crop','orchard') else 16
    if max(ys)-min(ys)>limit or len(mask&W)>len(mask)*(.04 if kind in ('pasture','crop','orchard') else .02):continue
    # route from entrance outward with exact 2x2 core; test two elbows.
    for mid in ((entry[0],target[1]),(target[0],entry[1])):
     conn=walk(entry,mid)[:-1]+walk(mid,target);mc=brush(conn);me=perimeter(mc)-mask
     if (mc|me)&occupied or mc&mask or not (mc|me)<=area:continue
     if not (mc|me)&road:continue
     road|=mc|me;occupied|=mask
     parcel.append({'name':f'{kind}-{len(parcel)+1:02d}','kind':kind,'zone':'rural' if rural else 'main','bounds':b,'entrance_side':side,'approach_anchor':entry,'donor_roughness':terrain_cost(((b[0]+b[1])//2,(b[2]+b[3])//2))})
     routes.append({'name':parcel[-1]['name']+' entry','anchors':conn,'class':'minor'});break
    else:continue
    break
   else:raise ValueError(('parcel constraints exhausted',kind,i,rural,len(parcel)))
 for args in program:place(*args)
 assert len(parcel)==92 and connected(road)
 P=set().union(*(rect(p['bounds']) for p in parcel));assert not P&road
 return {'bounds':bounds,'main_zone':[x,X,z,split],'rural_zone':[x,X,split+1,Z],'nodes':nodes,'plaza_bounds':sq,'parks':parks,'plots':parcel,'paths':routes,'primary_core':sorted(C),'primary_edge':sorted(E),'road_cells':sorted(road),'stage':'preliminary; terrain confirmation/structures not performed'}
def main():
 a=argparse.ArgumentParser();a.add_argument('--seed',type=int,required=True);a.add_argument('--bounds',nargs=4,type=int,default=[-250,249,-300,449]);a.add_argument('--rural-depth',type=int,default=250);a.add_argument('--profile',type=pathlib.Path);a.add_argument('--synthetic',action='store_true');a.add_argument('--out',type=pathlib.Path,required=True);p=a.parse_args();assert bool(p.profile)!=p.synthetic
 H,W,h,mode=profile(p.profile,p.bounds,p.seed) if p.profile else synthetic(p.bounds,p.seed)
 d=choose(p.bounds,p.seed,H,W,p.rural_depth);d.update({'world_seed':p.seed,'terrain_source_sha256':h,'terrain_source_mode':mode,'generator_version':'wwl-preliminary-terrain-city-v14'})
 a=p.out;a.mkdir(exist_ok=False,parents=True);(a/'preliminary-layout.json').write_bytes(canonical(d))
 print(json.dumps({'plots':len(d['plots']),'parks':len(d['parks']),'roads':len(d['road_cells']),'donor_mode':mode},indent=2))
if __name__=='__main__':main()
