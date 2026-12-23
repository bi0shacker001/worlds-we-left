import json, unittest, pathlib, hashlib
from citygen import generate, cells, rect, rows
ROOT=pathlib.Path(__file__).parent
class CompilerTests(unittest.TestCase):
 @classmethod
 def setUpClass(cls):
  cls.d=json.loads((ROOT/'approved-layout.json').read_text())
  cls.report,cls.commands,cls.layers=generate(cls.d,1,72)
 def test_fixture(self):
  self.assertEqual(self.report['plot_count'],92)
  self.assertEqual(self.report['building_count'],82)
  self.assertEqual(len(self.report['doors']),164)
  self.assertEqual(self.report['market_stalls'],6)
  self.assertGreater(self.report['tree_count'],300)
  self.assertEqual(self.report['road_lawn_delta_blocks'],0)
 def test_determinism(self):
  a,b,c=generate(self.d,1,72)
  self.assertEqual(a,self.report);self.assertEqual(b,self.commands);self.assertEqual(c,self.layers)
  d,e,f=generate(self.d,2,72)
  self.assertNotEqual(e,self.commands)
  self.assertEqual(f,self.layers)
 def test_geometry(self):
  r=set().union(*(self.layers[k] for k in ('major','major_edge','minor','minor_edge')))
  self.assertEqual(len(r),self.report['road_cells'])
  self.assertFalse(r&self.layers['buildings'])
  for x,y,z,side in self.report['doors']:
   self.assertEqual(y,73)
   self.assertIn((x,z),self.layers['buildings'])
  for x,y,z,sp,h in self.report['trees']:
   self.assertEqual(y,73);self.assertNotIn((x,z),r|self.layers['buildings'])
 def test_no_dangerous_commands_and_fill_limit(self):
  for cmd in self.commands:
   parts=cmd.split()
   self.assertIn(parts[0],('fill','setblock'))
   self.assertTrue(parts[-1].startswith('minecraft:'))
   if parts[0]=='fill':
    x,y,z,X,Y,Z=map(int,parts[1:7])
    self.assertLessEqual((X-x+1)*(Y-y+1)*(Z-z+1),32768)
 def test_crops(self):
  farms=self.report['farms'];self.assertEqual(len(farms),10)
  self.assertEqual(len([f for f in farms if f['kind']=='crop']),3)
  self.assertTrue(all(f['crop_beds']>0 for f in farms if f['kind']=='crop'))
  self.assertTrue(all(f['gate_count']==2 for f in farms))
 def test_rejects_road_through_building(self):
  d=dict(self.d);d['minor_core']=d['minor_core']+[self.d['plots'][0]['gate_or_door'][0]]
  with self.assertRaises(AssertionError): generate(d)
if __name__=='__main__':unittest.main(verbosity=2)
