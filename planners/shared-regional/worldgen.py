#!/usr/bin/env python3
"""WWL Generation Engine manifest compiler (greenfield and Firstlight replay)."""
import argparse,hashlib,json,os,pathlib,shutil,tempfile
from plan_city import make_plan,validate
from citygen import generate,preview_svg,rows
from audit_surface import audit
VERSION='wwl-generation-engine/0.1.0'
ROOT=pathlib.Path(__file__).parent
def canonical(d):return (json.dumps(d,sort_keys=True,separators=(',',':'))+'\n').encode()
def sha(b):return hashlib.sha256(b).hexdigest()
def freeze(output,settings):
 output=pathlib.Path(output)
 if output.exists():raise FileExistsError(f'{output}: manifest already exists; no implicit migrations')
 seed=settings['world_seed']
 if type(seed)!=int or not -(1<<63)<=seed<(1<<63):raise ValueError('world_seed must be a signed 64-bit integer')
 c=dict(settings['city'])
 c.setdefault('biome','minecraft:plains')
 if c['biome'] not in json.loads((ROOT/'vanilla-overworld-biomes-1.21.1.json').read_text()):raise ValueError('city biome must be a canonical vanilla Overworld 1.21.1 ID')
 c['biome_quart_policy']='any_city_column_intersecting_4x4_horizontal_quart_full_vertical'
 if c['mode']=='approved-replay':
  if c['grade']!=72 or c.get('city_name','Firstlight')!='Firstlight':raise ValueError('approved replay grade/name are frozen at 72/Firstlight')
  layout=json.loads((ROOT/'approved-layout.json').read_text())
 elif c['mode']=='organic-landmark':
  from organic_city import make_plan as organic_plan
  layout=organic_plan(seed,c['city_bounds'],c['grade'],c.get('route_revision','02d'))
 elif c['mode']=='greenfield':
  layout=make_plan(seed,c['radius'],c['organic'],c['density'],c['farm_fraction'],c['civic_fraction'],c['major_width'],c['minor_width'],c['grade'],c.get('city_name'),c.get('bands',4),c.get('target_parcels'),c.get('city_bounds'),c.get('preserve_landmarks',False));validate(layout)
 else:raise ValueError('unsupported city module mode')
 transition=settings['transition_width']; seam=dict(settings['seam'])
 if type(transition)!=int or not 16<=transition<=128:raise ValueError('transition width must be 16..128')
 if type(seam['band_blocks'])!=int or not 1<=seam['band_blocks']<=16:raise ValueError('seam band must be 1..16 blocks')
 if type(seam['max_delta'])!=int or not 0<=seam['max_delta']<=8:raise ValueError('seam correction must be 0..8')
 if type(seam['enabled'])!=bool or seam['policy'] not in ('preview','apply'):raise ValueError('invalid seam policy')
 lifecycle=dict(settings['lifecycle'])
 if lifecycle['rules_version']!=1 or lifecycle['mode'] not in ('protective','progressive','random','amnesiac'):raise ValueError('invalid lifecycle policy')
 if lifecycle['enabled'] is not False:raise ValueError('Cycles integration is not activated by the manifest compiler')
 if lifecycle['protected_city'] is not True:raise ValueError('Firstlight must remain protected by this version')
 if lifecycle['rollover_seconds'] is not None and (type(lifecycle['rollover_seconds'])!=int or lifecycle['rollover_seconds']<=0):raise ValueError('invalid rollover interval')
 lb=canonical(layout);c['plot_count']=len(layout['plots'])
 if c.get('natural_reserve_bounds') is not None:
  a,b,d,e=c['natural_reserve_bounds'];x,X,z,Z=layout['bounds']
  if not(a<=b and d<=e and (b<x or a>X or e<z or d>Z)):raise ValueError('natural reserve overlaps city bounds')
 store=layout['town_square']['department_store']
 anchors={'portal':layout['portal_anchors'],'shafts':layout['shafts'],'store_catacomb_link':store['catacomb_link']}
 manifest={'schema_version':1,'generator_version':VERSION,'world_seed':seed,'city_bounds':layout['bounds'],'city_grade_y':c['grade'],'city_layout_sha256':sha(lb),'rules':{'base_generator':'vanilla-seeded','transition_width':transition,'seam':seam,'city':c,'catacombs':settings['catacombs'],'lifecycle':lifecycle},'anchor_reservations':anchors}
 report,commands,layers=generate(layout,seed,c['grade']);result=audit(layout,report,commands)
 if result['entry_failures'] or result['road_failures']:raise RuntimeError(f'block validation failed: {result}')
 output.parent.mkdir(parents=True,exist_ok=True)
 temp=pathlib.Path(tempfile.mkdtemp(prefix='.wwl-build-',dir=output.parent))
 try:
  (temp/'city-layout.json').write_bytes(lb)
  if c['mode']=='organic-landmark':
   from resolved_plan import resolve
   resolved=resolve(layout,report,commands,layers,c['biome'])
   if c.get('route_revision')=='02e' and resolved['quality']['short_lateral_doglegs']:raise ValueError('short lateral dogleg remains')
   resolved_bytes=canonical(resolved);(temp/'resolved-plan.json').write_bytes(resolved_bytes)
   manifest['resolved_plan_sha256']=sha(resolved_bytes)
   from organic_city import preview
   preview(layout,report,layers,temp/'plan.svg')
  mb=canonical(manifest);(temp/'manifest.json').write_bytes(mb);(temp/'manifest.sha256').write_text(sha(mb)+'\n')
  report['source_sha256']=sha(lb);report['command_count']=len(commands)
  (temp/'report.json').write_bytes(canonical(report));(temp/'block-audit.json').write_bytes(canonical(result))
  (temp/'surface-grade.json').write_bytes(canonical({'ground_block_y':c['grade'],'feet_y':c['grade']+1,'layers':{k:list(rows(v)) for k,v in layers.items()}}))
  (temp/'surface.mcfunction').write_text('\n'.join(commands)+'\n')
  preview_svg(layers,layout,temp/'preview.svg')
  if output.exists():raise FileExistsError(output)
  os.rename(temp,output)
 finally:
  if temp.exists():shutil.rmtree(temp)
 return manifest
def verify(output):
 output=pathlib.Path(output);mb=(output/'manifest.json').read_bytes();m=json.loads(mb)
 if sha(mb)!=(output/'manifest.sha256').read_text().strip():raise ValueError('manifest digest mismatch')
 if m['schema_version']!=1 or m['generator_version']!=VERSION:raise ValueError('unsupported manifest version')
 lb=(output/'city-layout.json').read_bytes();d=json.loads(lb)
 if sha(lb)!=m['city_layout_sha256']:raise ValueError('layout digest mismatch')
 if d['bounds']!=m['city_bounds'] or m['rules']['city']['grade']!=m['city_grade_y']:raise ValueError('geometry/rules mismatch')
 c=m['rules']['city']
 if c['mode']=='organic-landmark':
  from organic_city import make_plan as organic_plan
  regenerated=organic_plan(m['world_seed'],c['city_bounds'],c['grade'],c.get('route_revision','02d'))
 elif c['mode']=='greenfield':
  regenerated=make_plan(m['world_seed'],c['radius'],c['organic'],c['density'],c['farm_fraction'],c['civic_fraction'],c['major_width'],c['minor_width'],c['grade'],c.get('city_name'),c.get('bands',4),c.get('target_parcels'),c.get('city_bounds'),c.get('preserve_landmarks',False))
 else:regenerated=json.loads((ROOT/'approved-layout.json').read_text())
 if canonical(regenerated)!=lb:raise ValueError('frozen rules do not regenerate exact saved city layout')
 if 'resolved_plan_sha256' in m:
  if sha((output/'resolved-plan.json').read_bytes())!=m['resolved_plan_sha256']:raise ValueError('resolved 3D plan digest mismatch')
 return {'verified':True,'world_seed':m['world_seed'],'generator_version':m['generator_version'],'city_layout_sha256':m['city_layout_sha256']}
def defaults(seed,mode='greenfield'):
 return {'world_seed':seed,'city':{'mode':mode,'city_name':'Firstlight','biome':'minecraft:plains','radius':128,'organic':True,'density':1.0,'farm_fraction':None,'civic_fraction':None,'major_width':4,'minor_width':4,'grade':72},'transition_width':48,'seam':{'enabled':True,'band_blocks':4,'max_delta':4,'policy':'preview'},'catacombs':{'enabled':False,'floor_y':[27,9,-9],'room_rows':3},'lifecycle':{'enabled':False,'mode':'protective','protected_city':True,'preserve_player_inventory':True,'rollover_seconds':None,'rules_version':1}}
def main():
 p=argparse.ArgumentParser();sub=p.add_subparsers(dest='action',required=True)
 f=sub.add_parser('freeze');f.add_argument('--config',type=pathlib.Path,required=True);f.add_argument('--out',type=pathlib.Path,required=True)
 v=sub.add_parser('verify');v.add_argument('--out',type=pathlib.Path,required=True)
 e=sub.add_parser('example');e.add_argument('--seed',type=int,required=True);e.add_argument('--mode',choices=('greenfield','approved-replay'),default='greenfield')
 a=p.parse_args()
 if a.action=='freeze':m=freeze(a.out,json.loads(a.config.read_text()));print(json.dumps({'frozen':True,'generator_version':m['generator_version'],'city_bounds':m['city_bounds'],'world_seed':m['world_seed'],'city_layout_sha256':m['city_layout_sha256']},indent=2))
 elif a.action=='verify':print(json.dumps(verify(a.out),indent=2))
 else:print(json.dumps(defaults(a.seed,a.mode),indent=2))
if __name__=='__main__':main()
