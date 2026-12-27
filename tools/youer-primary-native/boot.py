"""Hosted disposable exact Youer startup, primary callback, clean save/reload."""
import os,pathlib,subprocess,threading,time,json,hashlib,sys,queue
assert os.environ.get('GITHUB_ACTIONS')=='true' and os.environ.get('WWL_DESIGNATED_BUILD')=='1'
r=pathlib.Path(os.environ['WWL_YOUER_PRIMARY_RUNTIME']).resolve();assert r.is_relative_to(pathlib.Path(os.environ['RUNNER_TEMP']).resolve())
mode=sys.argv[1]
assert mode in ('prepare','probe')
world='wwl-youer-bootstrap' if mode=='prepare' else 'wwl-youer-primary-public-scratch'
(r/'eula.txt').write_text('eula=true\n');(r/'server.properties').write_text(f'level-name={world}\nlevel-seed=123\nserver-port=25593\nserver-ip=127.0.0.1\ngenerate-structures=false\nallow-nether=false\nview-distance=3\nsimulation-distance=3\nmax-tick-time=-1\nonline-mode=true\nspawn-protection=0\n'+('level-type=minecraft:flat\n' if mode=='prepare' else 'level-type=minecraft:normal\n'))
(r/'bukkit.yml').write_text('settings:\n  allow-end: false\n')
def plan():
 chunks={}
 for cz,x,z,y in [(21,6,9,73),(22,9,3,77)]:
  ops=[]
  for a,b in ((x,z),(x+2,z),(x,z+2),(x+2,z+2)):ops.append([a,y+1,b,a,y+2,b,'minecraft:stone_bricks'])
  ops.extend(([x,y+3,z,x+2,y+3,z+2,'minecraft:spruce_planks'],[x+1,y+1,z+1,x+1,y+1,z+1,'minecraft:gold_block']))
  chunks[f'-1,{cz}']={'grade_columns':[[x,z,x+2,z+2,y]],'operations':ops}
 return {'schema_version':1,'world_seed':123,'stage':'terrain-confirmed','chunks':chunks}
fx=r/'public-plan.json';fx.write_text(json.dumps(plan(),sort_keys=True,separators=(',',':'))+'\n');sha=hashlib.sha256(fx.read_bytes()).hexdigest()
def boot(label,probe=False,restart=False):
 evidence=r.parent/'evidence';evidence.mkdir(exist_ok=True)
 opts=['java','-Xms512M','-Xmx4G','-XX:ActiveProcessorCount=2','-Dterminal.jline=false','-Dterminal.ansi=false']
 if probe:opts+=['-Dwwl.youer.primary-scratch=true','-Dwwl.youer.detached-test=true',f'-Dwwl.youer.plan={fx}',f'-Dwwl.youer.plan-sha={sha}',f'-Dwwl.youer.world-root={r/world}']
 p=subprocess.Popen(opts+['-jar','youer.jar','nogui'],cwd=r,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
 lines=[]
 def read():
  with (evidence/f'{label}.log').open('w') as f:
   for l in p.stdout:
    lines.append(l);f.write(l);f.flush()
    if any(s in l for s in ('WWL YOUER','Done (','ERROR','Exception','Caused by','Stopping server','Youer','NeoForge','MARKER')):print(l.rstrip(),flush=True)
 threading.Thread(target=read,daemon=True).start()
 def wait(s,seconds):
  end=time.monotonic()+seconds
  while time.monotonic()<end:
   if any('WWL YOUER PRIMARY FAIL' in l for l in lines):raise RuntimeError('native probe assertion failed')
   if any(s in l for l in lines):return
   if p.poll() is not None:break
   time.sleep(.25)
  raise RuntimeError('timeout: '+s)
 def cmd(s):p.stdin.write(s+'\n');p.stdin.flush()
 try:
  wait('Done (',900)
  assert any('3b807bbe' in l for l in lines),'wrong launcher runtime'
  if probe:
   wait('WWL YOUER PRIMARY MOD READY',30)
   cmd('gamerule randomTickSpeed 0');cmd('gamerule doMobSpawning false')
   for cz,x,z,y in [(21,6,9,73),(22,9,3,77)]:
    cmd(f'forceload add -16 {cz*16}')
    if not restart:
     wait(f'WWL YOUER PRIMARY PRE -1,{cz}',240);wait(f'WWL YOUER PRIMARY POST -1,{cz}',240)
    # Poll full loaded chunk and persisted block state without editing.
    key=f'WWL_YOUER_MARKER_{cz}_OK'
    for _ in range(90):
     cmd(f'execute if block {-16+x+1} {y+1} {cz*16+z+1} minecraft:gold_block run say {key}')
     if any(key in l and 'Server' in l for l in lines):break
     time.sleep(1)
    wait(key,20)
   cmd('save-all flush');wait('Saved the game',60)
   if restart:assert not any('WWL YOUER PRIMARY PRE' in l or 'WWL YOUER PRIMARY POST' in l for l in lines),'old chunks reentered generation'
 finally:
  if p.poll() is None:
   failed=any('WWL YOUER PRIMARY FAIL' in l for l in lines)
   if failed:p.terminate()
   else:cmd('stop')
   try:p.wait(timeout=20 if failed else 180)
   except subprocess.TimeoutExpired:p.kill();p.wait();raise
 assert p.returncode==0
 return lines
if mode=='prepare':
 boot('bootstrap')
else:
 first=boot('primary-new',True)
 # Cold audit before restart and after restart. No game saves uploaded.
 from cold import check
 a=check(r/world,plan());boot('primary-restart',True,True);b=check(r/world,plan())
 assert a['states']==b['states']
 (r.parent/'evidence'/'cold-proof.json').write_text(json.dumps({'world_seed':123,'plan_sha256':sha,'before_restart':a,'after_restart':b,'qualification':'two actual primary Overworld chunks, new generation only, cold FULL verification; no player admission or modpack compatibility'},indent=2)+'\n')
 print('WWL YOUER PRIMARY NATIVE PASS new generation and reload read-only, exact cold FULL marker states',flush=True)
