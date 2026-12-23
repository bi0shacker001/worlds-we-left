#!/usr/bin/env python3
"""Seeded old-town planner using historic landmark graph, not the rigid subdivision lattice."""
import argparse,collections,heapq,json,math,random
from pathlib import Path
from citygen import rect,adj,span,cells,generate,rows
from audit_surface import audit
ROOT=Path(__file__).parent
def make_plan(seed,bounds=(-362,137,-272,227),grade=72,route_revision="02d"):
 ref=json.loads((ROOT/'approved-layout.json').read_text())
 reference=json.loads((ROOT/'organic-major-reference.json').read_text())
 if route_revision not in ('02d','02e'):raise ValueError('unknown organic route revision')
 rng=random.Random(seed)
 x0,x1,z0,z1=bounds;ox,OX,oz,OZ=ref['bounds']
 # The topology is inherited from the approved road graph, but a smooth,
 # strictly monotone seeded coordinate warp changes the actual alignments and lots.
 def axis(lo,hi,dlo,dhi):
  n=10; src=[lo+(hi-lo)*i/n for i in range(n+1)]
  dst=[dlo+(dhi-dlo)*i/n+(rng.uniform(-8,8) if 0<i<n else 0) for i in range(n+1)]
  def f(v):
   i=min(n-1,max(0,int((v-lo)*n/(hi-lo))))
   return round(dst[i]+(dst[i+1]-dst[i])*(v-src[i])/(src[i+1]-src[i]))
  return f
 fx=axis(ox,OX,x0,x1);fz=axis(oz,OZ,z0,z1)
 def transform(q):return fx(q[0]),fz(q[1])
 def box(b):return [fx(b[0]),fx(b[1]),fz(b[2]),fz(b[3])]
 city=rect(bounds);inner=rect([x0+8,x1-8,z0+8,z1-8])
 wall_reference=json.loads((ROOT/'organic-wall-reference.json').read_text())
 def walk(p,q):
  x,z=p;X,Z=q;out=[p]
  # Distributed Manhattan steps preserve diagonal shape without diagonal gaps.
  while (x,z)!=(X,Z):
   if abs(X-x)>=abs(Z-z) and x!=X:x+=1 if X>x else -1
   elif z!=Z:z+=1 if Z>z else -1
   else:x+=1 if X>x else -1
   out.append((x,z))
  return out
 def smooth_doglegs(path,legal_check=None):
  # Collapse one-block lateral excursions which return to the same axis
  # within 12 cells. Preserve real curves/turns and path endpoint positions.
  changed=True
  while changed:
   changed=False;i=0
   while i<len(path)-2:
    replaced=False
    for j in range(min(len(path)-1,i+12),i+2,-1):
     a,b=path[i],path[j]
     if not (a[0]==b[0] or a[1]==b[1]) or a==b:continue
     axis=0 if a[0]==b[0] else 1;along=1-axis
     if any(abs(q[axis]-a[axis])>1 for q in path[i:j+1]):continue
     dist=abs(a[along]-b[along]);n=j-i
     if n<=dist or n-dist!=2:continue
     direction=1 if b[along]>a[along] else -1
     values=[q[along]*direction for q in path[i:j+1]]
     if any(v>w for v,w in zip(values,values[1:])):continue
     straight=walk(a,b)
     if legal_check and not all(legal_check(q) for q in straight[1:-1]):continue
     path=path[:i]+straight+path[j+1:];changed=True;replaced=True;break
    if not replaced:i+=1
  return path
 def trace(points):
  result=[]
  for a,b in zip(points,points[1:]):
   result.extend(walk(a,b)[:-1])
  result+=points[-1:];clean=[]
  for q in result:
   if clean and q==clean[-1]:continue
   if len(clean)>1 and q==clean[-2]:clean.pop();continue
   clean.append(q)
  return smooth_doglegs(clean) if route_revision=='02e' else clean
 def brush(path):
  return {(x+dx,z+dz) for x,z in path for dx in (0,1) for dz in (0,1)}&city
 def edge(core):return {q for p in core for q in adj(p) if q not in core and q in city}
 wall=set(trace([transform(q) for q in wall_reference['wall_polyline']]))
 major=set();major_routes=[];minor=set();minor_routes=[]
 for p in reference['primary']:
  anchors=trace([transform(q) for q in p['center_anchors']]);major|=brush(anchors);major_routes.append({'name':p['name'],'anchors':anchors})
 gates=[]
 for p in ref['gates']:
  name=p['name'];x,z=transform(p['coord'])
  target=(x,z)
  if name.startswith(('North','South')):opening=[(x+i,z) for i in (-1,0,1,2)]
  else:opening=[(x,z+i) for i in (-1,0,1,2)]
  anchors=walk((x,z),target);major|=brush(anchors);wall-=set(opening);gates.append({'name':name,'coord':target,'opening':opening})
 major_edge=edge(major)
 # Snap secondary track sections that parallel a major corridor within
 # three blocks to the established artery instead of creating a second lane.
 for p in ref['paths']:
  if p['name'].endswith('entry'):continue
  before=trace([transform(q) for q in p['anchors']]);snapped=[]
  for x,z in before:
   near=[q for q in span((x,z),5) if q in major and abs(q[0]-x)+abs(q[1]-z)<=4]
   q=min(near,key=lambda q:(abs(q[0]-x)+abs(q[1]-z),q)) if near else (x,z)
   if not snapped or snapped[-1]!=q:snapped.append(q)
  anchors=trace(snapped);minor|=brush(anchors);minor_routes.append({'name':p['name'],'anchors':anchors})
 minor_edge=edge(minor)-major-major_edge
 R=major|major_edge|minor|minor_edge
 # Keep the transformed road graph connected; tiny disconnected endpoints
 # join their nearest public route before parcel allocation.
 def components(v):
  remaining=set(v);result=[]
  while remaining:
   s={remaining.pop()};todo=list(s)
   while todo:
    for q in adj(todo.pop()):
     if q in remaining:remaining.remove(q);s.add(q);todo.append(q)
   result.append(s)
  return sorted(result,key=len,reverse=True)
 comps=components(R)
 if len(comps)>1:
  linked=set(comps[0])
  for comp in comps[1:]:
   # Endpoints are near one another by reference construction; nearest
   # Manhattan connection only where a scaled junction became disconnected.
   a,b=min(((p,q) for p in comp for q in linked),key=lambda pq:abs(pq[0][0]-pq[1][0])+abs(pq[0][1]-pq[1][1]))
   minor|=brush(walk(a,b));linked|=comp|brush(walk(a,b))
 minor_edge=edge(minor)-major-major_edge;R=major|major_edge|minor|minor_edge
 square=box(ref['plaza_bounds']);market=box(ref['town_square']['market_bounds'])
 plaza_mask=rect(square)|rect(market)
 # Transform original parcel envelope, then select smaller buildable rectangles
 # with deliberate varying frontage, depth and garden setbacks.
 occupied=set();plots=[];parcels={};farm_masks=set()
 def candidate_rect(b,kind,name):
  x,X,z,Z=b;W=X-x+1;H=Z-z+1
  if kind=='home':wt=min(W-2,rng.randint(11,17));ht=min(H-2,rng.randint(10,15));mw,mh=9,8
  elif kind=='civic':
   if name in ('Grand library','City hall','Research college','Courtyard inn'):wt=min(W-2,39);ht=min(H-2,29)
   elif 'department store' in name.lower():wt=min(W-1,15);ht=min(H-1,22)
   else:wt=min(W-3,rng.randint(17,31));ht=min(H-3,rng.randint(14,24))
   mw,mh=9,8
  else:wt=max(19,W-rng.randint(4,10));ht=max(19,H-rng.randint(3,8));mw,mh=15,15
  wt=max(mw,min(wt,W));ht=max(mh,min(ht,H))
  if W<mw or H<mh:raise ValueError((name,'transformed parcel too small',b))
  forbidden=R|occupied|((plaza_mask if kind!='civic' or 'department store' not in name.lower() else set()))
  # Preserve a buffer from other building footprints; the route approach can
  # meet a facade, but never another parcel's wall.
  free={p for p in rect(b) if p in inner and p not in forbidden}
  best=None
  for shrink in range(0,max(wt-mw,ht-mh)+1):
   ww=max(mw,wt-shrink);hh=max(mh,ht-shrink)
   # Center with varied setback; deterministic sample first, then exhaustive fallback.
   options=[(rng.randint(x,X-ww+1),rng.randint(z,Z-hh+1)) for _ in range(45)]
   options.extend((a,c) for a in range(x,X-ww+2) for c in range(z,Z-hh+2))
   seen=set()
   for a,c in options:
    if (a,c) in seen:continue
    seen.add((a,c));bb=[a,a+ww-1,c,c+hh-1]
    if rect(bb)<=free:best=bb;break
   if best:break
  if not best:raise ValueError((name,'no fit',b))
  return best
 for old in sorted(ref['plots'],key=lambda p:(p['kind'] in ('home','civic'),p['name']!='Firstlight department store')):
  p={k:v for k,v in old.items() if k in ('name','kind','storeys','style','label','aboveground_storeys','belowground_storeys','floors')}
  b=box(old['bounds']);parcels[p['name']]=b
  if p['kind'] not in ('home','civic'):
   transformed=set()
   for x,z in old['cells']:
    a,A=fx(x),max(fx(x),fx(x+1)-1);c,C=fz(z),max(fz(z),fz(z+1)-1)
    transformed|=rect([a,A,c,C])
   a=max(components((transformed&inner)-R-occupied-wall),key=len)
   bb=[min(x for x,z in a),max(x for x,z in a),min(z for x,z in a),max(z for x,z in a)]
   # A central shelter has a full 7x7 interior with no collision.
   x,X,z,Z=bb;options=sorted(a,key=lambda q:(abs(q[0]-(x+X)//2)+abs(q[1]-(z+Z)//2),q))
   center=next(q for q in options if span(q,4)<=a)
   p['cells']=sorted(a);p['shelter_center']=center;farm_masks|=a
  else:
   bb=candidate_rect(b,p['kind'],p['name']);a=rect(bb)
   x,X,z,Z=bb;name=p['name']
   if name in ('Grand library','City hall','Research college','Courtyard inn') and X-x>=19 and Z-z>=16:
    p['courtyard_bounds']=[x+10,X-5,z+9,Z-5];p['roof_style']='courtyard';p['roof_palette']='stone'
   elif name=='Glass conservatory':p['roof_style']='glass';p['roof_palette']='glass'
   elif name=='Observatory':p['roof_style']='tower';p['roof_palette']='stone'
   else:p['roof_palette']=rng.choice(['deepslate','stone','spruce'])
  p['bounds']=bb;occupied|=a;plots.append(p)
 # Each frontage is selected jointly with an actual two-block approach.
 # BFS over a 2x2 core brush; no approach touches another structure.
 legal=inner-occupied
 def brush_at(p):x,z=p;return {(x,z),(x+1,z),(x,z+1),(x+1,z+1)}
 def connect(p):
  nonlocal minor,minor_edge,R
  x,X,z,Z=p['bounds'];starts=[]
  for side in ('north','south','west','east'):
   if side in ('north','south'):
    for xx in range(x+2,X-1):
     zz=z if side=='north' else Z
     q=(xx,zz-2 if side=='north' else zz+1);door=[(xx,zz),(xx+1,zz)]
     starts.append((q,side,door))
   else:
    for zz in range(z+2,Z-1):
     xx=x if side=='west' else X
     q=(xx-2 if side=='west' else xx+1,zz);door=[(xx,zz),(xx,zz+1)]
     starts.append((q,side,door))
  if 'cells' in p:
   farm=cells(p['cells']);starts=[]
   for xx,zz in farm:
    for side,(dx,dz) in [('north',(0,-1)),('south',(0,1)),('west',(-1,0)),('east',(1,0))]:
     pair=(xx+(1 if dz else 0),zz+(1 if dx else 0))
     if pair not in farm or (xx+dx,zz+dz) in farm or (pair[0]+dx,pair[1]+dz) in farm:continue
     q=(xx if dz else xx-2 if dx<0 else xx+1,zz if dx else zz-2 if dz<0 else zz+1)
     starts.append((q,side,[(xx,zz),pair]))
  # Multi-source BFS from all feasible frontages; shortest path to public street.
  def clearance(q):
   b=brush_at(q);return b|{t for c in b for t in adj(c)}
  own=cells(p['cells']) if 'cells' in p else rect(p['bounds'])
  prev={};orig={};todo=collections.deque()
  for q,s,d in starts:
   if brush_at(q)<=legal and clearance(q)-own<=legal and q not in prev:
    prev[q]=None;orig[q]=(s,d);todo.append(q)
  end=None
  while todo:
   q=todo.popleft()
   if brush_at(q)&R:end=q;break
   for t in adj(q):
    if t not in prev and clearance(t)<=legal:prev[t]=q;orig[t]=orig[q];todo.append(t)
  if end is None:raise ValueError(('no path',p['name']))
  side,doors=orig[end];path=[];q=end
  while q is not None:path.append(q);q=prev[q]
  path.reverse()
  if route_revision=='02e':path=smooth_doglegs(path,lambda q:clearance(q)<=legal)
  core=brush(path)-occupied;minor|=core;minor_edge|=edge(core)-occupied-major-major_edge
  R=major|major_edge|minor|minor_edge
  p['entrance_side']=side;p['gate_or_door']=doors
  if 'cells' in p:
   a=cells(p['cells']);p['fence_mask']=sorted({q for q in a if any(n not in a for n in adj(q))}-set(doors))
  minor_routes.append({'name':p['name']+' entry','anchors':path})
 for p in plots:connect(p)
 if route_revision=='02e':
  # One swept core union determines its edge once. Fill enclosed single-block
  # gaps, but never a parcel or a gate; crossing priority is applied last.
  def close_holes(core,blocked):
   candidates={q for p in core for q in adj(p) if q not in core and q not in blocked and q in city}
   return core|{q for q in candidates if all(n in core for n in adj(q))}
  major=close_holes(major,occupied);minor=close_holes(minor,occupied)
  major_edge=edge(major)-occupied
  minor_edge=edge(minor)-occupied-major-major_edge
  R=major|major_edge|minor|minor_edge
 # Keep coherent central square and market with large visible fountain.
 amenities=[];amenity_used=set();store=next(p for p in plots if 'department store' in p['name'].lower())
 store['catacomb_link']={'start':[(store['bounds'][0]+store['bounds'][1])//2,grade-11,store['bounds'][3]],'status':'anchor reservation; fresh network pending'}
 def place_amenity(name,kind,width,depth,zone):
  a,b,c,e=zone
  options=[(rng.randint(a+1,b-width),rng.randint(c+1,e-depth)) for i in range(80)]
  # Fountain near square center, other furnishings scattered toward its edges.
  if kind=='fountain':options.insert(0,((a+b-width)//2,(c+e-depth)//2))
  for xx,zz in options:
   bb=[xx,xx+width-1,zz,zz+depth-1];m=rect(bb)
   if not m&(occupied|R|amenity_used):
    amenities.append({'name':name,'kind':kind,'bounds':bb});amenity_used.update(q for p in m for q in span(p,1));return
  raise ValueError(('cannot fit amenity',name))
 place_amenity('Firstlight fountain','fountain',11,11,square)
 for i,p in enumerate([a for a in ref['town_square']['amenities'] if a['kind']=='market_stall']):
  place_amenity(p['name'],'market_stall',7,5,market)
 place_amenity('Community notice board','notice',4,1,square)
 for i in range(4):place_amenity('Civic bench '+str(i+1),'bench',5,1,square)
 for i in range(3):place_amenity('Civic planter '+str(i+1),'tree_planter',4,4,square)
 # The historic harbor sits beyond the stepped wall notch, inside the city footprint.
 hb=box([94,143,405,479]);water=rect(hb)-occupied-R-wall
 water={q for q in water if all(n not in wall|R for n in adj(q))}
 # Vegetation proposals are concentrated in open greens and residential gardens.
 # Compiler rejects occupied/path/farm cells and enforces crown clearance.
 tree_proposals=[]
 for p in plots:
  if p['kind'] not in ('home','civic'):continue
  b=parcels[p['name']]
  for i in range(20):
   tree_proposals.append([rng.randint(b[0],b[1]),rng.randint(b[2],b[3]),rng.choice(['oak','birch','spruce','cherry','dark_oak']),rng.randint(6,10)])
 for i in range(3500):tree_proposals.append([rng.randint(x0+9,x1-9),rng.randint(z0+9,z1-9),rng.choice(['oak','birch','spruce','cherry','dark_oak']),rng.randint(6,10)])
 rng.shuffle(tree_proposals)
 return {'status':'seeded organic landmark graph / scaled historic geography / new smaller actual footprints','bounds':list(bounds),'primary_core':sorted(major),'primary_edge':sorted(major_edge-major),'minor_core':sorted(minor-major-major_edge),'minor_edge':sorted(minor_edge-minor-major-major_edge),'plots':plots,'parcel_envelopes':parcels,'water_cells':sorted(water),'plaza_bounds':square,'portal_anchors':[transform(q) for q in ref['portal_anchors']],'shafts':[],'wall':sorted(wall),'gates':gates,'paths':major_routes+minor_routes,'home_relocations':[],'stats':{'seed':seed,'plots':len(plots),'mode':'seeded landmark graph organic'},'landscape':{'trees':tree_proposals,'tree_target':420,'berry_bushes':[],'flower_patches':[],'shrubs':[],'hedges':[]},'new_minor_loops':[],'town_square':{'market_bounds':market,'amenities':amenities,'promenade':[],'department_store':store,'market_stall_count':6}}

def preview(d,r,layers,out):
 import html
 x,X,z,Z=d['bounds'];colors={'grass':'#94b778','major':'#b2b3ae','major_edge':'#81817b','minor':'#c9ae82','minor_edge':'#ada79a','plaza':'#e5dfc7','wall':'#555b60'}
 with out.open('w') as f:
  f.write(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{x} {z} {X-x+1} {Z-z+1}">\n<rect x="{x}" y="{z}" width="{X-x+1}" height="{Z-z+1}" fill="#b6c899"/>')
  for k,col in colors.items():
   path=' '.join(f'M{a},{zz+.5}h{b-a+1}' for a,b,zz in rows(layers[k]))
   f.write(f'<path d="{path}" stroke="{col}" stroke-width="1" fill="none"/>')
  if d.get('water_cells'):
   path=' '.join(f'M{a},{zz+.5}h{b-a+1}' for a,b,zz in rows(cells(d['water_cells'])));f.write(f'<path d="{path}" stroke="#629db2" stroke-width="1" fill="none"/>')
  for p in d['plots']:
   a,b,c,e=p['bounds'];kind=p['kind'];col={'home':'#926349','civic':'#687889','crop':'#d6a33c','pasture':'#71935b','orchard':'#7b9d69'}[kind]
   if 'cells' in p:
    path=' '.join(f'M{a0},{zz+.5}h{b0-a0+1}' for a0,b0,zz in rows(cells(p['cells'])))
    f.write(f'<path d="{path}" stroke="{col}" stroke-width="1" fill="none"><title>{html.escape(p["name"])}</title></path>')
    fence=' '.join(f'M{a0},{zz+.5}h{b0-a0+1}' for a0,b0,zz in rows(cells(p['fence_mask'])))
    f.write(f'<path d="{fence}" stroke="#4d594c" stroke-width="1" fill="none"/>')
   else:
    col={'stone':'#747c80','spruce':'#ac7950','deepslate':'#5a6269','glass':'#9dcecd'}.get(p.get('roof_palette'),col)
    f.write(f'<rect x="{a}" y="{c}" width="{b-a+1}" height="{e-c+1}" fill="{col}" stroke="#4d594c" stroke-width=".75"><title>{html.escape(p["name"])}</title></rect>')
    if p.get('courtyard_bounds'):
     a,b,c,e=p['courtyard_bounds'];f.write(f'<rect x="{a}" y="{c}" width="{b-a+1}" height="{e-c+1}" fill="#a6bd86" stroke="#48574a" stroke-width=".6"/>')
  for xx,yy,zz,s,h in r['trees']:
   col={'birch':'#698c51','oak':'#4b813b','spruce':'#365f44','cherry':'#df8bac','dark_oak':'#35583b'}[s]
   f.write(f'<circle cx="{xx+.5}" cy="{zz+.5}" r="2" fill="{col}" stroke="#314832" stroke-width=".35"/>')
  for p in d['town_square']['amenities']:
   a,b,c,e=p['bounds'];col='#4197c6' if p['kind']=='fountain' else ('#f0b65d' if p['kind']=='market_stall' else '#827058')
   f.write(f'<rect x="{a}" y="{c}" width="{b-a+1}" height="{e-c+1}" fill="{col}" stroke="#6d5d50" stroke-width=".5"><title>{html.escape(p["name"])}</title></rect>')
  f.write('</svg>')
if __name__=='__main__':
 p=argparse.ArgumentParser();p.add_argument('--seed',type=int,required=True);p.add_argument('--out',type=Path,required=True);p.add_argument('--route-revision',default='02d',choices=('02d','02e'));a=p.parse_args()
 d=make_plan(a.seed,route_revision=a.route_revision);r,c,l=generate(d,a.seed,72);result=audit(d,r,c);assert not result['road_failures'] and not result['entry_failures'],result
 a.out.mkdir(parents=True,exist_ok=False);(a.out/'layout.json').write_text(json.dumps(d,sort_keys=True,separators=(',',':'))+'\n')
 (a.out/'geometry-audit.json').write_text(json.dumps(result,indent=2)+'\n');(a.out/'report.json').write_text(json.dumps(r,indent=2)+'\n');preview(d,r,l,a.out/'plan.svg')
 print(json.dumps({'plots':r['plot_count'],'trees':r['tree_count'],'road_cells':r['road_cells'],'entry_checks':result['entry_checks'],'road_failures':len(result['road_failures'])},indent=2))
