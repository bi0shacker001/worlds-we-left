"""Runtime seed-plan extension: propose wall and exploration reservations before
final terrain confirmation. No generation-time native writes or invented masks.
Use the loader's live authority snapshot, not a supplied fixture/certificate.
"""
import collections
import json
from pathlib import Path
from cycle_authority16 import validate,bind,revision
from perimeter_wall15 import run as contour_plan,native_profile
from wall_emit15 import run as wall_plan
from emit_parcels13 import pack
from protected_trails40 import run as trail_plan
from gentle_site17 import read_profile

def expand(chunks):
    for k,c in chunks.items():
        cx,cz=map(int,k.split(','))
        for x,y,z,X,Y,Z,state in c['operations']:
            if not (0<=x<=X<16 and 0<=z<=Z<16 and -64<=y<=Y<=319):
                raise ValueError('invalid planned voxel box')
            for yy in range(y,Y+1):
                for xx in range(x,X+1):
                    for zz in range(z,Z+1):
                        yield (cx*16+xx,yy,cz*16+zz),state

def make_trail_operations(T,existing,wall):
    """Actual 4-wide dirt-path surface with gravel edges and native stairs.
    Existing paved road and exact wall states cannot be replaced."""
    G={(x,z):y for x,z,y in T['grade_columns']}
    M={}
    directions={'north':(0,-1),'east':(1,0),'south':(0,1),'west':(-1,0)}
    for q,y in G.items():
        if q in existing:continue
        x,z=q
        edge=any((x+dx,z+dz) not in G for dx,dz in directions.values())
        M[x,y,z]='minecraft:gravel' if edge else 'minecraft:dirt_path'
    for r in T['routes']:
        for s in r['stairs']:
            x,y,z=s['position'];dx,dz=directions[s['facing']]
            if G.get((x,z))!=y-1 or G.get((x+dx,z+dz))!=y:
                raise ValueError('trail stair does not match reserved grade')
            if (x,z) in existing:raise ValueError('trail stair collides existing road')
            pos=(x,y,z);state=f"minecraft:stone_brick_stairs[facing={s['facing']},half=bottom,shape=straight,waterlogged=false]"
            if pos in M and M[pos]!=state:raise ValueError('conflicting trail stair')
            M[x,y-1,z]='minecraft:stone_bricks';M[pos]=state
    if set(M)&set(wall):raise ValueError('trail/wall voxel overlap')
    return M

def reserve(profile,layout,grade,bridges,authority,out):
    """Inputs are ephemeral same-run seed planner proposals, not prerequisites
    generated offline; caller persists Cycle authority independently."""
    P=Path(profile);L=json.loads(Path(layout).read_text());F0=json.loads(Path(grade).read_text())
    # In automatic fresh mode Cycle owns a planning-only proposal resolved
    # from actual authored footprint after the wall is designed. No writes.
    proposal_callback=authority if callable(authority) else None
    if proposal_callback is None:
        validate(authority)
        if L['world_seed']!=authority['world_seed']:raise ValueError('wrong world')
    out=Path(out);out.mkdir(exist_ok=False,parents=True)
    contour_plan(Path(layout),Path(grade),P,out/'contour',Path(bridges) if bridges else None)
    wall_plan(Path(layout),Path(grade),P,out/'contour/wall-contour-analysis.json',out/'wall',Path(bridges) if bridges else None)
    W=json.loads((out/'wall/wall-operations.json').read_text())
    Wops=dict(expand(W['chunks']));Aops=dict(expand(W['gate_approach_chunks']))
    if set(Wops)&set(Aops):raise ValueError('wall approach collision')
    Wcols={(x,z) for x,y,z in Wops};Acols={(x,z) for x,y,z in Aops}
    if proposal_callback is not None:
        # Actual city grade domain, every authored wall/stair/approach and
        # bridge column, not assumed city dimensions or a trail radius.
        occupied={(x,z) for x,z,y in F0['columns']}|Wcols|Acols
        for g in W['gate_records']:
            occupied.update(map(tuple,g['exterior_landing']))
            occupied.update(map(tuple,g['two_wide_approach_columns']))
        for s in W['stair_access']:occupied.update(map(tuple,s['ground_landing']))
        if bridges:occupied.update(map(tuple,json.loads(Path(bridges).read_text())['columns']))
        chunks={(x//16,z//16) for x,z in occupied}
        xs=[x for x,z in chunks];zs=[z for x,z in chunks]
        authority=proposal_callback([min(xs),max(xs),min(zs),max(zs)],L['world_seed'])
    tentative=proposal_callback is not None
    mask=validate(authority,allow_proposal=tentative)
    if tentative and authority['authority_status']!='proposed-runtime':raise ValueError('expected Cycle planning-only proposal')
    M=bind(authority,W['gate_records'],sorted(Wcols),L['world_seed'],allow_proposal=tentative)
    if any((x//16,z//16) not in mask for x,z in Acols):
        raise ValueError('gate approach exceeds active ownership')
    _,N=native_profile(P);S=read_profile(P)
    if tentative:
        # The actual proposed protected extent and first exterior row must
        # be surveyed; cannot claim short endpoints from survey clipping.
        x,X,z,Z=S['bounds']
        if min(a for a,b in mask)*16-1<x or max(a for a,b in mask)*16+16>X or min(b for a,b in mask)*16-1<z or max(b for a,b in mask)*16+16>Z:
            raise ValueError('native survey does not cover actual Cycle proposal boundary; scout wider')
    F={(x,z):y for x,z,y in F0['columns']}
    for x,z,y in W.get('gate_grade_overrides',[]):
        F[x,z]=y
    B=json.loads(P.read_text());biomes={}
    for k,c in B['chunks'].items():
        cx,cz=map(int,k.split(','))
        for row,b in zip(c['columns'],c.get('surface_biomes',[])):
            biomes[cx*16+row[0],cz*16+row[1]]=b
    # Include all bridge reservations (not just first span) in trail exclusions.
    if bridges:
        L['bridge']={**L['bridge'],'deck_columns':json.loads(Path(bridges).read_text())['columns']}
    T=trail_plan(S,L,F,M,biomes)
    # The shared grade solver must hold every wall/approach/gate coordinate
    # still dry; wall support is calculated from that exact proposed grade.
    route_support=set()
    for g in W['gate_records']:
        route_support.update(map(tuple,g['two_wide_approach_columns']))
        route_support.update(map(tuple,g['road_connection_pair']))
        route_support.update(map(tuple,g['tunnel_columns']))
        route_support.update(map(tuple,g['exterior_landing']))
        route_support.update(map(tuple,g['inside_landing']))
    for stairs in W['stair_access']:
        route_support.update(map(tuple,stairs['columns']))
        route_support.update(map(tuple,stairs['ground_landing']))
    required={q:F.get(q,N[q][0]) for q in Wcols|Acols|route_support if N[q][3] is None}
    for g in W['gate_records']:
        for q in map(tuple,g['exterior_landing']):
            if required[q]!=g['ground_y']:raise ValueError('gate landing grade mismatch')
    for x,z,y in T['grade_columns']:
        q=x,z
        if q in required and required[q]!=y:raise ValueError('trail/wall grade conflict')
        required[q]=y
    if any((x//16,z//16) not in mask for x,z in required):raise ValueError('reserved support outside authority')
    tops={(x,z):y for x,z,y in L['road_columns']}
    trailops=make_trail_operations(T,tops,Wops|Aops)
    piercols=set(map(tuple,W['water_pier_columns']))
    wetcols={}
    for (x,y,z),state in Wops.items():
        if N[x,z][3] is None:continue
        bed,water=N[x,z][0],N[x,z][3]
        if water<=bed:raise ValueError('non-surface water cannot authorize a wall pier')
        wetcols[x,z]=(bed,water,(x,z) in piercols)
    dryops={v:s for v,s in Wops.items() if (v[0],v[2]) not in wetcols}
    wetops={v:s for v,s in Wops.items() if (v[0],v[2]) in wetcols}
    # Distinct layers must be merged with base native planner after exact
    # final grade agreement and loader collision preflight, not overwritten.
    return {'schema_version':1,'world_seed':L['world_seed'],
            'cycle_region_revision_sha256':revision(authority),'cycle_snapshot':authority,
            'fixed_grade_columns':[[x,z,y] for (x,z),y in sorted(required.items())],
            'wall_operations':{k:{'operations':v} for k,v in pack(dryops).items()},
            'wall_wet_operations':{k:{'operations':v} for k,v in pack(wetops).items()},
            'wall_wet_columns':[[x,z,bed,water,pier] for (x,z),(bed,water,pier) in sorted(wetcols.items())],
            'gate_approach_operations':W['gate_approach_chunks'],
            'trail_operations':{k:{'operations':v} for k,v in pack(trailops).items()},
            'gate_records':W['gate_records'],'trail_routes':T['routes'],'trail_gate_results':T['gate_results'],
            'audit':{'wall':W['audit'],'trails':T['audit'],'native_emission':False}}

def confirm(reserved,final_grade,authority,allow_proposal=False):
    """Call with a newly read runtime snapshot before passing plan to native
    adapter. No external frozen-plan signatures or approvals involved."""
    mask=validate(authority,allow_proposal=allow_proposal)
    if reserved['world_seed']!=authority['world_seed'] or reserved['cycle_region_revision_sha256']!=revision(authority):
        raise ValueError('Cycle region changed during planning: replan')
    G={(x,z):y for x,z,y in final_grade['columns']}
    missing=[(x,z,y) for x,z,y in reserved['fixed_grade_columns'] if G.get((x,z))!=y]
    if missing:raise ValueError(('shared terrain must preserve confirmed reservation supports',len(missing),missing[:4]))
    for name in ('wall_operations','wall_wet_operations','gate_approach_operations','trail_operations'):
        for key in reserved.get(name,{}):
            if tuple(map(int,key.split(','))) not in mask:raise ValueError('operation outside actual Cycle authority')
    for r in reserved['trail_routes']:
        if any((x//16,z//16) in mask for x,z in r['exact_boundary_next_row']):
            raise ValueError('trail endpoint no longer on actual boundary')
    stage='terrain-proposed perimeter/trails; durable adoption and actual active mask required' if authority['authority_status']=='proposed-runtime' else 'terrain-confirmed perimeter/trails; native volume, feature and collision admission required'
    return {**reserved,'stage':stage}

def resolve_final(S,proof,reserved,authority,width=48,max_delta=16):
    """Final shared grade admission. Intended to run before native emission
    and after provisional layout. Caller must regenerate parcel operations
    from final grade if its unrelated supports changed."""
    from planned_terrain_perimeter import solve
    fixed={(x,z):y for x,z,y in reserved['fixed_grade_columns']}
    final,audit=solve(S,proof,width=width,max_delta=max_delta,additional_fixed=fixed)
    if final is None:raise ValueError(('perimeter terrain solve refused',audit))
    return final,audit,confirm(reserved,final,authority,allow_proposal=authority['authority_status']=='proposed-runtime')
