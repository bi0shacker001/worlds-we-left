import unittest
from unittest.mock import patch
from regional_window import planning_window,cities_in_window,owner_for_column,shared_edge_owner,halo_limit,lead_ahead,local_slice
S={'schema_version':1,'world_seed':-75879,'minecraft_version':'1.21.1','dimension':'minecraft:overworld','spawn_anchor':[0,0],
'city':{'size_blocks':240,'region_spacing_blocks':720,'biome':'minecraft:plains','style':'organic-districts','regular_city_probability':1.0}}
class Tests(unittest.TestCase):
 def test_overlap_and_order(self):
  a=planning_window(S,-3,4,64);b=planning_window(S,4,-3,64)
  A={q['city_id']:q for q in a['city_requests']};B={q['city_id']:q for q in b['city_requests']}
  self.assertTrue(A.keys()&B.keys())
  self.assertEqual({k:A[k] for k in A.keys()&B.keys()},{k:B[k] for k in A.keys()&B.keys()})
  self.assertEqual(planning_window(S,-3,4,64),a)
 def test_column_halo(self):
  self.assertEqual(owner_for_column(S,0,0),'starting-city')
  self.assertEqual(owner_for_column(S,145,0),'starting-city')
  self.assertIsNone(owner_for_column(S,145,0,0))
  self.assertEqual(owner_for_column(S,-120,-120),'starting-city')
  with self.assertRaises(ValueError):owner_for_column(S,0,0,halo_limit(S)+1)
 def test_lead_ahead_and_local_read(self):
  from worldgen import canonical,sha
  payload=canonical({'operations':[[0,72,0,0,72,0,'minecraft:stone_bricks']]})
  calls=[]
  def planner(settings,city,context,registry,sampler):
   calls.append(city.city_id)
   return {'chunks':{'0,0':payload} if city.starting else {},'manifest':{'chunk_digests':{'0,0':sha(payload)}}}
  with patch('shared_world_planner.plan_logical',side_effect=planner):
   win,plans=lead_ahead(S,0,0,1,lambda c:{'city':c.city_id},{},None)
  self.assertEqual(calls,[q['city_id'] for q in win['city_requests']])
  self.assertEqual(local_slice(plans,0,0)['sha256'],sha(payload))
  self.assertEqual(local_slice(plans,1,0)['status'],'native-exterior')
  bad=dict(plans);bad['duplicate']=plans['starting-city']
  with self.assertRaises(ValueError):local_slice(bad,0,0)
 def test_shared_edge(self):
  self.assertEqual(shared_edge_owner((-1,0),(0,0)),shared_edge_owner((0,0),(-1,0)))
  self.assertEqual(shared_edge_owner((-1,0),(0,0))['owner'],(-1,0))
  with self.assertRaises(ValueError):shared_edge_owner((0,0),(1,1))
if __name__=='__main__':unittest.main()
