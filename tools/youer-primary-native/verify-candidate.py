"""Record test-only jar identity against actual login proof; no release/publish."""
import hashlib,json,pathlib,re,sys,tomllib,zipfile

def qualify(jar, proof, sha):
    if not re.fullmatch(r"[0-9a-f]{40}",sha):
        raise ValueError("exact CI commit required")
    evidence=json.loads(proof.read_text())
    if (evidence.get("full_city_qualification") is not False
        or evidence.get("incremental_seconds",61)>60
        or not evidence.get("persisted_slice_pins")
        or any(evidence.get(k,{}).get("received_chunks",0)<=0
               for k in ("native_baseline","first_login","restart_login"))):
        raise ValueError("actual first-player/restart proof absent or incomplete")
    with zipfile.ZipFile(jar) as z:
        names=z.namelist()
        if len(set(names))!=len(names) or z.testzip():
            raise ValueError("duplicate/corrupt jar entries")
        if any(p.startswith(("net/minecraft/","net/neoforged/","org/spongepowered/"))
               or p.endswith((".jar","Test.class")) or p.startswith("com/oniimediaworks/wwlboundary/NativeEdgeAdmissionTest")
               or p.startswith("com/oniimediaworks/wwlboundary/NativeFenceAdmissionTest") for p in names):
            raise ValueError("foreign dependencies or tests bundled")
        metadata=tomllib.loads(z.read("META-INF/neoforge.mods.toml").decode())
        mod,=metadata["mods"]
        if (mod["modId"],mod["version"])!=("wwl_youer_city","0.2.0-test"):
            raise ValueError("unexpected mod ID or test-only version")
        deps={d["modId"]:(d["versionRange"],d["side"]) for d in metadata["dependencies"][mod["modId"]]}
        if deps!={"minecraft":("[1.21.1]","SERVER"),"neoforge":("[21.1.268]","SERVER")}:
            raise ValueError("unexpected declared platform")
        for name in ("wwl.youer.primary.mixins.json","seed-planner/seed_city_fast.py",
                     "com/oniimediaworks/wwl/youerprobe/YouerCityEngine.class",
                     "com/oniimediaworks/wwlboundary/NativeFenceAdmission.class",
                     "com/oniimediaworks/wwlboundary/NativeEdgeAdmission.class"):
            if name not in names:raise ValueError(f"missing candidate member {name}")
        for name in z.read("seed-planner/files.txt").decode().splitlines():
            if name.strip() and ("seed-planner/"+name not in names or not re.fullmatch(r"[a-zA-Z0-9_]+[.]py",name)):
                raise ValueError(f"missing/invalid bundled planner member {name}")
        if b"wwl-runtime-plan-v45-coarse-exterior" not in z.read("seed-planner/seed_city_fast.py"):
            raise ValueError("wrong planner")
    return {"commit":sha,"jar":jar.name,"sha256":hashlib.sha256(jar.read_bytes()).hexdigest(),
            "qualification":"test-only Youer 1055, NeoForge 21.1.268, Minecraft 1.21.1; not for CurseForge release",
            "proof":evidence}

if __name__=="__main__":
    jar,proof,sha,out=sys.argv[1:]
    pathlib.Path(out).write_text(json.dumps(qualify(pathlib.Path(jar),pathlib.Path(proof),sha),indent=2,sort_keys=True)+"\n")
