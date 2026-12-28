import unittest
from dataclasses import replace
from square_perimeter import Infeasible
from square_native_adapter import NativeIdentity
from square_wet_exterior import FullChunk,MIN_Y,MAX_Y,idx,owner,chunk_digest,column_proof
from square_wet_platform import footprint_for,neighbors,plan_platform
from square_substrate_platform import (required_chunks,plan_substrate,verify_substrate,
    prepare_platform,cut_proof,native,can_write,STONE)

I=NativeIdentity(123,"a"*64,"b"*64,"c"*64)
WITNESS=(-256,-256)


def fixture(witness=WITNESS,uniform=False,mark_contact=False,broken_backing=False,
            high_guard=False,extra_fluid=False):
    _,area,guard,_,_=footprint_for(witness)
    x0=min(x for x,z in area);x1=max(x for x,z in area);z0=min(z for x,z in area)
    high={q for q in area if q[0] in (x0,x1)} if not uniform else set()
    nearby=area|guard|{n for q in area for n in neighbors(q)}
    chunks={}
    for cx,cz in required_chunks(witness):
        blocks=["minecraft:stone"]*((62-MIN_Y)*256)+["minecraft:air"]*((MAX_Y-61)*256)
        # Exact solid floor at native minimum.
        blocks[:256]=["minecraft:bedrock"]*256
        marks=[[] for _ in range(24)];carvers=[]
        def mark(x,y,z):
            marks[(y-MIN_Y)//16].append((x%16)|((y%16)<<4)|((z%16)<<8))
        for x,z in nearby:
            if owner((x,z))!=(cx,cz):continue
            surface=66 if (x,z) in high else 62
            for y in range(62,surface):blocks[idx(x,y,z)]="minecraft:stone"
            blocks[idx(x,surface,z)]="minecraft:water[level=0]"
            mark(x,surface,z)
            i=idx(x,surface,z)
            while len(carvers)<=i//64:carvers.append(0)
            carvers[i//64]|=1<<(i%64)
        if mark_contact and owner((x0+1,z0))==(cx,cz):mark(x0+1,63,z0)
        if broken_backing and owner((x0,z0))==(cx,cz):
            blocks[idx(x0,0,z0)]="minecraft:cave_air"
        if high_guard:
            x,z=min(guard)
            if owner((x,z))==(cx,cz):blocks[idx(x,100,z)]="minecraft:stone"
        if extra_fluid and owner((x0+3,z0))==(cx,cz):
            blocks[idx(x0+3,66,z0)]="minecraft:water[level=0]"
            mark(x0+3,66,z0)
        c=FullChunk(cx,cz,tuple(blocks),("minecraft:plains",)*1536,
                    tuple(tuple(row) for row in marks),
                    tuple(n if n<1<<63 else n-(1<<64) for n in carvers),(0,0,0,0))
        chunks[cx,cz]=c
    return chunks,{k:chunk_digest(I,c) for k,c in chunks.items()}


class SubstratePlatformTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.sources,cls.pins=fixture()
        cls.plan=plan_substrate(I,cls.sources,cls.pins,WITNESS)
        cls.prepared=prepare_platform(cls.sources,cls.plan)

    def test_all_wet_distinct_bedrock_corbels_no_fluid_edits(self):
        # Old conservative dry-only anchor proof must still reject.
        with self.assertRaisesRegex(Infeasible,"bounded lateral anchor"):
            plan_platform(I,self.sources,self.pins,WITNESS)
        body,pin=verify_substrate(I,self.sources,self.pins,self.prepared,self.plan,WITNESS)
        self.assertEqual(body["footprint_columns"],81)
        self.assertEqual(body["wet_columns"],81)
        self.assertEqual(body["dry_anchors"],0)
        self.assertEqual(body["bedrock_corbels"],18)
        self.assertEqual(body["max_weighted_lateral_span"],4)
        self.assertEqual(body["horizontal_contacts_per_corbel"],2)
        self.assertEqual(body["contacts_per_joint"],3)
        self.assertEqual(body["deck_y"],70)
        self.assertEqual(body["native_fluid_writes"],0)
        self.assertEqual(body["native_postprocess_writes"],0)
        self.assertEqual(body["native_horizontal_fluid_adjacent_subdeck_writes"],0)
        self.assertFalse(body["runtime_activation"])
        self.assertEqual(len(pin),64)
        for q in self.plan.guard:
            k=owner(q);self.assertEqual(column_proof(self.sources[k],q),column_proof(self.prepared[k],q))
        for m in self.plan.corbels:
            self.assertEqual(dict(self.plan.distances)[m.stem],2)
            self.assertTrue(all(self.prepared[owner(m.bracket)].blocks[idx(*(
                m.bracket[0],y,m.bracket[1]))]==STONE for y in (63,64,65)))
            self.assertEqual(self.prepared[owner(m.bracket)].blocks[idx(m.bracket[0],66,m.bracket[1])],"minecraft:air")
        reverse=dict(reversed(list(self.sources.items())))
        self.assertEqual(plan_substrate(I,reverse,self.pins,WITNESS),self.plan)

    def test_side_tower_keeps_actual_geometry(self):
        w=(-256,-193);sources,pins=fixture(witness=w)
        p=plan_substrate(I,sources,pins,w)
        receipt,_=verify_substrate(I,sources,pins,prepare_platform(sources,p),p,w)
        self.assertEqual(receipt["center"],(-252,-189))
        self.assertEqual(receipt["footprint_columns"],81)
        self.assertEqual(receipt["max_weighted_lateral_span"],4)
        self.assertEqual(receipt["retained_guard_columns"],13)

    def test_uniform_water_membrane_proves_geometric_impossibility(self):
        sources,pins=fixture(uniform=True)
        _,area,_,_,_,states,_,_,deck=native(I,sources,pins,WITNESS)
        cuts,bottom,reachable=cut_proof(area,states,deck)
        self.assertIn(62,cuts);self.assertEqual(bottom,81);self.assertEqual(reachable,0)
        with self.assertRaisesRegex(Infeasible,"fluid separates entire required platform"):
            plan_substrate(I,sources,pins,WITNESS)

    def test_broken_backing_marked_contact_and_weighted_span_refusal(self):
        for kwargs in (dict(mark_contact=True),dict(broken_backing=True)):
            sources,pins=fixture(**kwargs)
            with self.assertRaisesRegex(Infeasible,"no bounded bedrock-backed stepped corbel coverage"):
                plan_substrate(I,sources,pins,WITNESS)
        sources,pins=fixture(extra_fluid=True)
        _,_,_,_,_,states,_,marks,_=native(I,sources,pins,WITNESS)
        self.assertFalse(can_write(states,marks,(-254,-256),66,True))
        with self.assertRaisesRegex(Infeasible,"no bounded bedrock-backed stepped corbel coverage"):
            plan_substrate(I,sources,pins,WITNESS)

    def test_guard_height_fixed_level_and_exact_pins(self):
        sources,pins=fixture(high_guard=True)
        with self.assertRaisesRegex(Infeasible,"no local level substrate deck"):
            plan_substrate(I,sources,pins,WITNESS)
        with self.assertRaisesRegex(Infeasible,"no local level substrate deck"):
            plan_substrate(I,self.sources,self.pins,WITNESS,deck_y=69)
        k=owner(WITNESS)
        with self.assertRaisesRegex(Infeasible,"immutable substrate source pin mismatch"):
            plan_substrate(I,self.sources,self.pins|{k:"a"*64},WITNESS)
        with self.assertRaisesRegex(Infeasible,"exact substrate source chunks required"):
            plan_substrate(I,{a:b for a,b in self.sources.items() if a!=k},self.pins,WITNESS)

    def test_prepared_contact_fluid_mark_and_undeclared_write_tampering(self):
        m=self.plan.corbels[0];q=m.bracket;k=owner(q);c=self.prepared[k]
        for y,state in ((63,"minecraft:air"),(62,"minecraft:stone_bricks"),(67,"minecraft:stone_bricks")):
            blocks=list(c.blocks);blocks[idx(q[0],y,q[1])]=state
            with self.assertRaisesRegex(Infeasible,"prepared substrate differs"):
                verify_substrate(I,self.sources,self.pins,self.prepared|{k:replace(c,blocks=tuple(blocks))},self.plan,WITNESS)
        with self.assertRaisesRegex(Infeasible,"prepared substrate differs"):
            verify_substrate(I,self.sources,self.pins,self.prepared|{k:replace(c,marks=((),)*24)},self.plan,WITNESS)


if __name__=="__main__":unittest.main()
