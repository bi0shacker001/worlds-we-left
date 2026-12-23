import sys,pathlib,json,hashlib
from runpy import run_path
root=pathlib.Path(__file__).parent;world=root/'runtime-probe/seamtest'
sys.argv=['fixture.py',str(world),str(root/'runtime-probe')]
env={'__file__':str(root/'fixture.py')}
exec((root/'fixture.py').read_text().split('r=Reader(source)')[0],env)
r=env['Reader'](world);doc=json.load(open(root/'runtime-probe/plugins/WWLBoundaryProbe/probe.json'));cx,cz=doc['target']
actual=[r.height(cx*16+x,cz*16+z) for z in range(16) for x in range(16)]
digest=env['fingerprint'](actual)
import re
log=(root/'runtime-probe/output-boundary-first.log').read_text();planned=re.search(r'planned ([a-f0-9]{64}), constraints',log).group(1)
before=json.load(open(root/'runtime-probe/frozen-neighbor-hashes.json'));changed=[]
for key,sha in before.items():
 x,z=map(int,key.split(','));new=r.digest(x,z)
 if new!=sha:changed.append([x,z,sha,new])
# Independently verify each non-corner cardinal boundary against captured adjacent old height.
mismatch=[]
for n in doc['neighbors']:
 side=n['side'];h=n['heights']
 for i in range(1,15) if len(h)==16 else []:
  idx={'NORTH':i,'SOUTH':240+i,'WEST':16*i,'EAST':16*i+15}[side]
  if actual[idx]!=h[i]:mismatch.append([side,i,h[i],actual[idx]])
result={'target':doc['target'],'world_seed':doc['world_seed'],'donor_min_max':[min(doc['donor_heights']),max(doc['donor_heights'])],
        'actual_min_max':[min(actual),max(actual)],'planned_digest':planned,'actual_digest':digest,
        'actual_matches_precomputed_plan':planned==digest,'cardinal_noncorner_mismatches':mismatch,
        'old_neighbor_halo_chunks_checked':len(before),'old_halo_changed_semantic_hashes':changed,
        'donor_columns_changed':sum(a!=b for a,b in zip(actual,doc['donor_heights']))}
(root/'runtime-probe/cold-boundary-audit.json').write_text(json.dumps(result,indent=2)+'\n')
print(json.dumps(result,indent=2))
