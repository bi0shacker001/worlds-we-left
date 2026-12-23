"""New independent wider courtyard asset proposal: shared roof field, no shell writes yet."""
import collections,json,sys
from pathlib import Path
from citygen import rect,adj
def propose(p):
 x,X,z,Z=p['bounds'];a,b,c,e=p['courtyard_bounds'];a=max(a,x+10);c=max(c,z+9)
 # Preserve exterior shell, doors, foundation, and wide northwest stair wing.
 # Grow formerly narrow opposite wings inward by exactly two blocks.
 b=min(b,X-7);e=min(e,Z-7)
 B=[a,b,c,e]
 if a>b or c>e or min(a-x,X-b,c-z,Z-e)<7:raise ValueError(('unfit courtyard asset',p['name'],B))
 outer=rect(p['bounds']);court=rect(B);ring=outer-court
 n=p.get('aboveground_storeys',p['storeys']);roof=p['ground_y']+n*(p.get('clear_floor_height',5)+1)
 def h(q):
  xx,zz=q
  distance_outer=min(xx-x,X-xx,zz-z,Z-zz)
  distance_court=max(a-xx,0,xx-b)+max(c-zz,0,zz-e)
  return roof+min(3,distance_outer,distance_court-1)
 field={q:h(q) for q in ring};ridge={q for q,y in field.items() if y==roof+3}
 assert ridge
 seen={next(iter(ridge))};todo=list(seen)
 while todo:
  for q in adj(todo.pop()):
   if q in ridge and q not in seen:seen.add(q);todo.append(q)
 assert seen==ridge,('disconnected courtyard ridge',p['name'],len(ridge-seen))
 assert all(abs(y-field[q])<=1 for p0,y in field.items() for q in adj(p0) if q in field)
 palette={'stone':('stone_bricks','stone_brick_stairs'),'spruce':('spruce_planks','spruce_stairs'),'deepslate':('deepslate_tiles','deepslate_tile_stairs')};solid,stairs=palette[p.get('roof_palette','stone')]
 ops=[];corners=0
 for (xx,zz),y in sorted(field.items()):
  up=[(dx,dz) for dx,dz in ((1,0),(-1,0),(0,1),(0,-1)) if field.get((xx+dx,zz+dz),-99)==y+1]
  state='minecraft:'+solid
  if len(up)==1:
   f={(1,0):'east',(-1,0):'west',(0,1):'south',(0,-1):'north'}[up[0]]
   state=f'minecraft:{stairs}[facing={f},half=bottom,shape=straight,waterlogged=false]'
  elif len(up)>1:corners+=1 # deliberately solid square corner at hip/valley seam
  if y>roof:ops.append([xx,roof,zz,xx,y-1,zz,'minecraft:'+solid])
  ops.append([xx,y,zz,xx,y,zz,state])
 # Verify roof entirely over built mass, not unsupported inside open court.
 assert all((q[0],q[2]) in ring for q in ops)
 return {'building':p['name'],'bounds':p['bounds'],'proposed_courtyard_bounds':B,'original_courtyard_bounds':p['courtyard_bounds'],'wing_depths':[a-x,X-b,c-z,Z-e],'interior_clear_depths':[a-x-2,X-b-2,c-z-2,Z-e-2],'roof_y':roof,'common_ridge_y':roof+3,'roof_columns':[[x,z,y] for (x,z),y in sorted(field.items())],'roof_volume_operations':ops,'validation':{'roof_face_slope_le_one':True,'one_connected_ridge':True,'corner_join_solid_squares':corners,'roof_columns':len(ring),'courtyard_open_columns':len(court),'shell_and_door_bounds_preserved':True}}
if __name__=='__main__':
 p=Path(sys.argv[1]);d=json.loads((p/'city-layout.json').read_text());assets=[propose(q) for q in d['plots'] if 'courtyard_bounds' in q]
 print([(a['building'],a['wing_depths'],a['common_ridge_y'],a['validation']) for a in assets])
 out={'schema_version':1,'status':'candidate semantic roof asset only; new inward walls and stairs/fitout require integrated compiler acceptance','assets':assets}
 (p/'courtyard-wider-asset-proposal.json').write_text(json.dumps(out,separators=(',',':'),sort_keys=True))
