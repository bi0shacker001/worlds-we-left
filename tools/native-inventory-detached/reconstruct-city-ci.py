"""Reconstruct exact public seed fixture from immutable numeric donor; no local/private data."""
import hashlib,json,os,pathlib,subprocess,sys
assert os.environ.get('GITHUB_ACTIONS')=='true' and os.environ.get('WWL_DESIGNATED_BUILD')=='1'
P=pathlib.Path(sys.argv[1]).resolve();O=pathlib.Path(sys.argv[2]).resolve();O.mkdir(exist_ok=False)
S=pathlib.Path(__file__).parent/'city-source'
def sha(p):return hashlib.sha256(pathlib.Path(p).read_bytes()).hexdigest()
assert sha(P)=='4fda6fc4c51c0eaa3528f0ccd34433ff5586f659516cd13022f72aa6e9078a99'
def run(f,*args):
 subprocess.run([sys.executable,str(S/f),*map(str,args)],check=True)
run('gentle_site17.py','--profile',P,'--out',O/'site')
run('irregular_graph19.py','--profile',P,'--site-report',O/'site/site-qualification.json','--out',O/'graph.json')
run('irregular_parcels19.py','--profile',P,'--proof',O/'graph.json','--out',O/'main.json')
run('irregular_bridge21.py','--profile',P,'--proof',O/'graph.json','--parcels',O/'main.json','--out',O/'bridge.json')
run('irregular_rural21.py','--profile',P,'--proof',O/'graph.json','--main',O/'main.json','--bridge',O/'bridge.json','--out',O/'rural.json')
run('irregular_public22.py','--profile',P,'--main',O/'main.json','--rural',O/'rural.json','--out',O/'proof.json')
run('local_verge_replan25.py','--profile',P,'--proof',O/'proof.json','--arterial',O/'graph.json','--target',-2469,2772,'--out',O/'local')
run('planned_terrain27.py','--profile',P,'--proof',O/'local/local-candidate.json','--transition-width',48,'--max-delta',16,'--out',O/'planned')
run('emit_confirmed28.py','--profile',P,'--candidate',O/'planned','--out',O/'full92')
run('core_parcels13.py','--proof',O/'planned/proof.json','--grade',O/'planned/grade-proposal.json','--audit',O/'planned/audit.json','--out',O/'parcels')
run('rebind_emitted13.py','--source',O/'parcels','--layout',O/'full92/layout.json','--grade',O/'full92/grade-field.json','--out',O/'bound-parcels')
terrain=O/'full92/terrain-road-operations.json';parcels=O/'bound-parcels/parcel-operations.json'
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
for doc,field,pin in [(d,'grade_columns',(111825,'00b0cd73b24f457833a9eded270b6468f2bfa11348c9931542150be1e670458c')),(d,'operations',(24043,'791860af99122cb223938e110d517a3abd821a355108b5e4dec1cb5dba34b5f5')),(d,'bridge_operations',(72,'225e451420d28c3d258b167710dc980c9f46ce62acd0054efd1dff0622adc0a5')),(b,'operations',(504379,'89e6bd03fe26efd1b8292e7e141f9d508b3db2f6ac29ff9130886df4dee03295'))]:
 actual=semantics(doc,field);assert actual==pin,(field,actual,pin)
 print('Exact expanded physical output pin PASS',field,actual)
assert sha(O/'local/local-candidate.json')=='f582370e0da89a33510287ffe26409c24f587f6b8436ce3407503b7831fda620'
print('Reconstructed raw plan hashes',sha(terrain),sha(parcels))
assert d['stage']=='terrain-confirmed' and d['world_seed']==b['world_seed']==8675309
assert d['plan_digest']==b['source_city_layout_sha256'] and b['audit']['terrain_grade_exact']
assert b['audit']['buildings']==82 and b['audit']['farms']==10 and b['audit']['no_tile_entities_in_initial_stage']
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
L=json.loads((O/'full92/layout.json').read_text());x0,x1,z0,z1=L['plaza']['bounds'];sx=(x0+x1)//2;sz=(z0+z1)//2;d['spawn']=[sx,g[sx,sz]+1,sz]
d['scope']='actual isolated public surface city: 82 buildings, 10 farms, bridge, no typed BE metadata; native qualification pending'
dest=O/'city-plan.json';dest.write_text(json.dumps(d,sort_keys=True,separators=(',',':'))+'\n')
print('Public exact city source reconstruction passed',len(d['chunks']),'chunks',len(g),'owned grade columns','plan',sha(dest))
