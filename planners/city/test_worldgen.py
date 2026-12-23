import json,tempfile,unittest
from pathlib import Path
from worldgen import defaults,freeze,verify
from plan_city import make_plan,validate
from citygen import generate
from audit_surface import audit
class ManifestTests(unittest.TestCase):
 def test_freeze_and_refuse_replacement(self):
  with tempfile.TemporaryDirectory() as t:
   p=Path(t)/'world';s=defaults(42);s['city'].update(radius=176,density=.5,farm_fraction=.21,civic_fraction=.3,major_width=6,grade=80)
   m=freeze(p,s)
   self.assertEqual(m['city_bounds'],[-180,180,-180,180])
   self.assertEqual(m['city_grade_y'],80)
   self.assertTrue(verify(p)['verified'])
   s['world_seed']=44
   with self.assertRaises(FileExistsError):freeze(p,s)
   self.assertEqual(verify(p)['world_seed'],42)
   b=json.loads((p/'city-layout.json').read_text());b['status']='tampered';(p/'city-layout.json').write_text(json.dumps(b))
   with self.assertRaisesRegex(ValueError,'layout digest mismatch'):verify(p)
 def test_invalid_lifecycle_and_seed(self):
  with tempfile.TemporaryDirectory() as t:
   p=Path(t)/'world';s=defaults(42);s['lifecycle']['enabled']=True
   with self.assertRaisesRegex(ValueError,'not activated'):freeze(p,s)
   s=defaults(2**63)
   with self.assertRaisesRegex(ValueError,'64-bit'):freeze(p,s)
   self.assertFalse(p.exists())
 def test_winding_seed_and_replay(self):
  p=make_plan(101,organic=True);q=make_plan(202,organic=True)
  self.assertNotEqual(p['minor_core'],q['minor_core'])
  for d,seed in ((p,101),(q,202)):
   self.assertTrue(validate(d)['connected'])
   r,c,_=generate(d,seed,72);result=audit(d,r,c)
   self.assertFalse(result['road_failures'] or result['entry_failures'])
  with tempfile.TemporaryDirectory() as t:
   p=Path(t)/'replay';m=freeze(p,defaults(42,'approved-replay'))
   self.assertEqual(m['city_bounds'],[-368,143,-272,479])
   self.assertEqual(m['rules']['city']['plot_count'],92)
   self.assertEqual(m['anchor_reservations']['store_catacomb_link']['start'],[-22,61,99])
   self.assertTrue(verify(p)['verified'])
if __name__=='__main__':unittest.main(verbosity=2)
