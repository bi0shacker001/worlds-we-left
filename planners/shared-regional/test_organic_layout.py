"""Current organic plan regression: width, terrain/trees, landmark geometry."""
import collections,json,pathlib,statistics,unittest,bisect
from organic_city import make_plan
from plan_city import validate
from citygen import generate
from audit_surface import audit
from cityops import parse
ROOT=pathlib.Path(__file__).parent
def quality(d,r,commands):
 road={tuple(q) for k in ('primary_core','primary_edge','minor_core','minor_edge') for q in d[k]}
 widths=0;missing=[];reversals=[]
 for p in d['paths']:
  path=list(map(tuple,p['anchors']))
  for i in range(1,len(path)-1):
   a,q,b=path[i-1:i+2];dx=q[0]-a[0];dz=q[1]-a[1];ex=b[0]-q[0];ez=b[1]-q[1]
   if (dx,dz)==(-ex,-ez) and (dx or dz):reversals.append((p['name'],q))
   if (ex,ez)!=(dx,dz) or abs(dx)+abs(dz)!=1:continue
   x,z=q;cross={(x+j,z) for j in (-1,0,1,2)} if dz else {(x,z+j) for j in (-1,0,1,2)}
   widths+=1
   if not cross<=road:missing.append((p['name'],q,sorted(cross-road)))
 grade=r['ground_block_y'];expect={}
 for x,y,z,s,h in r['trees']:
  expect[x,y-1,z]='minecraft:grass_block'
  for off in range(h):expect[x,y+off,z]=f'minecraft:{s}_log'
  expect[x,y+h,z]=f'minecraft:{s}_leaves'
 by=collections.defaultdict(list)
 for x,y,z in expect:by[z].append((x,y))
 for z in by:by[z].sort()
 final={}
 for cmd in commands:
  x,y,z,X,Y,Z,b=parse(cmd)
  for zz in range(z,Z+1):
   xs=by.get(zz,[]);s=bisect.bisect_left(xs,(x,-100));e=bisect.bisect_right(xs,(X,400))
   for xx,yy in xs[s:e]:
    if y<=yy<=Y:final[xx,yy,zz]=b.split('[')[0]
 errors=[(p,b,final.get(p,'minecraft:air')) for p,b in expect.items() if final.get(p,'minecraft:air')!=b]
 coverage=sum((p['bounds'][1]-p['bounds'][0]+1)*(p['bounds'][3]-p['bounds'][2]+1) for p in d['plots'] if p['kind'] in ('home','civic'))
 return {'grade_y':grade,'feet_y':grade+1,'road_lawn_delta_blocks':r['road_lawn_delta_blocks'],'straight_width_checks':widths,'width_failures':missing,'route_centerline_reversals':reversals,'tree_support_and_trunk_checks':len(expect),'tree_failures':errors,'building_coverage_blocks':coverage,'reserve_bounds':[-362,137,228,477],'transition_policy':'outside city graded independently by native terrain transition, not city roads; reserve excluded from city block masks'}
class OrganicTests(unittest.TestCase):
 def test_current_plan(self):
  source=json.loads((ROOT/'organic-iteration02b-plan'/'layout.json').read_text())
  d=make_plan(8397010567049089709)
  self.assertEqual(json.loads(json.dumps(d)),source)
  self.assertTrue(validate(d)['connected'])
  self.assertEqual(collections.Counter(p['kind'] for p in d['plots']),{'home':58,'civic':24,'pasture':6,'crop':3,'orchard':1})
  r,commands,l=generate(d,8397010567049089709,72)
  self.assertEqual(r['tree_count'],420)
  a=audit(d,r,commands);self.assertFalse(a['entry_failures'] or a['road_failures'])
  q=quality(d,r,commands);self.assertFalse(q['width_failures'] or q['tree_failures'])
  self.assertGreater(q['straight_width_checks'],4000);self.assertLess(q['building_coverage_blocks'],25000)
  print(json.dumps({k:(len(v) if isinstance(v,list) else v) for k,v in q.items()},indent=2))
if __name__=='__main__':unittest.main(verbosity=2)
