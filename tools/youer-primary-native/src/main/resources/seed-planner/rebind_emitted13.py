#!/usr/bin/env python3
"""Bind exact already-compiled parcel state plan to final terrain-confirmed
city layout only after all footprint, road, and grade columns agree."""
import argparse,json,shutil
from pathlib import Path
from emit_parcels13 import canon,sha
from parcel_features11 import digest
def run(src,layout,grade,out):
 old=json.loads((src/'core-layout.json').read_text());L=json.loads(layout.read_text());G=json.loads(grade.read_text())
 assert L['stage']==G['stage']=='terrain-confirmed' and G['source_city_layout_sha256']==digest(layout)
 assert old['world_seed']==L['world_seed'] and old['source_profile_sha256']==G['source_profile_sha256']==L['terrain_source_sha256']
 assert old['plots']==L['plots'] and old['road_columns']==L['road_columns']
 O=json.loads((src/'emitted/parcel-operations.json').read_text());assert O['source_combined_sha256']==digest(src/'core-layout.json')
 T=json.loads((src/'emitted/optional-typed-furnishings.json').read_text());assert T['source_surface_operations_sha256']==digest(src/'emitted/parcel-operations.json')
 gr={(x,z):y for x,z,y in G['columns']};assert all(gr.get((x,z))==y for x,z,y in O['grade_columns'])
 O['source_city_layout_sha256']=digest(layout);O['source_grade_field_sha256']=digest(grade);O['scope']='terrain-confirmed parcel geometry; native volume and feature eligibility still pending'
 O['audit']['final_terrain_compare_columns']=len(O['grade_columns']);O['audit']['terrain_grade_exact']=True
 ob=canon(O);T['source_surface_operations_sha256']=sha(ob);tb=canon(T)
 out.mkdir(exist_ok=False);(out/'parcel-operations.json').write_bytes(ob);(out/'optional-typed-furnishings.json').write_bytes(tb)
 a={'layout_sha256':digest(layout),'grade_sha256':digest(grade),'source_parcel_operations_sha256':digest(src/'emitted/parcel-operations.json'),'surface_operations_sha256':sha(ob),'optional_typed_sha256':sha(tb),'exact_parcel_grade_columns':len(O['grade_columns']),'plots_exact':True,'roads_exact':True,'native_eligibility':False}
 (out/'rebind-audit.json').write_bytes(canon(a));print(a)
if __name__=='__main__':
 p=argparse.ArgumentParser()
 for n in ('source','layout','grade','out'):p.add_argument('--'+n,type=Path,required=True)
 a=p.parse_args();run(a.source,a.layout,a.grade,a.out)
