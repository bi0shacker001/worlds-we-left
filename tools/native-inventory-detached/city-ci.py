"""Actual public native city acceptance, isolated CI world only."""
import hashlib,json,os,pathlib,re,shutil,subprocess,threading,time,sys
assert os.environ.get('GITHUB_ACTIONS')=='true' and os.environ.get('WWL_DESIGNATED_BUILD')=='1'
out=pathlib.Path(os.environ['WWL_NATIVE_OUTPUT']).resolve();assert out.is_relative_to(pathlib.Path(os.environ['RUNNER_TEMP']).resolve())
runtime=out/'runtime';plan=pathlib.Path(os.environ['WWL_CITY_PLAN']).resolve()
doc=json.loads(plan.read_text());seed=doc['world_seed'];assert seed in (42,123,8675309) and doc['stage']=='terrain-confirmed'
targets={tuple(map(int,k.split(','))) for k in doc['chunks']}
assert not (runtime/'wwl-city-public-scratch').exists() and not (runtime/'plugins').exists()
plugins=runtime/'plugins';plugins.mkdir();shutil.copyfile(out/'probe.jar',plugins/'probe.jar');shutil.copyfile(plan,runtime/'city-plan.json')
(runtime/'eula.txt').write_text('eula=true\n')
(runtime/'server.properties').write_text(f'level-name=wwl-city-public-scratch\nlevel-seed={seed}\nserver-ip=127.0.0.1\nserver-port=25591\ngenerate-structures=false\nallow-nether=false\nview-distance=3\nsimulation-distance=3\nenable-rcon=false\nmax-tick-time=-1\nonline-mode=true\n')
(runtime/'bukkit.yml').write_text('settings:\n  allow-end: false\nworlds:\n  wwl-city-public-scratch:\n    generator: WWLNativeCityProbe:native-city\n')
proc=subprocess.Popen(['java','-Xms1G','-Xmx5G','-XX:ActiveProcessorCount=2','-Dwwl.city.public-scratch=true','-Dwwl.virtual.registry.sha256=063653af24cad54635f980cd3c3584626d7d0d41728363dd33f6a4683a41915d','-javaagent:fullcap-agent.jar','-jar','paper.jar','nogui'],cwd=runtime,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
lines=[];expected={}
def reader():
 for line in proc.stdout:
  lines.append(line)
  m=re.search(r'WWL CITY FULL (-?\d+),(-?\d+) ([0-9a-f]{64}) (\d+)/(\d+)',line)
  if m:
   x,z,sha,at,total=m.groups();k=(int(x),int(z))
   assert k in targets and k not in expected;expected[k]=sha
   if int(at)%32==0 or int(at)==int(total):print(line.rstrip(),flush=True)
  elif any(s in line for s in ('WWL CITY QUALIFIED','WWL CITY VIRTUAL REFUSAL','WWL CITY VIRTUAL PROGRESS','WWL CITY SUPPORT','WWL CITY OFFLINE FULL ONLY','WWL CITY FULL DIFF','WWL CITY FAIL','WWL CITY MAP COMPLETE','WWL CITY FULL COMPLETE','WWL CITY BASELINE','Done (','ERROR','Exception','Caused by','Saved the game','Stopping server')):print(line.rstrip(),flush=True)
threading.Thread(target=reader,daemon=True).start()
def wait(s,secs):
 end=time.monotonic()+secs
 while time.monotonic()<end:
  if any('WWL CITY FAIL' in l or 'Unhandled exception executing command' in l for l in lines):raise RuntimeError('native city failed closed')
  if any(s in l for l in lines):return
  if proc.poll() is not None:break
  time.sleep(.2)
 raise RuntimeError('timeout '+s)
def cmd(s):proc.stdin.write(s+'\n');proc.stdin.flush()
try:
 wait('Done (',300)
 for rule in ('randomTickSpeed 0','doWeatherCycle false','doDaylightCycle false','doMobSpawning false'):cmd('gamerule '+rule)
 cmd('wwlcity qualify');wait('WWL CITY QUALIFIED',2200)
 assert not expected
 cmd('wwlcity generate');wait('WWL CITY MAP COMPLETE',2200)
 assert set(expected)==targets
 cmd('save-all flush');wait('Saved the game',120)
finally:
 if proc.poll() is None:
  cmd('stop')
  try:proc.wait(timeout=180)
  except subprocess.TimeoutExpired:proc.kill();proc.wait();raise
assert proc.returncode==0 and set(expected)==targets
from cold_city_map import verify
preflight=json.loads((runtime/'native-city-preflight.json').read_text());assert preflight['plan_sha256']==hashlib.sha256(plan.read_bytes()).hexdigest()
physical_drift=json.loads((runtime/'native-city-physical-drift.json').read_text())
top,audit=verify(runtime/'wwl-city-public-scratch',expected,seed,preflight,physical_drift)
art=out/'city-map-artifact';art.mkdir()
raw=(json.dumps(top,sort_keys=True,separators=(',',':'))+'\n').encode()
(art/'top-block-map.json').write_bytes(raw)
preflight['cold_exact']=audit['cold_exact'];preflight['cold_protected_exact']=audit['cold_protected_exact']
preflight['mode']='offline-only' if audit['cold_exact'] else 'offline-diagnostic-only'
preflight['scope']='actual cold saved public surface; no player qualification'
preflight['spawn']=doc['spawn']
(art/'native-city-acceptance.json').write_text(json.dumps(preflight,sort_keys=True,separators=(',',':'))+'\n')
shutil.copyfile(plan,art/'city-plan.json')
audit.update({'actual_managed_chunks':len(expected),'actual_context_chunks':len(top['chunks'])-len(expected),'plan_sha256':hashlib.sha256(plan.read_bytes()).hexdigest(),'world_seed':seed,'scope':'offline actual public native surface city; no typed metadata, native ecology or player-ready qualification','physical_drift':physical_drift})
(art/'native-city-audit.json').write_text(json.dumps(audit,sort_keys=True)+'\n')
(art/'SHA256SUMS').write_text(''.join(hashlib.sha256((art/f).read_bytes()).hexdigest()+'  '+f+'\n' for f in ('top-block-map.json','native-city-audit.json','native-city-acceptance.json','city-plan.json')))
print('WWL CITY ACTUAL SAVED OVERHEAD '+('EXACT PASS' if audit['cold_exact'] else 'REJECTED DIAGNOSTIC'),{k:v for k,v in audit.items() if k!='physical_drift'},flush=True)
