"""Exact full-width rampart path incl ground and deck landings."""
import collections,json,sys
from pathlib import Path
from audit04 import States
from citygen import adj,cells
from roof_asset04 import D
def reserve(report):
 mask=set()
 for a in report['rampart_access']:
  x,z=a['landing'];dx,dz=a['ascent'];px,pz=-dz,dx
  mask.update((x-dx*i+px*j,z-dz*i+pz*j) for i in range(-2,10) for j in range(2))
 return mask
def audit(d,r,G,by):
 S=States(by);err=[];checks=collections.Counter()
 def check(ok,msg,key):
  checks[key]+=1
  if not ok:err.append(msg)
 protected=reserve(r);farms=set().union(*(cells(p['cells']) for p in d['plots'] if 'cells' in p))
 check(not protected&farms,('ramp overlaps farm',sorted(protected&farms)[:10]),'farm_overlap')
 for a in r['rampart_access']:
  x,z=a['landing'];dx,dz=a['ascent'];px,pz=-dz,dx;h=G[x,z];face=D[dx,dz]
  for i in range(-2,10):
   for j in range(2):
    xx,zz=x-dx*i+px*j,z-dz*i+pz*j
    check((xx,zz) in G and G[xx,zz]==h,('ramp ground datum',xx,zz,G.get((xx,zz)),h),'grade')
    if 1<=i<=7:
     y=h+8-i;want=f'minecraft:stone_brick_stairs[facing={face},half=bottom,shape=straight,waterlogged=false]'
     check(S.get((xx,y,zz))==want,('ramp tread',xx,y,zz,S.get((xx,y,zz)),want),'tread')
     check(S.base((xx,y-1,zz)) not in ('minecraft:air','minecraft:water'),('ramp support',xx,y,zz),'support')
     start=y+1
    else:
     y=h if i>=8 else h+7
     check(S.base((xx,y,zz)) not in ('minecraft:air','minecraft:water'),('ramp landing floor',xx,y,zz),'landing_floor')
     start=y+1
    for yy in (start,start+1):
     check(S.base((xx,yy,zz))=='minecraft:air',('ramp approach/head blocked',xx,yy,zz,S.get((xx,yy,zz))),'headroom')
 for a,b in d.get('wall_verge_pairs',[]):
  a,b=tuple(a),tuple(b);check(G[a]==G[b],('wall verge trench',a,b,G[a],G[b]),'wall_flush_verges')
 for a,b in d.get('wall_foundation_pairs',[]):
  a,b=tuple(a),tuple(b);x,z=a;check(S.base((x,G[b],z))=='minecraft:stone_bricks',('wall exposed foundation',a,b,G[b],S.get((x,G[b],z))),'wall_foundation')
 return {'checks':dict(checks),'errors':err,'reserved_columns':len(protected)}
if __name__=='__main__':
 p=Path(sys.argv[1]);d=json.loads((p/'city-layout.json').read_text());r=json.loads((p/'report.json').read_text());G={(x,z):y for x,z,y in json.loads((p/'grade-field.json').read_text())['columns']};o=json.loads((p/'city-operations.json').read_text());res=audit(d,r,G,{tuple(map(int,k.split(','))):v for k,v in o['chunks'].items()});print(json.dumps(res,indent=2))
