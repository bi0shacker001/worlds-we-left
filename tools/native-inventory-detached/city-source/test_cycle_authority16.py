import unittest
from cycle_authority16 import *
class Authority(unittest.TestCase):
 def test_partial_never_protected(self):
  full,partial=legacy_projection([[-16,60,-16,-1,70,-1]])
  self.assertEqual(full,[]);self.assertEqual(partial,[(-1,-1)])
 def test_union_exact_full_height(self):
  full,partial=legacy_projection([[-16,-64,-32,-1,100,-17],[-16,101,-32,-1,319,-17]])
  self.assertEqual(full,[(-1,-2)]);self.assertEqual(partial,[])
 def test_negative_split_horizontal(self):
  full,partial=legacy_projection([[-16,-64,-32,-9,319,-17],[-8,-64,-32,-1,319,-17]])
  self.assertEqual(full,[(-1,-2)]);self.assertEqual(partial,[])
 def test_caps_and_overlap(self):
  with self.assertRaises(ValueError):legacy_projection([[0,-64,0,47,319,15]])
  with self.assertRaises(ValueError):legacy_projection([[0,-64,0,15,319,15],[0,60,0,15,70,15]])
 def runtime(self):
  a={'schema_version':1,'authority_status':'active-runtime','provider':'wwl-cycle-chunks-v1','dimension':'minecraft:overworld','world_uid':'00000000-0000-0000-0000-000000000001','world_seed':-42,'rules_sha256':'0'*64,'region_revision':1,'dimension_build_y':[-64,319],'protected_chunks':[[-1,-2],[0,0]]}
  a['cycle_region_revision_sha256']=revision(a);return a
 def test_exact_runtime_revision(self):
  a=self.runtime();self.assertEqual(validate(a),{(-1,-2),(0,0)})
  a['protected_chunks'].append([1,1])
  with self.assertRaises(ValueError):validate(a)
 def test_no_config_only(self):
  a=self.runtime();a['authority_status']='configuration-only'
  with self.assertRaises(ValueError):validate(a)
 def test_bind_negative_and_boundary(self):
  a=self.runtime();g=[{'id':'test','exterior_landing':[[-16,-32],[-15,-32]]}]
  self.assertEqual(bind(a,g,[[-1,-17]],-42)['protected_chunks'],[(-1,-2),(0,0)])
  with self.assertRaises(ValueError):bind(a,g,[[0,-17]],-42)
  with self.assertRaises(ValueError):bind(a,g,[[-1,-17]],42)
if __name__=='__main__':unittest.main()
