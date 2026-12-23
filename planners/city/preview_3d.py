"""Planning-only isometric massing and terrain section from exact resolved layout."""
import argparse,json,html
from pathlib import Path
from citygen import rows,cells
def main():
 p=argparse.ArgumentParser();p.add_argument('--plan',type=Path,required=True);a=p.parse_args()
 d=json.loads((a.plan/'city-layout.json').read_text());r=json.loads((a.plan/'report.json').read_text());rp=json.loads((a.plan/'resolved-plan.json').read_text())
 x0,X,z0,Z=d['bounds'];sx=.95;sy=.47;sz=1.55;OX=600;OY=105
 def P(x,z,h=0):return OX+sx*((x-x0)-(z-z0)),OY+sy*((x-x0)+(z-z0))-sz*h
 def poly(f,pts,col,stroke='none'):
  f.write('<polygon points="'+' '.join(f'{x:.2f},{y:.2f}' for x,y in pts)+f'" fill="{col}" stroke="{stroke}" stroke-width=".45"/>')
 def plane(f,b,h,col):
  x,X,z,Z=b;poly(f,[P(x,z,h),P(X+1,z,h),P(X+1,Z+1,h),P(x,Z+1,h)],col)
 def mass(f,b,h,col,shade='#566264'):
  x,X,z,Z=b
  poly(f,[P(x,Z+1),P(X+1,Z+1),P(X+1,Z+1,h),P(x,Z+1,h)],shade)
  poly(f,[P(X+1,z),P(X+1,Z+1),P(X+1,Z+1,h),P(X+1,z,h)],'#66615b')
  plane(f,b,h,col)
 out=a.plan/'isometric-profile.svg'
 with out.open('w') as f:
  f.write('<svg xmlns="http://www.w3.org/2000/svg" width="1200" height="820" viewBox="0 0 1200 820"><rect width="1200" height="820" fill="#f5f2e7"/><style>text{font-family:sans-serif;fill:#253632}</style><text x="30" y="36" font-size="24" font-weight="bold">Firstlight · resolved whole-city planning massing</text><text x="30" y="59" font-size="13">02e / 92 parcels / common ground Y72 / schematic, not in-game render</text>')
  plane(f,d['bounds'],0,'#9cb87d')
  mats={'grass':'#9cb87d','major':'#acaca5','major_edge':'#777b76','minor':'#bb9967','minor_edge':'#a8a18e','plaza':'#d9d0b6','water':'#74a5b6'}
  for k,col in mats.items():
   for aa,b,zz in rp['terrain']['column_layers'].get(k,[]):
    plane(f,[aa,b,zz,zz],0,col)
  for plot in d['plots']:
   if 'cells' not in plot:continue
   col={'crop':'#cba03c','pasture':'#71945c','orchard':'#799b5d'}[plot['kind']]
   for aa,b,zz in rows(cells(plot['cells'])):plane(f,[aa,b,zz,zz],.03,col)
  # Render deck width as a continuous raised line, then depth-sort vertical masses.
  for x,z in d['wall']:plane(f,[x,x,z,z],7,'#737d7d')
  events=[]
  for p0 in d['plots']:
   if p0['kind'] in ('home','civic'):
    x,X,z,Z=p0['bounds'];events.append((X+Z,'building',p0))
  for x,y,z,s,h in r['trees']:events.append((x+z,'tree',(x,y,z,s,h)))
  for x,z in r['towers']:events.append((x+z,'tower',(x,z)))
  for p0 in d['town_square']['amenities']:
   x,X,z,Z=p0['bounds'];events.append((X+Z,'amenity',p0))
  colors={'deepslate':'#525b62','spruce':'#a77951','stone':'#818b8d','glass':'#a0cccc'}
  for _,kind,obj in sorted(events,key=lambda e:e[0]):
   if kind=='building':
    p0=obj;b=p0['bounds'];x,X,z,Z=b;n=p0.get('aboveground_storeys',p0['storeys']);h=6*n
    roof=colors.get(p0.get('roof_palette'),'#525b62');mass(f,b,h,roof)
    if p0.get('courtyard_bounds'):plane(f,p0['courtyard_bounds'],h,'#a3bb83')
    elif p0.get('roof_style') not in ('glass','tower'):
     rise=min((min(X-x,Z-z))//2,8)
     if X-x<Z-z:
      mid=(x+X+1)/2
      poly(f,[P(x,z,h),P(mid,z,h+rise),P(mid,Z+1,h+rise),P(x,Z+1,h)],roof)
      poly(f,[P(mid,z,h+rise),P(X+1,z,h),P(X+1,Z+1,h),P(mid,Z+1,h+rise)],'#696b66')
     else:
      mid=(z+Z+1)/2
      poly(f,[P(x,z,h),P(X+1,z,h),P(X+1,mid,h+rise),P(x,mid,h+rise)],roof)
      poly(f,[P(x,mid,h+rise),P(X+1,mid,h+rise),P(X+1,Z+1,h),P(x,Z+1,h)],'#696b66')
    elif p0.get('roof_style')=='tower':
     cx,cz=(x+X)//2,(z+Z)//2;plane(f,[cx-3,cx+3,cz-3,cz+3],h+7,'#737c81')
   elif kind=='tree':
    x,y,z,s,h=obj;xx,yy=P(x+.5,z+.5);a0,b0=P(x+.5,z+.5,h);c={'cherry':'#d88aa8','spruce':'#376147','dark_oak':'#3f623c','oak':'#4d8244','birch':'#78965b'}[s]
    f.write(f'<line x1="{xx}" y1="{yy}" x2="{a0}" y2="{b0}" stroke="#765d42" stroke-width="1"/><ellipse cx="{a0}" cy="{b0+2}" rx="3.2" ry="4.2" fill="{c}"/>')
   elif kind=='tower':
    x,z=obj;mass(f,[x-4,x+4,z-4,z+4],12,'#818b8d','#687474')
   elif kind=='amenity':
    p0=obj;b=p0['bounds'];col='#5596bb' if p0['kind']=='fountain' else '#d6a267';h=5 if p0['kind']=='market_stall' else 1
    mass(f,b,h,col)
  # Explicit non-native profile drawing: common grade, transition only external,
  # deeper component reserved (not yet operational in this fixture).
  f.write('<rect x="25" y="600" width="1150" height="194" rx="8" fill="#e6e4d7"/><text x="40" y="625" font-size="17" font-weight="bold">Elevation constraint (schematic section)</text><path d="M65 677 L170 646 L270 660 L320 660 L850 660 L930 660 L1080 642" fill="none" stroke="#75895d" stroke-width="5"/><rect x="320" y="657" width="530" height="6" fill="#827b6b"/><rect x="405" y="638" width="58" height="19" fill="#819296"/><rect x="610" y="635" width="10" height="22" fill="#876947"/><circle cx="615" cy="633" r="9" fill="#628b55"/><rect x="685" y="660" width="100" height="20" fill="none" stroke="#777" stroke-dasharray="4 3"/><text x="335" y="697" font-size="13">Shared Y72 ground: road + lawn + door thresholds, feet Y73</text><text x="65" y="720" font-size="12">Native donor/ring: exact frozen donor profile pending; no forced hills along paths.</text><text x="65" y="743" font-size="12">Dashed underground zone: cellar, welcome concourse and connected catacombs are separately planned, not in surface runtime.</text><text x="65" y="766" font-size="12">Natural reserve outside city operations. One planned minecraft:plains biome across city quarts, including vertical strata.</text></svg>')
 print(out)
if __name__=='__main__':main()
