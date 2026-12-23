"""Portable mainland variant using actual public native profiles.
No specific-world coordinate patch, no mandatory bridge/rural region.
Reports failures and exact program counts; only passing complete surveyed
urban core is eligible for a native test. No local native builds."""
import argparse,collections,json,pathlib,traceback
from gentle_site17 import read_profile
from irregular_graph19 import run as graph
from irregular_parcels_general33 import pack
from irregular_public_general32 import run as civic
from planned_terrain27 import solve
from city_geometry import canonical,sha
def main():
 p=argparse.ArgumentParser();p.add_argument('--profile',type=pathlib.Path,required=True);p.add_argument('--site-report',type=pathlib.Path,required=True);p.add_argument('--graph',type=pathlib.Path);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
 S=read_profile(a.profile);r=json.loads(a.site_report.read_text());assert S['digest']==r['source_profile_sha256'];a.out.mkdir(exist_ok=False)
 A={'world_seed':S['world_seed'],'source_profile_sha256':S['digest'],'program_counts':{},'qualification':False}
 try:
  g=json.loads(a.graph.read_text()) if a.graph else graph(S,r['best_score_site']);assert g['source_profile_sha256']==S['digest'];(a.out/'graph.json').write_bytes(canonical(g));print('roads',len(g['road_columns']),flush=True)
  m=pack(S,g);(a.out/'main.json').write_bytes(canonical(m));A['program_counts']=m['plot_counts'];print('plots',m['plot_counts'],flush=True)
  # All connected native routes and exact selected plots. This variant
  # intentionally does not force a rural district over water.
  rural={'plots':[],'road_columns':m['road_columns'],'stair_reservations':g['stair_reservations'],'bridge':{'deck_columns':[],'deck_y':63,'piles':[]}}
  d=civic(S,m,rural);(a.out/'proof.json').write_bytes(canonical(d));A['plaza_reserved']=bool(d['plaza'])
  if d['plaza']:
   G,grade=solve(S,d,width=48,max_delta=16);(a.out/'grade-audit.json').write_bytes(canonical(grade));A['grade']=grade
   if G:
    G.update(source_profile_sha256=S['digest'],source_proof_sha256=sha(canonical(d)));(a.out/'grade-proposal.json').write_bytes(canonical(G))
    A['qualification']=len(d['plots'])>=60 and A['program_counts'].get('home',0)>=50 and A['program_counts'].get('civic',0)>=10
    A['reason']='terrain feasibility plus program; 50-home program met, native and structures still separate' if A['qualification'] else 'grade pass, requested program incomplete'
   else:A['reason']='global planned terrain failure; do not emit'
  else:A['reason']='no feasible civic plaza reservation'
 except Exception as e:A['reason']=type(e).__name__+': '+str(e);traceback.print_exc()
 (a.out/'audit.json').write_bytes(canonical(A));print(json.dumps(A,indent=2))
if __name__=='__main__':main()
