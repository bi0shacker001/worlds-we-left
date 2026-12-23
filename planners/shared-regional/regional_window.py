"""Lead-ahead logical planning with bounded feature halo and canonical edge ownership.

No Minecraft chunk requests, writes, or pre-generation. World adapters may
schedule these immutable plan requests before exploration, optionally cache
their results, then read only the local slice on chunk creation.
"""
import math
from shared_world_planner import validate_settings,starting_city,region_city
def expanded(bounds,n):
 x,X,z,Z=bounds;return x-n,X+n,z-n,Z+n
def overlap(a,b):
 x,X,z,Z=a;u,U,v,V=b;return x<=U and X>=u and z<=V and Z>=v
def city_key(c):return (not c.starting,c.city_id)
def halo_limit(settings):
 c=settings['city']
 # Bound footprint ownership; protect planning cost and regional uniqueness.
 return min(128,(c['region_spacing_blocks']-c['size_blocks'])//2-1)
def validate_halo(settings,halo):
 if type(halo)!=int or not 0<=halo<=halo_limit(settings):raise ValueError('feature halo exceeds bounded regional policy')
def cities_in_window(settings,bounds,halo=48):
 s=validate_settings(settings);validate_halo(s,halo)
 if len(bounds)!=4 or bounds[0]>bounds[1] or bounds[2]>bounds[3]:raise ValueError('invalid planning window')
 x,X,z,Z=expanded(bounds,halo+s['city']['size_blocks']);S=s['city']['region_spacing_blocks']
 found={};start=starting_city(s)
 if overlap(expanded(start.bounds,halo),bounds):found[start.city_id]=start
 for rx in range(x//S-1,X//S+2):
  for rz in range(z//S-1,Z//S+2):
   c=region_city(s,rx,rz)
   if c and overlap(expanded(c.bounds,halo),bounds):found[c.city_id]=c
 return sorted(found.values(),key=city_key)
def owner_for_column(settings,x,z,halo=48):
 """Exact deterministic owner at a possibly intersecting feature envelope."""
 candidates=cities_in_window(settings,(x,x,z,z),halo)
 def metric(c):
  x0,X,z0,Z=c.bounds;dx=max(x0-x,0,x-X);dz=max(z0-z,0,z-Z)
  return dx*dx+dz*dz,city_key(c)
 return min(candidates,key=metric).city_id if candidates else None
def shared_edge_owner(region_a,region_b):
 """Canonical unordered neighboring region edge identity and owner."""
 if len(region_a)!=2 or len(region_b)!=2 or sum(abs(u-v) for u,v in zip(region_a,region_b))!=1:raise ValueError('edge requires cardinal neighboring regions')
 a,b=sorted((tuple(region_a),tuple(region_b)))
 return {'edge':(a,b),'owner':a}
def planning_window(settings,cx,cz,radius_chunks,halo=48):
 if type(radius_chunks)!=int or not 0<=radius_chunks<=128:raise ValueError('planning radius must be 0..128 chunks')
 s=validate_settings(settings);validate_halo(s,halo)
 bounds=((cx-radius_chunks)*16,(cx+radius_chunks)*16+15,(cz-radius_chunks)*16,(cz+radius_chunks)*16+15)
 return {'window':bounds,'feature_halo':halo,'city_requests':[{'city_id':c.city_id,'city_bounds':c.bounds,'feature_bounds':expanded(c.bounds,halo),'seed':c.seed,'starting':c.starting} for c in cities_in_window(s,bounds,halo)],
 'contract':'logical requests only; no Minecraft chunks generated; immutable regional identities and shared edge policy'}
def lead_ahead(settings,cx,cz,radius_chunks,context_provider,registry,sampler,cache=None,halo=48):
 from shared_world_planner import plan_logical
 window=planning_window(settings,cx,cz,radius_chunks,halo);plans={}
 for c in cities_in_window(settings,window['window'],halo):
  context=context_provider(c)
  plan=cache.get_or_plan(settings,c,context,registry,sampler) if cache is not None else plan_logical(settings,c,context,registry,sampler)
  plans[c.city_id]=plan
 return window,plans

def local_slice(plans,cx,cz):
 """Read only the requested chunk from previously resolved logical plans.

 Current portable reference covers core city operations; future shared halo
 operations must be collision-resolved into disjoint owner columns before
 they enter this interface. Do not silently choose among overlapping writes.
 """
 from shared_world_planner import chunk_slice
 key=f'{cx},{cz}';owners=[k for k,p in plans.items() if key in p['chunks']]
 if len(owners)>1:raise ValueError(('unresolved overlapping chunk ownership',key,owners))
 if not owners:return {'status':'native-exterior','chunk':key}
 return chunk_slice(plans[owners[0]],cx,cz)
