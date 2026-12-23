import json,tempfile,unittest,pathlib
from shared_world_planner import *
ROOT=pathlib.Path(__file__).parent
# Exact known vanilla base palette used by earlier audited 03, as fixture registry
PALETTE=['air','birch_leaves','birch_log','blue_wool','bricks','carrots','cherry_leaves','cherry_log','chiseled_stone_bricks','coarse_dirt','dark_oak_leaves','dark_oak_log','deepslate_tile_stairs','deepslate_tiles','dirt','farmland','glass','grass_block','gravel','green_wool','ladder','oak_fence','oak_fence_gate','oak_leaves','oak_log','oak_trapdoor','polished_andesite','red_wool','smooth_stone','spruce_door','spruce_fence','spruce_leaves','spruce_log','spruce_planks','spruce_stairs','stone_brick_stairs','stone_bricks','stripped_oak_log','water','wheat','white_terracotta','white_wool','yellow_wool','lantern','flowering_azalea_leaves','poppy','dandelion','azure_bluet','oxeye_daisy','cornflower','allium','short_grass','sweet_berry_bush','azalea_leaves']
def fixture():
 s={'schema_version':1,'minecraft_version':'1.21.1','dimension':'minecraft:overworld','world_seed':-123456789,'spawn_anchor':[0,0],'server_settings':{'generator':'minecraft:noise','generate_structures':False},'city':{'size_blocks':240,'region_spacing_blocks':1200,'regular_city_probability':1.,'style':'organic-districts','biome':'minecraft:plains','density':.5,'farm_fraction':.25,'civic_fraction':.3,'name':'Testhaven','nominal_grade':70}}
 sampler=SyntheticSampler(s['world_seed']);ctx={'schema_version':1,'world_seed':s['world_seed'],'dimension':s['dimension'],'world_uuid':'test-world-uuid','generator_identity':'synthetic-fixture','worldgen_settings_sha256':'synthetic-worldgen-v1','terrain_source_sha256':sampler.source_digest,'scope':'synthetic-test-only','boundary_authority_id':'frozen-test-context','protected_bounds':[]}
 registry={'minecraft_version':'1.21.1','biome_ids':['minecraft:plains'],'block_ids':['minecraft:'+x for x in PALETTE]}
 return s,ctx,registry,sampler
class SharedPlannerTests(unittest.TestCase):
 def test_city_borders_ignore_chunk_order_and_seed_domains(self):
  s,_,_,_=fixture()
  a=locate_chunk(s,0,0);b=locate_chunk(s,6,-6);self.assertEqual(a,b)
  self.assertIsNone(locate_chunk(dict(s,city=dict(s['city'],regular_city_probability=0)),10000,10000))
  self.assertNotEqual(derive_seed(s['world_seed'],'minecraft:overworld',a.city_id,'trees'),derive_seed(s['world_seed'],'minecraft:overworld',a.city_id,'doors'))
  self.assertEqual(derive_seed(-42,'minecraft:overworld','starting-city','trees'),derive_seed(-42,'minecraft:overworld','starting-city','trees'))
 def test_recompute_chunk_invariant_cache_context_drift(self):
  s,c,r,p=fixture();city=locate_chunk(s,0,0)
  first=plan_logical(s,city,c,r,p)
  second=plan_logical(s,locate_chunk(s,6,-6),c,r,p)
  self.assertEqual(first['manifest'],second['manifest'])
  self.assertEqual(first['resolved'],second['resolved'])
  for q in [(0,0),(6,-6),(-3,3),(99,99)]:self.assertEqual(chunk_slice(first,*q),chunk_slice(second,*q))
  self.assertEqual(first['manifest']['rules']['city']['biome'],'minecraft:plains')
  self.assertEqual(first['manifest']['city_bounds'],[-120,119,-120,119])
  with tempfile.TemporaryDirectory() as t:
   cache=PlanCache(t,max_entries=1)
   cached=cache.get_or_plan(s,city,c,r,p);replayed=cache.get_or_plan(s,city,c,r,p)
   self.assertEqual(cached['manifest'],first['manifest']);self.assertEqual(replayed['resolved'],first['resolved'])
   drift=dict(c,generator_identity='changed')
   with self.assertRaises(ContextDrift):cache.get_or_plan(s,city,drift,r,p)
   other=dict(c,world_uuid='other-world')
   with self.assertRaises(CapacityError):cache.get_or_plan(s,city,other,r,p)
 def test_existing_boundary_and_registry_fail_closed(self):
  s,c,r,p=fixture();city=starting_city(s)
  with self.assertRaisesRegex(ValueError,'protected'):
   input_record(s,city,dict(c,protected_bounds=[[-10,10,-10,10]]),r,p)
  with self.assertRaisesRegex(ValueError,'biome'):
   input_record(s,city,c,dict(r,biome_ids=[]),p)
  with self.assertRaisesRegex(ValueError,'native terrain source digest'):
   input_record(s,city,dict(c,terrain_source_sha256='wrong'),r,p)
if __name__=='__main__':unittest.main(verbosity=2)
