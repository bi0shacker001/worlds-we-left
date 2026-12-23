"""Bounded local arterial replan, with dry first-verge and grade-distance
constraints before accepting geometry. Exact source conflict target supplied,
never hardcoded city policy. No new shape if safe candidate absent."""
import argparse,collections,itertools,json,pathlib
from irregular_graph19 import prepare,edge,pad,STEP,CUT
from gentle_site17 import read_profile
from city_geometry import adj,rect,canonical,sha
D={'north':(0,-1),'east':(1,0),'south':(0,1),'west':(-1,0)}
def run(S,proof,arterial,target):
 site=proof['site'];H,wet,_,_,f=prepare(S,site);x,z=site['origin'];o=site['orientation']//90;w,h=500,750
 def inv(q):
  a,b=q;a-=x;b-=z;return (a,b) if o==0 else (b,h-1-a) if o==1 else (w-1-a,h-1-b) if o==2 else (w-1-b,a)
 dirs=['north','east','south','west']
 R={inv((x,z)):y for x,z,y in proof['road_columns']};P={inv((x,z)):y for x,z,y in proof['grade_support_columns']};target=inv(target)
 use=collections.Counter();matches=[];all_edges=[]
 for i,path in enumerate(arterial['paths']):
  for j,((a,y),(b,Y)) in enumerate(zip(path,path[1:])):
   q,t=inv(tuple(a)),inv(tuple(b));l,r=edge(q,t);mask=l|r
   for v in mask:use[v]+=1
   all_edges.append((i,j,q,t,y,Y,mask))
   if target in mask:matches.append((i,j,q,t,y,Y,mask))
 if len(matches)!=1:return {'status':'declined ambiguous source edge ownership','matches':len(matches),'qualification':False},None
 i,j,a,b,y,Y,old=matches[0]
 # Remove only interior ownership unique to this one edge. Retain exact
 # shared endpoint pads and any existing other arterial/parcel approach.
 retain=pad(a)|pad(b)|{q for q in old if use[q]>1}
 approaches={inv(tuple(q)) for p in proof['plots'] for q in p['approach_columns']}|{inv(tuple(q)) for q in proof['plaza']['connector_columns']}
 remove=old-retain
 if remove&approaches:return {'status':'declined would remove existing parcel approach','qualification':False},None
 bridge={inv(tuple(q)) for q in proof['bridge']['deck_columns']};base={q:v for q,v in R.items() if q not in remove};fixed=base|P
 oldstairs=[]
 for p in proof['stair_reservations']:
  X,g,Z=p['position'];q=inv((X,Z));direction=D[dirs[(dirs.index(p['facing'])-o)%4]];t=q[0]+direction[0],q[1]+direction[1]
  if q not in remove and t not in remove:oldstairs.append((q,t,g))
 dx,dz=b[0]-a[0],b[1]-a[1];perp=(-dz,dx);attempts=[]
 def assess(path,grades):
  add={};steps=[]
  for q,t,g,G in zip(path,path[1:],grades,grades[1:]):
   if abs(g-G)>1:return None
   l,r=edge(q,t)
   for v,yy in [(v,g) for v in l]+[(v,G) for v in r]:
    if v not in H or v in wet or v in P or v in bridge or abs(H[v]-yy)>CUT or (v in base and base[v]!=yy) or (v in add and add[v]!=yy):return None
    add[v]=yy
   if g!=G:
    lo,hi=(l,r) if g<G else (r,l);vx,vz=((t[0]-q[0])//STEP,(t[1]-q[1])//STEP) if g<G else ((q[0]-t[0])//STEP,(q[1]-t[1])//STEP)
    cross={v for v in lo if (v[0]+vx,v[1]+vz) in hi}
    if len(cross)!=4:return None
    steps.extend((v,(v[0]+vx,v[1]+vz),min(g,G)+1) for v in cross)
  road=base|add;new_edges={frozenset((q,t)) for q,t,g in oldstairs+steps}
  if any(t in road and road[t]!=g and frozenset((q,t)) not in new_edges for q,g in add.items() for t in adj(q)):return None
  # Verify first dry verge of new edge layout, exact native support and
  # grade-distance constraints to existing nearby road/parcel anchors.
  local={}
  for q,g in add.items():
   for t in adj(q):
    if t not in H or t in wet or t in road or t in P or t in bridge:continue
    local.setdefault(t,[]).append(g)
  for t,values in local.items():
   if max(values)-min(values)>1:return None
   g=min(values)
   if abs(H[t]-g)>CUT:return None
   # Conservative 1-block/block local grade-distance constraint; no new
   # artificial retaining face assumed. Existing support remains exact.
   for u in rect([t[0]-6,t[0]+6,t[1]-6,t[1]+6]):
    if u in fixed and abs(fixed[u]-g)>abs(t[0]-u[0])+abs(t[1]-u[1]):return None
  return road,steps,len(local),sum(abs(H[t]-g) for t,g in add.items())
 best=None
 for sign in (-1,1):
  for n in (1,2):
   p=[a]+[(a[0]+perp[0]*sign*k,a[1]+perp[1]*sign*k) for k in range(1,n+1)]+[(b[0]+perp[0]*sign*k,b[1]+perp[1]*sign*k) for k in range(n,0,-1)]+[b]
   tested=0;passed=0
   for G in itertools.product(range(min(y,Y)-2,max(y,Y)+3),repeat=len(p)-2):
    grades=(y,)+G+(Y,);tested+=1
    if any(abs(a-b)>1 for a,b in zip(grades,grades[1:])):continue
    r=assess(p,grades)
    if r:
     passed+=1
     score=(r[3],len(p),grades)
     if best is None or score<best[0]:best=(score,p,grades,r)
   attempts.append({'offset_blocks':sign*n*STEP,'grade_combinations':tested,'pre_freeze_passes':passed})
 report={'source_target':f(target),'original_edge_world':[f(a),f(b)],'original_grades':[y,Y],'unique_old_columns_removed':len(remove),'attempts':attempts,'qualification':False}
 if best is None:report['status']='declined: all bounded local reroutes failed hard verge/grade-distance/ownership constraints';return report,None
 _,p,grades,(R2,steps,n,cost)=best
 new=dict(proof);new['road_columns']=[[XX,ZZ,g] for q,g in sorted(R2.items()) for XX,ZZ in [f(q)]]
 new['stair_reservations']=[{'position':[f(q)[0],g,f(q)[1]],'facing':dirs[(dirs.index({v:k for k,v in D.items()}[(t[0]-q[0],t[1]-q[1])])+o)%4]} for q,t,g in oldstairs+steps]
 new['stage']='local pre-freeze arterial correction candidate, terrain not confirmed'
 report.update(status='bounded local corridor with hard verge/grade-distance constraints passes',replacement_nodes=[f(q) for q in p],replacement_grades=grades,new_verges_checked=n,added_road_native_cut_fill=cost)
 return report,new
def main():
 p=argparse.ArgumentParser();p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--proof',type=pathlib.Path,required=True);p.add_argument('--arterial',type=pathlib.Path,required=True);p.add_argument('--target',type=int,nargs=2,required=True);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
 S=read_profile(a.profile);d=json.loads(a.proof.read_text());r=json.loads(a.arterial.read_text());assert S['digest']==d['source_profile_sha256']==r['source_profile_sha256'];v,n=run(S,d,r,tuple(a.target));v['source_proof_sha256']=sha(a.proof.read_bytes());a.out.mkdir(exist_ok=False);(a.out/'audit.json').write_bytes(canonical(v))
 if n:(a.out/'local-candidate.json').write_bytes(canonical(n))
 print(json.dumps(v,indent=2))
if __name__=='__main__':main()
