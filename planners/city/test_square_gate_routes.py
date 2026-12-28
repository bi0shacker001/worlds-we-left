import unittest
from square_perimeter import Infeasible, NativeColumn, geometry, reserve
from square_gate_routes import route_one,strip_cells,plan_gate_routes


def route(grade,start=(0,0,0),plaza=None,existing=None):
    plaza=plaza if plaza is not None else frozenset((x,8) for x in range(4))
    return route_one("North",start,set(grade),grade,plaza,existing or {},10000)


class GateRouteTest(unittest.TestCase):
    def test_straight_four_wide_level(self):
        grade={(x,z):64 for x in range(4) for z in range(9)}
        p=route(grade)
        self.assertEqual(len(p.strips),9)
        self.assertEqual(p.cells,frozenset(grade))
        self.assertEqual(p.stairs,())
        self.assertEqual(route(dict(reversed(list(grade.items())))),p)

    def test_narrow_gap_unadmitted(self):
        grade={(x,z):64 for x in range(4) for z in range(9)}
        del grade[1,4]
        with self.assertRaisesRegex(Infeasible,"no four-wide"):
            route(grade)

    def test_bounded_grade_steps_and_stair_orientation(self):
        grade={(x,z):64+int(z>=4) for x in range(4) for z in range(9)}
        p=route(grade)
        self.assertEqual(dict(p.stairs),{(x,3):(0,1) for x in range(4)})
        with self.assertRaisesRegex(Infeasible,"no four-wide"):
            route({(x,z):64+2*int(z>=4) for x in range(4) for z in range(9)})
        with self.assertRaisesRegex(Infeasible,"no four-wide"):
            route(grade,existing={(0,3):(0,-1)})

    def test_level_turn_pad_and_missing_corner(self):
        grade={(x,z):64 for x in range(4) for z in range(6)}
        grade.update({(x,z):64 for x in range(4,10) for z in range(2,6)})
        plaza=frozenset((9,z) for z in range(2,6))
        p=route(grade,plaza=plaza)
        self.assertEqual(p.strips[-1],(1,9,2))
        self.assertTrue(frozenset((x,z) for x in range(4) for z in range(2,6))<=p.cells)
        del grade[3,4]
        with self.assertRaisesRegex(Infeasible,"no four-wide"):
            route(grade,plaza=plaza)

    def test_opposite_valley_stairs_refused(self):
        grade={(x,z):65-int(z==4) for x in range(4) for z in range(9)}
        with self.assertRaisesRegex(Infeasible,"no four-wide"):
            route(grade)

    def test_all_five_actual_square_landings(self):
        _,_,_,_,gates,structure,guard=geometry()
        roads=frozenset().union(*(g.approach for g in gates))
        plan=reserve({q:NativeColumn(64,16) for q in structure|guard|roads})
        plaza=frozenset((x,z) for x in range(-24,25) for z in range(-22,23))
        # Flat synthetic authorized grade field within the actual envelope.
        grade={(x,z):64 for x in range(-240,240) for z in range(-240,240)}
        grade.update({q:64 for q in roads})
        paths=plan_gate_routes(plan,grade,plaza)
        self.assertEqual({p.name for p in paths},{g.name for g in gates})
        for p,g in zip(paths,gates):
            self.assertEqual(strip_cells(p.strips[0]),g.inside_landing)
            self.assertTrue(strip_cells(p.strips[-1])<=plaza)
            self.assertFalse(p.cells & (plan.reserved-g.approach))
        with self.assertRaisesRegex(Infeasible,"gate landing"):
            plan_gate_routes(plan,grade,plaza,occupied=gates[0].inside_landing)



if __name__=="__main__":
    unittest.main()
