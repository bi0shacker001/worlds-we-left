import unittest,random
from global_apron import edt
class EDT(unittest.TestCase):
 def test_exact_distance(self):
  rng=random.Random(42)
  for _ in range(20):
   w,h=13,9;anchors=set(rng.sample(range(w*h),4))
   d,n=edt(w,h,anchors)
   for i in range(w*h):
    expected=min((i%w-a%w)**2+(i//w-a//w)**2 for a in anchors)
    self.assertEqual(d[i],expected);self.assertIn(n[i],anchors)
if __name__=='__main__':unittest.main()
