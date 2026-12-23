"""Choose whole staircase assets before generating shell, avoiding reserved basement access."""
def choose(p,n,reserved,stride=None):
 stride=stride or p.get('clear_floor_height',5)+1
 x,X,z,Z=p['bounds']; excluded=set(reserved)
 if n<=1:return []
 candidates=[]
 for axis in ('x','z'):
  u,U,v,V=(x,X,z,Z) if axis=='x' else (z,Z,x,X)
  for a in range(u+2,U-stride):
   for b in range(v+1,V-(5 if n>2 else 2)):
    for forward in (True,False):
     paths=[]
     for s in range(n-1):
      f=(s%2==0)==forward;vv=b if s%2==0 else b+3
      run=[]
      for step in range(stride):
       uu=a+step if f else a+stride-1-step
       for lane in (0,1):run.append((*((uu,vv+lane) if axis=='x' else (vv+lane,uu)),step))
      # support at approach and top landing, and enough clearance to turn
      ends=[]
      for uu in (a-1,a+stride):
       for vv0 in range(vv,vv+2):ends.append((uu,vv0) if axis=='x' else (vv0,uu))
      paths.append((run,ends,'east' if f else 'west') if axis=='x' else (run,ends,'south' if f else 'north'))
     used={(xx,zz) for run,ends,_ in paths for xx,zz,_ in run}|{q for _,ends,_ in paths for q in ends}
     if not all(x<xx<X and z<zz<Z for xx,zz in used):continue
     low={(xx,zz) for xx,zz,step in paths[0][0] if step<3}
     low.update(paths[0][1][:2] if forward else paths[0][1][2:])
     if low&excluded:continue
     if p.get('courtyard_bounds'):
      ca,cb,cc,ce=p['courtyard_bounds'];ca=max(ca,x+10);cc=max(cc,z+9)
      if any(ca-1<=xx<=cb+1 and cc-1<=zz<=ce+1 for xx,zz in used):continue
     # Prefer existing west/north interior wing but never doorway or reserved route.
     score=sum(abs(xx-x-4)+abs(zz-z-3) for xx,zz in used)
     candidates.append((score,axis,a,b,not forward,paths))
 if not candidates:raise ValueError(('no legal stairs asset',p['name'],p['bounds'],len(excluded)))
 return min(candidates,key=lambda v:v[:-1])[-1]
