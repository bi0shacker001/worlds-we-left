"""Geometry-stage acceptance only. Native full profile provenance required.
No state generation or native gameplay claim. Python stdlib."""
import argparse,collections,json,math,pathlib,statistics
from city_geometry import rect,connected,canonical,sha
from terrain_city11 import profile,choose
from secondary_loops11 import augment
def audit(d,H,W):
 R=set(map(tuple,d['road_cells']));plots=d['plots'];P=set();counts=collections.Counter()
 for p in plots:
  c=rect(p['bounds']);assert not c&P;assert not c&R;P|=c;counts[p['kind']]+=1
 assert counts=={'home':58,'civic':24,'crop':3,'orchard':1,'pasture':6}
 assert len(d['parks'])==6 and connected(R)
 for p in d['paths']:
  assert all(abs(x-X)+abs(z-Z)==1 for (x,z),(X,Z) in zip(p['anchors'],p['anchors'][1:])),p['name']
 C=[((p['bounds'][0]+p['bounds'][1])/2,(p['bounds'][2]+p['bounds'][3])/2) for p in plots if p['kind'] in ('home','civic')]
 area=[len(rect(p['bounds'])) for p in plots if p['kind'] in ('home','civic')]
 return {'road_cells':len(R),'plot_counts':dict(counts),'park_count':len(d['parks']),'components':1,'parcel_overlap':0,'median_building_area':statistics.median(area),'median_nearest_building_center':statistics.median(min(math.dist(p,q) for q in C if p!=q) for p in C),'secondary_loops':d['secondary_loop_audit'],'native_wet_fraction':len(W)/len(H),'road_columns_over_native_water':len(R&W),'parcel_columns_over_native_water':len(P&W),'native_height_min':min(H.values()),'native_height_max':max(H.values()),'native_height_stdev':statistics.pstdev(H.values()),'stage':'preliminary geometry only, actual grades/walls/buildings/biome/native-runtime unqualified'}
def main():
 p=argparse.ArgumentParser();p.add_argument('--profiles',nargs='+',type=pathlib.Path,required=True);p.add_argument('--bounds',nargs=4,type=int,default=[-250,249,-300,449]);p.add_argument('--rural-depth',type=int,default=250);p.add_argument('--out',type=pathlib.Path,required=True);p.add_argument('--repeat',action='store_true');a=p.parse_args();a.out.mkdir(exist_ok=False,parents=True)
 report=[];seen=set()
 for f in a.profiles:
  meta=json.loads(f.read_bytes());seed=meta['world_seed'];assert seed not in seen;seen.add(seed)
  H,W,digest,mode=profile(f,a.bounds,seed)
  def build():
   d=choose(a.bounds,seed,H,W,a.rural_depth);d.update(world_seed=seed,terrain_source_sha256=digest,terrain_source_mode=mode,generator_version='wwl-preliminary-terrain-city-v1');return augment(d,H,seed)
  d=build();h=sha(canonical(d));r=audit(d,H,W);r.update(world_seed=seed,source_sha256=digest,plan_sha256=h,repeated=a.repeat)
  if a.repeat:assert sha(canonical(build()))==h,'repeat changed'
  (a.out/f'plan-{seed}.json').write_bytes(canonical(d));report.append(r);print(json.dumps(r,sort_keys=True),flush=True)
 assert len({q['plan_sha256'] for q in report})==len(report)
 (a.out/'geometry-acceptance.json').write_bytes(canonical({'stage':'geometry-only; no production acceptance','profiles':report}))
if __name__=='__main__':main()
