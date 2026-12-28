import unittest,json
from dataclasses import replace
from square_perimeter import Infeasible,geometry
from square_native_adapter import NativeIdentity
from square_wet_exterior import (FullChunk,Face,MIN_Y,idx,owner,chunk_digest,
    column_proof,read_full,dry_face,prepare_face,certify)

I=NativeIdentity(123,"a"*64,"b"*64,"c"*64)
GUARD=(-257,-256);WALL=(-256,-256)


def source(q,wet=False,marks=False):
    x,z=q;cx,cz=owner(q)
    blocks=["minecraft:stone"]*((61-MIN_Y)*256)+["minecraft:air"]*((319-60)*256)
    markrows=[() for _ in range(24)]
    mask=[]
    if wet:
        for y in range(61,64):blocks[idx(x,y,z)]="minecraft:water[level=0]"
        i=idx(x,62,z);mask=[0]*(i//64+1);mask[i//64]=1<<(i%64)
        if mask[-1]>=1<<63:mask[-1]-=1<<64
        if marks:markrows[(62-MIN_Y)//16]=((x%16)|((62%16)<<4)|((z%16)<<8),)
    return FullChunk(cx,cz,tuple(blocks),("minecraft:plains",)*1536,
                     tuple(markrows),tuple(mask),(0,0,0,0))


def encode(c):
    return json.dumps({"schema":"wwl-square-native-full/v1","world_seed":I.seed,
        "settings":I.settings,"registry":I.registry,"boundary":I.boundary,
        "terrain_stage":"CARVERS_COMPLETE_PRE_FEATURES","physical_chunk_generation":False,
        "cx":c.cx,"cz":c.cz,"native_sha256":chunk_digest(I,c),
        "mark_count":sum(map(len,c.marks)),
        "snapshot":{"blocks":c.blocks,"biomes":c.biomes,"postprocess":c.marks,
        "airCarvingMask":c.carvers,"blockTicks":0,"fluidTicks":0,
        "nativeBlockEntities":0,"nativeEntities":0}}).encode()


class WetExteriorTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.gc=source(GUARD,wet=True,marks=True)
        cls.wc=source(WALL)
        cls.gp=chunk_digest(I,cls.gc);cls.wp=chunk_digest(I,cls.wc)
        cls.face=dry_face(cls.wc,WALL,67)
        cls.prepared=prepare_face(cls.wc,cls.face)

    def proof(self,**changes):
        args=dict(identity=I,guard_source=self.gc,guard_pin=self.gp,
          guard_candidate=self.gc,guard=GUARD,wall_source=self.wc,
          wall_pin=self.wp,wall_candidate=self.prepared,face=self.face,
          declared_writes=self.face.writes)
        args.update(changes)
        return certify(**args)

    def test_actual_full_schema_digest_and_receipt(self):
        self.assertEqual(read_full(encode(self.gc),I),(self.gc,self.gp))
        body,pin=self.proof()
        self.assertEqual(body["unchanged_blocks"],384)
        self.assertEqual(body["unchanged_biome_quarts"],96)
        self.assertEqual(body["retained_native_top_y"],63)
        self.assertEqual(body["wall_deck_y"],67)
        self.assertEqual(body["wall_top_y"],68)
        self.assertEqual(body["exterior_writes"],0)
        self.assertFalse(body["runtime_activation"])
        self.assertEqual(self.proof(),(body,pin))
        self.assertNotEqual(body["wall_source_sha256"],body["wall_prepared_sha256"])
        self.assertEqual(body["guard_source_sha256"],body["guard_prepared_sha256"])

    def test_tampered_digest_identity_and_cells(self):
        d=json.loads(encode(self.gc))
        d["snapshot"]["blocks"][0]="minecraft:dirt"
        with self.assertRaisesRegex(Infeasible,"digest mismatch"):
            read_full(json.dumps(d).encode(),I)
        with self.assertRaisesRegex(Infeasible,"source pin mismatch"):
            self.proof(guard_pin="a"*64)
        with self.assertRaisesRegex(Infeasible,"identity mismatch"):
            read_full(encode(self.gc),NativeIdentity(124,I.settings,I.registry,I.boundary))

    def test_protected_guard_block_biome_mark_and_carving_unchanged(self):
        changed=list(self.gc.blocks);changed[idx(GUARD[0],62,GUARD[1])]= "minecraft:air"
        biomes=list(self.gc.biomes);biomes[0]="minecraft:desert"
        for candidate in (replace(self.gc,blocks=tuple(changed)),
            replace(self.gc,biomes=tuple(biomes)),
            replace(self.gc,marks=((),)*24),replace(self.gc,carvers=())):
            with self.assertRaisesRegex(Infeasible,"guard chunk changed"):
                self.proof(guard_candidate=candidate)
        # Even an otherwise no-op write declaration cannot touch wet guard.
        x,z=GUARD
        with self.assertRaisesRegex(Infeasible,"planned writes"):
            self.proof(declared_writes=self.face.writes+((x,63,z,"minecraft:water[level=0]"),))

    def test_clearance_and_wall_candidate_binding(self):
        face=dry_face(self.wc,WALL,66) # only three above retained water top
        with self.assertRaisesRegex(Infeasible,"wall clearance"):
            self.proof(face=face,wall_candidate=prepare_face(self.wc,face),declared_writes=face.writes)
        with self.assertRaisesRegex(Infeasible,"planned wall face"):
            self.proof(face=replace(self.face,writes=()))
        with self.assertRaisesRegex(Infeasible,"prepared wall differs"):
            self.proof(wall_candidate=self.wc)
        with self.assertRaisesRegex(Infeasible,"not a retained exterior"):
            self.proof(guard=WALL)

    def test_wet_or_marked_wall_never_authored(self):
        with self.assertRaises(Infeasible):
            dry_face(source(WALL,wet=True),WALL,67)
        markrows=[() for _ in range(24)];markrows[0]=(0,)
        with self.assertRaisesRegex(Infeasible,"wet/marked"):
            dry_face(replace(self.wc,marks=tuple(markrows)),WALL,67)

    def test_same_chunk_candidate_exact_guard_noop(self):
        *_,structure,exterior=geometry()
        # Find an outward face/guard pair inside one actual square chunk.
        pair=next((q,t) for q in sorted(exterior)
                  for t in ((q[0]+1,q[1]),(q[0]-1,q[1]),(q[0],q[1]+1),(q[0],q[1]-1))
                  if t in structure and owner(q)==owner(t))
        g,w=pair
        src=source(g,wet=True)
        pin=chunk_digest(I,src)
        face=dry_face(src,w,67);prepared=prepare_face(src,face)
        self.assertEqual(column_proof(src,g),column_proof(prepared,g))
        try:
            body,_=certify(I,src,pin,prepared,g,src,pin,prepared,face,face.writes)
        except Infeasible as exc:
            # A gate-road adjacent pair is deliberately not eligible.
            self.fail(str(exc))
        self.assertNotEqual(body["guard_source_sha256"],body["guard_prepared_sha256"])
        with self.assertRaisesRegex(Infeasible,"conflicting source/prepared"):
            certify(I,src,pin,src,g,src,pin,prepared,face,face.writes)


if __name__=="__main__":
    unittest.main()
