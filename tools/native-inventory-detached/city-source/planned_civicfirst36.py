"""Civic-first reserve public square prior to housing placement.
Fixed source grade budget, no targeted coordinate changes."""
import argparse,json,pathlib,collections
from gentle_site17 import read_profile
from irregular_graph19 import run as graph
from irregular_public_civicfirst35 import run as civic
from irregular_parcels_compact36 import pack
from planned_terrain27 import solve
from city_geometry import rect,canonical,sha
def main():
 p=argparse.ArgumentParser();p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--site-report',type=pathlib.Path,required=True);p.add_argument('--graph',type=pathlib.Path);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
 S=read_profile(a.profile);site=json.loads(a.site_report.read_text());assert S['digest']==site['source_profile_sha256'];a.out.mkdir(exist_ok=False)
 g=json.loads(a.graph.read_text()) if a.graph else graph(S,site['best_score_site']);assert g['source_profile_sha256']==S['digest']
 (a.out/'graph.json').write_bytes(canonical(g))
 r={'plots':[],'road_columns':g['road_columns'],'stair_reservations':g['stair_reservations'],'bridge':{'deck_columns':[],'deck_y':63,'piles':[]}}
 prelim=civic(S,{'site':g['site'],'plots':[]},r);(a.out/'pre-reservation.json').write_bytes(canonical(prelim))
 A={'source_profile_sha256':S['digest'],'world_seed':S['world_seed'],'stage':'civic-first regional terrain program','qualification':False,'plaza_reserved':bool(prelim['plaza'])}
 if prelim['plaza']:
  reserve={**g,'road_columns':prelim['road_columns'],'reserved_plaza':prelim['plaza']}
  m=pack(S,reserve);(a.out/'main.json').write_bytes(canonical(m));A['program_counts']=m['plot_counts'];print('plots',m['plot_counts'],flush=True)
  P=set();G={(x,z):y for x,z,y in prelim['grade_support_columns']};Q=rect(prelim['plaza']['bounds'])
  for b in m['plots']:
   M=rect(b['bounds']);assert not M&(P|Q);P|=M;G.update({q:b['ground_y'] for q in M})
  R={(x,z):y for x,z,y in m['road_columns']};assert not set(R)&(P|Q)
  for b in m['plots']:
   assert all(R[tuple(q)]==b['ground_y'] for q in b['exterior_landing'])
  parks=[b for b in prelim['parks'] if not set(map(tuple,b['cells']))&(P|set(R))]
  d={**prelim,'plots':m['plots'],'road_columns':m['road_columns'],'grade_support_columns':[[x,z,y] for (x,z),y in sorted(G.items())],'parks':parks}
  (a.out/'proof.json').write_bytes(canonical(d));F,A0=solve(S,d,width=48,max_delta=16);A['grade']=A0;(a.out/'grade-audit.json').write_bytes(canonical(A0))
  if F:
   F.update(source_profile_sha256=S['digest'],source_proof_sha256=sha(canonical(d)));(a.out/'grade-proposal.json').write_bytes(canonical(F))
  A['qualification']=bool(F and A['program_counts'].get('home',0)>=50 and A['program_counts'].get('civic',0)>=10)
  A['reason']='complete 50-home terrain program, native structures pending' if A['qualification'] else 'grade or program incomplete; no native emit'
 else:A['reason']='no qualifying plaza prior to parcel pack'
 (a.out/'audit.json').write_bytes(canonical(A));print(json.dumps(A,indent=2))
if __name__=='__main__':main()
