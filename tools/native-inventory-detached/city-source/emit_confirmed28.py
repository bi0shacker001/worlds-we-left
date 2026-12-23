"""Compile exact solver-confirmed terrain and roads; buildings separate.
No live commands. Only grade columns and road/plaza surface operations.
Native adapter must validate terrain, vegetation, structures before writes."""
import argparse, collections, json, pathlib, hashlib
from city_geometry import adj,rect,canonical,sha
from gentle_site17 import read_profile
from irregular_regrade24 import D
def main():
 p=argparse.ArgumentParser();p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--candidate',type=pathlib.Path,required=True);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
 S=read_profile(a.profile);files={k:a.candidate/k for k in ('grade-proposal.json','proof.json','audit.json')}
 src={k:sha(v.read_bytes()) for k,v in files.items()};P,G,A=[json.loads(files[k].read_text()) for k in ('proof.json','grade-proposal.json','audit.json')];assert A['qualification'] and A['source_profile_sha256']==S['digest']==P['source_profile_sha256']
 H=S['H'];W=S['width'];sx,X,sz,Z=S['bounds'];N=lambda q:(q[1]-sz)*W+q[0]-sx
 F={(x,z):y for x,z,y in G['columns']};R={(x,z):y for x,z,y in G['road_columns']};Q=rect(G['plaza']['bounds']);assert Q<=F.keys()
 for q,y in F.items():assert sx<=q[0]<=X and sz<=q[1]<=Z and S['depth'][N(q)]==0 and abs(H[N(q)]-y)<=A.get('planned_max_cut_fill',12)
 stairs={}
 for s in G['stair_reservations']:
  x,y,z=s['position'];q=x,z;dx,dz=D[s['facing']];t=x+dx,z+dz;assert R[q]+1==y==R[t]
  assert q not in stairs or stairs[q]==s['facing']
  stairs[q]=s['facing']
 for q,y in R.items():
  assert F[q]==y
  for t in adj(q):
   if t in R and R[t]>y:assert R[t]==y+1 and D[stairs[q]]==(t[0]-q[0],t[1]-q[1])
 for plot in G['plots']:
  assert all(F[q]==plot['ground_y'] for q in rect(plot['bounds']))
  assert all(R[tuple(q)]==plot['ground_y'] for q in plot['exterior_landing'])
 chunks=collections.defaultdict(lambda:{'grade_columns':[],'operations':[]})
 def cell(q):
  x,z=q;return chunks[f'{x//16},{z//16}'],x%16,z%16
 owned=set(R)|Q|set().union(*(rect(v['bounds']) for v in G['plots']))|{tuple(q) for q in G['bridge']['deck_columns'] if tuple(q) in F}
 changed={q for q,y in F.items() if y!=H[N(q)]}
 assert not any((q[0] in (sx,X) or q[1] in (sz,Z)) for q in changed)
 # Preserve all untouched native terrain, including unchanged apron.
 for q in sorted(changed|owned):
  y=F[q];c,x,z=cell(q);c['grade_columns'].append([x,z,x,z,y])
 # Preserve square ownership over connector and road. Stone perimeter on arterial.
 for q,y in sorted((R|{q:F[q] for q in Q}).items()):
  c,x,z=cell(q)
  if q in Q:state='minecraft:polished_andesite'
  elif q in stairs:
   c['operations'].append([x,y,z,x,y,z,'minecraft:stone_bricks']);state=f'minecraft:stone_brick_stairs[facing={stairs[q]},half=bottom,shape=straight,waterlogged=false]';y+=1
  else:state='minecraft:stone_bricks' if any(t not in R for t in adj(q)) else 'minecraft:polished_andesite'
  c['operations'].append([x,y,z,x,y,z,state])
 # Bridge separate structure, not grade write into native river; native adapter gates this.
 b=G['bridge']
 B={tuple(q) for q in b['deck_columns']};by=b['deck_y'];rails=set()
 if B:
  x0,x1=min(x for x,z in B),max(x for x,z in B);z0,z1=min(z for x,z in B),max(z for x,z in B)
  along_x=x1-x0>z1-z0;assert min(x1-x0,z1-z0)==3
  rails={q for q in B if (q[1] in (z0,z1) if along_x else q[0] in (x0,x1))}
  dry_end=set()
  for q in B:
   n=N(q);depth=S['depth'][n];assert (depth and H[n]+depth-1<by) or (q in F and F[q]<=by)
   c,x,z=cell(q);c.setdefault('bridge_operations',[]).append([x,by,z,x,by,z,'minecraft:spruce_planks'])
   if q in rails:
    state='minecraft:spruce_fence['+','.join(f'{d}={str((q[0]+dx,q[1]+dz) in rails).lower()}' for d,(dx,dz) in sorted(D.items()))+',waterlogged=false]'
    c['bridge_operations'].append([x,by+1,z,x,by+1,z,state])
   for t in adj(q):
    if t not in B and t in R and R[t]==by:dry_end.add(t)
  assert len(dry_end)>=8 and len({t[0] if along_x else t[1] for t in dry_end})>=2
  assert all(S['depth'][N(q)]==0 for q in dry_end)
 # Exact road graph excluding parapets and rails, including bridge interior.
 blocked={tuple(v['road_edge']) for v in G.get('native_cliff_guard_reservations',[])}|rails
 walk=(set(R)|Q|B)-blocked;seen={min(Q)};todo=list(seen)
 for q in todo:
  for t in adj(q):
   if t in walk and t not in seen:
    y=by if q in B else F[q];Y=by if t in B else F[t]
    if y==Y or (Y==y+1 and q in stairs and D[stairs[q]]==(t[0]-q[0],t[1]-q[1])) or (y==Y+1 and t in stairs and D[stairs[t]]==(q[0]-t[0],q[1]-t[1])):
     seen.add(t);todo.append(t)
 assert seen==walk,('unreachable',len(walk-seen),sorted(walk-seen)[:10])
 assert all(all(tuple(q) in seen for q in plot['exterior_landing']) for plot in G['plots'])
 bridge={'columns':b['deck_columns'],'deck_y':by,'piles':[],'design':'bank-supported no-fluid timber span','dry_bank_support_cells':sorted(dry_end) if B else [],'native_water_cells_untouched':sum(bool(S['depth'][N(q)]) for q in B),'walk_cells':len(B-rails)}
 
 # Two actual natural cliff edges: supported solid-height masonry parapet,
 # on the already owned grade, never at a doorway or stair.
 for guard in G.get('native_cliff_guard_reservations',[]):
  q=tuple(guard['road_edge']);assert q in R and q not in stairs
  assert not any(q in map(tuple,plot['exterior_landing']) for plot in G['plots'])
  y=R[q]+1;c,x,z=cell(q);c['operations'].append([x,y,z,x,y,z,'minecraft:stone_bricks'])
 # Compact grade rectangles along X on each same-z/Y row.
 for c in chunks.values():
  rows=collections.defaultdict(list)
  for x,z,X,Z,y in c['grade_columns']:rows[z,y].append(x)
  comp=[]
  for (z,y),xs in sorted(rows.items()):
   xs.sort();lo=hi=xs[0]
   for x in xs[1:]:
    if x==hi+1:hi=x
    else:comp.append([lo,z,hi,z,y]);lo=hi=x
   comp.append([lo,z,hi,z,y])
  c['grade_columns']=comp
 layout={**P,**{k:G[k] for k in ('plots','road_columns','plaza','stair_reservations','bridge')},'stage':'terrain-confirmed','terrain_source_sha256':S['digest'],'grade_audit_sha256':src['audit.json'],'qualification':'exact dry grade feasibility and native-only changed-column ownership audit; structural/native emission pending'}
 lb=canonical(layout);grade={'columns':G['columns'],'source_city_layout_sha256':sha(lb),'source_profile_sha256':S['digest'],'stage':'terrain-confirmed'}
 out={'schema_version':1,'world_seed':S['world_seed'],'stage':'terrain-confirmed','plan_digest':sha(lb),'source_profile_sha256':S['digest'],'source_digests':src,'bridge_audit':bridge,'connected_walk_columns':len(seen),'max_cut_fill':A.get('planned_max_cut_fill',12),'chunks':dict(chunks)}
 a.out.mkdir(exist_ok=False);(a.out/'layout.json').write_bytes(lb);(a.out/'grade-field.json').write_bytes(canonical(grade));(a.out/'terrain-road-operations.json').write_bytes(canonical(out));(a.out/'bridge-reservations.json').write_bytes(canonical(bridge))
 print('PASS',len(layout['plots']),len(F),len(changed|owned),len(chunks),len(R),len(stairs),len(Q),'layout',sha(lb),'ops',sha(canonical(out)))
if __name__=='__main__':main()
