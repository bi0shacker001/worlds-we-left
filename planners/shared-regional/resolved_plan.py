"""Immutable resolved whole-city 3D plan, before any chunk generation."""
import collections
from citygen import rows,cells,rect,adj
from test_organic_layout import quality
from audit_surface import audit
def resolve(layout,report,commands,layers,biome=None):
 grade=report['ground_block_y'];seed=report['seed']
 q=quality(layout,report,commands);a=audit(layout,report,commands)
 if q['tree_failures'] or q['width_failures'] or q['route_centerline_reversals'] or a['entry_failures'] or a['road_failures']:raise ValueError('resolved city quality audit failed')
 road=set().union(*(layers[k] for k in ('major','major_edge','minor','minor_edge')))
 seen={next(iter(road))};todo=list(seen)
 while todo:
  for n in adj(todo.pop()):
   if n in road and n not in seen:seen.add(n);todo.append(n)
 if seen!=road:raise ValueError('disconnected road')
 groups={k:set(map(tuple,layout[k])) for k in ('primary_core','primary_edge','minor_core','minor_edge')}
 lookup={}
 for k in ('minor_edge','minor_core','primary_edge','primary_core'):
  for p in groups[k]:lookup[p]=k
 majors={p['name'] for p in layout['paths'][:9]};material=collections.Counter()
 for p in layout['paths']:
  core='primary_core' if p['name'] in majors else 'minor_core';edge='primary_edge' if core=='primary_core' else 'minor_edge'
  path=list(map(tuple,p['anchors']))
  for i in range(2,len(path)-2):
   a0,q0,b=path[i-1:i+2];dx=q0[0]-a0[0];dz=q0[1]-a0[1]
   if (b[0]-q0[0],b[1]-q0[1])!=(dx,dz) or (a0[0]-path[i-2][0],a0[1]-path[i-2][1])!=(dx,dz) or (path[i+2][0]-b[0],path[i+2][1]-b[1])!=(dx,dz):continue
   x,z=q0;pts=[(x+j,z) for j in (-1,0,1,2)] if dz else [(x,z+j) for j in (-1,0,1,2)]
   values=[lookup.get(t) for t in pts];material['straight_sections']+=1
   if values==[edge,core,core,edge]:material['exact_core_edge_matches']+=1
   elif None in values:material['holes']+=1
   else:material['joined_route_or_overlap_sections']+=1
 if material['holes']:raise ValueError('road cross-section holes')
 # Independently search every route for one-block lateral excursions returning
 # to its previous axis within 12 cells. These are the exact broken elbows
 # reported during playtest, not normal diagonal stepped curves.
 doglegs=[]
 for p in layout['paths']:
  anchors=list(map(tuple,p['anchors']))
  for i,a0 in enumerate(anchors[:-2]):
   for j in range(min(len(anchors)-1,i+12),i+2,-1):
    b=anchors[j]
    if not(a0[0]==b[0] or a0[1]==b[1]) or a0==b:continue
    axis=0 if a0[0]==b[0] else 1;along=1-axis
    if any(abs(v[axis]-a0[axis])>1 for v in anchors[i:j+1]):continue
    if j-i-abs(a0[along]-b[along])!=2:continue
    direction=1 if b[along]>a0[along] else -1;v=[q[along]*direction for q in anchors[i:j+1]]
    if any(x>y for x,y in zip(v,v[1:])):continue
    doglegs.append((p['name'],a0,b));break
 islands={q for p in road for q in adj(p) if q not in road and all(n in road for n in adj(q))}
 if islands:raise ValueError('enclosed grass islands inside road union')
 p_records=[];occupied=set()
 for p in layout['plots']:
  footprint=cells(p['cells']) if 'cells' in p else rect(p['bounds'])
  if footprint&occupied or footprint&road:raise ValueError('plot overlap')
  occupied|=footprint
  n=p.get('aboveground_storeys',p['storeys'])
  p_records.append({'name':p['name'],'kind':p['kind'],'style':p.get('style'),'envelope':layout.get('parcel_envelopes',{}).get(p['name'],p['bounds']),'footprint_bounds':p['bounds'],'footprint_rows':list(rows(footprint)),'ground_y':grade,'feet_y':grade+1,'aboveground_storeys':n,'floor_schedule':[grade+6*i for i in range(n)] if p['kind'] in ('home','civic') else [],
   'door_or_gate':[{'position':[x,grade+1,z],'facing':p['entrance_side']} for x,z in p['gate_or_door']],
   'courtyard_bounds':p.get('courtyard_bounds'),'roof_palette':p.get('roof_palette'),'roof_style':p.get('roof_style'),
   'belowground_status':'reserved; separate downward plan not activated'})
 # The authoritative biome plan occupies all quart columns intersecting actual
 # preparation/structure coverage, at every vertical quart. Vanilla quart
 # granularity can include at most three additional horizontal blocks.
 biome_columns=set()
 for v in layers.values():biome_columns|={(x//4,z//4) for x,z in v}
 ops=[]
 for line in commands:
  v=line.split();x,y,z=map(int,v[1:4]);X,Y,Z=map(int,v[4:7]) if v[0]=='fill' else (x,y,z)
  ops.append([x,y,z,X,Y,Z,v[-1]])
  biome_columns|={(qx,qz) for qx in range(x//4,X//4+1) for qz in range(z//4,Z//4+1)}
 return {'schema_version':1,'generator_version':'wwl-generation-engine/0.1.0','world_seed':seed,'city_name':'Firstlight','city_bounds':layout['bounds'],'natural_reserve_bounds':[-362,137,228,477],
  'terrain':{'city_ground_y':grade,'city_feet_y':grade+1,'foundation':'dirt, grade−3..grade−1','road_lawn_delta_blocks':0,'harbor_water_surface_y':grade,'transition':{'width_blocks':48,'status':'runtime adapter interim; final donor profile required for frozen full-world transition','reserve_has_no_city_operations':True},'column_layers':{k:list(rows(v)) for k,v in layers.items()}},
  'district_layout':{'street_graph':layout['paths'],'street_materials':{'major_core':'polished_andesite','major_edges':'stone_bricks','minor_core':'coarse_dirt','minor_edges':'gravel'},'cross_section_rule':'1 edge + 2 core + 1 edge; merges use major precedence','plots':p_records,'square':layout['plaza_bounds'],'market':layout['town_square']['market_bounds'],'amenities':layout['town_square']['amenities']},
  'trees':[{'species':s,'root_block':[x,y-1,z],'trunk_base':[x,y,z],'height':h,'crown_radius':2,'ground_y':grade} for x,y,z,s,h in report['trees']],
  'wall':{'centerline_cells':layout['wall'],'gates':layout['gates'],'tower_centers':report['towers'],'rampart_access':report['rampart_access'],'deck_y':grade+7},
  'belowground_reservations':{'store':layout['town_square']['department_store']['catacomb_link'],'shafts':layout['shafts'],'portal_anchors':layout['portal_anchors'],'status':'planned connection reservations; underground construction and functional lifecycle must be validated separately'},
  'functional_lifecycle':{'status':'typed village stage not yet validated, excluded from native surface artifact','villagers_spawned':False,'loot_generated':False},
  'biome':{'id':biome,'quart_columns':sorted(biome_columns),'vertical_quart_min':-16,'vertical_quart_max':79,'policy':'any prepared or operation column touching 4x4 quart; outside quarts native; ≤3 block resolution spill'},'volume_operations':ops,'volume_order':'absolute inclusive boxes [x1,y1,z1,x2,y2,z2,canonical block_state]; last writer wins; split into chunks after freeze',
  'quality':{'connected_road_columns':len(seen),'material_cross_section_counts':dict(material),'short_lateral_doglegs':len(doglegs),'enclosed_grass_islands':len(islands),'entry_checks':a['entry_checks'],'road_failures':len(a['road_failures']),'straight_width_checks':q['straight_width_checks'],'width_failures':len(q['width_failures']),'tree_support_trunk_checks':q['tree_support_and_trunk_checks'],'tree_failures':len(q['tree_failures']),'route_reversals':len(q['route_centerline_reversals']),'building_coverage_blocks':q['building_coverage_blocks'],'plot_count':len(p_records)}}
