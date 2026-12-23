#!/usr/bin/env python3
"""Canonicalize exact existing village placements, without moving any block."""
import argparse,collections,json,hashlib
from pathlib import Path
from audit_combined_vertical import base
DEFAULT={
 "minecraft:barrel":"minecraft:barrel[facing=north,open=false]",
 "minecraft:furnace":"minecraft:furnace[facing=north,lit=false]",
 "minecraft:smoker":"minecraft:smoker[facing=north,lit=false]",
 "minecraft:blast_furnace":"minecraft:blast_furnace[facing=north,lit=false]",
 "minecraft:lectern":"minecraft:lectern[facing=north,has_book=false,powered=false]"
}
def normalize(d):
 records={tuple(e["position"]):e for e in d["block_entities"]};old=len(records)
 placements={}
 for p in d["block_placements"]:
  q=tuple(p["position"]);b=p["block_state"];n=base(b)
  if b in DEFAULT:p["block_state"]=DEFAULT[b]
  assert q not in placements or placements[q]==p["block_state"],("duplicate conflicting village placement",q)
  placements[q]=p["block_state"]
  if n in DEFAULT:
   if q in records:assert records[q]["type"]==n
   else:records[q]={"position":list(q),"type":n,"contents_policy":"empty/default native typed state; explicitly reserved for exact planned job block"}
  elif n=="minecraft:chest":assert q in records and records[q]["type"]==n and "loot_seed" in records[q]
 for j in d["jobs"]:
  q=tuple(j["position"]);assert q in placements
  j["block_state"]=placements[q]
 for q,r in records.items():assert q in placements and base(placements[q])==r["type"],("typed final mismatch",q)
 d["block_entities"]=[records[q] for q in sorted(records)]
 d["canonical_typed_validation"]={"prior_records":old,"final_records":len(records),"added_explicit_job_records":len(records)-old,"counts":dict(collections.Counter(x["type"] for x in records.values())),"coordinates_unchanged":True,"status":"planned exact state, runtime inventory adapter pending"}
 return d
if __name__=="__main__":
 p=argparse.ArgumentParser();p.add_argument("--source",type=Path,required=True);p.add_argument("--out",type=Path,required=True);a=p.parse_args();d=normalize(json.loads(a.source.read_text()));d["canonical_typed_validation"]["source_sha256"]=hashlib.sha256(a.source.read_bytes()).hexdigest();a.out.write_text(json.dumps(d,indent=2,sort_keys=True)+"\n");print(d["canonical_typed_validation"])
