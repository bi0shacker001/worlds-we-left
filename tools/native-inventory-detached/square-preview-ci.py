"""Designated public-seed native scratch profile; never activate city plan."""
import os,pathlib,re,sys,threading,subprocess,time,zipfile,json,hashlib
assert os.environ.get("GITHUB_ACTIONS")=="true" and os.environ.get("WWL_DESIGNATED_BUILD")=="1"
root=pathlib.Path(__file__).resolve().parents[2]
sys.path.insert(0,str(root/"planners/city"))
from square_perimeter import geometry,Infeasible
from square_wet_exterior import (read_full,column,top,owner,dry_face,prepare_face,certify)
from square_wet_platform import (footprint_for,required_chunks as platform_chunks,plan_platform,
    prepare_platform,verify_platform)
from square_substrate_platform import (required_chunks as substrate_chunks,native as substrate_native,
    cut_proof,plan_substrate,verify_substrate)
from square_native_adapter import (NativeIdentity,required_columns,read,
    definite_refusal,preflight,manifest,write_preview)
out=pathlib.Path(os.environ["WWL_NATIVE_OUTPUT"]).resolve()
assert out.is_relative_to(pathlib.Path(os.environ["RUNNER_TEMP"]).resolve())
r=out/"runtime"
name="wwl-virtual-scratch"
seed=int(os.environ["WWL_SEED"])
assert seed in (123,-987654321)
assert not (r/name).exists()
(r/"plugins").mkdir()
with zipfile.ZipFile(out/"probe.jar") as source,zipfile.ZipFile(r/"plugins/probe.jar","w",zipfile.ZIP_DEFLATED) as probe:
    for info in source.infolist():
        if info.filename!="plugin.yml":
            probe.writestr(info,source.read(info.filename))
    probe.writestr("plugin.yml","name: WWLDetachedTerrainProbe\nversion: 0.1\nmain: com.oniimediaworks.wwlboundary.detached.NativeReferenceProbe\napi-version: '1.21'\nload: STARTUP\ncommands:\n  wwlvirtual:\n    description: Read-only scratch probe\n")
(r/"eula.txt").write_text("eula=true\n")
(r/"server.properties").write_text(f"level-name={name}\nlevel-seed={seed}\nserver-ip=127.0.0.1\nserver-port=25591\ngenerate-structures=false\nallow-nether=false\nview-distance=3\nsimulation-distance=3\nonline-mode=true\nmax-tick-time=-1\n")
(r/"bukkit.yml").write_text("settings:\n  allow-end: false\nworlds:\n  wwl-virtual-scratch:\n    generator: WWLDetachedTerrainProbe:detached-reference\n")
p=subprocess.Popen(["java","-Xms512M","-Xmx4G","-XX:ActiveProcessorCount=4",
    "-Dwwl.admission.managed-worlds=unused-scratch","-javaagent:admission-agent.jar",
    "-javaagent:fullcap-agent.jar","-Dwwl.virtual.scratch=true","-Dwwl.square.preview-fixture=true",
    "-Dwwl.virtual.registry.sha256=063653af24cad54635f980cd3c3584626d7d0d41728363dd33f6a4683a41915d",
    "-jar","paper.jar","nogui"],cwd=r,stdin=subprocess.PIPE,stdout=subprocess.PIPE,
    stderr=subprocess.STDOUT,text=True,bufsize=1)
lines=[]
def reader():
    for l in p.stdout:
        lines.append(l)
        if any(s in l for s in ("Done (","WWL SQUARE","Exception","Caused by","ERROR")):
            print(l.rstrip(),flush=True)
threading.Thread(target=reader,daemon=True).start()
def wait(s,start=0):
    end=time.monotonic()+240
    while time.monotonic()<end:
        if any("WWL SQUARE NATIVE PROFILE FAILED" in l for l in lines[start:]):
            raise RuntimeError("native profile failed")
        match=next((l for l in lines[start:] if s in l),None)
        if match:return match
        if p.poll() is not None:break
        time.sleep(.1)
    raise RuntimeError("timeout "+s)
def send(s):
    p.stdin.write(s+"\n");p.stdin.flush()
def cold_slot(cx,cz):
    path=r/name/"region"/f"r.{cx//32}.{cz//32}.mca"
    if not path.exists():return None
    with path.open("rb") as f:
        f.seek(4*((cx%32)+32*(cz%32)))
        loc=int.from_bytes(f.read(4),"big")
        if not loc:return None
        f.seek((loc>>8)*4096)
        length=int.from_bytes(f.read(4),"big")
        assert 0<length<=(loc&255)*4096-4
        return hashlib.sha256(f.read(length)).hexdigest()
needed=required_columns()
keys=sorted({(x//16,z//16) for x,z in needed})
native={};profiles=[];identity=None;refusal=None;baseline={}
preview=r/"square-reservation-preview.json"
try:
    wait("Done (")
    wait("WWL SQUARE preview startup spawn chunk radius disabled")
    start=len(lines);send("save-all flush");wait("Saved the game",start)
    baseline={k:cold_slot(*k) for k in keys}
    assert all(v is None for v in baseline.values()),"perimeter target exists before probe"
    for cx,cz in keys:
        start=len(lines);send(f"wwlvirtual square-profile {cx} {cz}")
        line=wait(f"WWL SQUARE NATIVE PROFILE DONE {cx},{cz} ",start)
        fields=line.split(f"WWL SQUARE NATIVE PROFILE DONE {cx},{cz} ",1)[1].strip().split()
        assert len(fields)==4 and int(fields[0])==seed
        actual=NativeIdentity(seed,*fields[1:])
        if identity is None:identity=actual
        assert identity==actual
        raw=(r/f"square-profile-{cx}-{cz}.json").read_bytes()
        sample=read(raw,identity,needed)
        assert sample and not native.keys() & sample.keys()
        native.update(sample);profiles.append(raw)
        refusal=definite_refusal(native)
        if refusal:
            print("WWL SQUARE NATIVE SPEC REFUSAL",refusal,"sampled chunks",len(profiles),
                  "of",len(keys),"verified columns",len(native),flush=True)
            break
    # Keep dry-only refusal unchanged. Independently inspect the exact full
    # native witness and its actual dry structural face when available.
    # This receipt is no-op exterior evidence, not square acceptance.
    if refusal and refusal[0]=="wet exterior needs explicit native survey authority":
        _,_,_,_,gates,structure,exterior=geometry()
        roads=frozenset().union(*(g.approach for g in gates))
        full={}
        def get(q):
            cx,cz=owner(q)
            key=(cx,cz)
            assert key in keys,"full witness outside perimeter scope"
            if key not in full:
                start=len(lines);send(f"wwlvirtual square-full {cx} {cz}")
                line=wait(f"WWL SQUARE NATIVE FULL DONE {cx},{cz} ",start)
                fields=line.split(f"WWL SQUARE NATIVE FULL DONE {cx},{cz} ",1)[1].strip().split()
                assert int(fields[0])==seed and NativeIdentity(seed,*fields[1:])==identity
                full[key]=read_full((r/f"square-full-{cx}-{cz}.json").read_bytes(),identity)
            return full[key]
        witness=refusal[1]
        gc,gpin=get(witness)
        # Exact independent column at original surface witness; don't claim
        # a dry neighbor or a no-op receipt when the native face is wet.
        gt=top(column(gc,witness))
        assert gt==native[witness].surface_y
        neighbors=sorted((witness[0]+dx,witness[1]+dz) for dx,dz in ((1,0),(-1,0),(0,1),(0,-1))
                         if (witness[0]+dx,witness[1]+dz) in structure-roads)
        assert neighbors,"wet guard lacks actual structural neighbor"
        certified=False;reasons=[]
        for wall in neighbors:
            wc,wpin=get(wall)
            wt=top(column(wc,wall))
            try:
                # Actual prospective local face uses exact native surface
                # and existing clearance/height interval, no whole-city plan.
                if wt is None:raise Infeasible("unresolved native wall surface")
                face=dry_face(wc,wall,max(gt,wt)+4)
                candidate=prepare_face(wc,face)
                guard_candidate=candidate if owner(witness)==owner(wall) else gc
                receipt,pin=certify(identity,gc,gpin,guard_candidate,witness,
                                    wc,wpin,candidate,face,face.writes)
            except Infeasible as exc:
                reasons.append((wall,str(exc)));continue
            print("WWL SQUARE NATIVE WET EXTERIOR NO-OP CERTIFIED",pin,
                  json.dumps(receipt,sort_keys=True),flush=True)
            certified=True;break
        if not certified:
            print("WWL SQUARE NATIVE WET EXTERIOR CERTIFICATE REFUSED",
                  witness,"top",gt,"source",gpin,"reasons",reasons,flush=True)
        # New bounded wet structure attempt: original next wall
        # witness owns a complete required tower footprint, not a reduced
        # ribbon. Read exact full native platform+guard chunks before any
        # prospective voxel operations; no wet piers/physical writes.
        if not certified:
            wall=neighbors[0]
            try:
                scope=platform_chunks(wall)
                sources={};pins={}
                for cx,cz in sorted(scope):
                    sources[cx,cz],pins[cx,cz]=get((cx*16,cz*16))
                center,area,guard,_,_=footprint_for(wall)
                surface={q:top(column(sources[owner(q)],q)) for q in area|guard}
                native_water=sum(surface[q] is not None and
                    column(sources[owner(q)],q)[surface[q]+64]=="minecraft:water[level=0]"
                    for q in area)
                print("WWL SQUARE NATIVE WET PLATFORM SOURCE",center,
                      "footprint",len(area),"guard",len(guard),"native source water",native_water,
                      "pins",sorted(pins.items()),flush=True)
                platform=plan_platform(identity,sources,pins,wall)
                output=prepare_platform(sources,platform)
                receipt,pin=verify_platform(identity,sources,pins,output,platform,wall)
            except Infeasible as exc:
                print("WWL SQUARE NATIVE WET PLATFORM REFUSED",wall,str(exc),flush=True)
                # Distinct bedrock-backed corbel alternative, same original
                # cold-target survey scope. A refusal is native topology or
                # structural evidence, never permission to author terrain.
                try:
                    scope=substrate_chunks(wall)
                    if not scope<=set(keys):
                        raise Infeasible("substrate support neighbor scope outside original cold target proof")
                    sources={};pins={}
                    for cx,cz in sorted(scope):
                        sources[cx,cz],pins[cx,cz]=get((cx*16,cz*16))
                    _,area,_,_,_,states,tops,_,deck=substrate_native(identity,sources,pins,wall)
                    cuts,bottom,reachable=cut_proof(area,states,deck)
                    print("WWL SQUARE NATIVE SUBSTRATE TOPOLOGY",
                          "source_water_cut_levels",cuts,"potential_bottom_cells",bottom,
                          "potential_reachable_deck_columns",reachable,
                          "footprint_surface_levels",sorted({tops[q] for q in area}),
                          "source_pins",sorted(pins.items()),flush=True)
                    substrate=plan_substrate(identity,sources,pins,wall)
                    output=prepare_platform(sources,substrate)
                    receipt,pin=verify_substrate(identity,sources,pins,output,substrate,wall)
                except Infeasible as exc:
                    print("WWL SQUARE NATIVE SUBSTRATE REFUSED",wall,str(exc),flush=True)
                else:
                    print("WWL SQUARE NATIVE SUBSTRATE PREVIEW CERTIFIED",pin,
                          json.dumps(receipt,sort_keys=True),flush=True)
            else:
                print("WWL SQUARE NATIVE WET PLATFORM PREVIEW CERTIFIED",pin,
                      json.dumps(receipt,sort_keys=True),flush=True)
    if refusal is None:
        plan,hashes=preflight(profiles,identity)
        write_preview(preview,manifest(plan,identity,hashes))
        print("WWL SQUARE NATIVE PREVIEW ONLY complete detached geometry evidence;",len(profiles),
              "chunks; not runtime-qualified",flush=True)
    else:assert not preview.exists()
finally:
    if p.poll() is None:
        send("stop");p.wait(timeout=120)
assert p.returncode==0
after={k:cold_slot(*k) for k in keys}
changed=[k for k in keys if baseline.get(k)!=after[k]]
assert baseline and not changed, f"physical perimeter slot changed: {changed[:20]} ({len(changed)} total)"
assert not (r/name/"wwl-generated-city.json").exists()
print("WWL SQUARE NATIVE PREFLIGHT zero physical perimeter slots; runtime manifest absent;",
      "REFUSED" if refusal else "PREVIEW ONLY",flush=True)
