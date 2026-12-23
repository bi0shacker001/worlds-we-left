"""Deterministic whole-feature placement after final terrain (loader neutral, no live edits).
Only an independently evidenced complete footprint can be accepted. Connected native donor
clusters are a conservative current adapter, not proof of original registry placement boundaries.
"""
from dataclasses import dataclass,field as dc_field
from collections import defaultdict
from types import MappingProxyType
import hashlib,json,math,re
from collections import deque
P=tuple[int,int,int]
def sha(obj):return hashlib.sha256(json.dumps(obj,separators=(',',':'),sort_keys=True).encode()).hexdigest()
@dataclass(frozen=True)
class Cell:
 x:int;y:int;z:int;state:str
 @property
 def p(self):return self.x,self.y,self.z
@dataclass(frozen=True)
class Footprint:
 id:str
 registry_id:str
 provenance_sha256:str
 cells:tuple[Cell,...]
 supports:tuple[P,...] # exact bottom supporting terrain blocks, not stem/root cells
 complete:bool
 intentional_floating:bool=False
 coverage_complete:bool=True
 requires_typed_adapter:bool=False
 def __post_init__(self):
  if not self.id or ':' not in self.registry_id or len(self.provenance_sha256)!=64 or not self.cells or len({c.p for c in self.cells})!=len(self.cells):
   raise ValueError('invalid immutable whole feature')
@dataclass(frozen=True)
class Outcome:
 id:str;status:str;reason:str
 source_omit:tuple[Cell,...]=()
 final_cells:tuple[Cell,...]=()
 vertical_shift:int=0
 replacement_template:str|None=None
@dataclass(frozen=True)
class Field:
 seed:int
 donor_ground:dict[tuple[int,int],int]
 final_ground:dict[tuple[int,int],int]
 reserved_columns:set[tuple[int,int]]
 occupied:set[P]
 wet_columns:set[tuple[int,int]]
 fresh_columns:set[tuple[int,int]]
 allowed_floating_ids:set[str]
 apron_distance:dict[tuple[int,int],float]=dc_field(default_factory=dict)
 apron_width:int=48
 template_pool:tuple[Footprint,...]=()
 managed_nonapron_columns:set[tuple[int,int]]=dc_field(default_factory=set)
 fresh_native_nonplacement:bool=False
 preserve_feature_ids:set[str]=dc_field(default_factory=set)
 def __post_init__(self):
  for n in ("donor_ground","final_ground","apron_distance"):object.__setattr__(self,n,MappingProxyType(dict(getattr(self,n))))
  for n in ("reserved_columns","occupied","wet_columns","fresh_columns","allowed_floating_ids","managed_nonapron_columns","preserve_feature_ids"):object.__setattr__(self,n,frozenset(getattr(self,n)))
  object.__setattr__(self,"template_pool",tuple(self.template_pool))
  if self.apron_width<1 or self.apron_width>512:raise ValueError("invalid apron width")
 def ground(self,p):
  x,_,z=p
  return self.final_ground.get((x,z),self.donor_ground.get((x,z)))
 def surface_band(self,p):
  x,y,z=p;k=x,z;old=self.donor_ground.get(k);new=self.ground(p)
  return old is not None and new is not None and y>=min(old,new)-3
 def terrain_impacted(self,p):
  x,_,z=p;k=(x,z)
  return p in self.occupied or self.surface_band(p) and (k in self.reserved_columns or k in self.wet_columns or self.donor_ground.get(k)!=self.ground(p))
 def apron_column(self,p):return 0<=self.apron_distance.get((p[0],p[2]),self.apron_width)<self.apron_width
 def in_apron(self,p):
  return self.surface_band(p) and self.apron_column(p)
 def impacted(self,p):return self.terrain_impacted(p) or self.in_apron(p)
def _smooth(t):return t*t*(3-2*t)
def _unit(seed,*parts):return int(sha([seed,*parts])[:16],16)/2**64
def organic_weight(seed,x,z,d,width):
 """Exact native endpoint; smooth low-frequency seed-stable organic modulation."""
 if d<=0:return 0.0
 if d>=width:return 1.0
 period=12;ix=x//period;iz=z//period;fx=_smooth((x-ix*period)/period);fz=_smooth((z-iz*period)/period)
 def n(a,b):return 2*_unit(seed,'apron-value-noise-v1',a,b)-1
 a=n(ix,iz)*(1-fx)+n(ix+1,iz)*fx;b=n(ix,iz+1)*(1-fx)+n(ix+1,iz+1)*fx
 noise=a*(1-fz)+b*fz;t=d/width
 u=max(0.0,min(1.0,t+0.12*noise*math.sin(math.pi*t)))
 return _smooth(u)
def density_and_size(field,f):
 root=min(f.supports);x,y,z=root;d=field.apron_distance.get((x,z),field.apron_width)
 w=organic_weight(field.seed,x,z,d,field.apron_width)
 large='tree' in f.registry_id or 'mushroom' in f.registry_id
 # Smaller undergrowth stays comparatively common; native density exactly 1 at edge.
 min_density=0.24 if large else 0.58
 return min_density+(1-min_density)*w,4+math.floor(16*w),2+math.floor(8*w),d
def species(f):
 names=[c.state.split('[',1)[0] for c in f.cells]
 return next((n for n in names if n.endswith('_log') or n.endswith('_mushroom_block')),f.registry_id)
def dimensions(f):
 if not f.supports:return 999,999
 x,y,z=min(f.supports);return max(c.y-y for c in f.cells),max(max(abs(c.x-x),abs(c.z-z)) for c in f.cells)
def template_options(f,pool,field,h,r):
 matches=[]
 for t in pool:
  if not t.complete or len(t.supports)!=1 or t.intentional_floating or t.registry_id!=f.registry_id or species(t)!=species(f):continue
  th,tr=dimensions(t)
  if th<=h and tr<=r:matches.append(t)
 return sorted(matches,key=lambda t:sha([field.seed,'apron-template-v1',f.id,t.id]))
def qualify_foliage(cells):
 """Newly placed complete footprint receives correct native leaf distance, not stale donor state."""
 logs={c.p for c in cells if c.state.split('[',1)[0].endswith(('_log','_wood'))}
 leaves={c.p:c for c in cells if c.state.split('[',1)[0].endswith('_leaves')}
 if not leaves:return tuple(cells)
 dist={};q=deque()
 def adjacent(p):
  x,y,z=p;return ((x+1,y,z),(x-1,y,z),(x,y+1,z),(x,y-1,z),(x,y,z+1),(x,y,z-1))
 for p in logs:
  for n in adjacent(p):
   if n in leaves and n not in dist:dist[n]=1;q.append(n)
 while q:
  p=q.popleft()
  if dist[p]>=6:continue
  for n in adjacent(p):
   if n in leaves and n not in dist:dist[n]=dist[p]+1;q.append(n)
 if set(leaves)!=set(dist):return None
 return tuple(Cell(c.x,c.y,c.z,re.sub(r'distance=[0-9]+','distance='+str(dist[c.p]),c.state)) if c.p in leaves else c for c in cells)
def plan(features:list[Footprint],field:Field)->list[Outcome]:
 """Never writes blocks. Frozen whole decisions, independent of chunk request or input order.
 A rejection omits the entire source footprint only for a proven fresh generation envelope.
 An unresolved/old/unknown candidate has NO omission or placement authority.
 """
 if len({f.id for f in features})!=len(features):raise ValueError('duplicate feature')
 used=set(field.occupied);out=[]
 # Reserve native untouched and deferred/protected entire footprints before arbitration.
 # A later candidate cannot collide with a preserved native feature merely due processing order.
 def impacted(f):return any(field.impacted(c.p) for c in f.cells) or any(field.impacted(p) for p in f.supports)
 def crosses(f):return field.apron_distance and any(field.in_apron(c.p) for c in f.cells) and any((c.x,c.z) not in field.fresh_columns or not field.apron_column(c.p) and (c.x,c.z) not in field.managed_nonapron_columns for c in f.cells)
 def straddling_safe(f):return crosses(f) and not any(field.terrain_impacted(c.p) for c in f.cells) and not any(field.terrain_impacted(p) for p in f.supports)
 def eligible_source_nonplacement(f):
  return field.fresh_native_nonplacement and f.coverage_complete and f.registry_id.startswith("wwl:inferred_native_") and not f.intentional_floating and f.registry_id not in field.allowed_floating_ids and not crosses(f) and all((c.x,c.z) in field.fresh_columns for c in f.cells) and all((x,z) in field.fresh_columns for x,y,z in f.supports)
 def deferred(f):return (crosses(f) or f.intentional_floating or f.registry_id in field.allowed_floating_ids or ((f.requires_typed_adapter or not f.complete or not f.supports) and not eligible_source_nonplacement(f)) or any((c.x,c.z) not in field.fresh_columns for c in f.cells) or any((x,z) not in field.fresh_columns for x,y,z in f.supports))
 for f in features:
  if not impacted(f) or deferred(f) or f.id in field.preserve_feature_ids:used.update(c.p for c in f.cells)
 ordered=sorted(features,key=lambda f:(sha([field.seed,f.registry_id,f.id]),f.id))
 for f in ordered:
  src=tuple(sorted(f.cells,key=lambda c:c.p))
  # Global terrain solver can reserve exact native donor ground under a complete
  # edge-straddling feature. This takes precedence over the cosmetic taper.
  if f.id in field.preserve_feature_ids:
   if any(field.terrain_impacted(c.p) for c in src) or any(field.terrain_impacted(p) for p in f.supports):
    out.append(Outcome(f.id,'defer-boundary','native preservation pin conflicts with final terrain'));continue
   out.append(Outcome(f.id,'preserve-native','exact native outer feature reservation'));continue
  # A wholly untouched proven wild feature remains its native placement, no edits or replays.
  if not impacted(f) or straddling_safe(f):
   out.append(Outcome(f.id,'preserve-native','no final terrain/reservation intersection or stable straddling outer edge'));continue
  if crosses(f):
   out.append(Outcome(f.id,'defer-boundary','impacted feature straddles exact native outer envelope; resolve terrain/feature conflict globally, never clip'));continue
  # A floating registered feature is never judged unsupported or removed by this vegetation policy.
  if f.intentional_floating or f.registry_id in field.allowed_floating_ids:
   out.append(Outcome(f.id,'defer-protected','registered intentional floating feature requires explicit native preservation'));continue
  if f.requires_typed_adapter or not f.complete or not f.supports or any((c.x,c.z) not in field.fresh_columns for c in src) or any((x,z) not in field.fresh_columns for x,y,z in f.supports):
   if eligible_source_nonplacement(f):
    # This is a NEW world source-plan decision, not removal of any existing blocks/entities.
    # Known complete native vanilla foliage without qualified support/typed placement is
    # never instantiated; intentional registered structures and unknown regions remain deferred.
    out.append(Outcome(f.id,'reject-whole','fresh native source feature not instantiated: unsupported locator/typed adapter',src));continue
   out.append(Outcome(f.id,'defer-unknown','incomplete source footprint or old/unknown coverage; no write/omit authorization'));continue
  # All original supporting terrain positions must be known and coherent. If any root would
  # require a different shift, reject the whole footprint rather than stretch or clip it.
  deltas=[]
  for p in f.supports:
   x,y,z=p;k=x,z;old=field.donor_ground.get(k);new=field.ground(p)
   if old is None or new is None or y!=old or k in field.wet_columns or k in field.reserved_columns:
    deltas=None;break
   deltas.append(new-old)
  if deltas is None or len(set(deltas))!=1:
   out.append(Outcome(f.id,'reject-whole','final terrain cannot support complete source cluster',src));continue
  dy=deltas[0];dest=tuple(Cell(c.x,c.y+dy,c.z,c.state) for c in src);replacement=None
  density,max_h,max_r,distance=density_and_size(field,f)
  if field.apron_distance and distance<field.apron_width and _unit(field.seed,'apron-density-v1',f.id,min(f.supports))>=density:
   out.append(Outcome(f.id,'reject-whole','deterministic fresh apron density thinning',src));continue
  if field.apron_distance and distance<field.apron_width and ('tree' in f.registry_id or 'mushroom' in f.registry_id):
   h,r=dimensions(f)
   if h>max_h or r>max_r:
    choices=template_options(f,field.template_pool,field,max_h,max_r)
    if not choices:
     out.append(Outcome(f.id,'reject-whole','oversized near-edge feature; no complete suitable native template',src));continue
    tx,ty,tz=min(f.supports);t=choices[0];sx,sy,sz=t.supports[0];new=field.ground((tx,ty,tz))
    dest=tuple(Cell(c.x+tx-sx,c.y+new-sy,c.z+tz-sz,c.state) for c in t.cells);replacement=t.id
  dest=qualify_foliage(dest)
  if dest is None:
   out.append(Outcome(f.id,'reject-whole','complete new foliage fails own log support',src));continue
  bad=False
  for c in dest:
   k=c.x,c.z;g=field.ground(c.p)
   if (field.apron_distance and distance<field.apron_width and not field.in_apron(c.p)) or k not in field.fresh_columns or g is None or c.y<=g or c.y< -64 or c.y>319 or k in field.reserved_columns or k in field.wet_columns or c.p in used:
    bad=True;break
  if bad:
   out.append(Outcome(f.id,'reject-whole','complete translated footprint conflicts with final ground/reservation/accepted feature',src));continue
  # Commit is a pure reservation: no subset enters used before all destination cells pass.
  used.update(c.p for c in dest)
  out.append(Outcome(f.id,'place-whole','all roots and complete footprint qualified against final terrain',src,dest,dy,replacement))
 return sorted(out,key=lambda o:o.id)
def chunk_slices(outcomes):
 chunks=defaultdict(lambda:{'omit_native':[],'place_features':[]})
 for o in outcomes:
  for c in o.source_omit:
   chunks[f'{c.x//16},{c.z//16}']['omit_native'].append([c.x%16,c.y,c.z%16,c.state,o.id])
  for c in o.final_cells:
   chunks[f'{c.x//16},{c.z//16}']['place_features'].append([c.x%16,c.y,c.z%16,c.state,o.id])
 return {k:v for k,v in sorted(chunks.items())}
