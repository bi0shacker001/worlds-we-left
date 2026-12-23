"""Exact planned shore grade + unchanged native donor comparison; rendered schematic."""
import json,math,sys
from pathlib import Path
hdir=Path(sys.argv[1]);profile=Path(sys.argv[2]);city=Path(sys.argv[3]);h=json.loads((hdir/'shoreline-resolved-plan.json').read_text());d=json.loads(profile.read_text())
x0,X,z0,Z=h['shoreline_bounds']
G={};native_water={}
for k,v in d['chunks'].items():
 cx,cz=map(int,k.split(','))
 for x,z,y,*rest in v['columns']:
  xx,zz=cx*16+x,cz*16+z
  if x0<=xx<=X and z0<=zz<=Z:
   G[xx,zz]=y
   if len(rest)>2 and rest[2] is not None:native_water[xx,zz]=rest[2]
G.update({(x,z):y for x,z,y in json.loads((city/'grade-field.json').read_text())['columns'] if x0<=x<=X and z0<=z<=Z})
G.update({(x,z):y for x,z,y in h['grade_columns']})
water=set(map(tuple,h['water_cells']));pier=set(map(tuple,h['pier_cells']));path={(x,z) for x,z,y in h['approach_grade_columns']}
changed={(x,z) for x,z,y in h['grade_columns']}|{(x,z) for x,z,y in json.loads((city/'grade-field.json').read_text())['columns']}
for q,y in native_water.items():
 if q not in changed:G[q]=max(G[q],y)
for q in water:G[q]=h['water_y']
for q in pier:G[q]=h['deck_y']
def color(q):
 if q in pier:return '#b18454'
 if q in water:return '#4d9ebe'
 if q in native_water and q not in changed:return '#82afb6'
 if q in path:return '#a5a9a5'
 y=G[q];v=max(80,min(170,110+(y-70)*2));return '#%02x%02x%02x'%(int(v*.85),v,int(v*.66))
s=2
def pt(x,z,y):return 600+s*((x-x0)-(z-z0)),110+s*.45*((x-x0)+(z-z0))-s*1.2*(y-70)
def poly(f,pts,col):
 f.write('<polygon points="'+' '.join('%.1f,%.1f'%pt(*p) for p in pts)+'" fill="'+col+'"/>')
with (hdir/'harbor-grade-isometric.svg').open('w') as f:
 f.write('<svg xmlns="http://www.w3.org/2000/svg" width="1240" height="760"><rect width="1240" height="760" fill="#f1f2ec"/><text x="20" y="30" font-family="sans-serif" font-size="20">04 engineered waterfront · planned surface + exact native outer grade</text>')
 for x,z in sorted(G,key=lambda q:sum(q)):
  y=G[x,z];c=color((x,z))
  for dx,dz in ((1,0),(0,1)):
   yn=G.get((x+dx,z+dz),y)
   if yn>=y:continue
   if dx:poly(f,[(x+1,z,yn),(x+1,z+1,yn),(x+1,z+1,y),(x+1,z,y)],'#65785d')
   else:poly(f,[(x,z+1,yn),(x+1,z+1,yn),(x+1,z+1,y),(x,z+1,y)],'#77876f')
  poly(f,[(x,z,y),(x+1,z,y),(x+1,z+1,y),(x,z+1,y)],c)
 f.write('<text x="20" y="730" font-family="sans-serif" font-size="16" fill="#24372e">Blue: forced water Y62 • brown: T-pier Y63 • grey: 4-wide access descent • green: shaped bank / native terrain</text></svg>')

with (hdir/'harbor-grade-plan.svg').open('w') as f:
 f.write(f'<svg xmlns="http://www.w3.org/2000/svg" width="{(X-x0+1)*3}" height="{(Z-z0+1)*3}" viewBox="{x0} {z0} {X-x0+1} {Z-z0+1}">')
 for (x,z),y in sorted(G.items()):
  f.write(f'<rect x="{x}" y="{z}" width="1" height="1" fill="{color((x,z))}"/>')
 f.write('</svg>')
