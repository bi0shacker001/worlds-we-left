"""Replay actual generated fills/setblocks against the complete road mask and critical entries."""
import argparse,bisect,collections,json,pathlib
def audit(layout,report,commands):
 grade=report['ground_block_y'];R={tuple(c) for k in ('primary_core','primary_edge','minor_core','minor_edge') for c in layout[k]}
 sample={(x,y,z) for x,z in R for y in range(grade,grade+3)}
 expected={};D={'east':(1,0),'west':(-1,0),'north':(0,-1),'south':(0,1)}
 for p in report['rampart_access']:
  x,z=p['landing'];sx,sz=p['ascent'];px,pz=-sz,sx
  for i in range(7,0,-1):
   y=grade+8-i
   for j in range(2):
    xx=x-sx*i+px*j;zz=z-sz*i+pz*j
    expected[xx,y,zz]='stone_brick_stairs';expected[xx,y+1,zz]='air';expected[xx,y+2,zz]='air'
  for j in range(2):
   xx=x+px*j;zz=z+pz*j
   expected[xx,grade+7,zz]='stone_bricks';expected[xx,grade+8,zz]='air';expected[xx,grade+9,zz]='air'
 for x,y,z,side in report['doors']:
  dx,dz=D[side];expected[x,y,z]='spruce_door';expected[x,y+1,z]='spruce_door'
  for yy in (y,y+1):expected[x+dx,yy,z+dz]='air'
 sample|=set(expected);by=collections.defaultdict(list)
 for x,y,z in sample:by[z].append((x,y))
 for z in by:by[z].sort()
 state={}
 for line in commands:
  p=line.split();x,y,z=map(int,p[1:4]);X,Y,Z=map(int,p[4:7]) if p[0]=='fill' else (x,y,z);b=p[-1].split('minecraft:')[1].split('[')[0]
  if Y<grade or y>grade+9:continue
  for zz in range(z,Z+1):
   xs=by.get(zz,[]);s=bisect.bisect_left(xs,(x,-100));e=bisect.bisect_right(xs,(X,400))
   for xx,yy in xs[s:e]:
    if y<=yy<=Y:state[xx,yy,zz]=b
 wrong=[(p,b,state.get(p,'air')) for p,b in expected.items() if state.get(p,'air')!=b]
 wrongroad=[(x,z) for x,z in R if state.get((x,grade,z)) not in ('polished_andesite','stone_bricks','coarse_dirt','gravel') or any(state.get((x,y,z),'air')!='air' for y in (grade+1,grade+2))]
 return {'entry_checks':len(expected),'entry_failures':wrong,'road_cross_columns':len(R),'road_failures':wrongroad}
if __name__=='__main__':
 p=argparse.ArgumentParser();p.add_argument('--layout',type=pathlib.Path,default=pathlib.Path(__file__).with_name('approved-layout.json'));p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
 result=audit(json.loads(a.layout.read_text()),json.loads((a.out/'report.json').read_text()),(a.out/'surface.mcfunction').read_text().splitlines())
 print(json.dumps(result,indent=2));(a.out/'block-audit.json').write_text(json.dumps(result,indent=2)+'\n')
 assert not result['entry_failures'] and not result['road_failures']
