import unittest
from reservation_stage import make_trail_operations,confirm
from cycle_authority16 import revision
def authority():
    a={'schema_version':1,'authority_status':'active-runtime','provider':'wwl-cycle-chunks-v1','dimension':'minecraft:overworld',
       'world_uid':'test-only','world_seed':1,'rules_sha256':'0'*64,'region_revision':0,'dimension_build_y':[-64,319],'protected_chunks':[[-1,0]]}
    a['cycle_region_revision_sha256']=revision(a)
    return a
class Contract(unittest.TestCase):
    def test_exact_grade_and_current_mask(self):
        a=authority()
        p={'world_seed':1,'cycle_region_revision_sha256':revision(a),'fixed_grade_columns':[[-1,0,70]],
           'wall_operations':{'-1,0':{}},'gate_approach_operations':{},'trail_operations':{},
           'trail_routes':[{'exact_boundary_next_row':[[0,0],[0,1],[0,2],[0,3]]}]}
        self.assertIn('terrain-confirmed',confirm(p,{'columns':[[-1,0,70]]},a)['stage'])
        with self.assertRaises(ValueError):confirm(p,{'columns':[[-1,0,71]]},a)
        a['region_revision']=1;a['cycle_region_revision_sha256']=revision(a)
        with self.assertRaises(ValueError):confirm(p,{'columns':[[-1,0,70]]},a)
    def test_path_state_and_stair(self):
        t={'grade_columns':[[x,z,70+(x==4)] for x in range(7) for z in range(4)],
           'routes':[{'stairs':[{'position':[3,71,z],'facing':'east'} for z in range(4)]}]}
        m=make_trail_operations(t,{}, {})
        self.assertEqual('minecraft:dirt_path',m[2,70,1])
        self.assertEqual('minecraft:gravel',m[2,70,0])
        self.assertIn('facing=east',m[3,71,1])
        with self.assertRaises(ValueError):make_trail_operations(t,{}, {(3,71,1):'wall'})

from planned_terrain_perimeter import solve
class SolverContract(unittest.TestCase):
    def test_reservations_fixed_but_no_second_apron(self):
        S={'bounds':[-10,10,-10,10],'width':21,'H':[70]*441,'depth':[0]*441,'digest':'f'*64}
        proof={'road_columns':[[0,0,70]],'grade_support_columns':[],'plots':[],'plaza':{'bounds':[0,0,0,0],'connector_columns':[]},'bridge':{'deck_columns':[],'deck_y':63},'stair_reservations':[]}
        base,_=solve(S,proof,width=2,max_delta=4)
        final,a=solve(S,proof,width=2,max_delta=4,additional_fixed={(8,8):71})
        g={(x,z):y for x,z,y in final['columns']}
        self.assertEqual(g[8,8],71)
        self.assertEqual(g[9,8],70)
        self.assertEqual(len(final['columns']),len(base['columns'])+5)
        self.assertEqual(a['perimeter_native_ring_columns'],4)


from runtime_perimeter_plan import merge
class MergeContract(unittest.TestCase):
    def test_wet_pier_separate_and_dry_support_owned(self):
        a=authority();b={'world_seed':1,'chunks':{'-1,0':{'grade_columns':[],'operations':[]}}}
        p={'world_seed':1,'cycle_region_revision_sha256':revision(a),'fixed_grade_columns':[[-1,0,70]],
           'wall_operations':{'-1,0':{'operations':[[15,71,0,15,71,0,'minecraft:stone_bricks']]}},
           'wall_wet_operations':{'-1,0':{'operations':[[14,61,1,14,70,1,'minecraft:stone_bricks']]}},
           'wall_wet_columns':[[-2,1,60,63,True]],'gate_approach_operations':{},'trail_operations':{},
           'trail_routes':[],'gate_records':[],'audit':{}}
        m=merge(b,p,{'columns':[[-1,0,70]]},a)
        c=m['chunks']['-1,0']
        self.assertEqual(c['grade_columns'],[[15,0,15,0,70]])
        self.assertEqual(c['perimeter_wet_columns'],[[14,1,60,63,True]])
        self.assertEqual(len(c['perimeter_wet_operations']),1)
        self.assertEqual(len(c['perimeter_operations']),1)


from runtime_site41 import owned_box_checker
class OwnershipSite(unittest.TestCase):
    def test_no_guessing_partial_or_negative_mask(self):
        check=owned_box_checker({'bounds':[-32,31,-16,31]}, {(-1,0),(0,0)})
        self.assertTrue(check([-16,15,0,15]))
        self.assertFalse(check([-17,15,0,15]))
        self.assertFalse(check([-16,15,0,16]))
if __name__=='__main__':unittest.main()
