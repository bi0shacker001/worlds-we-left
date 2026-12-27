"""Synthetic packaging contract tests only, never a substitute for native build."""
import importlib.util,json,pathlib,tempfile,unittest,zipfile
S=pathlib.Path(__file__).parent
spec=importlib.util.spec_from_file_location("verify_candidate",S/"verify-candidate.py")
M=importlib.util.module_from_spec(spec);spec.loader.exec_module(M)

class CandidateContract(unittest.TestCase):
 def test_package_and_refusals(self):
  with tempfile.TemporaryDirectory() as tmp:
   root=pathlib.Path(tmp);jar=root/"candidate.jar";proof=root/"proof.json"
   e={"full_city_qualification":False,"incremental_seconds":10,"persisted_slice_pins":1,
      **{k:{"received_chunks":1} for k in ("native_baseline","first_login","restart_login")}}
   proof.write_text(json.dumps(e))
   pkg=S/"src/main/resources"
   def write(extra=None,skip=None):
    with zipfile.ZipFile(jar,"w") as z:
     for p in pkg.rglob("*"):
      if p.is_file(): z.writestr(p.relative_to(pkg).as_posix(),p.read_bytes())
     for path in ("wwl/youerprobe/YouerCityEngine","wwlboundary/NativeFenceAdmission","wwlboundary/NativeEdgeAdmission"):
      name="com/oniimediaworks/"+path+".class"
      if name!=skip:z.writestr(name,b"synthetic")
     if extra:z.writestr(extra,b"synthetic")
   write()
   self.assertEqual(M.qualify(jar,proof,"a"*40)["commit"],"a"*40)
   for extra in ("net/minecraft/Bundled.class","com/oniimediaworks/wwl/youerprobe/NativeRefinementTest.class","nested.jar"):
    write(extra)
    with self.assertRaises(ValueError):M.qualify(jar,proof,"a"*40)
   write(skip="com/oniimediaworks/wwlboundary/NativeFenceAdmission.class")
   with self.assertRaises(ValueError):M.qualify(jar,proof,"a"*40)
   write()
   for bad in ({"incremental_seconds":61},{"persisted_slice_pins":0},{"full_city_qualification":True},{"restart_login":{}}):
    proof.write_text(json.dumps(e|bad))
    with self.assertRaises(ValueError):M.qualify(jar,proof,"a"*40)
   proof.write_text(json.dumps(e))
   with self.assertRaises(ValueError):M.qualify(jar,proof,"main")

if __name__=="__main__":unittest.main()
