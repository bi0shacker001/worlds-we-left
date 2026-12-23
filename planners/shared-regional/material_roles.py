"""Versioned semantic material role registry; choose once before plan freeze."""
import hashlib,json,random,re
ID=re.compile(r'^[a-z0-9_.-]+:[a-z0-9_/.-]+$')
DEFAULTS={
 'masonry_accent':{'vanilla':['minecraft:mossy_stone_bricks','minecraft:cracked_stone_bricks','minecraft:cobblestone','minecraft:mossy_cobblestone'],'modded':[]},
 'window_sill':{'vanilla':['minecraft:stone_brick_slab[type=top,waterlogged=false]','minecraft:spruce_slab[type=top,waterlogged=false]'],'modded':[]},
 'window_flower':{'vanilla':['minecraft:potted_poppy','minecraft:potted_dandelion','minecraft:potted_azalea_bush'],'modded':[]},
 'window_shutter':{'vanilla':['minecraft:spruce_trapdoor[facing={facing},half=bottom,open=true,powered=false,waterlogged=false]'],'modded':[]},
 'kitchen_stove':{'capability':'food_cooking','vanilla':[{'state':'minecraft:furnace[facing=north,lit=false]','capability':'food_cooking','block_entity_type':'minecraft:furnace'},{'state':'minecraft:smoker[facing=north,lit=false]','capability':'food_cooking','block_entity_type':'minecraft:smoker'}],'modded':[]},
 'kitchen_cabinet':{'capability':'item_storage','vanilla':[{'state':'minecraft:barrel[facing=north,open=false]','capability':'item_storage','block_entity_type':'minecraft:barrel'}],'modded':[]},
 'kitchen_sink':{'capability':'water_container','vanilla':[{'state':'minecraft:water_cauldron[level=3]','capability':'water_container'}],'modded':[]},
 'forge_furnace':{'capability':'metal_processing','vanilla':[{'state':'minecraft:blast_furnace[facing=north,lit=false]','capability':'metal_processing','block_entity_type':'minecraft:blast_furnace'}],'modded':[]},
 'smith_workstation':{'capability':'tool_upgrade','vanilla':[{'state':'minecraft:smithing_table','capability':'tool_upgrade'}],'modded':[]},
 'library_workstation':{'capability':'librarian_job_site','vanilla':[{'state':'minecraft:lectern[facing=north,has_book=false,powered=false]','capability':'librarian_job_site','block_entity_type':'minecraft:lectern'}],'modded':[]},
 'decorative_kitchen_counter':{'capability':'decorative','vanilla':[{'state':'minecraft:spruce_planks','capability':'decorative'}],'modded':[]}
}
class MaterialRoles:
 def __init__(self,world_seed,rules=None,registry_ids=None,registry_capabilities=None,block_entity_ids=None):
  self.seed=world_seed;self.rules=rules or {'schema_version':1,'modded_enabled':False,'roles':DEFAULTS}
  self.registry=set(registry_ids or []);self.capabilities=registry_capabilities or {};self.block_entities=set(block_entity_ids or [])
  if self.rules['schema_version']!=1:raise ValueError('unsupported material registry schema')
  if self.rules['modded_enabled'] and registry_ids is None:raise ValueError('optional modded materials require an exact runtime block registry snapshot')
  self.selected={};self.selected_variants={}
  for role,variants in self.rules['roles'].items():
   if not variants.get('vanilla'):raise ValueError(('missing vanilla fallback role',role))
   for value in variants['vanilla']+variants.get('modded',[]):
    v={'state':value} if isinstance(value,str) else value
    base=v['state'].split('[')[0];modded=value in variants.get('modded',[])
    if not ID.fullmatch(base):raise ValueError(('invalid namespaced ID',base))
    if not modded and not base.startswith('minecraft:'):raise ValueError(('nonvanilla fallback',role,base))
    required=variants.get('capability')
    if required and v.get('capability')!=required:raise ValueError(('variant semantic mismatch',role,base,required))
    if self.rules['modded_enabled'] and base not in self.registry:raise ValueError(('configured material missing from exact registry',role,base))
    if self.rules['modded_enabled'] and modded and required and required!='decorative' and required not in set(self.capabilities.get(base,[])):raise ValueError(('modded functional capability not verified',role,base,required))
    if self.rules['modded_enabled'] and modded and v.get('block_entity_type') and v['block_entity_type'] not in self.block_entities:raise ValueError(('missing typed block entity registry entry',role,v['block_entity_type']))
 def resolve(self,role,key,**props):
  variants=self.rules['roles'][role];eligible=variants['vanilla']+(variants.get('modded',[]) if self.rules['modded_enabled'] else [])
  token=f'{self.seed}/{role}/{key}';rng=random.Random(int(hashlib.sha256(token.encode()).hexdigest(),16));chosen=rng.choice(eligible);v={'state':chosen} if isinstance(chosen,str) else dict(chosen);state=v['state'].format(**props)
  if token in self.selected and self.selected[token]!=state:raise ValueError('frozen role changed')
  self.selected[token]=state;self.selected_variants[token]={**v,'state':state}
  return state
 def freeze(self):return {'rules':self.rules,'selected_states':dict(sorted(self.selected.items())),'selected_typed_variants':dict(sorted(self.selected_variants.items())),'registry_ids_sha256':hashlib.sha256(json.dumps(sorted(self.registry)).encode()).hexdigest() if self.registry else None}
