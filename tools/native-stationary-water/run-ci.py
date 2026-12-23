"""Designated GitHub scratch-only stationary native water no-op prerequisite."""
import os,pathlib,shutil,subprocess,threading,time
assert os.environ.get('GITHUB_ACTIONS')=='true' and os.environ.get('WWL_DESIGNATED_BUILD')=='1'
out=pathlib.Path(os.environ['WWL_NATIVE_OUTPUT']).resolve();assert out.is_relative_to(pathlib.Path(os.environ['RUNNER_TEMP']).resolve())
r=out/'runtime';assert not (r/'seamtest').exists()
(r/'plugins').mkdir();shutil.copyfile(out/'probe.jar',r/'plugins/probe.jar')
(r/'eula.txt').write_text('eula=true\n')
(r/'server.properties').write_text('level-name=seamtest\nlevel-seed=20261223\nserver-ip=127.0.0.1\ngenerate-structures=false\nallow-nether=false\nview-distance=3\nsimulation-distance=3\nonline-mode=true\nmax-tick-time=-1\n')
(r/'bukkit.yml').write_text('settings:\n  allow-end: false\nworlds:\n  seamtest:\n    generator: WWLWetWaterProbe:wet-water-scratch\n')
p=subprocess.Popen(['java','-Xms512M','-Xmx3G','-XX:ActiveProcessorCount=2','-Dwwl.wetprobe.disposable=true','-javaagent:fullcap-agent.jar','-jar','paper.jar','nogui'],cwd=r,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
lines=[]
def reader():
 for line in p.stdout:
  lines.append(line)
  if any(v in line for v in ('WWL_WET','Done (','Exception','ERROR','Caused by','Stopping server')):print(line.rstrip(),flush=True)
threading.Thread(target=reader,daemon=True).start()
def wait(s,secs=180):
 until=time.monotonic()+secs
 while time.monotonic()<until:
  if any('WWL_WET_FAIL' in l for l in lines):raise RuntimeError('probe failed closed')
  if any(s in l for l in lines):return
  if p.poll() is not None:break
  time.sleep(.1)
 raise RuntimeError('timeout '+s)
def cmd(s):p.stdin.write(s+'\n');p.stdin.flush()
try:
 wait('Done (',300)
 for rule in ('randomTickSpeed 0','doMobSpawning false','doWeatherCycle false','doDaylightCycle false'):cmd('gamerule '+rule)
 cmd('wwlwetprobe')
 wait('WWL_WET_NATIVE_SOURCE_NOOP_PASS')
finally:
 if p.poll() is None:
  cmd('stop')
  try:p.wait(timeout=90)
  except subprocess.TimeoutExpired:p.kill();p.wait();raise
assert p.returncode==0
print('Exact stationary source water native tick no-op prerequisite PASS, negative open channel never called. No wet publication claim.')
