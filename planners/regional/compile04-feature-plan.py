"""Loader-neutral actual input binding for organic apron whole-feature plan.
No world or region writes. Source omissions apply only to NEW frozen donor replay, never live player chunks.
"""
import pathlib,json,hashlib,argparse,collections
from feature_plan import *
def digest(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def load(p):return json.loads(p.read_bytes())
def main():
 q=argparse.ArgumentParser();q.add_argument('manifest',type=pathlib.Path);q.add_argument('city_ops',type=pathlib.Path);q.add_argument('donor',type=pathlib.Path);q.add_argument('apron',type=pathlib.Path);q.add_argument('catalog',type=pathlib.Path);q.add_argument('output',type=pathlib.Path);q.add_argument('--shore',type=pathlib.Path);q.add_argument('--fresh-native-nonplacement-preview',action='store_true');a=q.parse_args()
 m=load(a.manifest);c=load(a.city_ops);d=load(a.donor);ap=load(a.apron);cat=load(a.catalog);shore=load(a.shore) if a.shore else {}
 if not(m['world_seed']==d['world_seed']==cat['world_seed']==ap['world_seed'] and m['city_operations_sha256']==digest(a.city_ops)==ap['city_ops_sha256'] and digest(a.manifest)==ap['manifest_sha256'] and digest(a.donor)==ap['donor_profile_sha256']==cat['native_donor_profile_sha256'] and (digest(a.shore) if a.shore else None)==ap['shoreline_chunks_sha256']):raise ValueError('immutable input pin mismatch')
 dg={}
 for k,v in d['chunks'].items():
  cx,cz=map(int,k.split(','))
  for x,z,y,*_ in v['columns']:dg[cx*16+x,cz*16+z]=y
 final={};reserved=set();wet=set();occupied=set();dist={}
 for x,z,ny,y,di in ap['columns']:
  if dg.get((x,z))!=ny:raise ValueError('apron donor preimage mismatch')
  final[x,z]=y;dist[x,z]=di
 for kind,chunks in [('city',c['chunks']),('shore',shore)]:
  for k,cp in chunks.items():
   cx,cz=map(int,k.split(','))
   for x,z,X,Z,y in cp['grade_columns']:
    for xx in range(x,X+1):
     for zz in range(z,Z+1):
      p=(cx*16+xx,cz*16+zz)
      if p in final and final[p]!=y:raise ValueError('combined grade ownership conflict')
      final[p]=y
      if kind=='city':reserved.add(p)
   for x,y,z,X,Y,Z,state in cp['operations']:
    for xx in range(x,X+1):
     for zz in range(z,Z+1):
      p=(cx*16+xx,cz*16+zz)
      if kind=='city' or state.split('[')[0] in {'minecraft:polished_andesite','minecraft:stone_brick_stairs','minecraft:stone_bricks','minecraft:spruce_planks','minecraft:stripped_oak_log','minecraft:gravel'}:reserved.add(p)
      if state.startswith('minecraft:water'):wet.add(p)
      if kind=='shore' and not state.startswith(('minecraft:air','minecraft:dirt','minecraft:grass_block','minecraft:sand')):
       for yy in range(y,Y+1):occupied.add((p[0],yy,p[1]))
 if not set(final)<=set(dg):raise ValueError('grade outside exact donor coverage')
 xmin,xmax,zmin,zmax=m['city_bounds'];nonapron={p for p in final if p not in dist}|{(x,z) for x,z in dg if xmin<=x<=xmax and zmin<=z<=zmax}
 fresh=set(final)|nonapron
 reserve=m['rules']['city'].get('natural_reserve_bounds')
 # The natural reserve stays native beyond the explicitly resolved city transition.
 if reserve:
  x0,x1,z0,z1=reserve
  fresh={p for p in fresh if not(x0<=p[0]<=x1 and z0<=p[1]<=z1) or p in dist}
 features=[Footprint(f['id'],f['registry_id'],f['provenance_sha256'],tuple(Cell(*v) for v in f['cells']),tuple(tuple(p) for p in f['supports']),f['complete'],False,f.get('coverage_complete',True),f.get('requires_typed_adapter',False)) for f in cat['features']]
 templates=tuple(f for f in features if f.complete and len(f.supports)==1 and ('tree' in f.registry_id or 'mushroom' in f.registry_id) and dimensions(f)[0]<=12)
 field=Field(m['world_seed'],dg,final,reserved,occupied,wet,fresh,set(),dist,m['rules']['transition_width'],templates,nonapron,a.fresh_native_nonplacement_preview,set(ap.get("native_preserved_feature_ids",[])))
 result=plan(features,field);counts=collections.Counter(o.status for o in result);reasons=collections.Counter(o.reason for o in result if o.status!='preserve-native')
 slices=chunk_slices(result)
 impacted=[{'id':o.id,'status':o.status,'reason':o.reason,'omit_count':len(o.source_omit),'place_count':len(o.final_cells),'vertical_shift':o.vertical_shift,'replacement_template':o.replacement_template} for o in result if o.status!='preserve-native']
 out={'schema_version':1,'status':'preview-unresolved' if any(o.status.startswith('defer') for o in result) else 'complete-placement-preview','world_seed':m['world_seed'],'manifest_sha256':digest(a.manifest),'city_ops_sha256':digest(a.city_ops),'donor_profile_sha256':digest(a.donor),'native_catalog_sha256':digest(a.catalog),'apron_sha256':digest(a.apron),'shoreline_chunks_sha256':digest(a.shore) if a.shore else None,'rules':{'terrain_first':True,'whole_features':True,'exact_native_outer':True,'near_large_density':.24,'near_small_density':.58,'organic_noise_version':1,'fresh_native_nonplacement_preview':a.fresh_native_nonplacement_preview},'counts':dict(counts),'reasons':dict(reasons),'source_omit_cells':sum(len(o.source_omit) for o in result),'placed_feature_cells':sum(len(o.final_cells) for o in result),'replacement_count':sum(o.replacement_template is not None for o in result),'impacted_decisions':impacted,'chunk_slices':slices}
 raw=(json.dumps(out,separators=(',',':'),sort_keys=True)+'\n').encode();a.output.write_bytes(raw);print({'status':out['status'],'counts':out['counts'],'reasons':out['reasons'],'source_omit_cells':out['source_omit_cells'],'placed_feature_cells':out['placed_feature_cells'],'replacement_count':out['replacement_count'],'chunks':len(slices),'sha':hashlib.sha256(raw).hexdigest()})
if __name__=='__main__':main()
