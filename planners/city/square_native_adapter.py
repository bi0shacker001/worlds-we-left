"""Detached Paper CARVERS profile -> prospective square reservation.

Consumes the actual NativeSeedProfile v1 schema. This is not a world writer
or a trust boundary for arbitrary external JSON. The caller must obtain the
profile and expected source identity from the same trusted native sampler.
Surface projections cannot prove final feature/carver/voxel admission.
"""
from dataclasses import dataclass
from hashlib import sha256
from pathlib import Path
import json
import re
from square_perimeter import NativeColumn, Infeasible, geometry, reserve

STAGE = "CARVERS_COMPLETE_PRE_FEATURES"
ENGINE = "wwl-generation-engine"
SAMPLER = "paper133-detached-surface-carvers/v2"
DIMENSION = "minecraft:overworld"
POLICY = "native-ground-explicit-v2"
HEX = re.compile(r"[a-f0-9]{64}")
SCHEMA = ["local_x","local_z","ground_y","ground_state","highest_non_air_y",
          "water_surface_y_or_null","support_depth_16cap"]


def require(ok, message):
    if not ok:
        raise Infeasible(message)


def digest(data):
    return sha256(data).hexdigest()


def valid_hash(s):
    return isinstance(s,str) and HEX.fullmatch(s) is not None


def integer(n):
    return type(n) is int


@dataclass(frozen=True)
class NativeIdentity:
    seed: int
    settings: str
    registry: str
    boundary: str

    def __post_init__(self):
        require(integer(self.seed) and -(1<<63)<=self.seed<(1<<63),
                "invalid signed native seed")
        require(all(valid_hash(x) for x in (self.settings,self.registry,self.boundary)),
                "missing expected native source identity")

    def digest(self):
        return digest((f"wwl-detached-worldgen-identity/v1\nseed={self.seed}\n"
                       f"dimension={DIMENSION}\nengine={ENGINE}\nsampler={SAMPLER}\n"
                       f"settings={self.settings}\nregistry={self.registry}\n"
                       f"boundary={self.boundary}\n").encode())


def unique_object(pairs):
    result={}
    for k,v in pairs:
        require(k not in result, f"duplicate profile field {k}")
        result[k]=v
    return result


def load_profile(raw):
    return json.loads(raw, object_pairs_hook=unique_object)


def chunk_digest(identity,cx,cz,marks,rows,wet,biomes):
    """Exact reproduction of NativeSeedProfile.surfaceDigest v6 CARVERS."""
    lead=(f"wwl-detached-surface-profile/v6\n{POLICY}|{STAGE}|stock-native-context|"
          f"{identity.seed}|{DIMENSION}|{ENGINE}|{SAMPLER}|{identity.settings}|"
          f"{identity.registry}|{identity.boundary}|{cx}|{cz}|{marks}\n")
    def value(x):
        return "null" if x is None else str(x)
    body="".join("|".join(map(value,(*row,biome,state)))+"\n"
                 for row,state,biome in zip(rows,wet,biomes))
    return digest((lead+body).encode())


def required_columns():
    _,_,_,_,gates,structure,guard=geometry()
    return structure|guard|frozenset().union(*(g.approach for g in gates))


def read(raw, identity, needed):
    doc=load_profile(raw)
    require(doc.get("schema_version")==1 and doc.get("world_seed")==identity.seed and
            doc.get("coverage_scope")=="detached-native-pre-feature-research-survey" and
            doc.get("terrain_stage")==STAGE and doc.get("physical_chunk_generation") is False and
            doc.get("final_terrain_qualification") is False and
            doc.get("generator_identity")==f"paper-1.21.1-build133/{ENGINE}/{SAMPLER}" and
            doc.get("minecraft_version")=="1.21.1" and
            doc.get("generator_type")=="minecraft:noise" and
            doc.get("generate_structures") is False and
            doc.get("column_schema")==SCHEMA, "not exact detached CARVERS profile")
    for key,v in (("native_detached_worldgen_identity_sha256",identity.digest()),
                  ("native_worldgen_nbt_sha256",identity.digest()),
                  ("native_settings_sha256",identity.settings),
                  ("native_registry_sha256",identity.registry),
                  ("native_boundary_revision_sha256",identity.boundary)):
        require(doc.get(key)==v, f"native identity mismatch: {key}")
    bounds=doc.get("profile_bounds")
    require(isinstance(bounds,list) and len(bounds)==4 and all(map(integer,bounds)),
            "invalid profile bounds")
    x0,x1,z0,z1=bounds
    count=(x1-x0+1)*(z1-z0+1)
    require(x0<=x1 and z0<=z1 and x0%16==z0%16==0 and x1%16==z1%16==15 and
            0<count<=2_000_000 and doc.get("sampled_columns")==count,
            "invalid bounded chunk-aligned native profile")
    chunks=doc.get("chunks")
    keys={f"{x},{z}" for x in range(x0//16,x1//16+1) for z in range(z0//16,z1//16+1)}
    require(isinstance(chunks,dict) and chunks.keys()==keys,"incomplete native chunk projection")
    result={}
    for key in sorted(keys):
        cx,cz=map(int,key.split(","))
        c=chunks[key]
        marks=c.get("postprocess_mark_count")
        rows,wet,biomes=(c.get(k) for k in ("columns","surface_wet_states","surface_biomes"))
        require(integer(marks) and marks>=0 and all(isinstance(v,list) and len(v)==256
               for v in (rows,wet,biomes)),f"incomplete native columns {key}")
        cells=set()
        for row,state,biome in zip(rows,wet,biomes):
            require(isinstance(row,list) and len(row)==7,f"invalid native row {key}")
            lx,lz,ground,block,top,water,support=row
            require(all(map(integer,(lx,lz,ground,top,support))) and 0<=lx<16 and 0<=lz<16
                    and -64<=ground<=top<=319 and 1<=support<=min(16,ground+65) and
                    isinstance(block,str) and re.fullmatch(r"minecraft:[^|\r\n]+",block) and
                    isinstance(biome,str) and re.fullmatch(r"minecraft:[a-z0-9_./-]+",biome) and
                    ((water is None and state is None) or
                     (integer(water) and ground<=water<=top and isinstance(state,str) and
                      re.fullmatch(r"minecraft:[^|\r\n]+",state))),
                    f"invalid native column values {key}")
            require((lx,lz) not in cells,f"duplicate native column {key}")
            cells.add((lx,lz))
            q=(cx*16+lx,cz*16+lz)
            if q in needed:
                # No individual mark locations or full protected column use
                # proof in this producer. Reject an entire marked chunk for
                # authored cells, and non-geological surface obstruction.
                result[q]=NativeColumn(top,support,water is not None,
                                       marks>0 or top!=ground)
        require(c.get("native_surface_profile_sha256")==chunk_digest(
                identity,cx,cz,marks,rows,wet,biomes),f"native surface digest mismatch {key}")
        require(c.get("surface_water_column_count")==sum(
                row[5] is not None and row[5]>row[2] for row in rows),
                f"native wet count mismatch {key}")
    return result


def definite_refusal(native):
    """A verified partial survey may reject, never accept a reservation."""
    _,_,_,_,gates,structure,guard=geometry()
    roads=frozenset().union(*(g.approach for g in gates))
    for q in sorted(native.keys() & (structure|roads)):
        n=native[q]
        if n.wet or n.protected or n.support_depth<1:
            return ("unproven dry native support",q)
    for q in sorted(native.keys() & guard):
        if native[q].wet:
            return ("wet exterior needs explicit native survey authority",q)
    lower=max((native[q].surface_y+4 for q in native.keys()&(structure|guard|roads)),default=-1000)
    upper=min((native[q].surface_y+21 for q in native.keys()&structure),default=1000)
    if lower>upper:
        return ("no level deck satisfying clearance and height",lower,upper)
    for gate in gates:
        vals={native[q].surface_y for q in gate.approach & native.keys()}
        if len(vals)>1:
            return ("unproved level gate approach",gate.name)
    return None


def preflight(profiles,identity,occupied=frozenset()):
    needed=required_columns()
    native={}
    identities=[]
    for raw in profiles:
        sample=read(raw,identity,needed)
        require(not native.keys() & sample.keys(),"duplicate native survey coverage")
        native.update(sample)
        identities.append(digest(raw))
    plan=reserve(native,occupied)
    return plan, tuple(sorted(identities))


def manifest(plan, identity, source_hashes):
    """Prospective reservation sidecar, explicitly NOT a runtime city plan."""
    cells=lambda x:sorted(x)
    body={"schema":"wwl-square-reservation-preview/v1","world_seed":identity.seed,
          "source_identity_sha256":identity.digest(),"source_profile_sha256":source_hashes,
          "native_stage":STAGE,"runtime_activation":False,"final_native_qualified":False,
          "envelope":plan.envelope,"deck_y":plan.deck_y,"gate_y":plan.gate_y,
          "centerline":plan.centerline,"wall":cells(plan.wall),"walk":cells(plan.walk),
          "towers":[{"center":t.center,"footprint":cells(t.footprint)} for t in plan.towers],
          "gates":[{"name":g.name,"center":g.center,"footprint":cells(g.footprint),
                    "tunnel":cells(g.tunnel),"approach":cells(g.approach),
                    "inside_landing":cells(g.inside_landing),"outside_landing":cells(g.outside_landing)}
                   for g in plan.gates],
          "native_exterior_guard":cells(plan.exterior_guard),
          "reserved":cells(plan.reserved)}
    return (json.dumps(body,sort_keys=True,separators=(",",":"))+"\n").encode()


def write_preview(path, data):
    """One atomic no-replace publication; no partial/stale preview on refusal."""
    import os
    import tempfile
    path=Path(path)
    with tempfile.NamedTemporaryFile(dir=path.parent,prefix=".square-preview-",delete=False) as f:
        temp=Path(f.name)
        try:
            f.write(data)
            f.flush()
            os.fsync(f.fileno())
            f.close()
            os.link(temp,path)
        finally:
            temp.unlink(missing_ok=True)


def main():
    import argparse
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--seed",required=True,type=int)
    for key in ("settings","registry","boundary"):
        p.add_argument("--"+key,required=True)
    p.add_argument("--profile",action="append",required=True,type=Path)
    p.add_argument("--out",required=True,type=Path)
    a=p.parse_args()
    identity=NativeIdentity(a.seed,a.settings,a.registry,a.boundary)
    try:
        plan, hashes=preflight((f.read_bytes() for f in a.profile),identity)
        data=manifest(plan,identity,hashes)
        write_preview(a.out,data)
    except (Infeasible,OSError,ValueError,TypeError,KeyError) as exc:
        p.exit(2,f"WWL SQUARE PREVIEW REFUSED: {exc}\n")
    print("WWL SQUARE PREVIEW RESERVED",digest(data),"runtime_activation=false")


if __name__=="__main__":
    main()
