"""Offline, two CI-created public worlds only; copy exact eight compressed Anvil records.
No source writes; target destination must not yet have any region/entities/poi content.
Run after donor STOP, before target first server start. Full status and semantic NBT validated by Java in target.
"""
import argparse, hashlib, json, pathlib, struct
X,Z=64,152
OLD={(X+dx,Z+dz) for dz in (-1,0,1) for dx in (-1,0,1) if dx or dz}
def sha(b): return hashlib.sha256(b).hexdigest()
def name(x,z): return f"r.{x//32}.{z//32}.mca"
def slot(x,z): return 4*(x%32+32*(z%32))
def record(raw,x,z):
    at=slot(x,z)
    loc=int.from_bytes(raw[at:at+4],"big")
    start,count=(loc>>8)*4096,loc&255
    if not start or not count or start<8192 or start+count*4096>len(raw): raise ValueError("missing/invalid exact slot")
    size=struct.unpack_from(">I",raw,start)[0]
    if not 1<size<=count*4096-4 or raw[start+4]!=2: raise ValueError("not inline zlib chunk")
    return raw[start:start+4+size]
def main():
    p=argparse.ArgumentParser();p.add_argument("mode",choices=["copy","verify"]);p.add_argument("donor",type=pathlib.Path);p.add_argument("target",type=pathlib.Path);p.add_argument("evidence",type=pathlib.Path);a=p.parse_args()
    if a.donor.resolve()==a.target.resolve() or a.donor.name!="wwl-old-context-scratch" or a.target.name!="wwl-context-physical-scratch": raise ValueError("exact disposable world names")
    if a.mode=="copy":
        if a.evidence.exists() or any((a.target/d).exists() for d in ("region","entities","poi","level.dat")): raise ValueError("target not pristine")
        a.target.mkdir(parents=True,exist_ok=True);(a.target/"region").mkdir()
    pins={};regions={}
    for x,z in sorted(OLD):
        n=name(x,z);src=a.donor/"region"/n
        raw=src.read_bytes();r=record(raw,x,z)
        if raw!=src.read_bytes(): raise ValueError("donor unstable/not stopped")
        pins[f"{x},{z}"]=sha(r)
        if a.mode=="copy":
            dst=regions.setdefault(n,bytearray(8192))
            sectors=(len(r)+4095)//4096;offset=len(dst)//4096
            dst[slot(x,z):slot(x,z)+4]=((offset<<8)|sectors).to_bytes(4,"big")
            dst.extend(r);dst.extend(bytes(sectors*4096-len(r)))
    if a.mode=="copy":
        for n,b in regions.items(): (a.target/"region"/n).write_bytes(b)
        a.evidence.write_text(json.dumps({"old_seed":42,"target_seed":20261223,"slots":pins},sort_keys=True))
    elif json.loads(a.evidence.read_text())!={"old_seed":42,"target_seed":20261223,"slots":pins}: raise ValueError("donor original changed")
    # Raw old compressed records may be serialized again on target promotion.
    # Report raw stability separately; final semantic equality is checked by native cold decoder.
    equal=sum(sha(record((a.target/"region"/name(x,z)).read_bytes(),x,z))==pins[f"{x},{z}"] for x,z in OLD)
    if a.mode=="copy" and equal!=8: raise ValueError("partial raw import")
    print("WWL PHYSICAL SLOT RAW equal="+str(equal)+"/8")
if __name__=="__main__": main()
