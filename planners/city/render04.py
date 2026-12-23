"""Exact planned block-state render; no simulated fluid/lighting or live screenshots."""
import json,sys,html
from pathlib import Path
p=Path(sys.argv[1]);d=json.loads((p/'city-operations.json').read_text());r=json.loads((p/'resolved-plan.json').read_text())
def color(s):
 s=s.split(':')[-1].split('[')[0]
 for n,c in [
 ('obsidian','#30273c'),('water','#4797c7'),('cherry_leaves','#e6aabd'),('birch_leaves','#a0bd63'),('spruce_leaves','#426444'),('dark_oak_leaves','#385d31'),('oak_leaves','#6b993e'),('azalea','#62983e'),('grass_block','#80a65a'),('dirt_path','#b69858'),('farmland','#6e492f'),('dirt','#8b6446'),('gravel','#b8b6ad'),('sand','#e4cf96'),('polished_andesite','#adaeae'),('smooth_stone','#c8c9c4'),('mossy','#818e69'),('deepslate','#4c5055'),('stone_brick','#899091'),('cobblestone','#91918a'),('brick','#ad6a54'),('glass','#a5d6de'),('white_wool','#f2efea'),('red_wool','#b44c47'),('green_wool','#528b46'),('blue_wool','#4269be'),('yellow_wool','#edcb58'),('white','#e6ddcc'),('yellow','#dab842'),('rose','#bd3e54'),('poppy','#db4742'),('allium','#bd70ce'),('tulip','#d899c3'),('dandelion','#e2cb48'),('berry','#b84945'),('lilac','#b76ab2'),('flower','#efdb6a'),('carrots','#93a84b'),('wheat','#c4ba51'),('beetroots','#944446'),('potatoes','#8fa649'),('spruce','#805737'),('dark_oak','#64482d'),('birch','#d4c18e'),('oak','#b48a59'),('log','#77523a'),('planks','#aa865e'),('barrel','#96734c'),('ladder','#ad885c'),('lantern','#efb865'),('terracotta','#c3a58b'),('stone','#9d9b96')]:
  if n in s:return c
 return '#8b8c81'
def tint(c,f):
 return '#'+''.join(f'{min(255,round(int(c[i:i+2],16)*f)):02x}' for i in (1,3,5))
def ops(b):
 x0,X,z0,Z=b;v={}
 for ck,ch in d['chunks'].items():
  cx,cz=map(int,ck.split(','));ox,oz=cx*16,cz*16
  if ox>X or ox+15<x0 or oz>Z or oz+15<z0:continue
  for a,y,c,b0,Y,C,s in ch['operations']:
   for x in range(max(x0,ox+a),min(X,ox+b0)+1):
    for z in range(max(z0,oz+c),min(Z,oz+C)+1):
     for yy in range(y,Y+1):
      if s.endswith(':air'):v.pop((x,yy,z),None)
      else:v[x,yy,z]=s
 return v
def iso(name,b,cutaway=None):
 v=ops(b);x0,X,z0,Z=b
 if cutaway:
  axis,cut,min_y=cutaway
  v={q:s for q,s in v.items() if not (q[axis]>=cut and q[1]>=min_y)}
 ymin=min(q[1] for q in v);ymax=max(q[1] for q in v)
 scale=min(18,1050/(X-x0+Z-z0+2),690/(.45*(X-x0+Z-z0+2)+.85*(ymax-ymin+1)))
 def pt(x,y,z):return (620+scale*((x-x0)-(z-z0)-(X-x0-Z+z0)/2),400+scale*.45*((x-x0)+(z-z0)-(X-x0+Z-z0)/2)-scale*.85*(y-(ymin+ymax)/2))
 def poly(f,a,col):
  f.write('<polygon points="'+' '.join('%.1f,%.1f'%pt(*i) for i in a)+f'" fill="{col}" stroke="{tint(col,.9)}" stroke-width=".18"/>')
 # draw voxels far to near in projected view with visible faces
 with (p/(name+'.svg')).open('w') as f:
  f.write('<svg xmlns="http://www.w3.org/2000/svg" width="1240" height="800"><rect width="1240" height="800" fill="#eef1eb"/><text x="20" y="30" font-size="20" font-family="sans-serif">Firstlight 04 / exact planned voxels, not game rendering</text>')
  for (x,y,z),s in sorted(v.items(),key=lambda kv:(sum(kv[0]),kv[0][1])):
   col=color(s);h=.5 if '_slab' in s and 'type=bottom' in s else 1
   plant=any(t in s for t in ('_tulip','rose_bush','poppy','allium','dandelion','berry_bush','lilac','azure_bluet','oxeye_daisy','cornflower'))
   def box(a,b,c,A,B,C,col):
    poly(f,[(A,b,c),(A,b,C),(A,B,C),(A,B,c)],tint(col,.72))
    poly(f,[(a,b,C),(A,b,C),(A,B,C),(a,B,C)],tint(col,.86))
    poly(f,[(a,B,c),(A,B,c),(A,B,C),(a,B,C)],col)
   if '_stairs[' in s:
    box(x,y,z,x+1,y+.5,z+1,col)
    face=next((v for v in ('east','west','north','south') if 'facing='+v in s),'east')
    shape=next((v for v in ('outer_left','outer_right','inner_left','inner_right','straight') if 'shape='+v in s),'straight')
    from roof_asset04 import stair_upper,DIR
    for dx,dz in stair_upper(DIR[face],shape):
     a=x if dx<0 else x+.5;c=z if dz<0 else z+.5
     box(a,y+.5,c,a+.5,y+1,c+.5,col)
    continue
   if '_fence[' in s:
    box(x+.375,y,z+.375,x+.625,y+1.5,z+.625,col)
    for face,dx,dz in [('east',1,0),('west',-1,0),('north',0,-1),('south',0,1)]:
     if face+'=true' not in s:continue
     for yy in (y+.45,y+.95):
      a=x+.5+min(0,dx*.5)-abs(dz)*.12;A=x+.5+max(0,dx*.5)+abs(dz)*.12
      c=z+.5+min(0,dz*.5)-abs(dx)*.12;C=z+.5+max(0,dz*.5)+abs(dx)*.12
      box(a,yy,c,A,yy+.15,C,col)
    continue
   if '_slab[' in s and 'type=double' not in s:
    yy=y+.5 if 'type=top' in s else y;box(x,yy,z,x+1,yy+.5,z+1,col);continue
   if plant:
    poly(f,[(x+.25,y,z+.25),(x+.75,y,z+.75),(x+.75,y+.8,z+.75),(x+.25,y+.8,z+.25)],col);continue
   if (x+1,y,z) not in v:poly(f,[(x+1,y,z),(x+1,y,z+1),(x+1,y+h,z+1),(x+1,y+h,z)],tint(col,.72))
   if (x,y,z+1) not in v:poly(f,[(x,y,z+1),(x+1,y,z+1),(x+1,y+h,z+1),(x,y+h,z+1)],tint(col,.86))
   if (x,y+1,z) not in v:poly(f,[(x,y+h,z),(x+1,y+h,z),(x+1,y+h,z+1),(x,y+h,z+1)],col)
  f.write('</svg>')
if '--ramp-only' in sys.argv:
 iso('voxel-north-ramp',[-156,-124,-265,-245]);sys.exit(0)
if '--roof-only' in sys.argv:
 iso('voxel-reference-home',[-138,-118,-97,-79])
 roof=next((a for a in d.get('roof_assets',[]) if a['building']=='Home and shop 10'),None) if 'roof_assets' in d else next((a for a in r.get('roof_assets',[]) if a['building']=='Home and shop 10'),None)
 if roof:
  xx=roof['ladder'][0];iso('voxel-reference-attic-cutaway',[-138,-118,-97,-79],(0,max(xx+1,-127),roof['roof_y']+1))
 sys.exit(0)
iso('voxel-plaza',[-147,-35,-48,-5])
iso('voxel-tower',[-362,-335,-264,-233])
iso('voxel-conservatory',[69,100,-78,-50])
iso('voxel-courtyard-library',[-291,-242,-181,-141])
iso('voxel-farm-entry',[-319,-305,-210,-193])
iso('voxel-road-grade',[-122,-104,-264,-252])
iso('voxel-rose-garden',[13,30,-92,-78])
# For overview, paint exact uppermost final block.
v=ops(d['bounds']);top={}
for (x,y,z),s in v.items():
 if (x,z) not in top or y>top[x,z][0]:top[x,z]=(y,s)
x0,X,z0,Z=d['bounds'];w=X-x0+1;h=Z-z0+1
with (p/'voxel-overview.svg').open('w') as f:
 f.write(f'<svg xmlns="http://www.w3.org/2000/svg" width="{w*2}" height="{h*2}" viewBox="0 0 {w} {h}"><rect width="{w}" height="{h}" fill="#eee"/>')
 for z in range(z0,Z+1):
  x=x0
  while x<=X:
   if (x,z) not in top:x+=1;continue
   c=color(top[x,z][1]);j=x
   while j+1<=X and (j+1,z) in top and color(top[j+1,z][1])==c:j+=1
   f.write(f'<rect x="{x-x0}" y="{z-z0}" width="{j-x+1}" height="1" fill="{c}"/>');x=j+1
 f.write('</svg>')
