#!/usr/bin/env python3
"""Freeze fully audited scratch iteration04. Preview only, no runtime deployment."""
import argparse,collections,json,pathlib,os
from graded_city04 import plan
from iteration03_export import compile03
from audit04 import audit
from worldgen import canonical,sha,VERSION
ROOT=pathlib.Path(__file__).parent
def profile_points(path):
 d=json.loads(path.read_bytes());assert d['world_seed']==8397010567049089709
 points=[]
 for k,v in d['chunks'].items():
  cx,cz=map(int,k.split(','))
  for q in v['columns']:
   x,z,y,state,highest,water,*_=q
   if x==8 and z==8:points.append([cx*16+x,cz*16+z,y,state,highest,water])
 return d,points
def main():
 p=argparse.ArgumentParser();p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--out',type=pathlib.Path,required=True);p.add_argument('--downward-reservations',type=pathlib.Path);p.add_argument('--central-plaza',action='store_true');p.add_argument('--wider-courtyards',action='store_true');p.add_argument('--hollow-roofs',action='store_true');p.add_argument('--clear-floor-height',type=int,choices=(2,3,4));p.add_argument('--base-layout',type=pathlib.Path,required=True);p.add_argument('--base-manifest',type=pathlib.Path,required=True);a=p.parse_args()
 meta,points=profile_points(a.profile);reservations=None
 if a.downward_reservations:
  dr=json.loads(a.downward_reservations.read_bytes());reservations={q['building']:{(x,z) for x,y,z,Y in q['clearance_columns']} for q in dr['surface_access_routes']}
  apertures={(x,z) for x,y,z,b in dr['surface_access_apertures']}
  for q in reservations.values():q.update(apertures)
 d,r,l,G,W,stairs,blocked=plan(donor=points,interior_reservations=reservations,central_plaza=a.central_plaza,wider_courtyards=a.wider_courtyards,hollow_roofs=a.hollow_roofs,clear_floor_height=a.clear_floor_height if a.clear_floor_height is not None else (3 if a.hollow_roofs else None),layout_path=a.base_layout);assert not blocked
 by=compile03(d,r,l,G,W,stairs);result=audit(d,r,l,G,W,stairs,by)
 print(json.dumps({k:(len(v) if isinstance(v,list) else v) for k,v in result.items()},indent=2),flush=True);print('sample errors',result['errors'][:15],flush=True)
 if result['errors']:raise ValueError('04 quality failed')
 if a.hollow_roofs:
  from roof_asset04 import audit_roofs
  result['roof_audit']=audit_roofs(d,by);print('roof audit',result['roof_audit'],flush=True)
  if result['roof_audit']['errors']:raise ValueError('roof audit failed')
 if a.hollow_roofs or a.clear_floor_height is not None:
  from architecture_audit04 import audit as audit_architecture
  result['architecture_audit']=audit_architecture(d,by,reservations);print('architecture audit',result['architecture_audit'],flush=True)
  if result['architecture_audit']['errors']:raise ValueError('architecture audit failed')
  from rampart_audit04 import audit as audit_rampart
  result['rampart_audit']=audit_rampart(d,r,G,by);print('rampart audit',result['rampart_audit'],flush=True)
  if result['rampart_audit']['errors']:raise ValueError('rampart audit failed')
 lb=canonical(d);ops={'schema_version':2,'generator_version':VERSION,'world_seed':8397010567049089709,'city_layout_sha256':sha(lb),'ground_block_y':72,'bounds':d['bounds'],'chunks':{f'{cx},{cz}':v for (cx,cz),v in sorted(by.items())},'terrain_preparation':'exact-per-column-grade','precedence':'shared terrain -> road graph -> architecture/public-space -> complete feature placements derived only after terrain','fixture':False}
 ob=canonical(ops);resolved={'schema_version':2,'generator_version':VERSION,'world_seed':8397010567049089709,'city_bounds':d['bounds'],'natural_reserve_bounds':[-362,137,228,477],'terrain':{'grade_columns':[[x,z,h] for (x,z),h in sorted(G.items())],'full_donor_profile_sha256':sha(a.profile.read_bytes()),'sample_count':len(points),'donor_scope':meta['coverage_scope'],'shared_road_plateaus':True,'transition_global_plan_status':'separate exact combined shore/ring planning pending'},
 'road_graph':d['road_graph'],'wall_verge_pairs':d.get('wall_verge_pairs',[]),'wall_foundation_pairs':d.get('wall_foundation_pairs',[]),'rampart_access_reserved':d.get('rampart_access_reserved',[]),'roof_assets':d.get('roof_assets',[]),'stairs':stairs,'plots':d['plots'],'public_space_lifecycle':d['public_space_lifecycle'],'farm_lifecycle':d['farm_lifecycle'],'landscape':d['landscape_resolved'],'volume_operations':[list(q) for q in W.ops],'quality':result,'biome':'minecraft:plains','downward_status':'separate typed exact grade plan required; current preview surface only'}
 rb=canonical(resolved)
 m=json.loads(a.base_manifest.read_text());m['city_layout_sha256']=sha(lb);m['city_operations_sha256']=sha(ob);m['resolved_plan_sha256']=sha(rb);m['rules']['city']['iteration']='04-scratch';m['rules']['city']['generation_policy']='preview';m['rules']['seam']['policy']='preview';m['rules']['city']['basements']={'enabled':False}
 if a.hollow_roofs or a.clear_floor_height is not None:m['rules']['city']['clear_floor_height']=a.clear_floor_height or 3
 mb=canonical(m);a.out.mkdir(exist_ok=False)
 for n,b in [('manifest.json',mb),('city-layout.json',lb),('city-operations.json',ob),('resolved-plan.json',rb),('audit.json',canonical(result)),('grade-field.json',canonical({'columns':resolved['terrain']['grade_columns']})),('report.json',canonical(r))]:(a.out/n).write_bytes(b)
 (a.out/'manifest.sha256').write_text(sha(mb)+'\n');print('SHA',sha(mb),sha(lb),sha(ob),sha(rb))
if __name__=='__main__':main()
