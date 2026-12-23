import unittest
from plan_city import make_plan,validate
from citygen import generate
from audit_surface import audit

class NewPlanTests(unittest.TestCase):
 def test_two_distinct_valid_seeds(self):
  one=make_plan(101);two=make_plan(202)
  self.assertEqual(one,make_plan(101))
  self.assertNotEqual(one['minor_core'],two['minor_core'])
  self.assertNotEqual([p['bounds'] for p in one['plots']],[p['bounds'] for p in two['plots']])
  for p,seed in [(one,101),(two,202)]:
   v=validate(p)
   self.assertTrue(v['connected'] and v['nonoverlap'])
   self.assertTrue(all(len(g['opening'])==4 for g in p['gates']))
   self.assertEqual(len(p['town_square']['amenities']),10)
   report,commands,_=generate(p,seed,72)
   self.assertEqual(report['ground_block_y'],72)
   self.assertEqual(report['road_lawn_delta_blocks'],0)
   self.assertEqual(report['market_stalls'],6)
   self.assertEqual(len(report['rampart_access']),4)
   result=audit(p,report,commands)
   self.assertFalse(result['entry_failures'])
   self.assertFalse(result['road_failures'])
 def test_parameter_range(self):
  for radius in (112,192,256):
   p=make_plan(42,radius)
   self.assertTrue(validate(p)['connected'])
   self.assertEqual(p['bounds'],[-radius-4,radius+4,-radius-4,radius+4])
  with self.assertRaises(ValueError):make_plan(42,100)
if __name__=='__main__':unittest.main(verbosity=2)
