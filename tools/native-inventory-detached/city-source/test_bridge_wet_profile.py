import json,tempfile,unittest
from pathlib import Path
import gentle_site17,runtime_site41


class WetProfileTest(unittest.TestCase):
    def test_source_water_only(self):
        p={'schema_version':1,'generator_type':'minecraft:noise',
           'generate_structures':False,'generator_identity':'fixture',
           'native_worldgen_nbt_sha256':'fixture','profile_bounds':[0,4,0,0],
           'world_seed':42,'sampled_columns':5,'chunks':{'0,0':{
           'columns':[[i,0,60,'minecraft:gravel',63,63,2] for i in range(5)],
           'surface_wet_states':['minecraft:water[level=0]',
              'minecraft:water[level=1]','minecraft:ice','minecraft:frosted_ice[age=0]',None]}}}
        with tempfile.TemporaryDirectory() as t:
            f=Path(t)/'profile';f.write_text(json.dumps(p))
            for module in (gentle_site17,runtime_site41):
                s=module.read_profile(f)
                self.assertEqual(list(s['depth']),[4]*5)
                self.assertEqual(list(s['bridgeable']),[1,0,0,0,0])
            # Old survey artifacts retain legacy qualification behavior;
            # the native writer remains responsible for exact preflight.
            del p['chunks']['0,0']['surface_wet_states'];f.write_text(json.dumps(p))
            for module in (gentle_site17,runtime_site41):
                self.assertEqual(list(module.read_profile(f)['bridgeable']),[1]*5)
