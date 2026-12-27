"""Shared, seed-derived WWL runtime planner driver. No fixed plan/certificate.
Consumes actual virtual native profile from either loader, deterministic admin
settings and bounded site alternatives; only emits after shared terrain and
all structure/road audits. No physical chunk IO. Return 2 with explicit
decline report so native loader can scout another region, never force terrain."""
import argparse,collections,json,pathlib,subprocess,sys,traceback
from city_geometry import canonical,sha,rect
from gentle_site17 import read_profile,DEFAULT
from runtime_site41 import search
from irregular_graph19 import run as graph
from irregular_public_runtime41 import run as civic
from irregular_parcels_runtime41 import pack
from planned_terrain27 import solve
from bridge_network_runtime41 import run as add_bridge
ROOT=pathlib.Path(__file__).resolve().parent
DEFAULT_SETTINGS={'schema_version':1,'width':500,'length':750,'rural_depth':250,'transition_width':48,'max_cut_fill':16,'site_attempts':4,'max_extra_bridges':2,'clear_floor_height':3,'fallbacks':[],'server_mode':True,'spawn_gen':True,'engineered_origin':True,'program':{'home':50,'civic':16,'pasture':2,'orchard':1,'crop':3}}
def validate(c):
 assert set(c)<=DEFAULT_SETTINGS.keys()
 d={**DEFAULT_SETTINGS,**c,'program':{**DEFAULT_SETTINGS['program'],**c.get('program',{})}}
 assert d['schema_version']==1 and type(d['server_mode']) is bool and type(d['spawn_gen']) is bool and type(d['engineered_origin']) is bool
 for k in ('width','length','rural_depth','transition_width','max_cut_fill','site_attempts','max_extra_bridges','clear_floor_height'):assert type(d[k]) is int
 assert 300<=d['width']<=768 and 420<=d['length']<=1024 and 64<=d['rural_depth']<=d['length']-256
 assert 16<=d['transition_width']<=64 and 8<=d['max_cut_fill']<=32 and 1<=d['site_attempts']<=8 and 0<=d['max_extra_bridges']<=4 and 2<=d['clear_floor_height']<=4
 assert set(d['program'])==set(DEFAULT_SETTINGS['program']) and all(type(v) is int and 0<=v<=100 for v in d['program'].values())
 assert d['program']['home']>=1 and d['program']['civic']>=1 and sum(d['program'].values())<=150
 assert isinstance(d['fallbacks'],list) and len(d['fallbacks'])<=2
 for f in d['fallbacks']:assert isinstance(f,dict) and 'fallbacks' not in f and set(f)<=DEFAULT_SETTINGS.keys()
 return d
def settings(path):return validate(json.loads(path.read_text()) if path else {})
def write(p,d):p.write_bytes(canonical(d))
def attempt(S,site,C,O):
 O.mkdir(exist_ok=False);site={**site,**{k:C[k] for k in ('width','length','rural_depth','program')},'origin_grade_bound':C['max_cut_fill']}
 g=graph(S,site,C['width'],C['length'],C['rural_depth']);write(O/'graph.json',g)
 r={'plots':[],'road_columns':g['road_columns'],'stair_reservations':g['stair_reservations'],'origin_plaza':g.get('origin_plaza'),'bridge':g.get('bridge',{'deck_columns':[],'bank_endpoints':[],'deck_y':63,'piles':[],'water_columns_beneath_deck':0})}
 pre=civic(S,{'site':site,'plots':[]},r);write(O/'civic.json',pre)
 if not pre['plaza']:raise ValueError('no reserved central civic square')
 m=pack(S,{**g,'road_columns':pre['road_columns'],'reserved_plaza':pre['plaza']});write(O/'main.json',m)
 counts=m['plot_counts'];missing={k:v-counts.get(k,0) for k,v in C['program'].items() if counts.get(k,0)<v}
 if missing:raise ValueError('program capacity incomplete '+str(missing))
 P=set();G={(x,z):y for x,z,y in pre['grade_support_columns']};Q=rect(pre['plaza']['bounds'])
 for b in m['plots']:
  M=rect(b['bounds']);assert not M&(P|Q);P|=M;G.update({q:b['ground_y'] for q in M})
 R={(x,z):y for x,z,y in m['road_columns']};assert not set(R)&(P|Q)
 for b in m['plots']:assert all(R[tuple(q)]==b['ground_y'] for q in b['exterior_landing'])
 proof={**pre,'plots':m['plots'],'road_columns':m['road_columns'],'grade_support_columns':[[x,z,y] for (x,z),y in sorted(G.items())],'parks':[b for b in pre['parks'] if not set(map(tuple,b['cells']))&(P|set(R))]}
 grade,audit=solve(S,proof,width=C['transition_width'],max_delta=C['max_cut_fill'])
 write(O/'grade-audit-initial.json',audit)
 if not grade:raise ValueError('shared terrain incompatible: '+str(audit['global_incompatible_group_count'])+' groups')
 bridges=[]
 for i in range(C['max_extra_bridges']):
  report,proposed=add_bridge(S,proof);write(O/f'bridge-{i+1}.json',report)
  if not proposed:break
  q,a=solve(S,proposed,width=C['transition_width'],max_delta=C['max_cut_fill']);write(O/f'bridge-grade-{i+1}.json',a)
  if q is None:break
  proof,grade,audit=proposed,q,a;bridges.append(report)
 grade.update(source_profile_sha256=S['digest'],source_proof_sha256=sha(canonical(proof)))
 write(O/'proof.json',proof);write(O/'grade-proposal.json',grade);write(O/'audit.json',audit)
 return counts,bridges
def compile_plan(profile,O,C,counts,bridge_reports):
 def run(script,*args):subprocess.run([sys.executable,'-B',str(ROOT/script),*map(str,args)],check=True)
 run('emit_confirmed39.py','--profile',profile,'--candidate',O,'--out',O/'terrain')
 run('core_parcels13.py','--proof',O/'proof.json','--grade',O/'grade-proposal.json','--audit',O/'audit.json','--clear-floor-height',C['clear_floor_height'],'--out',O/'parcels')
 run('rebind_emitted13.py','--source',O/'parcels','--layout',O/'terrain/layout.json','--grade',O/'terrain/grade-field.json','--out',O/'bound')
 terrain=O/'terrain/terrain-road-operations.json';parcel=O/'bound/parcel-operations.json';d=json.loads(terrain.read_text());b=json.loads(parcel.read_text());L=json.loads((O/'terrain/layout.json').read_text())
 assert d['stage']=='terrain-confirmed' and d['world_seed']==b['world_seed']==L['world_seed']
 assert d['plan_digest']==b['source_city_layout_sha256'] and b['audit']['terrain_grade_exact'] and b['audit']['all_floor_routes_exact'] and b['audit']['no_tile_entities_in_initial_stage']
 g={}
 for key,c in d['chunks'].items():
  cx,cz=map(int,key.split(','))
  for x,z,X,Z,y in c['grade_columns']:
   for lz in range(z,Z+1):
    for lx in range(x,X+1):
     p=cx*16+lx,cz*16+lz;assert p not in g;g[p]=y
 assert all(g.get((x,z))==y for x,z,y in b['grade_columns'])
 for key,c in b['chunks'].items():
  assert key in d['chunks'];d['chunks'][key]['operations']+=c['operations']
 d['source_digests']['parcel_operations_sha256']=sha(parcel.read_bytes())
 q=L['plaza'];x,X,z,Z=q['bounds'];d['spawn']=[(x+X)//2,q['ground_y']+1,(z+Z)//2]
 if C['server_mode'] and C['spawn_gen']:
  assert d['spawn'][0]==0 and d['spawn'][2]==0 and q['bounds']==[-24,24,-22,22]
  d['origin_anchored']=True
  d['origin_policy']={'anchor':[0,0],'plaza_bounds':q['bounds'],'terrain_mode':'native-fit','actual_source_profile_sha256':d['source_profile_sha256']}
 else:d['origin_anchored']=False
 d['runtime_planner_version']='wwl-runtime-plan-v42-origin';d['program_counts']=counts;d['settings']=C;d['bridge_benefits']=[{k:v for k,v in t.items() if k!='deck_columns'} for t in bridge_reports]
 d['scope']='seed-derived shared terrain/roads/aboveground native candidate; actual loader preflight and emission required'
 return d
def generate(profile,S,O,requested,variants,mode):
 all_attempts=[]
 for variant,C in enumerate(variants):
  limit=C['site_attempts']
  if mode=='native-fit' and C['server_mode'] and C['engineered_origin']:limit=min(limit,2)
  report=search(S,C['width'],C['length'],C['rural_depth'],C['transition_width'],DEFAULT,limit*2,anchor=(0,0) if C['server_mode'] else None)
  report.update(world_seed=S['world_seed'],source_profile_sha256=S['digest'],settings=C,attempts=[],terrain_mode=mode);write(O/f'site-search-{variant}.json',report)
  for i,site in enumerate(report['shortlist'][:limit]):
   q=O/f'variant-{variant}-attempt-{i+1:02d}'
   try:
    counts,bridges=attempt(S,site,C,q);d=compile_plan(profile,q,C,counts,bridges)
    d['requested_settings']=requested;d['resolved_variant']=variant
    all_attempts.append({'variant':variant,'site':site,'status':'terrain and aboveground geometry pass','program_counts':counts,'bridge_count':len(bridges)})
    report.update(status='terrain-confirmed, native preflight required',selected_variant=variant,selected_attempt=i+1,layout_sha256=d['plan_digest'],chunks=len(d['chunks']),attempts=all_attempts)
    return d,report
   except (AssertionError,ValueError,KeyError,IndexError,ZeroDivisionError,subprocess.CalledProcessError) as e:
    all_attempts.append({'variant':variant,'site':site,'status':'declined','reason':str(e)});print('WWL_RUNTIME_PLAN_ATTEMPT_DECLINED',mode,variant,i+1,str(e),flush=True)
 return None,{'world_seed':S['world_seed'],'source_profile_sha256':S['digest'],'requested_settings':requested,'attempts':all_attempts,'status':'declined: no complete terrain and program within supplied profile','terrain_mode':mode}

def main():
 p=argparse.ArgumentParser();p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--settings',type=pathlib.Path);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
 requested=settings(a.settings);S=read_profile(a.profile);a.out.mkdir(exist_ok=False,parents=True)
 if not requested['spawn_gen']:
  write(a.out/'runtime-report.json',{'world_seed':S['world_seed'],'status':'spawn-generation-disabled','requested_settings':requested,'source_profile_sha256':S['digest']})
  print('WWL_RUNTIME_SPAWN_GENERATION_DISABLED',S['world_seed'],flush=True);return 0
 variants=[requested]
 for f in requested['fallbacks']:
  variants.append(validate({**requested,**f,'program':{**requested['program'],**f.get('program',{})},'fallbacks':[]}))
 native_possible=True
 if requested['server_mode']:
  sx,X,sz,Z=S['bounds'];Q=rect([-24,24,-22,22]);I=lambda q:(q[1]-sz)*S['width']+q[0]-sx
  native_possible=all(sx<=x<=X and sz<=z<=Z for x,z in Q)
  if native_possible:
   heights=[S['H'][I(q)] for q in Q];native_possible=not any(S['depth'][I(q)] for q in Q) and max(heights)-min(heights)<=2*requested['max_cut_fill']
 if native_possible:
  d,report=generate(a.profile,S,a.out,requested,variants,'native-fit')
 else:
  d=None;report={'status':'declined: exact origin plaza requires engineered terrain','world_seed':S['world_seed'],'source_profile_sha256':S['digest'],'attempts':[]}
 if d is None and requested['server_mode'] and requested['engineered_origin']:
  write(a.out/'native-fit-report.json',report)
  from origin_engineering42 import derive,merge
  try:
   profile=a.out/'authored-engineered-profile.json'
   records,audit=derive(a.profile,profile,requested);write(a.out/'engineered-terrain-audit.json',audit)
   O=a.out/'engineered';O.mkdir()
   authored=read_profile(profile);authored['engineered_records']=records;authored['actual_native']=S
   d,report=generate(profile,authored,O,requested,variants,'engineered-core-v1')
   if d is not None:d=merge(d,records,audit,S)
   report['engineered_terrain_audit']=audit
  except (AssertionError,ValueError,KeyError,IndexError) as e:
   d=None;report={'world_seed':S['world_seed'],'status':'declined: engineered origin requires further terrain qualification','reason':str(e),'source_profile_sha256':S['digest']}
 if d is None:
  write(a.out/'runtime-report.json',report);print('WWL_RUNTIME_PLAN_DECLINED',S['world_seed'],report.get('reason',''),flush=True);return 2
 write(a.out/'city-plan.json',d)
 report['plan_sha256']=sha((a.out/'city-plan.json').read_bytes());report['chunks']=len(d['chunks'])
 write(a.out/'runtime-report.json',report)
 print('WWL_RUNTIME_PLAN_PASS',S['world_seed'],d['program_counts'],len(d['chunks']),report['plan_sha256'],flush=True);return 0
if __name__=='__main__':raise SystemExit(main())
