"""Source-generated public fixture, never load an existing world or private donor."""
import hashlib,json,math,pathlib,sys
root=pathlib.Path(sys.argv[1]); root.mkdir(parents=True)
case=sys.argv[2] if len(sys.argv)>2 else 'flat'
cases={'flat':(42,64,'plains'),'terraces':(123,64,'forest'),
       'rolling':(-987654321,69,'dark_forest'),'rugged':(20261223,75,'birch_forest')}
seed,grade,biome=cases[case]
data=root/'data'; plan=data/'plan'; plan.mkdir(parents=True)
def write(p,obj):
    raw=(json.dumps(obj,sort_keys=True,separators=(',',':'))+'\n').encode()
    p.write_bytes(raw)
    return hashlib.sha256(raw).hexdigest()
def height(x,z):
    if case=='flat': return 64
    if case=='terraces': return 62+(x//12)%3+(z//16)%2
    if case=='rolling': return 69+round(3*math.sin(x*.10)+2*math.cos(z*.09))
    return 75+round(5*math.sin(x*.13+z*.05)+4*math.cos(z*.12))
def apron_y(x,z):
    w=min(1,(32*16-x)/32)
    return round(grade*(1-w)+height(x,z)*w)
cx0=32; far=96; ox=cx0*16
bounds=[ox,far*16+15,0,15]; shore_bounds=[ox+32,ox+47,0,15]
layout=write(plan/'city-layout.json',{'fixture':'public synthetic rectangles, not Firstlight','case':case})
state='minecraft:chest[facing=north,type=single,waterlogged=false]'
def city(cx):
    ops=[[0,grade,0,15,grade,15,'minecraft:polished_andesite'],
         [2,grade+1,2,2,grade+1,2,state]]
    return {'grade_mask':[[0,0,15,15]],'grade_columns':[[0,0,15,15,grade]],'operations':ops,
            'block_entities':[{'id':'minecraft:chest','x':cx*16+2,'y':grade+1,'z':2,
                'local_pos':[2,grade+1,2],'block_state':state,
                'nbt': {'Items':[]} if cx==cx0 else {'LootTable':'minecraft:chests/village/village_plains_house','LootTableSeed':seed}}]}
version='wwl-public-synthetic/2'
opsha=write(plan/'city-operations.json',dict(schema_version=2,world_seed=seed,generator_version=version,
    ground_block_y=grade,city_layout_sha256=layout,bounds=bounds,chunks={f'{cx0},0':city(cx0),f'{cx0+1},0':city(cx0+1),f'{far},0':city(far)}))
base={'schema_version':1,'world_seed':seed,'generator_version':version,'city_bounds':bounds,
      'city_grade_y':grade,'city_layout_sha256':layout,'city_operations_sha256':opsha,
      'rules':{'base_generator':'vanilla-seeded','transition_width':32,
        'seam':{'enabled':False,'band_blocks':4,'max_delta':4,'policy':'preview'},
        'city':{'generation_policy':'fresh-test','biome':'minecraft:plains',
                'elevation_policy':'shared-graded-field-v1','basements':{'enabled':True,'min_y':-64}},
        'lifecycle':{'enabled':False,'mode':'protective','protected_city':True,
                'preserve_player_inventory':True,'rollover_seconds':None,'rules_version':1}}}
src=write(plan/'source-manifest.json',base)
profile=hashlib.sha256(f'public synthetic terrain v2|{case}|{seed}|{biome}'.encode()).hexdigest()
shore_ops=[[0,grade,0,15,grade,15,'minecraft:stone_bricks']]
shore_chunks=write(plan/'shoreline-chunks.json',{f'{cx0+2},0':{'grade_mask':[[0,0,15,15]],'grade_columns':[[0,0,15,15,grade]],'operations':shore_ops}})
shore_resolved=write(plan/'shoreline-resolved-plan.json',{'schema_version':1,'world_seed':seed,'water_y':grade-1,
    'donor_profile_sha256':profile,'source_city_layout_sha256':layout,'source_city_ops_sha256':opsha,
    'city_bounds':bounds,'shoreline_bounds':shore_bounds,
    'grade_columns':[[x,z,grade] for x in range(ox+32,ox+48) for z in range(16)],
    'volume_operations':[[ox+32,grade,0,ox+47,grade,15,'minecraft:stone_bricks']]})
apron=write(plan/'apron.json',{'schema_version':2,'world_seed':seed,'transition_width':32,'manifest_sha256':src,
    'city_ops_sha256':opsha,'donor_profile_sha256':profile,'city_bounds':bounds,'shoreline_bounds':shore_bounds,
    'shoreline_chunks_sha256':shore_chunks,'shoreline_resolved_sha256':shore_resolved,
    'column_schema':['x','z','native_ground_y','final_ground_y','distance_to_city_anchor'],
    'columns':[[x,z,height(x,z),apron_y(x,z),ox-x] for x in range(ox-16,ox) for z in range(16)]})
base['rules']['shoreline']={'enabled':True,'bounds':shore_bounds,'water_level':grade-1,'profile_sha256':profile,
    'resolved_sha256':shore_resolved,'chunks_sha256':shore_chunks}
base['rules']['apron']={'enabled':True,'sha256':apron,'profile_sha256':profile}
bundle=write(plan/'manifest.json',base)
# Per-column terrain independent of request order; synthetic, not a native same-seed donor.
def halo(center): return {(center+x,z) for x in range(-6,7) for z in range(-6,7)}-{(center-6,-6),(center+6,6),(center-6,6)}
guard=halo(cx0)|halo(far)
targets={f'{cx0},0':'city',f'{cx0+1},0':'city',f'{cx0+2},0':'shore',f'{cx0-1},0':'apron',f'{far},0':'city'}
assert len(guard)==332
def donor(cx,cz):
    heights=[height(cx*16+x,cz*16+z) for z in range(16) for x in range(16)]
    lo,hi=min(heights),max(heights)
    sections=[]; palette=['minecraft:stone','minecraft:grass_block[snowy=false]','minecraft:air']
    for sy in range(-4,20):
        if sy*16+15<lo: runs=[0,4096]
        elif sy*16>hi: runs=[2,4096]
        else:
            runs=[]; last=-1; n=0
            for y in range(sy*16,sy*16+16):
                for h in heights:
                    cell=0 if y<h else 1 if y==h else 2
                    if cell!=last:
                        if n:runs.extend((last,n))
                        last,n=cell,1
                    else:n+=1
            runs.extend((last,n))
        sections.append(dict(y=sy,palette=palette,runs=runs,biome_palette=['minecraft:'+biome],biomes=[0]*64))
    ground=[[x,z,heights[z*16+x],'minecraft:grass_block[snowy=false]',None,None] for x in range(16) for z in range(16)]
    return {'sections':sections,'ground':ground}
fixture=write(data/'fixture.json',dict(authorized_disposable_test=True,world_seed=seed,world_name='seamtest',
    source_hashes={'city-operations.json':opsha,'04-rc8-unified-apron-pinned.json':apron},
    targets=targets,chunks={f'{x},{z}':donor(x,z) for x,z in sorted(guard)}))
(data/'fixture.sha256').write_text(fixture+'\n')
(root/'FixturePins.java').write_text('package com.oniimediaworks.wwlboundary.directrc6;\n'
    'final class FixturePins {\n'+''.join(f' static final String {key}="{value}";\n' for key,value in
       [('SOURCE',src),('BUNDLE',bundle),('FIXTURE',fixture)])+' static final int GUARD_COUNT=332;\n}\n')
(root/'reader-args').write_text(src+'\n'+bundle+'\n')
print(f'Synthetic profile {case}: seed={seed}, city grade={grade}, native biome={biome}, guard height min/max={min(height(x,z) for x in range(-96,112) for z in range(-96,112))}/{max(height(x,z) for x in range(-96,112) for z in range(-96,112))}')
