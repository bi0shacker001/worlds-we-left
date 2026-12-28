"""Exact native retained wet-exterior certificate, isolated prospective slice.

No mutation or runtime plan activation. A certificate authorizes ONLY an
unchanged exterior column beside a verified prospective dry wall face.
Source identity must be provided by the same trusted detached native sampler.
"""
from dataclasses import dataclass,replace
from hashlib import sha256
import json
import struct
from square_perimeter import Infeasible,geometry
from square_native_adapter import NativeIdentity,SAMPLER,load_profile,require,valid_hash

MIN_Y=-64
MAX_Y=319
AIR={"minecraft:air","minecraft:cave_air","minecraft:void_air"}
WET={"water","flowing_water","lava","flowing_lava","kelp","kelp_plant",
     "seagrass","tall_seagrass","ice","frosted_ice"}
# Conservative fixture-only anchored substrate, not a new native geology
# classification or permission to write into existing stone.
STABLE={"stone","deepslate","granite","diorite","andesite","tuff",
        "grass_block","dirt","coarse_dirt","rooted_dirt","bedrock"}


def base(s):
    require(isinstance(s,str) and s.startswith("minecraft:"),"unqualified native state")
    return s.split("[",1)[0][10:]


def wet(s):
    return base(s) in WET or "waterlogged=true" in s


def idx(x,y,z):
    return (y-MIN_Y)*256+(z%16)*16+x%16


def owner(q):
    return q[0]//16,q[1]//16


@dataclass(frozen=True)
class FullChunk:
    cx:int
    cz:int
    blocks:tuple[str,...]
    biomes:tuple[str,...]
    marks:tuple[tuple[int,...],...]
    carvers:tuple[int,...]
    side_effects:tuple[int,...]

    def __post_init__(self):
        require(type(self.cx) is int and type(self.cz) is int and
                len(self.blocks)==98304 and len(self.biomes)==1536 and len(self.marks)==24,
                "incomplete full native snapshot")
        require(all(isinstance(s,str) and s.startswith("minecraft:") for s in self.blocks+self.biomes),
                "invalid full native state/biome")
        require(all(type(n) is int and 0<=n<4096 for row in self.marks for n in row),
                "invalid native postprocess packed mark")
        require(len(self.carvers)<=1536 and all(type(n) is int and -(1<<63)<=n<(1<<63) for n in self.carvers),
                "invalid native carving mask")
        require(self.side_effects==(0,0,0,0) and all(type(n) is int for n in self.side_effects),
                "unqualified native side effects")


def chunk_digest(identity,chunk):
    """Exact Java VirtualTerrainSource digest (DataOutputStream, big endian)."""
    h=sha256()
    def integer(n):h.update(struct.pack(">i",n))
    def long(n):h.update(struct.pack(">q",n))
    def string(s):
        b=s.encode("utf-8");integer(len(b));h.update(b)
    string(SAMPLER);long(identity.seed);string(identity.settings)
    string(identity.registry);string(identity.boundary)
    integer(chunk.cx);integer(chunk.cz)
    integer(len(chunk.blocks))
    for s in chunk.blocks:string(s)
    integer(len(chunk.biomes))
    for s in chunk.biomes:string(s)
    integer(len(chunk.marks))
    for row in chunk.marks:
        integer(len(row))
        for mark in row:integer(mark)
    integer(len(chunk.carvers))
    for n in chunk.carvers:long(n)
    for n in chunk.side_effects:integer(n)
    return h.hexdigest()


def read_full(raw,identity):
    d=load_profile(raw)
    require(d.get("schema")=="wwl-square-native-full/v1" and
        d.get("world_seed")==identity.seed and d.get("settings")==identity.settings and
        d.get("registry")==identity.registry and d.get("boundary")==identity.boundary and
        d.get("terrain_stage")=="CARVERS_COMPLETE_PRE_FEATURES" and
        d.get("physical_chunk_generation") is False,"full native identity mismatch")
    s=d["snapshot"]
    c=FullChunk(d["cx"],d["cz"],tuple(s["blocks"]),tuple(s["biomes"]),
                tuple(tuple(row) for row in s["postprocess"]),tuple(s["airCarvingMask"]),
                tuple(s[k] for k in ("blockTicks","fluidTicks","nativeBlockEntities","nativeEntities")))
    expected=d["native_sha256"]
    require(valid_hash(expected) and chunk_digest(identity,c)==expected,
            "full native snapshot digest mismatch")
    require(d.get("mark_count")==sum(map(len,c.marks)),"full native postprocess count mismatch")
    return c,expected


def column(chunk,q):
    require(owner(q)==(chunk.cx,chunk.cz),"column not in bound chunk")
    x,z=q
    return tuple(chunk.blocks[idx(x,y,z)] for y in range(MIN_Y,MAX_Y+1))


def top(states):
    return next((y for y in range(MAX_Y,MIN_Y-1,-1)
                 if states[y-MIN_Y] not in AIR),None)


def column_proof(chunk,q):
    """Exact column voxels, all relevant biome quarts, marks and carver bits."""
    states=column(chunk,q);x,z=q
    biomes=tuple(chunk.biomes[((y+16)*4+(z%16)//4)*4+(x%16)//4]
                 for y in range(-16,80))
    marks=tuple(tuple(p for p in row if (p&15)==x%16 and ((p>>8)&15)==z%16)
                for row in chunk.marks)
    def carver(y):
        i=idx(x,y,z)
        return bool(i//64<len(chunk.carvers) and chunk.carvers[i//64]&(1<<(i%64)))
    return states,biomes,marks,tuple(carver(y) for y in range(MIN_Y,MAX_Y+1))


@dataclass(frozen=True)
class Face:
    wall:tuple[int,int]
    deck_y:int
    writes:tuple[tuple[int,int,int,str],...]


def dry_face(wall_source,wall,deck_y):
    """Construct ONLY a prospective local dry solid wall-face proposal.

    Does not certify entire wall, gate, parapet, foundation or heightfield.
    Bounded fixture requires a contiguous stable dry native footing; only
    air above it can be written. Never replace native fluid or marks.
    """
    states=column(wall_source,wall)
    ground=top(states)
    require(not any(map(wet,states)) and not any(wall_source.marks),
            "wet/marked authored wall footprint")
    require(ground is not None and ground>=MIN_Y+2 and
            all(base(states[y-MIN_Y]) in STABLE for y in range(ground-2,ground+1)),
            "unproved dry wall footing")
    require(type(deck_y) is int and ground+4<=deck_y<=ground+21 and deck_y+1<=MAX_Y,
            "wall deck outside native height interval")
    x,z=wall
    writes=tuple((x,y,z,"minecraft:stone_bricks") for y in range(ground+1,deck_y+2))
    require(all(states[y-MIN_Y] in AIR for _,y,_,_ in writes),"wall face intersects native state")
    return Face(wall,deck_y,writes)


def prepare_face(wall_source,face):
    """Prospective in-memory candidate only, no world/chunk API."""
    require(face==dry_face(wall_source,face.wall,face.deck_y),"unqualified planned wall face")
    blocks=list(wall_source.blocks)
    for x,y,z,state in face.writes:blocks[idx(x,y,z)]=state
    # Existing native edit clears historical AIR-carving bit on changed voxels.
    mask=list(wall_source.carvers)
    for x,y,z,_ in face.writes:
        i=idx(x,y,z);k=i//64
        if k<len(mask):
            value=(mask[k] & ((1<<64)-1)) & ~(1<<(i%64))
            mask[k]=value if value<(1<<63) else value-(1<<64)
    while mask and mask[-1]==0:mask.pop()
    return replace(wall_source,blocks=tuple(blocks),carvers=tuple(mask))


def certify(identity,guard_source,guard_pin,guard_candidate,guard,
            wall_source,wall_pin,wall_candidate,face,declared_writes):
    _,_,_,_,gates,structure,exterior=geometry()
    roads=frozenset().union(*(g.approach for g in gates))
    wall=face.wall
    require(guard in exterior and guard not in structure|roads and wall in structure-roads and
            abs(guard[0]-wall[0])+abs(guard[1]-wall[1])==1,
            "not a retained exterior beside structural wall face")
    require(chunk_digest(identity,guard_source)==guard_pin and
            chunk_digest(identity,wall_source)==wall_pin,"source pin mismatch")
    require((guard_candidate.cx,guard_candidate.cz)==owner(guard) and
            (wall_candidate.cx,wall_candidate.cz)==owner(wall),"prepared chunk identity mismatch")
    require(face==dry_face(wall_source,wall,face.deck_y),"unproved actual planned wall face")
    require(tuple(declared_writes)==face.writes,"unexpected or missing planned writes")
    require(all((x,z)!=guard for x,y,z,s in declared_writes),"exterior write declared")
    require(wall_candidate==prepare_face(wall_source,face),"prepared wall differs from exact dry face plan")
    if owner(guard)==owner(wall):
        require(guard_source==wall_source and guard_candidate==wall_candidate,
                "same chunk has conflicting source/prepared snapshots")
    else:
        require(guard_candidate==guard_source,"separate retained guard chunk changed")
    before=column_proof(guard_source,guard)
    after=column_proof(guard_candidate,guard)
    require(before==after,"retained exterior block/biome/mark/carver changed")
    native_top=top(before[0])
    require(native_top is not None and before[0][native_top-MIN_Y]=="minecraft:water[level=0]",
            "no qualified stationary source-water exterior surface witness")
    barrier=top(column(wall_candidate,wall))
    require(barrier==face.deck_y+1 and face.deck_y>=native_top+4 and barrier>native_top,
            "retained native exterior defeats planned wall clearance")
    # Receipt binds exact source and prepared full-chunk identity, proposed
    # operations, local clearance and independently unchanged column.
    body={"schema":"wwl-retained-wet-exterior/v1","world_seed":identity.seed,
          "source_identity_sha256":identity.digest(),"guard":guard,"wall":wall,
          "guard_source_sha256":guard_pin,"wall_source_sha256":wall_pin,
          "guard_prepared_sha256":chunk_digest(identity,guard_candidate),
          "wall_prepared_sha256":chunk_digest(identity,wall_candidate),
          "face_writes":face.writes,"wall_deck_y":face.deck_y,"wall_top_y":barrier,
          "retained_native_top_y":native_top,"retained_native_top_state":before[0][native_top-MIN_Y],
          "unchanged_blocks":384,"unchanged_biome_quarts":96,"unchanged_postprocess":True,
          "unchanged_carver_bits":384,"exterior_writes":0,
          "runtime_activation":False,"full_wall_qualification":False}
    payload=json.dumps(body,sort_keys=True,separators=(",",":")).encode()
    return body,sha256(payload).hexdigest()
