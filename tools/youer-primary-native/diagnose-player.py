import os,pathlib,subprocess,shutil,threading,time
assert os.environ.get('GITHUB_ACTIONS')=='true' and os.environ.get('WWL_DESIGNATED_BUILD')=='1'
r=pathlib.Path(os.environ['WWL_YOUER_PRIMARY_RUNTIME']).resolve()
assert r.is_relative_to(pathlib.Path(os.environ['RUNNER_TEMP']).resolve())
world='wwl-youer-city-public-scratch'
assert not (r/world).exists()
(r/'server.properties').write_text('level-name='+world+'\nlevel-seed=123\nserver-ip=127.0.0.1\nserver-port=25593\ngenerate-structures=true\nallow-nether=false\nview-distance=4\nsimulation-distance=3\nenable-rcon=false\nmax-tick-time=-1\nonline-mode=false\nenforce-secure-profile=false\nallow-flight=true\nspawn-protection=0\nlevel-type=minecraft:normal\n')
(r/'bukkit.yml').write_text('settings:\n  allow-end: false\n')
client=r.parent/'client';client.mkdir();shutil.copyfile(pathlib.Path(__file__).with_name('bot.cjs'),client/'bot.cjs')
subprocess.run(['npm','install','--ignore-scripts','--no-audit','--no-fund','--save-exact','minecraft-protocol@1.54.0'],cwd=client,check=True)
proc=subprocess.Popen(['java','-Xms1G','-Xmx6G','-XX:ActiveProcessorCount=3','-Dterminal.jline=false','-Dterminal.ansi=false','-Dwwl.youer.diagnose=true',f'-Dwwl.youer.world-root={r/world}','-jar','youer.jar','nogui'],cwd=r,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
lines=[];bot=None
def reader():
 for l in proc.stdout:
  lines.append(l)
  if any(v in l for v in ('WWL YOUER','Exception','ERROR','Done (','WWLCIProbe','Stopping server')): print(l.rstrip(),flush=True)
threading.Thread(target=reader,daemon=True).start()
def wait(p,timeout):
 end=time.monotonic()+timeout
 while time.monotonic()<end and proc.poll() is None:
  if p():return
  time.sleep(.1)
 raise RuntimeError('diagnostic timed out')
try:
 wait(lambda:any('Done (' in l for l in lines),200)
 bot=subprocess.Popen(['node','bot.cjs'],cwd=client,env=dict(os.environ,WWL_BOT_SECONDS='120'),stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
 wait(lambda:any('WWL YOUER DIAG [92, 17]' in l for l in lines),120)
 time.sleep(5)
finally:
 if bot and bot.poll() is None:bot.terminate();bot.wait(timeout=10)
 if proc.poll() is None:
  proc.stdin.write('stop\n');proc.stdin.flush()
  try:proc.wait(timeout=60)
  except subprocess.TimeoutExpired:proc.kill();proc.wait()
assert any('WWL YOUER DIAG [92, 17]' in l for l in lines)
print('Exact failing target predecessor diagnostic captured; NO city edits were performed')
