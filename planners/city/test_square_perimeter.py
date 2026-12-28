import unittest
from dataclasses import replace
from square_perimeter import NativeColumn, Infeasible, geometry, reserve, verify_road_connections


class SquarePerimeterTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.line,cls.wall,cls.walk,cls.towers,cls.gates,cls.structure,cls.guard = geometry()
        cls.native = {q:NativeColumn(64,4) for q in cls.structure|cls.guard|
                      frozenset().union(*(g.approach for g in cls.gates))}

    def test_exact_envelope_counts_and_walk(self):
        p=reserve(self.native)
        self.assertEqual(p.envelope,(-256,255,-256,255))
        for dimension in (0,1):
            a=[q[dimension] for q in self.structure]
            self.assertEqual((min(a),max(a)),(-256,255))
            self.assertEqual(max(a)-min(a)+1,512)
        self.assertEqual(len(p.towers),32)
        self.assertEqual(len(p.gates),5)
        self.assertEqual(len({t.center for t in p.towers}),32)
        self.assertEqual({g.name for g in p.gates},{"North","East","South","West","Harbor"})
        self.assertEqual(len(p.centerline),2012)
        self.assertEqual(len(set(p.centerline)),2012)
        for a,b in zip(p.centerline,p.centerline[1:]+p.centerline[:1]):
            self.assertEqual(abs(a[0]-b[0])+abs(a[1]-b[1]),1)
        self.assertTrue(set(p.centerline)<=p.walk<=p.wall)
        reachable={p.centerline[0]}
        queue=[p.centerline[0]]
        for x,z in queue:
            for q in ((x+1,z),(x-1,z),(x,z+1),(x,z-1)):
                if q in p.walk and q not in reachable:
                    reachable.add(q);queue.append(q)
        self.assertEqual(reachable,p.walk)
        self.assertFalse(p.exterior_guard & self.structure)
        # Lateral outward tower face inside the square, not just outer envelope.
        t=next(t for t in p.towers if t.center[1]==-252 and t.center[0]>-200)
        x,z=t.center
        self.assertIn((x+5,z-3),p.exterior_guard)
        self.assertEqual(p.deck_y,68)
        self.assertFalse((0,0) in p.reserved)

    def test_distinct_structural_gatehouses(self):
        aggregate=set()
        for t in self.towers:
            self.assertEqual(len(t.footprint),81)
            self.assertFalse(aggregate & t.footprint)
            aggregate.update(t.footprint)
        for g in self.gates:
            self.assertEqual(len(g.footprint),81)
            self.assertEqual(len(g.tunnel),36)
            self.assertTrue(g.tunnel < g.footprint)
            self.assertFalse(aggregate & (g.footprint|g.approach))
            self.assertEqual(len(g.inside_landing),4)
            self.assertEqual(len(g.outside_landing),4)
            aggregate.update(g.footprint|g.approach)

    def test_terrain_aware_level_deck_and_native_unchanged(self):
        native=dict(self.native)
        q=next(iter(self.guard-frozenset().union(*(g.approach for g in self.gates))))
        native[q]=NativeColumn(76,2)
        before=dict(native)
        self.assertEqual(reserve(native).deck_y,80)
        self.assertEqual(native,before)
        self.assertEqual(reserve(dict(reversed(list(native.items())))),reserve(native))

    def test_outside_cliff_rejected_not_flattened(self):
        native=dict(self.native)
        q=next(iter(self.guard))
        native[q]=NativeColumn(85,2)
        before=dict(native)
        with self.assertRaisesRegex(Infeasible,"no level deck"):
            reserve(native)
        self.assertEqual(native,before)

    def test_missing_protected_wet_and_unsupported_rejected(self):
        q=next(iter(self.structure))
        for bad in [None,NativeColumn(64,0),NativeColumn(64,4,wet=True),
                    NativeColumn(64,4,protected=True)]:
            native=dict(self.native)
            if bad is None: del native[q]
            else: native[q]=bad
            with self.assertRaises(Infeasible):
                reserve(native)

    def test_gate_existing_grade_and_occupied_structure_rejected(self):
        q=next(iter(self.gates[0].inside_landing))
        native=dict(self.native)
        native[q]=NativeColumn(65,4)
        with self.assertRaisesRegex(Infeasible,"gate approach"):
            reserve(native)
        for q in (next(iter(self.structure)),next(iter(self.guard)),
                  next(iter(self.gates[1].inside_landing))):
            with self.assertRaisesRegex(Infeasible,"authored overlap"):
                reserve(self.native,frozenset({q}))

    def test_connected_origin_and_all_gate_landings(self):
        p=reserve(self.native)
        # Synthetic connected road network: full interior is not a real plan.
        road=set()
        for g in p.gates:
            for x,z in g.inside_landing:
                road.update((i,z) for i in range(min(0,x),max(0,x)+1))
                road.update((0,i) for i in range(min(0,z),max(0,z)+1))
        verify_road_connections(p,frozenset(road),frozenset({(0,0)}))
        road-=p.gates[0].inside_landing
        with self.assertRaisesRegex(Infeasible,"disconnected gate"):
            verify_road_connections(p,frozenset(road),frozenset({(0,0)}))
        road.add(next(iter(p.exterior_guard-frozenset().union(*(g.approach for g in p.gates)))))
        with self.assertRaisesRegex(Infeasible,"road overlaps"):
            verify_road_connections(p,frozenset(road),frozenset({(0,0)}))


if __name__ == "__main__":
    unittest.main()
