"""CI-only packet hold/retry proof using a loopback offline test identity, never real accounts."""
import json,os,pathlib,shutil,subprocess,threading,time
assert os.environ.get('GITHUB_ACTIONS')=='true' and os.environ.get('WWL_DESIGNATED_BUILD')=='1'
out=pathlib.Path(os.environ['WWL_PACKET_OUTPUT']).resolve();assert out.is_relative_to(pathlib.Path(os.environ['RUNNER_TEMP']).resolve())
runtime=out/'runtime';assert not (runtime/'seamtest').exists() and not (runtime/'plugins').exists()
plugins=runtime/'plugins';plugins.mkdir();shutil.copyfile(out/'WWLPacketProbe.jar',plugins/'WWLPacketProbe.jar')
(runtime/'eula.txt').write_text('eula=true\n')
flat={'biome':'minecraft:plains','layers':[{'block':'minecraft:bedrock','height':1},{'block':'minecraft:stone','height':124},{'block':'minecraft:dirt','height':3},{'block':'minecraft:grass_block','height':1}], 'structure_overrides':[]}
(runtime/'server.properties').write_text('level-name=seamtest\nlevel-seed=42\nlevel-type=minecraft\\:flat\ngenerator-settings='+json.dumps(flat,separators=(',',':'))+'\nserver-ip=127.0.0.1\nserver-port=25591\ngenerate-structures=false\nallow-nether=false\nview-distance=3\nsimulation-distance=3\nenable-rcon=false\nmax-tick-time=-1\nonline-mode=false\nenforce-secure-profile=false\nallow-flight=true\n')
(runtime/'bukkit.yml').write_text('settings:\n  allow-end: false\n')
proc=subprocess.Popen(['java','-Xms512M','-Xmx3G','-XX:ActiveProcessorCount=2','-Dwwl.admission.managed-worlds=seamtest','-javaagent:admission-agent.jar','-jar','paper.jar','nogui'],cwd=runtime,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
logs=[];botlogs=[]
def reader(p,lines):
 for line in p.stdout:
  lines.append(line)
  if any(s in line for s in ('WWL_ADMISSION','WWL_PACKET_PROBE','Done (','ERROR','Exception','BOT_', 'Stopping server')):print(line.rstrip(),flush=True)
threading.Thread(target=reader,args=(proc,logs),daemon=True).start()
def wait(lines,sub,start=0,secs=120):
 end=time.monotonic()+secs
 while time.monotonic()<end:
  if any(sub in line for line in lines[start:]):return
  if proc.poll() is not None:break
  time.sleep(.1)
 raise RuntimeError('timeout '+sub)
def cmd(s):proc.stdin.write(s+'\n');proc.stdin.flush()
bot=None
try:
 wait(logs,'Done (',secs=300)
 assert any('WWL_ADMISSION exact Paper133 Moonrise pre-dequeue guard active' in l for l in logs)
 assert any('WWL_PACKET_PROBE armed' in l for l in logs)
 bot=subprocess.Popen(['node','bot.cjs'],cwd=out/'client',stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
 threading.Thread(target=reader,args=(bot,botlogs),daemon=True).start()
 wait(botlogs,'BOT_PLAY',secs=45)
 time.sleep(4)
 assert not any('BOT_CHUNK' in line for line in botlogs),'managed chunk leaked before readiness release'
 start=len(logs);cmd('wwlpacketprobe status');wait(logs,'WWL_PACKET_PROBE denied=',start)
 stat=next(l for l in logs[start:] if 'WWL_PACKET_PROBE denied=' in l)
 assert int(stat.split('denied=')[1].split()[0])>0 and 'errors=0' in stat
 start=len(logs);cmd('wwlpacketprobe release');wait(logs,'WWL_PACKET_PROBE RELEASED',start)
 wait(botlogs,'BOT_CHUNK',secs=30)
 assert not any('BOT_ERROR' in line for line in botlogs)
 print('ACTUAL normal Moonrise packet hold/retry PASS: real CI client received zero chunks before release and native queue resumed afterward')
finally:
 if bot is not None and bot.poll() is None:bot.terminate();bot.wait(timeout=15)
 if proc.poll() is None:
  cmd('stop')
  try:proc.wait(timeout=90)
  except subprocess.TimeoutExpired:proc.kill();proc.wait();raise
assert proc.returncode==0
print('Test readiness latch is not a durable receipt or full physics/tick barrier; no production or live qualification.')
