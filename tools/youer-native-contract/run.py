import pathlib,os,subprocess,threading,time
assert os.environ.get('GITHUB_ACTIONS')=='true' and os.environ.get('WWL_DESIGNATED_BUILD')=='1'
r=pathlib.Path(os.environ['WWL_YOUER_RUNTIME']);assert r.resolve().is_relative_to(pathlib.Path(os.environ['RUNNER_TEMP']).resolve())
(r/'eula.txt').write_text('eula=true\n')
(r/'server.properties').write_text('level-name=wwl-youer-public-scratch\nlevel-seed=20261223\nserver-ip=127.0.0.1\nserver-port=25592\ngenerate-structures=false\nallow-nether=false\nview-distance=3\nsimulation-distance=3\nmax-tick-time=-1\nonline-mode=true\n')
(r/'bukkit.yml').write_text('settings:\n  allow-end: false\nworlds:\n  wwl-youer-public-scratch:\n    generator: WWLYouerNativeContractProbe:contract\n')
p=subprocess.Popen(['java','-Xms512M','-Xmx4G','-XX:ActiveProcessorCount=2','-Dwwl.youer.public-scratch=true','-Dterminal.jline=false','-Dterminal.ansi=false','-jar','youer.jar','nogui'],cwd=r,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
lines=[]
def read():
 for l in p.stdout:
  lines.append(l)
  if any(s in l for s in ('WWL YOUER','Done (','ERROR','Exception','Caused by','Stopping server','Youer','NeoForge')): print(l.rstrip(),flush=True)
threading.Thread(target=read,daemon=True).start()
def wait(s,seconds):
 end=time.monotonic()+seconds
 while time.monotonic()<end:
  if any('WWL YOUER CONTRACT FAIL' in l for l in lines):raise RuntimeError('Youer exact contract failed')
  if any(s in l for l in lines):return
  if p.poll() is not None:break
  time.sleep(.2)
 raise RuntimeError('timeout '+s)
def cmd(s):p.stdin.write(s+'\n');p.stdin.flush()
try:
 wait('Done (',900);assert any('WWL YOUER IDENTITY' in l and 'df081656' in l for l in lines)
 cmd('gamerule randomTickSpeed 0');cmd('gamerule doMobSpawning false')
 cmd('wwlyouerprobe run');wait('WWL YOUER CONTRACT PASS',120)
finally:
 if p.poll() is None:
  cmd('stop')
  try:p.wait(timeout=120)
  except subprocess.TimeoutExpired:p.kill();p.wait();raise
assert p.returncode==0
print('Exact public bare Youer platform capability smoke; no gameplay city/admission/registry modpack claims')
