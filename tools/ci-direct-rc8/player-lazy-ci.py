"""Actual loopback client demand on exact synthetic lazy generator, no target console generation."""
import hashlib,json,os,pathlib,shutil,struct,subprocess,threading,time
assert os.environ.get('GITHUB_ACTIONS')=='true' and os.environ.get('WWL_DESIGNATED_BUILD')=='1'
out=pathlib.Path(os.environ['WWL_CI_OUTPUT']).resolve();assert out.is_relative_to(pathlib.Path(os.environ['RUNNER_TEMP']).resolve())
runtime=out/'runtime'; assert not (runtime/'seamtest').exists() and not (runtime/'plugins').exists()
seed=json.loads((out/'synthetic/data/fixture.json').read_text())['world_seed']
plugins=runtime/'plugins';plugins.mkdir();shutil.copyfile(out/'WWLDirectSyntheticProbe.jar',plugins/'WWLDirectSyntheticProbe.jar')
shutil.copytree(out/'synthetic/data',plugins/'WWLDirectRC8LedgerProbe')
journal=plugins/'WWLDirectRC8LedgerProbe/publication-ledger'
targets={(32,0),(33,0),(34,0),(31,0),(96,0)}
(runtime/'eula.txt').write_text('eula=true\n')
(runtime/'server.properties').write_text(f'level-name=seamtest\nlevel-seed={seed}\nserver-ip=127.0.0.1\nserver-port=25591\n'
 'generate-structures=false\nallow-nether=false\nview-distance=3\nsimulation-distance=3\nenable-rcon=false\nmax-tick-time=-1\nonline-mode=false\nenforce-secure-profile=false\nallow-flight=true\n')
(runtime/'bukkit.yml').write_text('settings:\n  allow-end: false\nworlds:\n  seamtest:\n    generator: WWLDirectRC8LedgerProbe:disposable-direct-rc8-ledger\n')
proc=subprocess.Popen(['java','-Xms512M','-Xmx3G','-XX:ActiveProcessorCount=2','-Dwwl.admission.managed-worlds=seamtest','-javaagent:admission-agent.jar','-javaagent:fullcap-agent.jar','-jar','paper.jar','nogui'],cwd=runtime,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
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
  if any(s in line for s in ('DIRECT RC6','WWL_ADMISSION','Done (','ERROR','Exception','Saved the game','Stopping server')):print(line.rstrip(),flush=True)
def bot_reader(p):
 for line in p.stdout:
  botlogs.append(line)
  if 'BOT_CHUNK' in line:
   try:
    _,x,z=line.strip().split();coord=(int(x),int(z))
    if coord in targets:
     digest=durable(*coord)
     received[coord]=digest
     print(f'BOT_MANAGED_CHUNK {coord} already durable COMMITTED {digest}',flush=True)
   except Exception as ex:errors.append(f'packet before durable publication: {line.strip()} {ex}')
  elif 'BOT_' in line:print(line.rstrip(),flush=True)
threading.Thread(target=reader,daemon=True).start()
def wait(predicate,what,secs=120):
 end=time.monotonic()+secs
 while time.monotonic()<end:
  if errors:raise RuntimeError(str(errors))
  if any('DIRECT RC6 FAILED' in l for l in lines):raise RuntimeError('publication failed')
  if predicate():return
  if proc.poll() is not None:break
  time.sleep(.1)
 raise RuntimeError('timeout '+what)
def cmd(s):proc.stdin.write(s+'\n');proc.stdin.flush()
def absent(x,z):
 path=runtime/'seamtest/region'/f'r.{x//32}.{z//32}.mca'
 if not path.exists():return True
 raw=path.read_bytes()[:4096];i=(x%32+32*(z%32))*4
 return len(raw)>=4096 and raw[i:i+4]==bytes(4)
bot=None
try:
 wait(lambda:any('Done (' in l for l in lines),'startup',300)
 assert any('PACKET GATE bound' in l for l in lines)
 assert not list(journal.glob('c.*.wwlj'))
 assert not any('PLAN CONFIRMED' in l for l in lines), 'no native demand yet'
 assert all(absent(*c) for c in targets)
 cmd('gamerule randomTickSpeed 0');cmd('gamerule doWeatherCycle false');cmd('gamerule doDaylightCycle false');cmd('gamerule doMobSpawning false')
 bot=subprocess.Popen(['node','bot.cjs'],cwd=out/'client',stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
 threading.Thread(target=bot_reader,args=(bot,),daemon=True).start()
 wait(lambda:any('BOT_PLAY' in l for l in botlogs),'CI bot join',45)
 assert not received
 cmd('gamemode spectator WWLCIProbe')
 # Teleport only to explicitly unowned fixture guard; normal player view
 # requests generate nearby target chunks. Never invoke wwldirectrc6.
 cmd('tp WWLCIProbe 480.5 90 0.5')
 wait(lambda:(32,0) in received,'primary player-view target',90)
 assert any('FULL ONLY 32,0' in l for l in lines)
 wait(lambda:any('TICKING RELEASE 32,0' in l for l in lines),'native ticking after receipt',45)
 start=len(lines);cmd('save-all flush');wait(lambda:any('Saved the game' in l for l in lines[start:]),'flush')
 assert absent(96,0) and not (journal/'c.96.0.wwlj').exists() and (96,0) not in received
 print('PLAYER PRIMARY target received after durable commit; distant target still physically absent and unclaimed')
 cmd('tp WWLCIProbe 1504.5 90 0.5')
 wait(lambda:(96,0) in received,'distant player-view target',90)
 assert any('FULL ONLY 96,0' in l for l in lines)
 wait(lambda:any('TICKING RELEASE 96,0' in l for l in lines),'distant native ticking after receipt',45)
 assert not errors
 print('PLAYER DISTANT target requested later and received only after durable COMMITTED')
finally:
 if bot is not None and bot.poll() is None:bot.terminate();bot.wait(timeout=15)
 if proc.poll() is None:
  cmd('stop')
  try:proc.wait(timeout=90)
  except subprocess.TimeoutExpired:proc.kill();proc.wait();raise
assert proc.returncode==0 and not errors
assert any('PLAN CONFIRMED region=32' in l for l in lines) and any('PLAN CONFIRMED region=96' in l for l in lines)
print('Actual player-view-driven phased generation + packet-before-durable gate PASS (closed synthetic fixture; no production ticking/access or open-world claim)')
