import json
import pathlib
import subprocess
import sys
import tempfile
import unittest
from square_perimeter import Infeasible, geometry
from square_native_adapter import (NativeIdentity, DIMENSION, ENGINE, SAMPLER,
    STAGE, SCHEMA, chunk_digest, read, preflight, required_columns, manifest,
    definite_refusal, write_preview)


I=NativeIdentity(123,"a"*64,"b"*64,"c"*64)


def fixture(cx,cz,override=None,marks=0):
    # Deliberately synthetic values matching actual producer schema/order.
    rows=[[lx,lz,64,"minecraft:stone",64,None,16]
          for lx in range(16) for lz in range(16)]
    wet=[None]*256
    biomes=["minecraft:plains"]*256
    if override:
        idx,values,state=override
        rows[idx]=values
        wet[idx]=state
    c={"columns":rows,"surface_wet_states":wet,"surface_biomes":biomes,
       "postprocess_mark_count":marks,"surface_water_column_count":sum(
       r[5] is not None and r[5]>r[2] for r in rows),
       "native_surface_profile_sha256":chunk_digest(I,cx,cz,marks,rows,wet,biomes)}
    return {"schema_version":1,"world_seed":I.seed,
        "coverage_scope":"detached-native-pre-feature-research-survey","terrain_stage":STAGE,
        "physical_chunk_generation":False,"final_terrain_qualification":False,
        "generator_identity":f"paper-1.21.1-build133/{ENGINE}/{SAMPLER}",
        "minecraft_version":"1.21.1","generator_type":"minecraft:noise",
        "generate_structures":False,"column_schema":SCHEMA,
        "native_detached_worldgen_identity_sha256":I.digest(),
        "native_worldgen_nbt_sha256":I.digest(),"native_settings_sha256":I.settings,
        "native_registry_sha256":I.registry,"native_boundary_revision_sha256":I.boundary,
        "profile_bounds":[cx*16,cx*16+15,cz*16,cz*16+15],"sampled_columns":256,
        "chunks":{f"{cx},{cz}":c}}


def raw(x):
    return json.dumps(x).encode()


class NativeAdapterTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.needed=required_columns()
        cls.keys=sorted({(x//16,z//16) for x,z in cls.needed})
        cls.profiles=[raw(fixture(x,z)) for x,z in cls.keys]

    def test_complete_deterministic_preview(self):
        p,h=preflight(self.profiles,I)
        p2,h2=preflight(reversed(self.profiles),I)
        self.assertEqual(manifest(p,I,h),manifest(p2,I,h2))
        self.assertEqual(len(p.gates),5)
        self.assertEqual(len(p.towers),32)
        self.assertEqual(p.envelope,(-256,255,-256,255))
        self.assertFalse(json.loads(manifest(p,I,h))["runtime_activation"])

    def test_missing_duplicate_stale_and_preliminary(self):
        for profiles in (self.profiles[:-1],self.profiles+[self.profiles[0]]):
            with self.assertRaises(Infeasible):
                preflight(profiles,I)
        x,z=self.keys[0]
        doc=fixture(x,z)
        doc["terrain_stage"]="SURFACE_COMPLETE_PRE_CARVERS"
        with self.assertRaisesRegex(Infeasible,"exact detached"):
            read(raw(doc),I,self.needed)
        with self.assertRaisesRegex(Infeasible,"identity mismatch"):
            read(raw(fixture(x,z)),NativeIdentity(123,"d"*64,I.registry,I.boundary),self.needed)

    def test_tampered_digest_and_duplicate_rows(self):
        x,z=self.keys[0]
        for mode in ("tamper","dup"):
            doc=fixture(x,z)
            c=doc["chunks"][f"{x},{z}"]
            if mode=="tamper": c["columns"][0][2]=63
            else: c["columns"][1]=c["columns"][0]
            with self.assertRaises(Infeasible):
                read(raw(doc),I,self.needed)

    def test_native_dry_refusal_before_reservation(self):
        structure=geometry()[5]
        x,z=min(structure)
        cx,cz=x//16,z//16
        idx=(x%16)*16+z%16
        row=[x%16,z%16,64,"minecraft:stone",65,65,16]
        scenarios=[fixture(cx,cz,(idx,row,"minecraft:water[level=0]")),
                   fixture(cx,cz,marks=1),
                   fixture(cx,cz,(idx,[x%16,z%16,64,"minecraft:stone",65,None,16],None))]
        for doc in scenarios:
            profiles=self.profiles.copy()
            profiles[self.keys.index((cx,cz))]=raw(doc)
            with self.assertRaisesRegex(Infeasible,"unproven dry native support"):
                preflight(profiles,I)

    def test_partial_survey_only_rejects(self):
        structure=geometry()[5]
        x,z=min(structure)
        cx,cz=x//16,z//16
        sample=read(raw(fixture(cx,cz,marks=1)),I,self.needed)
        self.assertEqual(definite_refusal(sample)[0],"unproven dry native support")
        dry=read(raw(fixture(cx,cz)),I,self.needed)
        self.assertIsNone(definite_refusal(dry))
        with self.assertRaisesRegex(Infeasible,"native survey missing"):
            preflight([raw(fixture(cx,cz))],I)

    def test_atomic_no_replace_preview(self):
        p,h=preflight(self.profiles,I)
        data=manifest(p,I,h)
        with tempfile.TemporaryDirectory() as d:
            path=pathlib.Path(d)/"preview.json"
            write_preview(path,data)
            self.assertEqual(path.read_bytes(),data)
            with self.assertRaises(FileExistsError):
                write_preview(path,b"cannot replace")
            self.assertEqual(path.read_bytes(),data)
            self.assertEqual(list(path.parent.iterdir()),[path])

    def test_actual_cli_refusal_leaves_no_manifest(self):
        with tempfile.TemporaryDirectory() as d:
            path=pathlib.Path(d)
            bad=path/"partial.json"
            bad.write_bytes(self.profiles[0])
            out=path/"reservation.json"
            cmd=[sys.executable,"-B",str(pathlib.Path(__file__).with_name(
                "square_native_adapter.py")),"--seed",str(I.seed),
                "--settings",I.settings,"--registry",I.registry,"--boundary",I.boundary,
                "--profile",str(bad),"--out",str(out)]
            r=subprocess.run(cmd,capture_output=True,text=True)
            self.assertEqual(r.returncode,2,r.stderr)
            self.assertIn("native survey missing",r.stderr)
            self.assertFalse(out.exists())


if __name__=="__main__":
    unittest.main()
