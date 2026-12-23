#!/usr/bin/env python3
"""Rebind independently grade-passed subset to exact absolute block compiler.
No native volume eligibility or build claim.
"""
import argparse,json
from pathlib import Path
from parcel_features11 import building,rect,SIDE,digest
from irregular_features12 import farm
from emit_parcels13 import run,canon
def core(proof,grade,audit,out,clearheight):
 P=json.loads(proof.read_text());Q=json.loads(grade.read_text());A=json.loads(audit.read_text())
 assert A['qualification'] is True and A['global_incompatible_column_count']==0 and A['source_profile_sha256']==P['source_profile_sha256']
 G={(x,z):y for x,z,y in Q['columns']};R={(x,z):y for x,z,y in Q['road_columns']};p0={p['name']:p for p in P['plots']}
 assert set(p0)=={p['name'] for p in Q['plots']}
 B=[];F=[];coverage=set()
 for p in Q['plots']:
  old=p0[p['name']];assert old['bounds']==p['bounds'] and old['gate_or_door']==p['gate_or_door']
  mask=rect(p['bounds']);g=p['ground_y'];assert not mask&coverage and all(G[q]==g for q in mask);coverage|=mask
  dx,dz=SIDE[p['entrance_side']]
  assert all(R[x+dx,z+dz]==g for x,z in p['gate_or_door'])
  if p['kind'] in ('home','civic'):B.append(building(p,P['world_seed'],clearheight,p.get('storeys',2),g))
  else:F.append(farm(p,P['world_seed']))
 out.mkdir(exist_ok=False);combined={**P,'plots':Q['plots'],'grade_support_columns':[[x,z,y] for (x,z),y in sorted(G.items())],'road_columns':Q['road_columns'],'source_grade_proposal_sha256':digest(grade),'source_grade_audit_sha256':digest(audit),'qualification':False}
 c=out/'core-layout.json';c.write_bytes(canon(combined))
 features={'source_combined_sha256':digest(c),'source_public_sha256':digest(c),'world_seed':P['world_seed'],'native_volume_eligibility':False,'buildings':B,'farms':F}
 f=out/'feature-reservations.json';f.write_bytes(canon(features))
 run(f,c,out/'emitted')
if __name__=='__main__':
 p=argparse.ArgumentParser()
 for n in ('proof','grade','audit','out'):p.add_argument('--'+n,type=Path,required=True)
 p.add_argument('--clear-floor-height',type=int,default=3);a=p.parse_args();core(a.proof,a.grade,a.audit,a.out,a.clear_floor_height)
