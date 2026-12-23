#!/usr/bin/env python3
"""Freeze exact absolute graded city plan and native chunk slices; no live writes."""
import argparse,collections,hashlib,json,pathlib,os,shutil,tempfile
from graded_city import plan,SEED
from cityops import split,BLOCK
from citygen import cells,rect,adj,rows
from worldgen import canonical,sha,VERSION
ROOT=pathlib.Path(__file__).parent
DONOR=None
def compile03(d,r,l,G,W,stairs):
 by=collections.defaultdict(lambda:{'grade_mask':[],'grade_columns':[],'operations':[]})
 for y in sorted(set(G.values())):
  m={q for q,h in G.items() if h==y}
  for a,b,z in rows(m):
   for key,o in split((a,y,z,b,y,z,'minecraft:grass_block')):
    by[key]['grade_mask'].append([o[0],o[2],o[3],o[5]])
    by[key]['grade_columns'].append([o[0],o[2],o[3],o[5],y])
 for op in W.ops:
  if not BLOCK.fullmatch(op[-1]):raise ValueError(('invalid state',op))
  for key,o in split(op):by[key]['operations'].append(o)
 return by
def audit03(d,r,l,G,W,stairs,by):
 road=set().union(*(l[k] for k in ('major','major_edge','minor','minor_edge')))
 expected={};treecheck=0;plaza=l['plaza']
 for x,z in road:
  h=G[x,z];material='smooth_stone' if (x,z) in plaza else ('polished_andesite' if (x,z) in l['major'] else 'stone_bricks' if (x,z) in l['major_edge'] else 'coarse_dirt' if (x,z) in l['minor'] else 'gravel')
  expected[x,h,z]='minecraft:'+material;expected[x,h+1,z]='minecraft:air';expected[x,h+2,z]='minecraft:air'
 for x,y,z,f,shape in stairs:expected[x,y,z]=f'minecraft:stone_brick_stairs[facing={f},half=bottom,shape={shape},waterlogged=false]'
 for x,z in plaza:expected[x,G[x,z],z]='minecraft:smooth_stone'
 for p in d['plots']:
  if p['kind'] in ('home','civic'):
   for x,z in p['gate_or_door']:
    h=p['ground_y']
    for y,half in [(h+1,'lower'),(h+2,'upper')]:expected[x,y,z]='door:'+half
    dx,dz={'east':(1,0),'west':(-1,0),'north':(0,-1),'south':(0,1)}[p['entrance_side']]
    assert G[x+dx,z+dz]==h,('door grade',p['name'])
  else:
   a=cells(p['cells']);fence=cells(p['fence_mask']);gates=cells(p['gate_or_door']);h=p['ground_y']
   # Flood from outside, closed gate pair is blocked. No livestock leak.
   x,X,z,Z=p['bounds'];outer=rect([x-1,X+1,z-1,Z+1]);blocked=fence|gates;outside={(x-1,z-1)};todo=list(outside)
   while todo:
    for q in adj(todo.pop()):
     if q in outer and q not in blocked and q not in outside:outside.add(q);todo.append(q)
   if outside&(a-blocked):raise ValueError(('farm fence leak',p['name'],list(outside&(a-blocked))[:5]))
   for x,z in fence:
    if not any(n in fence|gates for n in adj((x,z))):raise ValueError(('isolated fence post',p['name'],x,z))
    expected[x,h+1,z]='fence'
   dx,dz={'east':(1,0),'west':(-1,0),'north':(0,-1),'south':(0,1)}[p['entrance_side']]
   for x,z in gates:
    assert (x+dx,z+dz) in road and G[x+dx,z+dz]==h and (x-dx,z-dz) not in fence,('farm gate access',p['name'],x,z)
    expected[x,h+1,z]='gate:'+p['entrance_side']
 for t in d['landscape_resolved']['trees']:
  x,y,z=t['root'];expected[x,y,z]='minecraft:grass_block';treecheck+=1
  for q in t['log_positions']:expected[tuple(q)]='log:'+t['species'];treecheck+=1
  for q in t['leaf_positions']:expected[tuple(q)]='leaf:'+t['species'];treecheck+=1
 for p in d['landscape_resolved']['plants']:
  x,y,z=p['root'];expected[x,y,z]='minecraft:grass_block';expected[x,y+1,z]='plant'
 # Verify tower floors and backed ladders explicitly.
 for tx,tz in r['towers']:
  h=G[tx,tz]
  for x,z in rect([tx-3,tx+3,tz-3,tz+3]):
   expected[x,h,z]='minecraft:stone_bricks'
   if (x,z)!=(tx+3,tz):expected[x,h+7,z]='minecraft:stone_bricks'
  for y in range(h+1,h+13):
   expected[tx+3,y,tz]='ladder'
   expected[tx+4,y,tz]='minecraft:stone_bricks'
 states={};index=collections.defaultdict(list)
 for p in expected:index[p[0]//16,p[2]//16].append(p)
 outside=[];x0,X0,z0,Z0=d['bounds']
 for (cx,cz),v in by.items():
  target={(x,z):h for x0,z0,x1,z1,h in v['grade_columns'] for x in range(x0,x1+1) for z in range(z0,z1+1)}
  samples=collections.defaultdict(list)
  for x,y,z in index[cx,cz]:samples[z%16].append((x%16,y,(x,y,z)))
  for x,y,z,X,Y,Z,b in v['operations']:
   # Native writes must have exact prepared columns, including under towers.
   bad=[(cx*16+a,cz*16+c) for a in range(x,X+1) for c in range(z,Z+1) if (a,c) not in target]
   if bad:outside.append((b,bad[:3]))
   for zz in range(z,Z+1):
    for xx,yy,p in samples.get(zz,[]):
     if x<=xx<=X and y<=yy<=Y:states[p]=b
 mismatch=[]
 for p,e in expected.items():
  b=states.get(p,'minecraft:air')
  valid=(b==e or (e=='fence' and b.startswith('minecraft:oak_fence[')) or (e.startswith('gate:') and b.startswith('minecraft:oak_fence_gate[') and 'facing='+e.split(':')[1] in b and 'open=false' in b) or (e.startswith('door:') and b.startswith('minecraft:spruce_door[') and 'half='+e.split(':')[1] in b) or (e.startswith('log:') and b.startswith('minecraft:'+e.split(':')[1]+'_log')) or (e.startswith('leaf:') and b.startswith('minecraft:'+e.split(':')[1]+'_leaves')) or (e=='ladder' and b.startswith('minecraft:ladder[')) or (e=='plant' and b!='minecraft:air'))
  if not valid:mismatch.append((p,e,b))
 return {'grade_column_count':len(G),'grade_histogram':dict(sorted(collections.Counter(G.values()).items())),'road_columns':len(road),'plaza_columns':len(plaza),'stair_transitions':len(stairs),'tree_block_checks':treecheck,'trees':r['tree_count'],'plants':r['plant_count'],'checked_states':len(expected),'mismatches':mismatch,'out_of_mask_ops':outside,'farm_enclosures':10,'tower_count':len(r['towers'])}
def main():
 p=argparse.ArgumentParser();p.add_argument('--out',type=pathlib.Path,required=True);p.add_argument('--audit-only',action='store_true');p.add_argument('--donor',type=pathlib.Path,required=True);p.add_argument('--base-layout',type=pathlib.Path,required=True);p.add_argument('--base-manifest',type=pathlib.Path,required=True);a=p.parse_args()
 donor=json.loads(a.donor.read_bytes());d,r,l,G,W,stairs,blocked=plan(donor=donor['points'],layout_path=a.base_layout);assert not blocked
 by=compile03(d,r,l,G,W,stairs);result=audit03(d,r,l,G,W,stairs,by)
 print(json.dumps({k:(len(v) if isinstance(v,list) else v) for k,v in result.items()},indent=2),flush=True);print('sample mismatches',result['mismatches'][:12],flush=True);print('sample outside',result['out_of_mask_ops'][:8],flush=True)
 if result['mismatches'] or result['out_of_mask_ops']:raise ValueError('iteration03 block-level audit failed')
 if a.audit_only:return
 # Exact immutable plan and chunk exporter; no server write.
 if a.out.exists():raise FileExistsError(a.out)
 lb=canonical(d);ops={'schema_version':2,'generator_version':VERSION,'world_seed':SEED,'city_layout_sha256':sha(lb),'ground_block_y':72,'bounds':d['bounds'],'chunks':{f'{cx},{cz}':v for (cx,cz),v in sorted(by.items())},'terrain_preparation':'exact-per-column-grade','precedence':'planned donor prep to grade, ordered absolute local ops last-write-wins','fixture':False}
 ob=canonical(ops)
 resolved={'schema_version':1,'generator_version':VERSION,'world_seed':SEED,'city_bounds':d['bounds'],'natural_reserve_bounds':[-362,137,228,477],'terrain':{'grade_columns':[[x,z,h] for (x,z),h in sorted(G.items())],'partial_donor_sha256':sha(a.donor.read_bytes()),'donor_scope':donor['coverage_scope'],'shared_grade_no_independent_road_levels':True},'stairs':stairs,'harbor':d['harbor'],'plots':d['plots'],'landscape':d['landscape_resolved'],'volume_operations':[list(q) for q in W.ops],'quality':result,'biome':'minecraft:plains','downward_status':'variable-grade layout for separate planned basements; runtime typed lifecycle pending'}
 rb=canonical(resolved)
 m=json.loads(a.base_manifest.read_text());m['city_layout_sha256']=sha(lb);m['city_operations_sha256']=sha(ob);m['resolved_plan_sha256']=sha(rb);m['rules']['city']['elevation_policy']='shared-graded-field-v1';m['rules']['city']['iteration']='03';m['rules']['city']['biome']='minecraft:plains';m['rules']['city']['basements']={'enabled':False};m['rules']['seam']['policy']='apply'
 mb=canonical(m);a.out.mkdir()
 for name,b in [('manifest.json',mb),('city-layout.json',lb),('city-operations.json',ob),('resolved-plan.json',rb),('audit.json',canonical(result)),('grade-field.json',canonical({'columns':resolved['terrain']['grade_columns']})),('report.json',canonical(r))]:(a.out/name).write_bytes(b)
 (a.out/'manifest.sha256').write_text(sha(mb)+'\n')
 print('digests',sha(mb),sha(lb),sha(ob),sha(rb))
if __name__=='__main__':main()
