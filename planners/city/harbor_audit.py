#!/usr/bin/env python3
"""Exact shoreline block-state and ownership audit, no overlap with existing city prep."""
import argparse,collections,json,pathlib
from citygen import rows,adj
from cityops import split
from worldgen import canonical,sha
ROOT=pathlib.Path(__file__).parent
def audit(source,harbor):
 h=json.loads((harbor/'shoreline-resolved-plan.json').read_text());G={(x,z):y for x,z,y in json.loads((source/'grade-field.json').read_text())['columns']}
 target={(x,z):y for x,z,y in h['grade_columns']};overlap=set(target)&set(G)
 if any(target[p]!=G[p] for p in overlap):raise ValueError('shoreline grade conflicts with existing city')
 # First pair is existing road end; no duplicate prep or write. All remaining
 # terrain/road starts adjacent to the exact city landing.
 for p in overlap:del target[p]
 ops=[]
 for x,y,z,X,Y,Z,b in h['volume_operations']:
  for zz in range(z,Z+1):
   start=None
   for xx in range(x,X+2):
    okay=xx<=X and (xx,zz) not in overlap
    if okay and start is None:start=xx
    elif not okay and start is not None:ops.append([start,y,zz,xx-1,Y,zz,b]);start=None
 by=collections.defaultdict(lambda:{'grade_mask':[],'grade_columns':[],'operations':[]})
 for y in sorted(set(target.values())):
  for a,b,z in rows({p for p,t in target.items() if t==y}):
   for k,o in split((a,y,z,b,y,z,'minecraft:grass_block')):
    by[k]['grade_mask'].append([o[0],o[2],o[3],o[5]]);by[k]['grade_columns'].append([o[0],o[2],o[3],o[5],y])
 for op in ops:
  for k,o in split(op):by[k]['operations'].append(o)
 water={tuple(q) for q in h['water_cells']};bed={(x,z):y for x,z,y in h['bed_columns']};pier={tuple(q) for q in h['pier_cells']};piles={(x,z):(y,Y) for x,y,z,Y in h['pilings']}
 approach={(x,z):y for x,z,y in h['approach_grade_columns']}
 # Connectivity across physically accessible dry approach and deck.
 access=set(approach)|pier;seen={next(iter(access))};todo=list(seen)
 while todo:
  for q in adj(todo.pop()):
   if q in access and q not in seen:seen.add(q);todo.append(q)
 assert seen==access and pier&water
 expected={}
 for p,y in bed.items():
  x,z=p
  for yy in range(y+1,63):expected[x,yy,z]='minecraft:water'
  expected[x,y,z]='minecraft:sand'
 for x,z in pier:
  expected[x,63,z]='minecraft:spruce_planks'
 for (x,z),(y,Y) in piles.items():
  for yy in range(y,Y+1):expected[x,yy,z]='minecraft:stripped_oak_log[axis=y]'
 for x,y,z,f in h['stairs']:
  p=(x,z);delta={'east':(1,0),'west':(-1,0),'north':(0,-1),'south':(0,1)}[f];q=(x+delta[0],z+delta[1])
  assert approach[p]==y-1 and approach[q]==y,('stair slope mismatch',x,y,z,f)
  expected[x,y,z]=f'minecraft:stone_brick_stairs[facing={f},half=bottom,shape=straight,waterlogged=false]'
 # Verify a continuous dry bank meets water at a grade >=63.
 dry_neighbors={q for p in water for q in adj(p) if q not in water}
 assert all(target.get(p,G.get(p,-999))>=63 for p in dry_neighbors)
 final={};wanted=collections.defaultdict(list)
 for x,y,z in expected:wanted[x//16,z//16].append((x,y,z))
 outmask=[]
 for (cx,cz),v in by.items():
  candidates=collections.defaultdict(list)
  for x,y,z in wanted[cx,cz]:candidates[z%16].append((x%16,y,(x,y,z)))
  mask={(a,c) for x,z,X,Z,h0 in v['grade_columns'] for a in range(x,X+1) for c in range(z,Z+1)}
  for x,y,z,X,Y,Z,b in v['operations']:
   if any((a,c) not in mask for a in range(x,X+1) for c in range(z,Z+1)):outmask.append((cx,cz,x,y,z,b))
   for zz in range(z,Z+1):
    for xx,yy,p in candidates[zz]:
     if x<=xx<=X and y<=yy<=Y:final[p]=b
 wrong=[(p,e,final.get(p,'minecraft:air')) for p,e in expected.items() if final.get(p,'minecraft:air')!=e]
 if wrong or outmask:raise ValueError(('shoreline block audit failed',wrong[:6],outmask[:6]))
 h['grade_columns']=[[x,z,y] for (x,z),y in sorted(target.items())];h['volume_operations']=ops
 h['audit'].update({'existing_road_columns_excluded_from_shoreline_prep':len(overlap),'city_preparation_overlap':len(target.keys()&G.keys()),'water_pier_stair_final_checks':len(expected),'block_state_mismatches':0,'outside_grade_ops':0,'dry_bank_neighbor_checks':len(dry_neighbors),'connected_approach_and_deck_cells':len(access)})
 return h,{f'{x},{z}':v for (x,z),v in sorted(by.items())}
if __name__=='__main__':
 p=argparse.ArgumentParser();p.add_argument('--source',type=pathlib.Path,required=True);p.add_argument('--harbor',type=pathlib.Path,required=True);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
 h,o=audit(a.source,a.harbor);a.out.mkdir(exist_ok=False);(a.out/'shoreline-resolved-plan.json').write_bytes(canonical(h));(a.out/'shoreline-chunks.json').write_bytes(canonical(o));print(json.dumps(h['audit'],indent=2));print('SHA',sha(canonical(h)),sha(canonical(o)))
