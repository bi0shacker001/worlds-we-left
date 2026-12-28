import unittest
from dataclasses import replace
from square_perimeter import Infeasible
from square_native_adapter import NativeIdentity
from square_wet_exterior import FullChunk,MIN_Y,idx,owner,chunk_digest,column_proof
from square_wet_platform import (footprint_for,required_chunks,plan_platform,
    prepare_platform,verify_platform)

I=NativeIdentity(123,"a"*64,"b"*64,"c"*64)
WITNESS=(-256,-256)


def fixture(wet_width=4,all_wet=False,mark_deck=False,high_guard=False,witness=WITNESS):
    _,area,guard,_,_=footprint_for(witness)
    chunks={}
    wet_columns={q for q in area if all_wet or q[0]<-256+wet_width}|set(guard)
    for cx,cz in required_chunks(witness):
        blocks=["minecraft:stone"]*((61-MIN_Y)*256)+["minecraft:air"]*((319-60)*256)
        markrows=[[] for _ in range(24)]
        carvers=[]
        for x,z in wet_columns:
            if owner((x,z))!=(cx,cz):continue
            for y in (61,62):blocks[idx(x,y,z)]="minecraft:water[level=0]"
            # Real packed native mark in retained water. Must never be
            # overwritten even where the deck spans that wet column.
            markrows[(62-MIN_Y)//16].append((x%16)|((62%16)<<4)|((z%16)<<8))
            i=idx(x,62,z)
            while len(carvers)<=i//64:carvers.append(0)
            carvers[i//64]|=1<<(i%64)
        if mark_deck and owner(witness)==(cx,cz):
            x,z=witness;y=66
            markrows[(y-MIN_Y)//16].append((x%16)|((y%16)<<4)|((z%16)<<8))
        if high_guard:
            q=min(guard)
            if owner(q)==(cx,cz):
                x,z=q;blocks[idx(x,85,z)]="minecraft:stone"
        c=FullChunk(cx,cz,tuple(blocks),("minecraft:plains",)*1536,
                    tuple(tuple(row) for row in markrows),
                    tuple(n if n<1<<63 else n-(1<<64) for n in carvers),(0,0,0,0))
        chunks[cx,cz]=c
    return chunks,{k:chunk_digest(I,c) for k,c in chunks.items()}


class WetPlatformTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.sources,cls.pins=fixture()
        cls.plan=plan_platform(I,cls.sources,cls.pins,WITNESS)
        cls.prepared=prepare_platform(cls.sources,cls.plan)

    def test_complete_actual_tower_platform_water_open_and_supported(self):
        body,pin=verify_platform(I,self.sources,self.pins,self.prepared,self.plan,WITNESS)
        self.assertEqual(body["footprint_columns"],81)
        self.assertEqual(body["dry_anchors"],45)
        self.assertEqual(body["water_open_columns"],36)
        self.assertEqual(body["max_lateral_span"],4)
        self.assertEqual(body["native_fluid_writes"],0)
        self.assertEqual(body["native_postprocess_writes"],0)
        self.assertEqual(body["deck_y"],66)
        self.assertFalse(body["runtime_activation"])
        self.assertEqual(len(pin),64)
        for q in self.plan.guard:
            k=owner(q)
            self.assertEqual(column_proof(self.sources[k],q),column_proof(self.prepared[k],q))
        for x,y,z,s in self.plan.writes:
            if (x,z) in self.plan.wet_columns:self.assertGreaterEqual(y,66)
        # Repeat from reverse source map: actual output identical.
        reverse=dict(reversed(list(self.sources.items())))
        self.assertEqual(plan_platform(I,reverse,self.pins,WITNESS),self.plan)

    def test_side_tower_native_geometry_same_full_platform_contract(self):
        witness=(-256,-193)
        sources,pins=fixture(witness=witness)
        plan=plan_platform(I,sources,pins,witness)
        body,_=verify_platform(I,sources,pins,prepare_platform(sources,plan),plan,witness)
        self.assertEqual(body["center"],(-252,-189))
        self.assertEqual(body["footprint_columns"],81)
        self.assertEqual(body["max_lateral_span"],4)
        self.assertEqual(body["native_fluid_writes"],0)
        self.assertEqual(body["retained_guard_columns"],13)

    def test_all_wet_and_span_five_rejected(self):
        for kwargs in (dict(all_wet=True),dict(wet_width=5)):
            sources,pins=fixture(**kwargs)
            with self.assertRaisesRegex(Infeasible,"bounded lateral anchor"):
                plan_platform(I,sources,pins,WITNESS)

    def test_native_mark_clearance_and_fixed_level_refused(self):
        for kwargs,err in [(dict(mark_deck=True),"native state/postprocess"),
                           (dict(high_guard=True),"no local level deck")]:
            sources,pins=fixture(**kwargs)
            with self.assertRaisesRegex(Infeasible,err):
                plan_platform(I,sources,pins,WITNESS)
        with self.assertRaisesRegex(Infeasible,"no local level deck"):
            plan_platform(I,self.sources,self.pins,WITNESS,deck_y=65)

    def test_tampered_candidate_and_pin_rejected(self):
        k=owner(WITNESS);c=self.prepared[k]
        b=list(c.blocks);b[idx(WITNESS[0],62,WITNESS[1])]="minecraft:air"
        for changed in (replace(c,blocks=tuple(b)),replace(c,marks=((),)*24)):
            candidate=self.prepared|{k:changed}
            with self.assertRaisesRegex(Infeasible,"prepared platform differs"):
                verify_platform(I,self.sources,self.pins,candidate,self.plan,WITNESS)
        with self.assertRaisesRegex(Infeasible,"native platform pin mismatch"):
            plan_platform(I,self.sources,self.pins|{k:"a"*64},WITNESS)
        with self.assertRaisesRegex(Infeasible,"exact platform source chunks"):
            plan_platform(I,{a:b for a,b in self.sources.items() if a!=k},self.pins,WITNESS)


if __name__=="__main__":
    unittest.main()
