"""Stable signed/unsigned feature seed derivation across loader languages."""
import hashlib,struct
VERSION='wwl-shared-planner/0.2.0'
def derive_seed(world_seed,dimension,city_id,feature,algorithm=VERSION,signed=False):
 if type(world_seed)!=int or not -(1<<63)<=world_seed<(1<<63):raise ValueError('world seed must be signed Java long')
 fields=[algorithm,dimension,city_id,feature]
 if any(not isinstance(x,str) or '\x00' in x for x in fields):raise ValueError('invalid seed domain')
 # Fixed signed 8-byte big endian world seed, followed by NUL-delimited UTF8
 # namespace fields. No Python hash(), no chunk arrival order, no shared RNG.
 payload=b'WWL-SEED\x00'+struct.pack('>q',world_seed)+b'\x00'+b'\x00'.join(x.encode('utf-8') for x in fields)
 return int.from_bytes(hashlib.sha256(payload).digest()[:8],'big',signed=signed)
