#!/usr/bin/env python3
"""Reproducible ZIP/JAR packer: no timestamps or local host paths."""
import hashlib,sys,zipfile
from pathlib import Path
target=Path(sys.argv[1]);target.parent.mkdir(parents=True,exist_ok=True);seen=set()
with zipfile.ZipFile(target,"w",zipfile.ZIP_DEFLATED) as z:
 for base in map(Path,sys.argv[2:]):
  for f in sorted(base.rglob("*")):
   if not f.is_file():continue
   n=f.relative_to(base).as_posix()
   if n in seen:raise ValueError("duplicate JAR entry "+n)
   seen.add(n);i=zipfile.ZipInfo(n,(1980,1,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,f.read_bytes())
print(target.name,hashlib.sha256(target.read_bytes()).hexdigest())
