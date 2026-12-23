#!/usr/bin/env python3
"""Portable exact surface parcel compiler. No runtime/world writes.
Initial native CI scope excludes tile entities; optional typed fixture stage
has explicit states/metadata, not silently discarded. No below-grade writes.
"""
import argparse,collections,hashlib,json
from pathlib import Path
from parcel_features11 import rect,interior,nbr,conn,stable,SIDE,FACING,digest
AIR='minecraft:air'
def canon(a):return (json.dumps(a,sort_keys=True,separators=(',',':'))+'\n').encode()
def sha(a):return hashlib.sha256(a).hexdigest()
def base(s):return s.split('[')[0]
def is_tile(s):return base(s) in {'minecraft:barrel','minecraft:furnace','minecraft:chest','minecraft:hopper','minecraft:smoker','minecraft:blast_furnace','minecraft:lectern','minecraft:red_bed'}
def is_air(s):return base(s)==AIR or base(s).endswith('_door')
def is_support(s):return base(s)!=AIR and not any(q in base(s) for q in ('_door','ladder','_bed','water','torch'))
QUADS={(a,b) for a in (-1,1) for b in (-1,1)}
def side(d):return {q for q in QUADS if q[0]*d[0]+q[1]*d[1]>0}
def left(d):return d[1],-d[0]
def roof_state(q,F,stair,solid):
 x,z=q;y=F[q];up=[d for d in FACING if F.get((x+d[0],z+d[1]),-999)==y+1]
 if len(up)==1:face=up[0];shape='straight';mask=side(face)
 elif len(up)==2 and sum(a*b for a,b in zip(*up))==0:
  face=up[0];shape='inner_left' if left(face)==up[1] else 'inner_right';mask=side(face)|side(up[1])
 elif not up:
  di=[d for d in sorted(QUADS) if F.get((x+d[0],z+d[1]),-999)==y+1 and F.get((x+d[0],z),-999)==F.get((x,z+d[1]),-998)==y]
  if len(di)!=1:return solid,QUADS
  dx,dz=di[0];face=(dx,0);other=(0,dz);shape='outer_left' if left(face)==other else 'outer_right';mask=side(face)&side(other)
 else:return solid,QUADS
 return f'{stair}[facing={FACING[face]},half=bottom,shape={shape},waterlogged=false]',mask
def building(rec,p,seed):
 name=rec['name'];g=rec['grade'];H=rec['clear_floor_height']+1;n=rec['storeys'];x,X,z,Z=rec['bounds'];C=interior(rec['bounds']);P=rect(rec['bounds']);wall=P-C
 m={};optional={};typed={};role='home' if p['kind']=='home' else 'civic'
 materials=[('stone_bricks','spruce_planks','spruce_planks'),('bricks','dark_oak_planks','dark_oak_planks'),('polished_andesite','oak_planks','spruce_planks'),('stone_bricks','oak_planks','dark_oak_planks')]
 facade,plank,roof=materials[stable(seed,name,'surface-material')%len(materials)]
 if role=='civic':facade='stone_bricks'
 def put(q,s):
  assert q[1]>=g and (q[0],q[2]) in P and q[1]<=319,(name,q,s)
  m[q]='minecraft:'+s.removeprefix('minecraft:')
 def at(q):return m.get(q,AIR)
 def optional_put(q,s):assert q not in optional;optional[q]=s
 def plane(y,mat): 
  for xx,zz in P:put((xx,y,zz),mat)
 # Ground and upper slab structure. Explicit hollow interior clears owned
 # new structural volume rather than relying on accidental air.
 for i in range(n+1):plane(g+i*H,'stone_bricks' if i==0 else plank)
 for i in range(n):
  y0=g+i*H
  for xx,zz in C:
   for yy in range(y0+1,y0+H):put((xx,yy,zz),AIR)
  for xx,zz in wall:
   corner=xx in (x,X) and zz in (z,Z)
   seq=xx-x if zz in (z,Z) else zz-z
   for yy in range(y0+1,y0+H):
    dy=yy-y0
    # Sill/lintel remain masonry; consistent repeated window bays.
    window=not corner and seq%4 in (1,2) and dy in (1,2) and (i>0 or seq>=3)
    mat='glass' if window else 'stripped_oak_log[axis=y]' if corner and role=='home' else facade
    put((xx,yy,zz),mat)
 # Actual confirmed door pair, complete lower/upper doors and lintel.
 face=p['entrance_side']
 for i,q in enumerate(rec['door_thresholds']):
  for dy,half in ((1,'lower'),(2,'upper')):
   put((q[0],g+dy,q[1]),f'spruce_door[facing={face},half={half},hinge={"left" if i==0 else "right"},open=false,powered=false]')
  if H>3:put((q[0],g+3,q[1]),facade)
 # Surface-only test intentionally seals cellar; only stairs strictly above
 # pad are emitted. Headroom from omitted cellar landing never removes pad.
 stair={tuple(q[:3]):q[3] for q in rec['stair_blocks'] if q[1]>g}
 head={tuple(q) for q in rec['stair_headroom_air'] if q[1]>g}
 for q in head:
  if q[1]<=g+n*H+3 and (q[0],q[2]) in C:put(q,AIR)
 for q,s in stair.items():put(q,s)
 # Complete per-floor partitions and real fixtures. Tile-bearing fixtures
 # and beds intentionally deferred in first no-BE native fixture.
 for f in rec['floors']:
  if f['feet_y']<g+1:continue
  for q in f['partition_blocks']+f['fixture_blocks']+f['inset_lights']:
   pos=tuple(q[:3]);s=q[3];assert pos not in stair and pos not in head,(name,pos,s)
   if is_tile(s):optional_put(pos,s);continue
   put(pos,s)
  for b in f['typed_block_entities']:
   q=tuple(b['position']);assert optional[q]==b['block_state'];typed[q]=b
 # Hollow attic with 3-block eaves/knee wall and bounded gabled roof.
 ry=g+n*H;rise_max=5;axis='x' if X-x<=Z-z else 'z'
 for q in C:
  for yy in range(ry+1,ry+3+rise_max):put((q[0],yy,q[1]),AIR)
 for q in wall:
  for yy in range(ry+1,ry+3):put((q[0],yy,q[1]),facade)
 roof_type='hip' if stable(seed,name,'roof-shape')%4 else 'gable'
 field={}
 for xx,zz in P:
  dx0=min(xx-x,X-xx);dz0=min(zz-z,Z-zz)
  d=min(dx0,dz0) if roof_type=='hip' else dx0 if axis=='x' else dz0
  field[xx,zz]=ry+3+min(rise_max,d)
 roof_stair=roof.replace('_planks','_stairs');quarters={};corners=0
 for q,yy in sorted(field.items()):
  state,mask=roof_state(q,field,roof_stair,roof);quarters[q]=mask;corners+=('shape=outer_' in state or 'shape=inner_' in state)
  put((q[0],yy,q[1]),state)
  if q in wall:
   for y0 in range(ry+3,yy):put((q[0],y0,q[1]),facade)
 seal=0
 for q,yy in field.items():
  for t in nbr(q):
   if t in field and field[t]==yy+1:
    direction=t[0]-q[0],t[1]-q[1];assert side(direction)<=quarters[q],(name,'roof quarter seam',q,t);seal+=1
 attic=rec['attic_reservation']
 if attic:
  qx,qz=attic['shaft_column'];put((qx,attic['roof_floor_hatch_y'],qz),AIR)
  for q in attic['ladder_blocks']+attic['backing_blocks']:put(tuple(q[:3]),q[3])
  for q in attic['roof_exit_clearance']:put(tuple(q),AIR)
  # Real accessible attic storage reserved at an unoccupied edge, plus
  # visible inset glowstone on ordinary floor (no ladder support overwrite).
  blocked={tuple(attic['shaft_column']),tuple(attic['backing_column'])};keep=set(map(tuple,attic['roof_exit_pair']))|set(map(tuple,attic['upper_approach_columns']))
  attic_walk=C-blocked
  for q in sorted(attic_walk-keep):
   if any(t not in C for t in nbr(q)) and conn(attic_walk-{q},{min(keep&attic_walk)})==attic_walk-{q}:
    pos=q[0],ry+1,q[1];s='minecraft:barrel[facing=up,open=false]';optional_put(pos,s);typed[pos]={'position':list(pos),'id':'minecraft:barrel','block_state':s,'nbt':{'Items':[]}};break
  # Distribute roof-floor light sources, retaining exact full floor support.
  for xx in range(x+2,X-1,8):
   for zz in range(z+2,Z-1,8):
    if (xx,zz) not in blocked:put((xx,ry,zz),'glowstone')
 # Independent exact aboveground geometry check, after the complete shell.
 # Flat ordinary floor cells given by planner must remain walkable.
 floors=[]
 for f in rec['floors']:
  y=f['feet_y']
  if y<g+1:continue
  W={tuple(q) for q in f['walkable_after']}
  physical={q for q in W if is_air(at((q[0],y,q[1]))) and is_air(at((q[0],y+1,q[1]))) and is_support(at((q[0],y-1,q[1])))}
  assert physical==W,(name,y,'floor walk mismatch',sorted(W-physical)[:8])
  assert conn(W,{min(W)})==W
  floors.append(len(W))
 for q,s in stair.items():assert at(q)==s
 for q in head:
  if q[1]<=g+n*H and (q[0],q[2]) in C:assert at(q)==AIR,(name,q,at(q))
 # Ground door interior and outside pair reserved by city solver.
 dx,dz=SIDE[face]
 for q in rec['door_thresholds']:
  assert is_air(at((q[0],g+1,q[1]))) and is_air(at((q[0],g+2,q[1])))
  inq=q[0]-dx,q[1]-dz;assert is_air(at((inq[0],g+1,inq[1]))) and is_support(at((inq[0],g,inq[1])))
 if attic:
  for q in attic['ladder_blocks']+attic['backing_blocks']:assert at(tuple(q[:3]))==q[3]
  for q in attic['roof_exit_clearance']:assert at(tuple(q))==AIR
 # All optional tile/furniture positions retain explicit expected-air
 # guard before optional native typed phase admission.
 for q,s in optional.items():assert at(q)==AIR,(name,q,s,at(q))
 return m,optional,typed,{'name':name,'exact_floor_walk_counts':floors,'roof_hatch_supported':bool(attic),'roof_style':roof_type,'roof_corner_stairs':corners,'roof_quarter_seam_checks':seal,'aboveground_stair_treads':len(stair),'surface_cellar_sealed':True}
def pack(m):
 by=collections.defaultdict(list)
 # Identical state runs along z, within chunk and fixed x,y.
 rows=collections.defaultdict(list)
 for (x,y,z),s in m.items():rows[x//16,z//16,x%16,y].append((z%16,s))
 for (cx,cz,x,y),cells in sorted(rows.items()):
  cells.sort();i=0
  while i<len(cells):
   a,s=cells[i];b=a;i+=1
   while i<len(cells) and cells[i]==(b+1,s):b+=1;i+=1
   by[cx,cz].append([x,y,a,x,y,b,s])
 return {f'{cx},{cz}':v for (cx,cz),v in sorted(by.items())}
def run(features,combined,out):
 F=json.loads(features.read_text());D=json.loads(combined.read_text());assert F['source_public_sha256']==digest(combined) and F['world_seed']==D['world_seed']
 assert not F['native_volume_eligibility'] and D['qualification'] is False
 pmap={p['name']:p for p in D['plots']};m={};optional={};typed={};aud=[];G={}
 def merge(q,v):assert not set(q)&set(v);q.update(v)
 for rec in F['buildings']:
  p=pmap[rec['name']];assert p['ground_y']==rec['grade'] and p['bounds']==rec['bounds']
  M,O,T,A=building(rec,p,F['world_seed']);merge(m,M);merge(optional,O);merge(typed,T);aud.append(A);G.update({q:rec['grade'] for q in rect(rec['bounds'])})
 # Actual farm geometry from reusable barn/farm compiler. Exclude tile
 # records from first native geometry pass but keep separately bound states.
 for f in F['farms']:
  p=pmap[f['name']];assert p['ground_y']==f['grade'] and p['bounds']==f['bounds']
  G.update({q:f['grade'] for q in rect(f['bounds'])});T={tuple(b['position']):b for b in f['typed_block_entities']}
  for x,y,z,s in f['blocks']:
   q=x,y,z;assert q not in m and q not in optional
   if is_tile(s):optional[q]=s;typed[q]=T[q]
   else:m[q]=s
 assert all(y>=G[x,z] for x,y,z in m) and all(y>=G[x,z] for x,y,z in optional)
 assert not any(is_tile(s) for s in m.values())
 chunks=pack(m);opts=pack(optional)
 result={'schema_version':1,'generator_version':'wwl-parcel-emitter-v1','source_features_sha256':digest(features),'source_combined_sha256':digest(combined),'world_seed':F['world_seed'],'scope':'surface-only exact provisional geometry; NOT site/native-qualified','grade_columns':[[x,z,y] for (x,z),y in sorted(G.items())],'chunks':{k:{'operations':v} for k,v in chunks.items()},'audit':{'buildings':len(aud),'farms':len(F['farms']),'surface_voxels':len(m),'surface_ops':sum(map(len,chunks.values())),'surface_chunks':len(chunks),'optional_fixture_voxels':len(optional),'typed_inventory_records':len(typed),'all_floor_routes_exact':True,'no_belowgrade_writes':True,'no_tile_entities_in_initial_stage':True,'native_eligibility':False,'building_audits':aud}}
 opt={'schema_version':1,'source_surface_operations_sha256':sha(canon(result)),'chunks':{k:{'operations':v} for k,v in opts.items()},'block_entities':list(typed.values()),'scope':'optional typed bed/inventory phase; disabled pending native typed acceptance'}
 out.mkdir(exist_ok=False);(out/'parcel-operations.json').write_bytes(canon(result));(out/'optional-typed-furnishings.json').write_bytes(canon(opt));print({k:v for k,v in result['audit'].items() if k!='building_audits'})
if __name__=='__main__':
 p=argparse.ArgumentParser()
 for n in ('features','combined','out'):p.add_argument('--'+n,type=Path,required=True)
 a=p.parse_args();run(a.features,a.combined,a.out)
