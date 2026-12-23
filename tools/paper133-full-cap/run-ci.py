"""Synthetic native FULL simulation cap + receipt-triggered ticket status recomputation."""
import os,pathlib,shutil,subprocess,threading,time
assert os.environ.get('GITHUB_ACTIONS')=='true' and os.environ.get('WWL_DESIGNATED_BUILD')=='1'
out=pathlib.Path(os.environ['WWL_FULLCAP_OUTPUT']).resolve();assert out.is_relative_to(pathlib.Path(os.environ['RUNNER_TEMP']).resolve())
def trial(label,reverse):
 rt=out/('trial-'+label);shutil.copytree(out/'runtime',rt)
 assert not (rt/'seamtest').exists() and not (rt/'plugins').exists()
 plugins=rt/'plugins';plugins.mkdir();shutil.copyfile(out/'probe.jar',plugins/'probe.jar')
 (rt/'eula.txt').write_text('eula=true\n')
 (rt/'server.properties').write_text('level-name=seamtest\nlevel-seed=42\nserver-ip=127.0.0.1\nserver-port=25591\ngenerate-structures=false\nallow-nether=false\nview-distance=3\nsimulation-distance=3\nenable-rcon=false\nmax-tick-time=-1\nonline-mode=true\n')
 (rt/'bukkit.yml').write_text('settings:\n  allow-end: false\n')
 proc=subprocess.Popen(['java','-Xms512M','-Xmx3G','-XX:ActiveProcessorCount=2','-Dwwl.fullcap.disposableSmoke=true','-javaagent:fullcap-agent.jar','-jar','paper.jar','nogui'],cwd=rt,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
 lines=[]
 def reader():
  for line in proc.stdout:
   lines.append(line)
   if any(x in line for x in ('WWLCAP','FULL-cap','Done (','ERROR','Exception','Stopping server','\tat ')):print(line.rstrip(),flush=True)
 thread=threading.Thread(target=reader,daemon=True);thread.start()
 def wait(sub,start=0,secs=180):
  end=time.monotonic()+secs
  while time.monotonic()<end:
   if any(sub in l for l in lines[start:]):return
   if any('smoke failed closed' in l for l in lines[start:]):raise RuntimeError('native cap failed closed')
   if proc.poll() is not None:break
   time.sleep(.1)
  raise RuntimeError('timeout '+sub)
 def cmd(s):proc.stdin.write(s+'\n');proc.stdin.flush()
 def status(sub,secs=90):
  end=time.monotonic()+secs
  while time.monotonic()<end:
   start=len(lines);cmd('wwlcaptest status');time.sleep(1)
   if any(sub in l for l in lines[start:]):return
   if proc.poll() is not None:break
  raise RuntimeError('status not attained '+sub)
 try:
  wait('Done (',secs=300)
  assert any('FULL-cap exact hook installed' in l for l in lines)
  assert any('WWLCAP smoke scope armed' in l for l in lines)
  if reverse:
   cmd('forceload add 1600 1600');cmd('forceload add 1568 1568 1632 1632')
  else:cmd('forceload add 1568 1568 1632 1632')
  status('full=true block=false entity=false receipt=false')
  start=len(lines);cmd('wwlcaptest release');wait('WWLCAP synthetic marker durable; native recompute changed=true',start)
  status('full=true block=true entity=true receipt=true')
  cmd('forceload remove all')
  print('Native FULL cap and explicit receipt recomputation PASS '+label)
 finally:
  if proc.poll() is None:
   cmd('stop')
   try:proc.wait(timeout=90)
   except subprocess.TimeoutExpired:proc.kill();proc.wait();raise
  thread.join(timeout=5)
 assert proc.returncode==0
trial('all-first',False)
trial('target-first',True)
print('Native cap/receipt ticket-status proof PASS two requests. Synthetic marker only; no queued tick retention or FULL entity/plugin isolation claimed.')
