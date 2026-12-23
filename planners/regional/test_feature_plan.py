import unittest
from feature_plan import *
from feature_plan import _unit
class WholeFeatureTests(unittest.TestCase):
 def setUp(self):
  self.g={(x,z):60 for x in range(12,20) for z in range(3,8)}
  self.f=Footprint('treeA','minecraft:tree','a'*64,(Cell(15,61,5,'minecraft:oak_log[axis=y]'),Cell(15,62,5,'minecraft:oak_log[axis=y]'),Cell(16,62,5,'minecraft:oak_leaves[distance=1,persistent=false,waterlogged=false]')),((15,60,5),),True)
 def field(self,**kw):
  a=dict(seed=42,donor_ground=self.g,final_ground={k:62 for k in self.g},reserved_columns=set(),occupied=set(),wet_columns=set(),fresh_columns=set(self.g),allowed_floating_ids=set());a.update(kw);return Field(**a)
 def test_cross_chunk_whole(self):
  r=plan([self.f],self.field())[0];self.assertEqual(r.status,'place-whole');self.assertEqual(r.vertical_shift,2);self.assertEqual(len(r.final_cells),3);self.assertEqual(len(r.source_omit),3)
  ch=chunk_slices([r]);self.assertEqual(set(ch),{'0,0','1,0'});self.assertEqual(sum(len(v['place_features']) for v in ch.values()),3)
 def test_conflict_reject_all(self):
  for field in [self.field(reserved_columns={(16,5)}),self.field(occupied={(16,64,5)}),self.field(wet_columns={(15,5)})]:
   r=plan([self.f],field)[0];self.assertEqual(r.status,'reject-whole');self.assertEqual(len(r.source_omit),3);self.assertEqual(r.final_cells,())
 def test_unknown_no_authority(self):
  r=plan([self.f],self.field(fresh_columns={(15,5)}))[0];self.assertEqual(r.status,'defer-unknown');self.assertEqual(r.source_omit,());self.assertEqual(r.final_cells,())
 def test_untouched_and_floating(self):
  r=plan([self.f],self.field(final_ground={}))[0];self.assertEqual(r.status,'preserve-native');self.assertFalse(r.source_omit)
  r=plan([self.f],self.field(allowed_floating_ids={'minecraft:tree'}))[0];self.assertEqual(r.status,'defer-protected');self.assertFalse(r.source_omit)
 def test_nonuniform_support_rejects(self):
  f=Footprint('treeB','minecraft:tree','a'*64,self.f.cells,((15,60,5),(16,60,5)),True)
  g={k:62 for k in self.g};g[16,5]=63
  r=plan([f],self.field(final_ground=g))[0];self.assertEqual(r.status,'reject-whole')
 def test_preserved_native_occupancy_is_reserved_before_candidates(self):
  native=Footprint('native','minecraft:tree','b'*64,(Cell(16,64,5,'minecraft:oak_leaves[distance=1,persistent=false,waterlogged=false]'),),((17,60,5),),True)
  final={k:62 for k in self.g};final[16,5]=60;final[17,5]=60
  # Original translated canopy would hit preserved native leaf. Native anchor unchanged.
  r=plan([self.f,native],self.field(final_ground=final));self.assertEqual({x.id:x.status for x in r},{'native':'preserve-native','treeA':'reject-whole'})
 def test_field_cannot_be_mutated_after_resolution(self):
  f=self.field()
  with self.assertRaises(TypeError):f.final_ground[15,5]=70
 def test_organic_weight_exact_native_boundary(self):
  self.assertEqual(organic_weight(42,-10,20,0,48),0);self.assertEqual(organic_weight(42,-10,20,48,48),1)
  self.assertNotEqual(organic_weight(42,-10,20,24,48),organic_weight(42,-10,21,24,48))
  self.assertLess(organic_weight(42,-10,20,4,48),organic_weight(42,-10,20,43,48))
  self.assertEqual(organic_weight(42,-10,20,24,48),organic_weight(42,-10,20,24,48))
 def test_outer_straddle_preserved_or_deferred_not_clipped(self):
  d={(15,5):47}
  preserved=plan([self.f],self.field(final_ground={},apron_distance=d))[0];self.assertEqual(preserved.status,'preserve-native')
  changed=plan([self.f],self.field(apron_distance=d))[0];self.assertEqual(changed.status,'defer-boundary');self.assertFalse(changed.source_omit)
 def test_smaller_complete_template_near_wall(self):
  roots=((15,60,5),);cells=tuple(Cell(15,y,5,'minecraft:oak_log[axis=y]') for y in range(61,70))
  id=next('big'+str(i) for i in range(100) if _unit(42,'apron-density-v1','big'+str(i),roots[0])<0.24)
  big=Footprint(id,'minecraft:tree','a'*64,cells,roots,True)
  template=Footprint('small','minecraft:tree','b'*64,self.f.cells,roots,True)
  d={k:2 for k in self.g};r=plan([big],self.field(apron_distance=d,template_pool=(template,)))[0]
  self.assertEqual(r.status,'place-whole');self.assertEqual(r.replacement_template,'small');self.assertEqual(len(r.source_omit),9);self.assertEqual(len(r.final_cells),3)
 def test_deep_cave_plant_preserved_under_surface_apron(self):
  cave=Footprint('cave','minecraft:small_plant','a'*64,(Cell(15,12,5,'minecraft:short_grass'),),(),False)
  r=plan([cave],self.field(apron_distance={(15,5):2},reserved_columns={(15,5)}))[0]
  self.assertEqual(r.status,'preserve-native');self.assertFalse(r.source_omit)
 def test_new_leaf_distance_qualified_and_typed_unknown_deferred(self):
  f=Footprint('leaf7','minecraft:tree','a'*64,(Cell(15,61,5,'minecraft:oak_log[axis=y]'),Cell(16,61,5,'minecraft:oak_leaves[distance=7,persistent=false,waterlogged=false]')),((15,60,5),),True)
  r=plan([f],self.field())[0];self.assertEqual(r.status,'place-whole');self.assertIn('distance=1',r.final_cells[1].state);self.assertIn('distance=7',r.source_omit[1].state)
  typed=Footprint('tree-bee','minecraft:tree','a'*64,f.cells,f.supports,True,False,True,True)
  r=plan([typed],self.field())[0];self.assertEqual(r.status,'defer-unknown');self.assertFalse(r.source_omit)
 def test_unsupported_new_leaf_rejects_whole(self):
  f=Footprint('unsupported','minecraft:tree','a'*64,(Cell(15,61,5,'minecraft:oak_log[axis=y]'),Cell(18,65,5,'minecraft:oak_leaves[distance=7,persistent=false,waterlogged=false]')),((15,60,5),),True)
  r=plan([f],self.field())[0];self.assertEqual(r.status,'reject-whole');self.assertEqual(len(r.source_omit),2);self.assertFalse(r.final_cells)
 def test_known_fresh_unsupported_native_never_instantiated_only_opt_in(self):
  f=Footprint('orphan','wwl:inferred_native_tree_unknown_cluster','a'*64,(Cell(15,65,5,'minecraft:oak_leaves[distance=7,persistent=false,waterlogged=false]'),),(),False,False,True,False)
  self.assertEqual(plan([f],self.field())[0].status,'defer-unknown')
  r=plan([f],self.field(fresh_native_nonplacement=True))[0];self.assertEqual(r.status,'reject-whole');self.assertEqual(r.source_omit,f.cells)
  r=plan([f],self.field(fresh_native_nonplacement=True,fresh_columns=set()))[0];self.assertEqual(r.status,'defer-unknown');self.assertFalse(r.source_omit)
  unknown=Footprint('unknown','other:mod_structure','a'*64,f.cells,(),False,False,True,False)
  self.assertEqual(plan([unknown],self.field(fresh_native_nonplacement=True))[0].status,'defer-unknown')
 def test_preservation_pin_overrides_taper_but_not_terrain_conflict(self):
  r=plan([self.f],self.field(final_ground={},apron_distance={(15,5):1},preserve_feature_ids={self.f.id}))[0]
  self.assertEqual(r.status,'preserve-native');self.assertFalse(r.source_omit)
  r=plan([self.f],self.field(apron_distance={(15,5):1},preserve_feature_ids={self.f.id}))[0]
  self.assertEqual(r.status,'defer-boundary');self.assertFalse(r.source_omit)
 def test_collision_deterministic(self):
  f=Footprint('treeB','minecraft:tree','b'*64,self.f.cells,self.f.supports,True)
  a=plan([self.f,f],self.field());b=plan([f,self.f],self.field());self.assertEqual(a,b);self.assertEqual(sum(r.status=='place-whole' for r in a),1)
if __name__=='__main__':unittest.main()
