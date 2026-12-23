#!/usr/bin/env python3
"""Repeat determinism, changed-seed, bounds, connectivity, room-safe fixtures."""
import hashlib, json, unittest
from planner import make,LEVELS,BOUNDS,resolved_config,consume_world_manifest
def digest(blocks):
    return hashlib.sha256(repr(sorted(blocks.items())).encode()).hexdigest()
class FixtureTests(unittest.TestCase):
    def test_replay(self):
        a,p,_=make(20261222); b,q,_=make(20261222)
        self.assertEqual(a,b); self.assertEqual(digest(p),digest(q))
    def test_seed_variation(self):
        a,p,_=make(20261222); b,q,_=make(20261223)
        self.assertNotEqual(a["rooms"],b["rooms"]); self.assertNotEqual(digest(p),digest(q))
    def test_levels_and_reservations(self):
        for seed in (1,2026,20261222,20261223,42):
            a,p,_=make(seed)
            self.assertEqual(a["connected_rooms"],48)
            self.assertEqual(a["cycle_surplus"],16)
            self.assertEqual(a["layer_y"],LEVELS)
            self.assertTrue(all(BOUNDS[0]<=x<=BOUNDS[1] and -64<y<40 and BOUNDS[2]<=z<=BOUNDS[3] for x,y,z in p))
            for x,y,z in p:
                if p[x,y,z]=="lava[level=0]":
                    self.assertEqual(p[x,y-1,z],"obsidian")
                    self.assertEqual(p[x,y+1,z],"glass")
                    for u,v in ((0,1),(0,-1),(1,0),(-1,0)):self.assertEqual(p[x+u,y,z+v],"glass")
    def test_custom_rules(self):
        cfg={"floor_y":[27,6,-10],"room_rows":3,"seed":55}
        a,p,_=make(55,cfg)
        self.assertEqual(len(a["rooms"]),27)
        self.assertEqual(a["physical_connected_room_centers"],27)
        self.assertEqual(a["layer_y"],(27,6,-10))
        self.assertEqual(a["resolved_config"]["seed"],55)
        with self.assertRaises(ValueError):resolved_config({"floor_y":[27,-62]})
        with self.assertRaises(ValueError):resolved_config({"city_bounds":[0,20,0,20]})
    def test_world_manifest_contract(self):
        m={"schema_version":1,"generator_version":"1-test","world_seed":33,"city_bounds":[-368,143,-272,479],"city_grade_y":72,"city_layout_sha256":"test","rules":{"base_generator":"vanilla-seeded","catacombs":{"floor_y":[27,6],"room_rows":3}},"anchor_reservations":{"forge":[-48,27,208]}}
        c=consume_world_manifest(m)
        self.assertEqual(c["seed"],33)
        self.assertEqual(c["room_rows"],3)
        self.assertEqual(c["floor_y"],[27,6])
        m["anchor_reservations"]={}
        with self.assertRaises(ValueError):consume_world_manifest(m)
    def test_all_ramps_walkable(self):
        report,blocks,_=make(20261222)
        for n,(hi,lo) in enumerate(zip(LEVELS,LEVELS[1:])):
            start=-40 if n%2==0 else 16; step=1 if n%2==0 else -1;cx=123 if n%2==0 else 133
            for i in range(57):
                z=start+step*i; y=hi-min(hi-lo,max(0,(i-1)//2))
                for x in range(cx-1,cx+2):
                    self.assertIn(blocks[x,y-1,z].split("[")[0],("polished_andesite","glowstone","stone_brick_stairs"))
                    self.assertEqual(blocks[x,y,z],"air")
                    self.assertEqual(blocks[x,y+1,z],"air")
                    if i in range(2,55,2): self.assertIn("stone_brick_stairs",blocks[x,y-1,z])
if __name__=="__main__":unittest.main(verbosity=2)
