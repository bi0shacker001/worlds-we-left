"""Native read-only metadata and detached virtual prefeature terrain comparison; designated clean CI only."""
import hashlib,json,os,pathlib,re,shutil,subprocess,threading,time
assert os.environ.get('GITHUB_ACTIONS')=='true' and os.environ.get('WWL_DESIGNATED_BUILD')=='1'
out=pathlib.Path(os.environ['WWL_NATIVE_OUTPUT']).resolve();assert out.is_relative_to(pathlib.Path(os.environ['RUNNER_TEMP']).resolve())
mode=os.environ['WWL_NATIVE_PROBE'];seed=20261223
profile_targets=[]
def cold_slot(runtime,name,x,z):
 region=runtime/name/'region'/f'r.{x//32}.{z//32}.mca'
 if not region.exists():return None
 with region.open('rb') as f:
  f.seek(4*((x%32)+32*(z%32)));loc=int.from_bytes(f.read(4),'big')
  if not loc:return None
  f.seek((loc>>8)*4096);length=int.from_bytes(f.read(4),'big');assert 0<length<=(loc&255)*4096-4
  return hashlib.sha256(f.read(length)).hexdigest()
def run(label,fingerprint=None,commands=()):
 runtime=out/('runtime-'+label);shutil.copytree(out/'runtime',runtime)
 name='wwl-context-scratch' if mode=='context' else 'wwl-virtual-scratch' if mode in ('detached','profile') else 'registry-scratch'
 assert not (runtime/name).exists() and not (runtime/'plugins').exists()
 plugins=runtime/'plugins';plugins.mkdir();shutil.copyfile(out/'probe.jar',plugins/'probe.jar')
 (runtime/'eula.txt').write_text('eula=true\n')
 (runtime/'server.properties').write_text(f'level-name={name}\nlevel-seed={seed}\nserver-ip=127.0.0.1\nserver-port=25591\ngenerate-structures=false\nallow-nether=false\nview-distance=3\nsimulation-distance=3\nenable-rcon=false\nmax-tick-time=-1\nonline-mode=true\n')
 (runtime/'bukkit.yml').write_text('settings:\n  allow-end: false\n'+('worlds:\n  wwl-virtual-scratch:\n    generator: WWLDetachedTerrainProbe:detached-reference\n' if mode in ('detached','profile') else 'worlds:\n  wwl-context-scratch:\n    generator: WWLContextVirtualProof:virtual-context-scratch\n' if mode=='context' else ''))
 jvm=['java','-Xms512M','-Xmx3G','-XX:ActiveProcessorCount=2']
 if mode in ('detached','profile'):jvm.append('-Dwwl.virtual.scratch=true')
 if mode=='context':jvm.append('-Dwwl.context.disposableVirtual=true')
 if fingerprint:jvm.append('-Dwwl.virtual.registry.sha256='+fingerprint)
 proc=subprocess.Popen(jvm+['-jar','paper.jar','nogui'],cwd=runtime,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
 lines=[]
 def reader():
  for line in proc.stdout:
   lines.append(line)
   if any(v in line for v in ('WWL DETACHED','WWL VIRTUAL PROFILE','WWL_CONTEXT','WWL native registry','Read-only WWL','Done (','ERROR','Exception','Stopping server','Inventory failed','\tat ','Caused by:','declined')):print(line.rstrip(),flush=True)
 th=threading.Thread(target=reader,daemon=True);th.start()
 def wait(sub,start=0,secs=180):
  deadline=time.monotonic()+secs
  while time.monotonic()<deadline:
   if any(sub in l for l in lines[start:]):return
   if any('WWL DETACHED FAILED' in l or 'WWL VIRTUAL PROFILE FAILED' in l or 'WWL_CONTEXT_FAIL' in l or 'Inventory failed closed' in l for l in lines[start:]):raise RuntimeError('qualified native probe failed')
   if proc.poll() is not None:break
   time.sleep(.1)
  raise RuntimeError('timeout '+sub)
 def cmd(s):proc.stdin.write(s+'\n');proc.stdin.flush()
 try:
  wait('Done (',secs=300)
  if mode in ('profile','context'):
   for rule in ('randomTickSpeed 0','doWeatherCycle false','doDaylightCycle false','doMobSpawning false'):cmd('gamerule '+rule)
   start=len(lines);cmd('save-all flush');wait('Saved the game',start,240)
   baseline={p:cold_slot(runtime,name,*p) for p in profile_targets}
   print('PROFILE baseline absent',sum(v is None for v in baseline.values()),'of',len(baseline),flush=True)
  for command,expected in commands:
   start=len(lines);cmd(command);wait(expected,start,180)
 finally:
  if proc.poll() is None:
   cmd('stop')
   try:proc.wait(timeout=90)
   except subprocess.TimeoutExpired:proc.kill();proc.wait();raise
  th.join(timeout=5)
 assert proc.returncode==0
 if mode in ('profile','context'):
  after={p:cold_slot(runtime,name,*p) for p in profile_targets}
  assert baseline==after, 'physical target changed: '+str([p for p in baseline if baseline[p]!=after[p]])
  assert any(v is None for v in baseline.values()),'all targets unexpectedly existed'
  print('PROFILE exact cold target slots unchanged; absent',sum(v is None for v in after.values()))
 return runtime,lines
if mode=='detached':
 _,logs=run('fingerprint',commands=[('wwlvirtual fingerprint','WWL DETACHED REGISTRY FINGERPRINT')])
 matches=[re.search(r'WWL DETACHED REGISTRY FINGERPRINT ([0-9a-f]{64})',line) for line in logs]
 values=[x.group(1) for x in matches if x]
 assert len(values)==1
 fp=values[0]
 # Exact pinned clean public native jar + independently fresh world; bootstrap
 # fingerprint is condition evidence only, not trust for arbitrary registries.
 for label,order in [('forward',[(-32,31),(37,-29)]),('reverse',[(37,-29),(-32,31)])]:
  _,logs=run(label,fp,[(f'wwlvirtual {x} {z}',f'WWL DETACHED FULL {x},{z} native prefeature proof passed') for x,z in order])
  assert sum('WWL DETACHED PASS ' in l for l in logs)==2
 print('Actual clean Paper133 detached versus native pre-feature comparison PASS both target orders; no contextual/feature/full-world claim')
elif mode=='profile':
 fp='063653af24cad54635f980cd3c3584626d7d0d41728363dd33f6a4683a41915d'
 groups=[ [(-22,22),(-21,22),(-20,22),(-19,22)],[(-19,9),(-32,31),(37,-29)] ]
 profile_targets=[p for group in groups for p in group]
 commands=[('wwlvirtual fingerprint','WWL DETACHED REGISTRY FINGERPRINT '+fp)]
 for group in groups:
  commands.append(('wwlvirtualprofile '+' '.join(f'{cx*16+8} {cz*16+8}' for cx,cz in group),f'WWL VIRTUAL PROFILE DONE pairs={len(group)}'))
 runtime,logs=run('virtual-profile',fp,commands)
 if any('WWL VIRTUAL PROFILE FAILED' in l for l in logs):raise RuntimeError('virtual profile failed')
 profiles=[l for l in logs if 'WWL VIRTUAL PROFILE x=' in l]
 assert len(profiles)==sum(map(len,groups))
 print('Actual detached profile PASS, exact target cold-region equality across analytic sampling; dry eligibility separately reported')
elif mode=='context':
 targets=[[-32,31],[-21,22],[200,120],[208,104],[184,216],[256,216],[216,112],[192,80],[208,240],[88,128],[64,152],[96,160],[224,96],[216,96],[64,184],[216,232],[120,112],[232,232],[232,104],[232,216],[136,160],[72,176],[184,248],[248,72],[88,200],[104,200],[168,216],[72,104],[232,96],[184,88],[120,192],[112,120],[240,216],[72,216],[88,224],[176,232],[80,64],[88,248],[248,240],[224,104],[96,192],[136,232],[88,104],[128,160],[216,216],[192,96],[88,120],[232,208],[152,256],[200,88]]
 profile_targets=list({(x+dx,z+dz) for x,z in targets for dx in range(-1,2) for dz in range(-1,2)})
 runtime,logs=run('native-context',commands=[('wwlcontext','WWL_CONTEXT_NATIVE_VIRTUAL_PASS')])
 doc=json.loads((runtime/'plugins/WWLContextVirtualProof/context-virtual-proof.json').read_bytes())
 assert doc['actual_target_seed']==20261223 and doc['old_source_seed']==42 and not doc['write_authorized']
 assert doc['plan']['surfaceEdits']>0 and doc['plan']['caveEdits']>0 and doc['plan']['qualifiedCaveBoundaryMismatches']==0
 print('Actual native detached boundary-first surface + cave conditioning virtual proof PASS, no physical old import or target emission claim')
else:
 runtime,logs=run('inventory',commands=[('wwlregistry registry-scratch','Read-only WWL native registry inventory'),
                                       ('wwlregistry registry-scratch','Read-only WWL native registry inventory')])
 paths=list((runtime/'plugins/WWLNativeRegistryInventory').glob('registry-inventory-*.json'))
 if not paths:paths=list((runtime/'plugins').glob('*/registry-inventory-*.json'))
 assert len(paths)==1
 doc=json.loads(paths[0].read_bytes())
 assert doc['effects_qualified']==False and doc['seed_disclosed']==False and doc['would_generate_or_write']==False
 print('Registry read-only repeat PASS',doc['inventory_sha256'])
 for k in ['placed_features','configured_features','configured_carvers','structures','structure_sets','biomes']:
  rows=doc[k];counts={}
  for item in rows.values():
   c=item.get('stage_classification','NOT_DIRECT_STAGE_CLASSIFIED');counts[c]=counts.get(c,0)+1
  print(k,len(rows),counts)
 print('No native effect certificate inferred')
