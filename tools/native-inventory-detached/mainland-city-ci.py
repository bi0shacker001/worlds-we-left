"""Reconstruct exact public seed fixture from immutable numeric donor; no local/private data."""
import hashlib,json,os,pathlib,subprocess,sys
assert os.environ.get('GITHUB_ACTIONS')=='true' and os.environ.get('WWL_DESIGNATED_BUILD')=='1'
P=pathlib.Path(sys.argv[1]).resolve();O=pathlib.Path(sys.argv[2]).resolve();O.mkdir(exist_ok=False)
S=pathlib.Path(__file__).parent/'city-source'
def sha(p):return hashlib.sha256(pathlib.Path(p).read_bytes()).hexdigest()
seed=int(os.environ['WWL_SEED'])
assert sha(P)=={123:'053837ba363bbac6b36a21f65433fa5f48ceb5f703a5e3a4d64496118097928f',42:'ef784ec150ba403696bd58aa58f0d5625bce83a974b9c6bcd890e7351b94fc89'}[seed]
def run(f,*args):
 subprocess.run([sys.executable,str(S/f),*map(str,args)],check=True)
run('gentle_site17.py','--profile',P,'--out',O/'site')
run('planned_civicfirst36.py' if seed==42 else 'planned_terrain_multiseed33.py','--profile',P,'--site-report',O/'site/site-qualification.json','--out',O/'planned')
audit=O/'planned/audit.json'
A=json.loads(audit.read_text());assert A['qualification'] and A['grade']['qualification'] and A['world_seed']==seed
assert A['program_counts']=={'civic':16,'crop':3,'home':50,'orchard':1,'pasture':2}
assert A['grade']['global_incompatible_column_count']==0 and A['grade']['planned_max_cut_fill']==16
audit.write_text(json.dumps(A['grade'],sort_keys=True,separators=(',',':'))+'\n')
run('emit_confirmed28.py','--profile',P,'--candidate',O/'planned','--out',O/'mainland72')
run('core_parcels13.py','--proof',O/'planned/proof.json','--grade',O/'planned/grade-proposal.json','--audit',O/'planned/audit.json','--out',O/'parcels')
run('rebind_emitted13.py','--source',O/'parcels','--layout',O/'mainland72/layout.json','--grade',O/'mainland72/grade-field.json','--out',O/'bound-parcels')
terrain=O/'mainland72/terrain-road-operations.json';parcels=O/'bound-parcels/parcel-operations.json'
d=json.loads(terrain.read_text());b=json.loads(parcels.read_text())
# Frozen local raw JSON includes nonphysical provenance/list order. Compare
# independently expanded coordinate/state semantics, not ordering-sensitive arrays.
def semantics(doc,field):
 out={}
 for k,c in doc['chunks'].items():
  cx,cz=map(int,k.split(','))
  for a in c.get(field,[]):
   if field=='grade_columns':
    x,z,X,Z,y=a
    for lz in range(z,Z+1):
     for lx in range(x,X+1):
      key=(cx*16+lx,cz*16+lz);assert key not in out;out[key]=y
   else:
    x,y,z,X,Y,Z,state=a
    for lz in range(z,Z+1):
     for ly in range(y,Y+1):
      for lx in range(x,X+1):
       key=(cx*16+lx,ly,cz*16+lz)
       assert key not in out or out[key]==state,('conflicting slot',key)
       out[key]=state
 raw=json.dumps(sorted([list(k)+[v] for k,v in out.items()]),separators=(',',':')).encode()
 return len(out),hashlib.sha256(raw).hexdigest()
for doc,field in [(d,'grade_columns'),(d,'operations'),(b,'operations')]:
 print('Physical plan semantics',field,semantics(doc,field))
assert d['stage']=='terrain-confirmed' and d['world_seed']==b['world_seed']==seed
assert d['plan_digest']==b['source_city_layout_sha256'] and b['audit']['terrain_grade_exact']
assert b['audit']['buildings']==66 and b['audit']['farms']==6 and b['audit']['no_tile_entities_in_initial_stage']
g={}
for key,c in d['chunks'].items():
 cx,cz=map(int,key.split(','))
 for x,z,X,Z,y in c['grade_columns']:
  for lz in range(z,Z+1):
   for lx in range(x,X+1):
    p=cx*16+lx,cz*16+lz;assert p not in g;g[p]=y
assert all(g.get((x,z))==y for x,z,y in b['grade_columns'])
for key,c in b['chunks'].items():
 assert key in d['chunks']
 d['chunks'][key]['operations']+=c['operations']
d['source_digests']['parcel_operations_sha256']=sha(parcels)
L=json.loads((O/'mainland72/layout.json').read_text());x0,x1,z0,z1=L['plaza']['bounds'];sx=(x0+x1)//2;sz=(z0+z1)//2;d['spawn']=[sx,g[sx,sz]+1,sz]
d['scope']='actual isolated public surface city: 66 buildings, 6 farms, no typed BE metadata; native qualification pending'
dest=O/'city-plan.json';dest.write_text(json.dumps(d,sort_keys=True,separators=(',',':'))+'\n')
print('Public exact city source reconstruction passed',len(d['chunks']),'chunks',len(g),'owned grade columns','plan',sha(dest))
