"""Companion shared runtime stage for native emission, never requiring an
external frozen plan. The loader supplies its current actual Cycle snapshot
from the trusted runtime API. Without authority normal surface startup stays
unchanged; no inferred protection extent or unowned trail construction."""
import collections,json,subprocess,sys,time
from pathlib import Path
from city_geometry import canonical,sha
from gentle_site17 import read_profile
from cycle_authority16 import validate,revision
from reservation_stage import reserve,resolve_final,confirm,expand

def write(path,value):path.write_bytes(canonical(value))
class ProposalExchange:
    """Private same-run loader handshake. Only Cycle computes proposal
    envelope/padding; Python only reports actual geometry chunk bounds."""
    def __init__(self,path):
        self.path=Path(path);self.path.mkdir(exist_ok=True,parents=True);self.counter=0
    def __call__(self,bounds,seed):
        self.counter+=1;name=f'{self.counter:04d}'
        request={'schema_version':1,'request_id':name,'world_seed':seed,'geometry_chunk_bounds':bounds}
        tmp=self.path/f'{name}.tmp';write(tmp,request);tmp.rename(self.path/f'{name}.request.json')
        response=self.path/f'{name}.response.json'
        deadline=time.monotonic()+90
        while not response.exists():
            if time.monotonic()>deadline:raise ValueError('actual Cycle startup proposal did not respond')
            time.sleep(.1)
        answer=json.loads(response.read_text())
        if answer.get('request_id')!=name:raise ValueError('Cycle proposal response mismatch')
        if 'error' in answer:raise ValueError('Cycle proposal declined: '+answer['error'])
        snap=answer['snapshot'];validate(snap,allow_proposal=True)
        if snap['authority_status']!='proposed-runtime' or snap['world_seed']!=seed:
            raise ValueError('invalid Cycle planning-only snapshot')
        return snap

def prepare(profile,O,C,authority):
    # Ordinary provisional seed-derived layout produced in this same run.
    subprocess.run([sys.executable,'-B',str(Path(__file__).with_name('emit_confirmed39.py')),
                    '--profile',str(profile),'--candidate',str(O),'--out',str(O/'perimeter-provisional')],check=True)
    b=O/'perimeter-provisional'
    r=reserve(profile,b/'layout.json',b/'grade-field.json',b/'bridge-reservations.json',authority,O/'perimeter')
    S=read_profile(profile);proof=json.loads((O/'proof.json').read_text())
    exact=r['cycle_snapshot'];f,a,bound=resolve_final(S,proof,r,exact,width=C['transition_width'],max_delta=C['max_cut_fill'])
    f.update(source_profile_sha256=S['digest'],source_proof_sha256=sha(canonical(proof)))
    write(O/'grade-proposal-before-perimeter.json',json.loads((O/'grade-proposal.json').read_text()))
    write(O/'grade-proposal.json',f);write(O/'audit.json',a)
    write(O/'perimeter/confirmed-reservations.json',bound)
    return bound,exact

def merge(base,bound,final_grade,authority):
    tentative=authority['authority_status']=='proposed-runtime'
    confirm(bound,final_grade,authority,allow_proposal=tentative)
    mask=validate(authority,allow_proposal=tentative)
    if base['world_seed']!=authority['world_seed']:raise ValueError('wrong authority seed')
    C=base['chunks'];occupied={}
    for key,c in C.items():
        for f in ('operations','bridge_operations','ecology_operations'):
            for p,s in expand({key:{'operations':c.get(f,[])}}):
                occupied[p]=s
    def chunk(key):
        if tuple(map(int,key.split(','))) not in mask:raise ValueError(('city slice outside actual Cycle protection',key))
        return C.setdefault(key,{'grade_columns':[],'operations':[]})
    for key in C:chunk(key)
    # Ensure final grade includes unchanged dry ground supports too; not
    # merely cells whose native grade was altered by the shared solver.
    for x,z,y in bound['fixed_grade_columns']:
        key=f'{x//16},{z//16}';c=chunk(key);lx,lz=x%16,z%16
        vals={v[4] for v in c['grade_columns'] if v[0]<=lx<=v[2] and v[1]<=lz<=v[3]}
        if vals and vals!={y}:raise ValueError('reserved support grade collision')
        if not vals:c['grade_columns'].append([lx,lz,lx,lz,y])
    for src,dst in (('wall_operations','perimeter_operations'),('gate_approach_operations','perimeter_operations'),('trail_operations','perimeter_operations'),('wall_wet_operations','perimeter_wet_operations')):
        for key,c in bound[src].items():
            target=chunk(key)
            for p,s in expand({key:c}):
                if p in occupied and occupied[p]!=s:raise ValueError(('city/perimeter collision',p,occupied[p],s))
                occupied[p]=s
            target.setdefault(dst,[]).extend(c['operations'])
    for x,z,bed,water,pier in bound['wall_wet_columns']:
        c=chunk(f'{x//16},{z//16}')
        if any(v[0]<=x%16<=v[2] and v[1]<=z%16<=v[3] for v in c['grade_columns']):
            raise ValueError('wet wall column must not be dry grade')
        c.setdefault('perimeter_wet_columns',[]).append([x%16,z%16,bed,water,pier])
    base['cycle_authority_binding']={k:authority[k] for k in ('schema_version','provider','dimension','world_uid','world_seed','rules_sha256','region_revision','dimension_build_y','protected_chunks','cycle_region_revision_sha256')}
    base['perimeter_audit']=bound['audit']
    base['perimeter_gates']=bound['gate_records']
    base['exploration_endpoints']=[{k:r[k] for k in ('gate','terminal','terminal_outward','length_blocks','actual_biome','exact_boundary_next_row')} for r in bound['trail_routes']]
    base['scope']='seed-derived shared terrain, city and perimeter; mixed wet wall support native checks required'
    return base
