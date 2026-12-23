"""Canonical swept corridors/junctions and longitudinal grade cuts for iteration04."""
import collections,math
from citygen import adj,cells,rect,span
def derive(d):
 # Inherit approved path topology, not independent material strips.
 major_names={p['name'] for p in d['paths'][:9]}
 occupied=set().union(*(cells(p['cells']) if 'cells' in p else rect(p['bounds']) for p in d['plots']))
 x,X,z,Z=d['bounds'];inside=rect(d['bounds'])
 routes=[(p['name'],[tuple(q) for q in p['anchors']],p['name'] in major_names) for p in d['paths']]
 centers=collections.defaultdict(set)
 for name,path,major in routes:
  for q in path:centers[q].add(name)
 # A junction is not merely an elbow: actual intersection with another centerline.
 junction=set()
 for p,names in centers.items():
  nearby=set(names)
  for q in span(p,1):nearby|=centers.get(q,set())
  if len(nearby)>1:junction.add(p)
 for q in d['gates']:
  junction.add(tuple(q['coord']))
 # Gate/door endpoints are intentional; public path dead ends become short
 # named green seating points instead of arbitrary dirt stubs.
 door=[];endpoints=[]
 D={'north':(0,-1),'south':(0,1),'east':(1,0),'west':(-1,0)}
 for p in d['plots']:
  dx,dz=D[p['entrance_side']]
  for x,z in p['gate_or_door']:door.append((x+dx,z+dz))
 door=set(door);square=rect(d['plaza_bounds'])|rect(d['town_square']['market_bounds'])
 gates={tuple(p['coord']) for p in d['gates']}
 for name,path,major in routes:
  if name.endswith('entry') or not path:continue
  if major:continue
  for p,q in [(path[0],path[min(1,len(path)-1)]),(path[-1],path[max(0,len(path)-2)])]:
   if p in junction or span(p,3)&(door|square|gates):continue
   # Intentional green endpoint with bench or sign plans; no occupied road cell.
   endpoints.append({'route':name,'position':p,'toward':q,'kind':'garden_pause'})
 # Use existing cores to retain gate spur geometry; reclassify every junction
 # from union core, not separate overlapping gravel borders.
 M=cells(d['primary_core']);m=cells(d['minor_core'])
 old=cells(d['primary_core'])|cells(d['primary_edge'])|cells(d['minor_core'])|cells(d['minor_edge'])
 required_edges=set()
 for name,path,is_major in routes:
  for i in range(1,len(path)-1):
   a,p,b=path[i-1:i+2];dx=p[0]-a[0];dz=p[1]-a[1]
   if (b[0]-p[0],b[1]-p[1])!=(dx,dz) or abs(dx)+abs(dz)!=1:continue
   transverse=(0,1) if dx else (1,0)
   section=[(p[0]+k*transverse[0],p[1]+k*transverse[1]) for k in (-1,0,1,2)]
   if not set(section)<=old:raise ValueError(('reference route lacks four-wide section',name,p))
   (M if is_major else m).update(section[1:3]);required_edges.update((section[0],section[3]))
 union=(M|m)-occupied
 # All centerline sweep cells must belong to the same painted core.
 # Existing 02e masks deliberately clip approach edges at exact facade.
 major_core=M&union;minor_core=union-major_core
 # Widen genuine mixed-major junction only in the existing swept core,
 # making the central join stone without creating protruding shoulders.
 for p in junction:
  if span(p,1)&major_core:major_core|=span(p,1)&union
 minor_core=union-major_core
 edge={q for p in union for q in adj(p) if q in inside and q not in occupied and q not in union}
 # Do not add material outside previous prepared road coverage (e.g. farms
 # margin or wall gate). The sweep core already verified in 02e.
 old=cells(d['primary_core'])|cells(d['primary_edge'])|cells(d['minor_core'])|cells(d['minor_edge'])
 edge=(edge|required_edges)-union;edge&=old
 major_edge={p for p in edge if any(q in major_core for q in adj(p))}
 minor_edge=edge-major_edge;R=union|edge
 # Keep every intended doorway approach cell, fail if geometry changed.
 if not door<=R|square:raise ValueError('road sweep lost doorway thresholds')
 # Grade graph: partition road network only at explicitly allowed four-wide
 # transverse cuts across long straight runs, never across a curb.
 junction_zone=set().union(*(span(p,3) for p in junction)) if junction else set()
 protected=junction_zone|square|set().union(*(span(p,3) for p in door|gates))
 cuts=[];cut_edges=set()
 for name,path,is_major in routes:
  last=-100
  for i in range(3,len(path)-4):
   if i-last<7:continue
   p,q=path[i],path[i+1];dx,dz=q[0]-p[0],q[1]-p[1]
   if abs(dx)+abs(dz)!=1:continue
   if any((path[j+1][0]-path[j][0],path[j+1][1]-path[j][1])!=(dx,dz) for j in range(i-3,i+3)):continue
   if p in protected or q in protected:continue
   transverse=(0,1) if dx else (1,0)
   left=[(p[0]+transverse[0]*k,p[1]+transverse[1]*k) for k in (-1,0,1,2)]
   right=[(q[0]+transverse[0]*k,q[1]+transverse[1]*k) for k in (-1,0,1,2)]
   if not set(left+right)<=R:continue
   if any(l in junction_zone or r in junction_zone for l,r in zip(left,right)):continue
   edges={frozenset((a,b)) for a,b in zip(left,right)}
   if edges&cut_edges:continue
   cut_edges|=edges;cuts.append({'route':name,'from':left,'to':right,'direction':[dx,dz]});last=i
 # Road-border terrace: group each actual edge with adjoining first verge,
 # but don't union across longitudinal cuts through the same lawn.
 verge={}
 for p in edge:
  for q in adj(p):
   if q not in R and q not in occupied and q in inside:
    # Only connect the nearest side verge; at cuts both side candidates
    # are assigned deterministically to one adjacent road cell.
    if q not in verge or p<verge[q]:verge[q]=p
 # Keep the road's material classification and allowed cuts as resolved metadata.
 return {'primary_core':sorted(major_core),'primary_edge':sorted(major_edge),'minor_core':sorted(minor_core),'minor_edge':sorted(minor_edge),
 'road_cells':R,'grade_cuts':cuts,'cut_edges':cut_edges,'verge_pairs':[(q,p) for q,p in sorted(verge.items())],
 'junction_cells':sorted(junction_zone&R),'endpoint_features':endpoints}
def enforce(U,model,terrain):
 R=model['road_cells'];cut_edges=model['cut_edges']
 for p in R:
  for q in ((p[0]+1,p[1]),(p[0],p[1]+1)):
   if q in R and frozenset((p,q)) not in cut_edges:U.merge(p,q)
 for a,b in model['verge_pairs']:
  if a in terrain and b in terrain:U.merge(a,b)
def transitions(G,model):
 result=[];bad=[]
 for c in model['grade_cuts']:
  a,b=c['from'],c['to'];ha={G[p] for p in a};hb={G[p] for p in b}
  if len(ha)!=1 or len(hb)!=1:bad.append(('nonflat cross section',c));continue
  h1=next(iter(ha));h2=next(iter(hb))
  if h1==h2:continue
  if abs(h1-h2)!=1:bad.append(('invalid step height',c,h1,h2));continue
  lower=a if h1<h2 else b;higher=b if h1<h2 else a;g=min(h1,h2)
  dx=higher[0][0]-lower[0][0];dz=higher[0][1]-lower[0][1]
  facing={(1,0):'east',(-1,0):'west',(0,1):'south',(0,-1):'north'}[dx,dz]
  result.append({'route':c['route'],'grade_from':g,'grade_to':g+1,'stairs':[[x,g+1,z,facing,'straight'] for x,z in lower]})
 # Every grade difference between adjoining road columns MUST lie in a full cross-cut.
 R=model['road_cells']
 for p in R:
  for q in ((p[0]+1,p[1]),(p[0],p[1]+1)):
   if q in R and G[p]!=G[q] and frozenset((p,q)) not in model['cut_edges']:bad.append(('unplanned lateral slope',p,q))
 return result,bad
