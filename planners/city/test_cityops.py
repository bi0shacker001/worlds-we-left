import unittest,tempfile,pathlib,json
from cityops import split,parse,fixture,verify_native
class NativeOpsTests(unittest.TestCase):
 def test_signed_chunk_split(self):
  op=parse('fill -17 72 -1 1 73 1 minecraft:stone_brick_stairs[facing=east,half=bottom,shape=straight,waterlogged=false]')
  actual=list(split(op));self.assertEqual(len(actual),6)
  volume=sum((a[3]-a[0]+1)*(a[4]-a[1]+1)*(a[5]-a[2]+1) for _,a in actual)
  self.assertEqual(volume,19*2*3)
  self.assertIn((-2,-1),[k for k,_ in actual])
  self.assertTrue(all(0<=a[0]<=a[3]<16 and 0<=a[2]<=a[5]<16 for _,a in actual))
 def test_fixture_and_tamper(self):
  with tempfile.TemporaryDirectory() as d:
   p=pathlib.Path(d)/'native';m,r=fixture(p)
   self.assertEqual(r['chunks'],4);self.assertEqual(r['mismatches'],[])
   self.assertTrue(verify_native(p)['verified'])
   o=json.loads((p/'city-operations.json').read_text())
   self.assertEqual(o['bounds'],[0,31,0,31])
   ops=[q for v in o['chunks'].values() for q in v['operations']]
   self.assertTrue(any('stone_brick_stairs[' in a[-1] for a in ops))
   self.assertTrue(any('spruce_door[' in a[-1] and 'half=upper' in a[-1] for a in ops))
   self.assertTrue(any('spruce_door[' in a[-1] and 'half=lower' in a[-1] for a in ops))
   with open(p/'city-operations.json','a') as f:f.write(' ')
   with self.assertRaisesRegex(ValueError,'operations digest mismatch'):verify_native(p)
if __name__=='__main__':unittest.main(verbosity=2)
