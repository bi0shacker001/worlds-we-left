"""Offline public old imported physical context CI; no user data."""
import os,pathlib,shutil,subprocess,threading,time,re,sys
assert os.environ.get('GITHUB_ACTIONS')=='true' and os.environ.get('WWL_DESIGNATED_BUILD')=='1'
out=pathlib.Path(os.environ['WWL_NATIVE_OUTPUT']).resolve();assert out.is_relative_to(pathlib.Path(os.environ['RUNNER_TEMP']).resolve())
here=pathlib.Path(__file__).parent/'context-physical';old=out/'old-runtime';target=out/'target-runtime'
for r in (old,target):
 shutil.copytree(out/'runtime',r);(r/'plugins').mkdir();shutil.copyfile(out/'probe.jar',r/'plugins/probe.jar')
 (r/'eula.txt').write_text('eula=true\n')
def run(r,name,seed,mode,commands):
 (r/'server.properties').write_text(f'level-name={name}\nlevel-seed={seed}\nserver-ip=127.0.0.1\ngenerate-structures=false\nallow-nether=false\nview-distance=3\nsimulation-distance=3\nonline-mode=true\nmax-tick-time=-1\n')
 (r/'bukkit.yml').write_text(f'settings:\n  allow-end: false\nworlds:\n  {name}:\n    generator: WWLPhysicalContextProof:{mode}\n')
 p=subprocess.Popen(['java','-Xms512M','-Xmx3G','-XX:ActiveProcessorCount=2','-Dwwl.context.physical.disposable=true','-jar','paper.jar','nogui'],cwd=r,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
 lines=[]
 def reader():
  for line in p.stdout:
   lines.append(line)
   if any(v in line for v in ('WWL PHYSICAL','Done (','ERROR','Exception','Caused by','fail','Saved the game','Stopping server')):print(line.rstrip(),flush=True)
 threading.Thread(target=reader,daemon=True).start()
 def wait(s,start=0,secs=180):
  until=time.monotonic()+secs
  while time.monotonic()<until:
   if any('WWL PHYSICAL CONTEXT FAIL' in l or "Unhandled exception executing command 'wwlphysical'" in l for l in lines):raise RuntimeError('conditioned native proof failed closed')
   if any(s in l for l in lines[start:]):return
   if p.poll() is not None:break
   time.sleep(.1)
  raise RuntimeError('timeout '+s)
 def cmd(s):p.stdin.write(s+'\n');p.stdin.flush()
 try:
  wait('Done (',secs=300)
  for rule in ('randomTickSpeed 0','doMobSpawning false','doWeatherCycle false','doDaylightCycle false'):cmd('gamerule '+rule)
  for command,s in commands:start=len(lines);cmd(command);wait(s,start,240)
 finally:
  if p.poll() is None:
   cmd('stop')
   try:p.wait(timeout=90)
   except subprocess.TimeoutExpired:p.kill();p.wait();raise
 assert p.returncode==0
 return lines
donor=old/'wwl-old-context-scratch';tw=target/'wwl-context-physical-scratch';pins=target/'physical-context-pins.json'
run(old,donor.name,42,'old',[('wwlphysical run','WWL PHYSICAL OLD 8 FULL')])
subprocess.run([sys.executable,str(here/'import-slots.py'),'copy',str(donor),str(tw),str(pins)],check=True)
logs=run(target,tw.name,20261223,'target',[('wwlphysical run','WWL PHYSICAL CONTEXT TARGET FULL'),('save-all flush','Saved the game')])
subprocess.run([sys.executable,str(here/'import-slots.py'),'verify',str(donor),str(tw),str(pins)],check=True)
sys.path.insert(0,str(here))
from cold_context_semantics import verify
m=[re.search(r'WWL PHYSICAL CONTEXT TARGET FULL ([0-9a-f]{64})',l) for l in logs];m=[v for v in m if v];assert len(m)==1
verify(donor,tw,m[0].group(1))
print('Physical old8 imported public seed scratch and virgin target actual boundary-first native emission PASS; independent stopped cold exact old semantics')
