"""Cycle-bound exploration trail reservation planner.
Consumes an authoritative protected-CHUNK mask, exact gate exterior landings,
frozen shared terrain and native survey. Never guesses protection from the
city rectangle or terrain transition. Outputs grade/route reservations only;
final terrain confirmation and native materialization are separate."""
import argparse,collections,heapq,json,math,pathlib,re
from city_geometry import adj,rect,canonical,sha
from gentle_site17 import read_profile
D={'north':(0,-1),'east':(1,0),'south':(0,1),'west':(-1,0)}
STEP=4
def run(S,L,F,M,biomes):
 assert M['schema_version']==1 and M['world_seed']==S['world_seed']==L['world_seed']
 assert re.fullmatch('[0-9a-f]{64}',M['cycle_region_revision_sha256'])
 protected=set(map(tuple,M['protected_chunks']));assert protected
 sx,X,sz,Z=S['bounds'];W=S['width'];H=S['H'];dep=S['depth']
 def covered(q):return sx<=q[0]<=X and sz<=q[1]<=Z
 def owns(q):return (q[0]//16,q[1]//16) in protected
 def N(q):return (q[1]-sz)*W+q[0]-sx
 def ground(q):return F.get(q,H[N(q)])
 P=set().union(*(rect(p['bounds']) for p in L['plots']))|rect(L['plaza']['bounds'])|set(map(tuple,L['bridge']['deck_columns']))
 walls=set(map(tuple,M.get('wall_reservations',[])));cityroad={tuple(v[:2]) for v in L['road_columns']}
 forbidden=P|walls
 grade={};routes=[];results=[];stair_edges=set()
 def interval(C):
  if any(not covered(q) or not owns(q) or dep[N(q)] or q in forbidden for q in C):return None
  # Reuse the already confirmed grade exactly wherever it exists, no
  # duplicated transition layer. New protected dry trail terrace <=1 block.
  lo=max(grade[q] if q in grade else F[q] if q in F else H[N(q)]-1 for q in C)
  hi=min(grade[q] if q in grade else F[q] if q in F else H[N(q)]+1 for q in C)
  return (lo,hi) if lo<=hi else None
 def ok(I,y):return I is not None and I[0]<=y<=I[1]
 def row(q,d):
  dx,dz=d;tx,tz=-dz,dx
  return {(q[0]+k*tx,q[1]+k*tz) for k in (-1,0,1,2)}
 def pad(q):return rect([q[0]-1,q[0]+2,q[1]-1,q[1]+2])
 def segment(q,d,n=STEP,first=False,terminal=False):
  dx,dz=d;v=(q[0]+n*dx,q[1]+n*dz);C=set().union(*(row((q[0]+i*dx,q[1]+i*dz),d) for i in range(n+1)))
  if n==STEP:
   if not first:C|=pad(q)
   if not terminal:C|=pad(v)
  low={t for t in C if (t[0]-q[0])*dx+(t[1]-q[1])*dz<max(1,n//2)}
  return v,low,C-low
 for gate in sorted(M['gates'],key=lambda v:v['id']):
  g=gate['id'];d=D[gate['facing']];tx,tz=-d[1],d[0];land=list(map(tuple,gate['exterior_landing']));assert len(land)==2
  p=next((q for q in land if (q[0]+tx,q[1]+tz) in land),None);assert p is not None,'paired gate landing incompatible with facing'
  y=gate['ground_y'];start=(p,y,d,2);blocked_gate=not ok(interval(row(p,d)),y)
  if blocked_gate:results.append({'gate':g,'status':'gate landing does not have exact protected dry grade/width'});continue
  # Candidate costs and world endpoints, with minimum straight runs.
  costs={start:0};length={start:0};prev={};queue=[(0,start)];ends=[];settled=0
  while queue:
   cost,k=heapq.heappop(queue)
   if cost!=costs[k]:continue
   q,Y,heading,runlen=k;settled+=1
   if settled>250000:break
   for direction in D.values():
    if direction==(-heading[0],-heading[1]) or (direction!=heading and runlen<2):continue
    if k==start and direction!=d:continue
    dx,dz=direction
    # An actual exact boundary crossing: full width of final row owned,
    # next full row unowned; no crossing partially clipped chunk corners.
    for n in range(1,STEP+1):
     # Most interior states cannot terminate at the exact protected
     # boundary. Check the next row first, allocate full segment only at
     # a genuine candidate boundary. Identical route/ranking semantics.
     v=(q[0]+dx*n,q[1]+dz*n)
     nextrow=row((v[0]+dx,v[1]+dz),direction)
     if not all(covered(t) and not owns(t) for t in nextrow):continue
     v,A,B=segment(q,direction,n,first=k==start,terminal=True)
     if ok(interval(A|B),Y):
      ends.append((k,v,direction,n,cost+n,length[k]+n,Y));break
    v,A,B=segment(q,direction,first=k==start)
    if not ok(interval(A),Y):continue
    J=interval(B)
    for YY in (Y-1,Y,Y+1):
     if not ok(J,YY):continue
     kk=(v,YY,direction,min(2,runlen+1) if direction==heading else 1)
     # Prefer natural grade, fewer 90-degree corners, no parallel duplicate
     # near an existing trail. Shared trunk is inexpensive, not duplicated.
     earth=sum(abs(ground(t)-(Y if t in A else YY)) for t in A|B)
     turn=0 if direction==heading else 4
     shared=sum(t in grade for t in A|B)
     nc=cost+STEP+.3*earth+turn+2*abs(YY-Y)-min(1.5,shared*.04)
     if nc<costs.get(kk,1e12):
      costs[kk]=nc;length[kk]=length[k]+STEP;prev[kk]=k;heapq.heappush(queue,(nc,kk))
  long=[e for e in ends if e[5]>=100];available=long or ends
  if not available:results.append({'gate':g,'status':'no exact surveyed protected boundary path','searched_states':settled});continue
  startbiome=biomes.get(p,'unknown')
  # Different native climate is useful if genuinely in survey (never invent jungle);
  # prefer modest route costs and independent boundary endpoints.
  available.sort(key=lambda e:(0 if biomes.get(e[1],startbiome)!=startbiome else 1,e[4],e[1]))
  accepted=[]
  for k,v,direction,n,cost,LN,Y in available[:200]:
   if any(math.dist(v,e['terminal'])<48 for e in accepted):continue
   path=[k]
   while path[-1] in prev:path.append(prev[path[-1]])
   path.reverse();candidate={};stairs=[]
   valid=True
   for a,b in zip(path,path[1:]):
    q,y0,_,_=a;t,y1,d1,_=b;_,A,B=segment(q,d1,first=a==start)
    for q0,gy in [(q0,y0) for q0 in A]+[(q0,y1) for q0 in B]:
     if (q0 in candidate and candidate[q0]!=gy) or (q0 in grade and grade[q0]!=gy):valid=False;break
     candidate[q0]=gy
    if not valid:break
    if y0!=y1:
     dx,dz=d1;lo,hi=(A,B) if y0<y1 else (B,A);direction2=(dx,dz) if y0<y1 else (-dx,-dz)
     cross={q0 for q0 in lo if (q0[0]+direction2[0],q0[1]+direction2[1]) in hi}
     if len(cross)!=4:valid=False;break
     stairs.extend({'position':[u,min(y0,y1)+1,w],'facing':next(k for k,d2 in D.items() if d2==direction2)} for u,w in sorted(cross))
   if not valid:continue
   _,A,B=segment(k[0],direction,n,first=k==start,terminal=True)
   for q0 in A|B:
    if (q0 in candidate and candidate[q0]!=Y) or (q0 in grade and grade[q0]!=Y):valid=False;break
    candidate[q0]=Y
   if not valid or not candidate:continue
   if accepted and len(candidate.keys()&grade.keys())<8:continue
   edges=set(stair_edges)
   for s in stairs:
    x,y0,z=s['position'];dx,dz=D[s['facing']];edges.add(frozenset(((x,z),(x+dx,z+dz))))
   joint=grade|candidate
   if any(t in joint and joint[t]!=y0 and (abs(joint[t]-y0)!=1 or frozenset((q0,t)) not in edges) for q0,y0 in candidate.items() for t in adj(q0)):continue
   stair_edges=edges
   assert all(owns(q0) and covered(q0) and not dep[N(q0)] and q0 not in forbidden for q0 in candidate)
   assert all(candidate[q0]==F[q0] if q0 in F else abs(candidate[q0]-H[N(q0)])<=1 for q0 in candidate)
   route={'gate':g,'terminal':v,'terminal_outward':direction,'length_blocks':LN,'meets_minimum100':LN>=100,'actual_biome':biomes.get(v,'unknown'),'grade_columns':[[x,z,y0] for (x,z),y0 in sorted(candidate.items())],'stairs':stairs,'exact_boundary_next_row':sorted(row((v[0]+direction[0],v[1]+direction[1]),direction))}
   grade.update(candidate);accepted.append(route);routes.append(route)
   if len(accepted)>=M.get('branches_per_gate',2):break
  results.append({'gate':g,'status':'reserved' if accepted else 'no compatible full-width route','searched_states':settled,'routes':len(accepted),'min100_available':bool(long)})
 return {'schema_version':1,'stage':'trail reservations; final native support and Cycle authority verification required','world_seed':S['world_seed'],'cycle_region_revision_sha256':M['cycle_region_revision_sha256'],'routes':routes,'gate_results':results,'grade_columns':[[x,z,y] for (x,z),y in sorted(grade.items())],'audit':{'routes':len(routes),'exact_boundary_terminations':len(routes),'routes_at_least100':sum(r['meets_minimum100'] for r in routes),'owned_dry_columns':len(grade),'grade_overlap_modifications':0,'outside_protection_writes':0,'native_water_writes':0}}
def main():
 p=argparse.ArgumentParser();p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--base',type=pathlib.Path,required=True);p.add_argument('--protection',type=pathlib.Path,required=True);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
 S=read_profile(a.profile);L=json.loads((a.base/'layout.json').read_text());G=json.loads((a.base/'grade-field.json').read_text());M=json.loads(a.protection.read_text())
 assert M['source_layout_sha256']==G['source_city_layout_sha256']==sha((a.base/'layout.json').read_bytes())
 raw=json.loads(a.profile.read_text());biomes={}
 for k,c in raw['chunks'].items():
  cx,cz=map(int,k.split(','))
  for row,b in zip(c['columns'],c.get('surface_biomes',[])):
   biomes[cx*16+row[0],cz*16+row[1]]=b
 d=run(S,L,{(x,z):y for x,z,y in G['columns']},M,biomes);d.update(source_layout_sha256=M['source_layout_sha256'],source_profile_sha256=S['digest'],source_protection_sha256=sha(a.protection.read_bytes()));a.out.write_bytes(canonical(d));print(json.dumps(d['audit'],indent=2))
if __name__=='__main__':main()
