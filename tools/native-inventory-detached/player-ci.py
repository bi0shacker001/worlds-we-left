"""Actual loopback native integrated player-view demand, actual seed-derived terrain and no target console generation."""
import hashlib,json,os,pathlib,shutil,struct,subprocess,threading,time
assert os.environ.get('GITHUB_ACTIONS')=='true' and os.environ.get('WWL_DESIGNATED_BUILD')=='1'
out=pathlib.Path(os.environ['WWL_NATIVE_OUTPUT']).resolve();assert out.is_relative_to(pathlib.Path(os.environ['RUNNER_TEMP']).resolve())
runtime=out/'runtime'; assert not (runtime/'wwl-virtual-scratch').exists() and not (runtime/'plugins').exists()
seed=20261223
plugins=runtime/'plugins';plugins.mkdir();shutil.copyfile(out/'probe.jar',plugins/'probe.jar')
journal=plugins/'WWLDetachedTerrainProbe/publication-ledger'
targets={(-21,22),(-20,22),(-32,31)}
(runtime/'eula.txt').write_text('eula=true\n')
(runtime/'server.properties').write_text(f'level-name=wwl-virtual-scratch\nlevel-seed={seed}\nserver-ip=127.0.0.1\nserver-port=25591\n'
 'generate-structures=false\nallow-nether=false\nview-distance=3\nsimulation-distance=3\nenable-rcon=false\nmax-tick-time=-1\nonline-mode=false\nenforce-secure-profile=false\nallow-flight=true\n')
(runtime/'bukkit.yml').write_text('settings:\n  allow-end: false\nworlds:\n  wwl-virtual-scratch:\n    generator: WWLDetachedTerrainProbe:detached-integrated-player-spruce\n')
proc=subprocess.Popen(['java','-Xms512M','-Xmx3G','-XX:ActiveProcessorCount=2','-Dwwl.admission.managed-worlds=wwl-virtual-scratch','-Dwwl.virtual.scratch=true','-Dwwl.virtual.player-scratch=true','-Dwwl.virtual.registry.sha256=063653af24cad54635f980cd3c3584626d7d0d41728363dd33f6a4683a41915d','-javaagent:admission-agent.jar','-javaagent:fullcap-agent.jar','-jar','paper.jar','nogui'],cwd=runtime,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
lines=[];botlogs=[];received={};errors=[]
def durable(x,z):
 p=journal/f'c.{x}.{z}.wwlj';buf=p.read_bytes();raw=buf[:-32]
 assert hashlib.sha256(raw).digest()==buf[-32:]
 assert struct.unpack_from('>iiii',raw)==(0x57574c4a,1,x,z)
 at=16;fields=[]
 for _ in range(5):
  n=struct.unpack_from('>H',raw,at)[0];at+=2;fields.append(raw[at:at+n].decode());at+=n
 assert len(raw)-at==16 and fields[-1]=='COMMITTED'
 return fields[-2]
def reader():
 for line in proc.stdout:
  lines.append(line)
  if any(s in line for s in ('WWL NATIVE GATE','WWL NATIVE GROUP','WWL INTEGRATED','WWL VIRTUAL DIRECT','WWL_ADMISSION','Done (','ERROR','Exception','Saved the game','Stopping server')):print(line.rstrip(),flush=True)
def bot_reader(p):
 for line in p.stdout:
  botlogs.append(line)
  if 'BOT_CHUNK' in line:
   try:
    _,x,z=line.strip().split();coord=(int(x),int(z))
    if coord in targets:
     digest=durable(*coord)
     if coord in {(-21,22),(-20,22)}:
      durable(-21,22);durable(-20,22) # no partial group packet release
     received[coord]=digest
     print(f'BOT_MANAGED_CHUNK {coord} already durable COMMITTED {digest}',flush=True)
   except Exception as ex:errors.append(f'packet before durable publication: {line.strip()} {ex}')
  elif 'BOT_' in line:print(line.rstrip(),flush=True)
threading.Thread(target=reader,daemon=True).start()
def wait(predicate,what,secs=120):
 end=time.monotonic()+secs
 while time.monotonic()<end:
  if errors:raise RuntimeError(str(errors))
  if any(('WWL NATIVE GATE' in l or 'WWL VIRTUAL DIRECT' in l) and 'FAILED' in l for l in lines):raise RuntimeError('publication failed')
  if predicate():return
  if proc.poll() is not None:break
  time.sleep(.1)
 raise RuntimeError('timeout '+what)
def cmd(s):proc.stdin.write(s+'\n');proc.stdin.flush()
def absent(x,z):
 path=runtime/'wwl-virtual-scratch/region'/f'r.{x//32}.{z//32}.mca'
 if not path.exists():return True
 raw=path.read_bytes()[:4096];i=(x%32+32*(z%32))*4
 return len(raw)>=4096 and raw[i:i+4]==bytes(4)
bot=None
try:
 wait(lambda:any('Done (' in l for l in lines),'startup',300)
 assert any('WWL NATIVE GATE bound' in l for l in lines)
 assert not list(journal.glob('c.*.wwlj'))
 assert not any('WWL INTEGRATED RESERVE' in l for l in lines), 'no native demand yet'
 assert all(absent(*c) for c in targets)
 cmd('gamerule randomTickSpeed 0');cmd('gamerule doWeatherCycle false');cmd('gamerule doDaylightCycle false');cmd('gamerule doMobSpawning false')
 bot=subprocess.Popen(['node','bot.cjs'],cwd=out/'client',stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
 threading.Thread(target=bot_reader,args=(bot,),daemon=True).start()
 wait(lambda:any('BOT_PLAY' in l for l in botlogs),'CI bot join',45)
 assert not received
 cmd('gamemode spectator WWLCIProbe')
 # Teleport only to explicitly unowned fixture guard; normal player view
 # requests generate nearby target chunks. Never invoke wwlvirtualdirect.
 side=os.environ.get('WWL_FIRST_VIEW','west'); assert side in ('west','east')
 cmd('tp WWLCIProbe '+('-351.5' if side=='west' else '-303.5')+' 100 360.5')
 wait(lambda:{(-21,22),(-20,22)}.issubset(received),'primary actual integrated player-view pair',90)
 for x,z in ((-21,22),(-20,22)):
  assert any(f'WWL NATIVE GATE FULL ONLY {x},{z}' in l for l in lines)
  wait(lambda:any(f'WWL NATIVE GATE TICKING RELEASE {x},{z}' in l for l in lines),f'primary native block ticking {x},{z}',45)
  wait(lambda:any(f'WWL NATIVE GATE ENTITY TICKING RELEASE {x},{z}' in l for l in lines),f'primary native entity ticking {x},{z}',45)
  wait(lambda:any(f'WWL NATIVE GROUP LEAF DRAINED {x},{z}' in l for l in lines),f'actual native leaf queue drain {x},{z}',45)
 start=len(lines);cmd('save-all flush');wait(lambda:any('Saved the game' in l for l in lines[start:]),'flush')
 assert absent(-32,31) and not (journal/'c.-32.31.wwlj').exists() and (-32,31) not in received
 print('PLAYER PRIMARY target received after durable commit; distant target still physically absent and unclaimed')
 cmd('tp WWLCIProbe -543.5 130 504.5')
 wait(lambda:(-32,31) in received,'distant actual native player-view target',90)
 assert any('WWL NATIVE GATE FULL ONLY -32,31' in l for l in lines)
 wait(lambda:any('WWL NATIVE GATE TICKING RELEASE -32,31' in l for l in lines),'distant native ticking after commit',45)
 wait(lambda:any('WWL NATIVE GATE ENTITY TICKING RELEASE -32,31' in l for l in lines),'distant native entity ticking',45)
 assert not errors
 print('PLAYER DISTANT target requested later and received only after durable COMMITTED')
finally:
 if bot is not None and bot.poll() is None:bot.terminate();bot.wait(timeout=15)
 if proc.poll() is None:
  cmd('stop')
  try:proc.wait(timeout=90)
  except subprocess.TimeoutExpired:proc.kill();proc.wait();raise
assert proc.returncode==0 and not errors
assert sum('WWL INTEGRATED PHYSICAL TERRAIN' in l for l in lines)==2
assert sum('WWL INTEGRATED PHYSICAL STRUCTURE' in l for l in lines)==2
assert sum('WWL INTEGRATED PHYSICAL ECOLOGY' in l for l in lines)==2
assert any('WWL INTEGRATED GRADE' in l and 'changed=0 ' not in l for l in lines)
assert set(received)==targets
assert sum('WWL NATIVE GROUP PROTO PENDING' in l for l in lines)==2
assert sum('WWL NATIVE GROUP FULL PENDING' in l for l in lines)==2
assert sum('WWL NATIVE GROUP BOTH DURABLE' in l for l in lines)==1
assert sum('WWL NATIVE GROUP LEAF DRAINED' in l for l in lines)==2
assert all('leafDistanceOnly=' in l and 'bothOwnersQuiescent=true' in l for l in lines if 'WWL NATIVE GROUP LEAF DRAINED' in l)
from cold_player_map import verify_cold
import re
# Native leaf ticks run only after both combined receipts; then verify exact
# saved block semantics against observed post-drain actual block hash.
after=dict(received)
for l in lines:
 m=re.search(r'WWL NATIVE GROUP LEAF DRAINED (-?\d+),(-?\d+) before=([0-9a-f]{64}) after=([0-9a-f]{64}) changed=(true|false)',l)
 if m:after[(int(m.group(1)),int(m.group(2)))]=m.group(4)
assert set(after)==targets
top=verify_cold(runtime/'wwl-virtual-scratch',after,seed)
art=out/'player-map-artifact';art.mkdir();raw=(json.dumps(top,sort_keys=True,separators=(',',':'))+'\n').encode()
(art/'top-block-map.json').write_bytes(raw)
(art/'SHA256SUMS').write_text(hashlib.sha256(raw).hexdigest()+'  top-block-map.json\n')
print('Actual registered native spruce whole group: pending leaf ticks before durable grouped admission, real native tick drain after release, player demand/cold semantic PASS (closed bounded scope; no arbitrary feature admission)')
