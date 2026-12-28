"""Actual normal player-view demand across the entire public source-qualified city.
No target console generation, no full region forced tickets, no physical pregen.
"""
import hashlib,json,os,pathlib,shutil,struct,subprocess,threading,time,re
assert os.environ.get('GITHUB_ACTIONS')=='true' and os.environ.get('WWL_DESIGNATED_BUILD')=='1'
out=pathlib.Path(os.environ['WWL_NATIVE_OUTPUT']).resolve();assert out.is_relative_to(pathlib.Path(os.environ['RUNNER_TEMP']).resolve())
runtime=out/'runtime';seed=int(os.environ['WWL_SEED'])
assert seed in (42,123,8675309,-987654321)
targets=set();doc={};side='east';started=time.monotonic();startup_elapsed=None;first_ready=None
fast=os.environ.get('WWL_FAST_ORIGIN')=='1'
world='wwl-city-engine-player-scratch';assert not (runtime/world).exists() and not (runtime/'plugins').exists()
base=runtime/'plugins'/'WWLNativeCityEngine';base.mkdir(parents=True)
shutil.copyfile(out/'probe.jar',runtime/'plugins/WWLNativeCityEngine.jar')
if fast:(base/'config.yml').write_text('city:\n  fast-origin: true\n')
journal=base/'publication-ledger'
(runtime/'eula.txt').write_text('eula=true\n')
(runtime/'server.properties').write_text(f'level-name={world}\nlevel-seed={seed}\nserver-ip=127.0.0.1\nserver-port=25591\ngenerate-structures=false\nallow-nether=false\nview-distance=3\nsimulation-distance=3\nenable-rcon=false\nmax-tick-time=-1\nonline-mode=false\nenforce-secure-profile=false\nallow-flight=true\n')
(runtime/'bukkit.yml').write_text(f'settings:\n  allow-end: false\nworlds:\n  {world}:\n    generator: WWLNativeCityEngine:confirmed-city\n')
launch=['java','-Xms1G','-Xmx5G','-XX:ActiveProcessorCount=3',f'-Dwwl.admission.managed-worlds={world}','-Dwwl.engine.loopback-ci=true','-Dwwl.ci.profile-parity=true','-javaagent:admission-agent.jar','-javaagent:fullcap-agent.jar','-jar','paper.jar','nogui']
if fast:launch.remove('-Dwwl.ci.profile-parity=true')
proc=subprocess.Popen(launch,cwd=runtime,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
lines=[];botlogs=[];positions=[];received={};ticked=set();errors=[];commits={}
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
  m=re.search(r'WWL ENGINE COMMITTED (-?\d+),(-?\d+) scope=([0-9a-f]{64}) protected=([0-9a-f]{64}) actual=([0-9a-f]{64}) nativeMarks=(\d+) nativeFluidChanges=(\d+) nativeFluidTicks=(\d+) nativeGravityTicks=(\d+) nativeGravityFalling=(\d+)',line)
  if m:
   x,z,scope,prot,actual,marks,changes,ticks,gravity,falling=m.groups();commits[int(x),int(z)]={'scope':scope,'protected':prot,'actual':actual,'marks':int(marks),'changes':int(changes),'ticks':int(ticks),'gravity':int(gravity),'falling':int(falling)}
   if len(commits)%32==0:print('ENGINE commits',len(commits),'/',len(targets),flush=True)
  t=re.search(r'WWL ENGINE TICK RELEASE (-?\d+),(-?\d+)',line)
  if t:ticked.add((int(t.group(1)),int(t.group(2))))
  if 'Thread dump' in line or 'ERROR' in line and 'WWL' not in line and not 'Exception' in line and 'has not responded' not in line:continue
  if any(s in line for s in ('WWL ENGINE RESUMED','Caused by','WWL seed','WWL fast','WWL common immutable fit','WWL async','WWL DIRECT PROFILE','WWL GROUND PROJECTION','WWL NATIVE GROUND CLASSIFIER','WWL PARALLEL PRECARVER','WWLNativeCityEngine] Enabling','WWLNativeCityEngine] Disabling','WWL ENGINE lazy','WWL ENGINE FAILED','WWL ENGINE native intent FAILED','WWL ENGINE publication failed','WWL ENGINE startup failed','Done (','ERROR','Exception','Stopping server')):print(line.rstrip(),flush=True)
def bot_reader(p):
 for line in p.stdout:
  botlogs.append(line)
  if 'BOT_CHUNK' in line:
   try:
    _,x,z=line.strip().split();coord=(int(x),int(z))
    if coord in targets:received[coord]=durable(*coord)
   except Exception as ex:errors.append(f'packet before durable publication: {line.strip()} {ex}')
  elif 'BOT_POSITION' in line:
   try:
    _,x,y,z,*_=line.strip().split();positions.append((float(x),float(y),float(z)))
   except Exception as ex:errors.append('position decode '+str(ex))
   print(line.rstrip(),flush=True)
  elif 'BOT_' in line:print(line.rstrip(),flush=True)
threading.Thread(target=reader,daemon=True).start()
def wait(predicate,why,secs=120):
 end=time.monotonic()+secs
 while time.monotonic()<end:
  if errors:raise RuntimeError(str(errors))
  if any('WWL ENGINE' in l and ('FAILED' in l or 'failed closed' in l) for l in lines):raise RuntimeError('engine publication failed closed')
  if predicate():return
  if proc.poll() is not None:break
  time.sleep(.1)
 print('SERVER TAIL',''.join(lines[-30:]),'BOT TAIL',''.join(botlogs[-8:]),flush=True)
 raise RuntimeError('timeout '+why+' received='+str(len(received))+' ticked='+str(len(ticked)))
def cmd(s):proc.stdin.write(s+'\n');proc.stdin.flush()
def absent(x,z):
 p=runtime/world/'region'/f'r.{x//32}.{z//32}.mca'
 if not p.exists():return True
 raw=p.read_bytes()[:4096];i=(x%32+32*(z%32))*4
 return len(raw)>=4096 and raw[i:i+4]==bytes(4)
bot=None
def restart_session():
 global proc,bot,lines,botlogs
 counts=len(commits)
 if bot is not None and bot.poll() is None:bot.terminate();bot.wait(timeout=20)
 cmd("save-all flush");wait(lambda:any("Saved the game" in l for l in lines),"save before restart")
 cmd("stop");assert proc.wait(timeout=180)==0 and not errors
 before={k:durable(*k) for k in commits};lines=[];botlogs=[]
 proc=subprocess.Popen(launch,cwd=runtime,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
 threading.Thread(target=reader,daemon=True).start()
 wait(lambda:any('Done (' in l for l in lines),'restart',500)
 assert any('WWL ENGINE RESUMED committed='+str(len(before))+' ' in l for l in lines)
 played=dict(received);received.clear()
 bot=subprocess.Popen(['node','bot.cjs'],cwd=out/'client',env=env,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
 threading.Thread(target=bot_reader,args=(bot,),daemon=True).start()
 wait(lambda:any('BOT_PLAY' in l for l in botlogs) and bool(set(received)&before.keys()),'player rejoin with original committed chunks',240)
 assert all(durable(*k)==digest for k,digest in before.items())
 print('WWL RESTART first-player reload passed',len(before),'retained',len(played),'prior packets',flush=True)
 received.update(played)
try:
 wait(lambda:any('Done (' in l for l in lines),'startup',3600)
 startup_elapsed=time.monotonic()-started
 print('WWL actual seed startup wall time seconds',round(startup_elapsed,2),flush=True)
 assert any('WWL ENGINE lazy normal generation ready' in l for l in lines)
 plan=runtime/world/'wwl-generated-city.json';doc=json.loads(plan.read_text())
 assert doc['world_seed']==seed and doc['stage']==('coarse-reserved' if fast else 'terrain-confirmed')
 assert doc['spawn'][0]==doc['spawn'][2]==0, 'first square and spawn must be origin'
 assert doc['origin_policy']['anchor']==[0,0]
 targets.update(tuple(map(int,k.split(','))) for k in doc['chunks'])
 if fast:
  import collections
  fixed=set()
  for key,chunk in doc['chunks'].items():
   cx,cz=map(int,key.split(','))
   for x,z,X,Z,y in chunk['grade_columns']:
    fixed.update((cx*16+i,cz*16+j) for j in range(z,Z+1) for i in range(x,X+1))
  edge={};queue=collections.deque()
  for x,z in fixed:
   for p in ((x+1,z),(x-1,z),(x,z+1),(x,z-1)):
    if p not in fixed and p not in edge:edge[p]=1;queue.append(p)
  while queue:
   p=queue.popleft();n=edge[p]
   if n==doc['transition_intent']['width']:continue
   x,z=p
   for q in ((x+1,z),(x-1,z),(x,z+1),(x,z-1)):
    if q not in fixed and q not in edge:edge[q]=n+1;queue.append(q)
  targets.update((x//16,z//16) for x,z in edge)

 assert targets and not (base/'native-city-acceptance.json').exists() and not (base/'city-plan.json').exists()
 cert={'spawn':doc['spawn']}
 print('Seed-only startup city',seed,len(targets),'slices spawn',cert['spawn'],flush=True)
 before={k for k in targets if (journal/f'c.{k[0]}.{k[1]}.wwlj').exists() or not absent(*k)}
 print('City chunks demanded by spawn init',len(before),flush=True)
 assert not before or side=='east' and all(max(abs(k[0]-cert['spawn'][0]//16),abs(k[1]-cert['spawn'][2]//16))<=12 for k in before), 'unbounded startup generation'
 for rule in ('randomTickSpeed 0','doWeatherCycle false','doDaylightCycle false','doMobSpawning false'):cmd('gamerule '+rule)
 env=dict(os.environ,WWL_BOT_SECONDS='5000')
 bot=subprocess.Popen(['node','bot.cjs'],cwd=out/'client',env=env,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
 threading.Thread(target=bot_reader,args=(bot,),daemon=True).start()
 wait(lambda:any('BOT_PLAY' in l for l in botlogs),'loopback bot join',45);cmd('gamemode spectator WWLCIProbe')
 if side=='west':assert not received and not before
 else:
  sx,sy,sz=cert['spawn'];home=(sx//16,sz//16)
  wait(lambda:home in received and home in ticked,'actual confirmed city first-join spawn',120)
  first_ready=time.monotonic()-started
  print('ACTUAL PLAYER FIRST JOIN confirmed city spawn delivered after receipt',home,'seconds',round(first_ready,2),flush=True)
 xmin=min(x for x,z in targets);xmax=max(x for x,z in targets);zmin=min(z for x,z in targets);zmax=max(z for x,z in targets)
 anchors=[(x,z) for z in range(zmin-2,zmax+3) for x in range(xmin-2,xmax+3)]
 around={a:{(a[0]+dx,a[1]+dz) for dx in range(-2,3) for dz in range(-2,3)}&targets for a in anchors}
 # First approach chosen near opposite city edge, then advance only to unowned
 # native terrain or already received managed chunks. Ordinary player view asks
 # all nearby chunks, never a plugin console generation/ticket API.
 first=(xmin-1 if side=='west' else xmax+1,(zmin+zmax)//2)
 if not around.get(first):first=max((a for a in anchors if a not in targets and (a[0]<xmin if side=='west' else a[0]>xmax)),key=lambda a:len(around[a]))
 visited=set();step=0
 while received.keys()!=targets or ticked!=targets:
  rem=targets-(set(received)&ticked)
  if step==0:a=first
  else:
   candidates=[a for a in anchors if a not in visited and (a not in targets or a in received) and around[a]&rem]
   if not candidates:raise RuntimeError('no legal normal player approach to remaining '+str(len(rem)))
   a=max(candidates,key=lambda v:(len(around[v]&rem),-v[0] if side=='west' else v[0],-v[1]))
  want=around[a];assert want
  visited.add(a);step+=1
  xx,zz=a[0]*16+8.5,a[1]*16+8.5;position_start=len(positions)
  cmd(f'tp WWLCIProbe {xx} 200 {zz}')
  wait(lambda:any(abs(x-xx)<0.01 and abs(z-zz)<0.01 for x,y,z in positions[position_start:]),'actual console teleport packet acknowledged '+str(a),30)
  print('ACKNOWLEDGED PLAYER POSITION',a,flush=True)
  if step==1 and fast and doc.get('transition_intent',{}).get('paper_apron_policy')in ('bounded-coast-and-local-span-v5','bounded-coast-and-local-span-v6','bounded-coast-and-local-span-v7','bounded-coast-and-local-span-v8','bounded-coast-and-local-span-v9','bounded-coast-and-local-span-v10','bounded-coast-and-local-span-v11'):
   wait(lambda:any('WWL async command destination completed '+str(a[0])+','+str(a[1])+' moved=true' in l for l in lines),
        'actual authorized asynchronous cold destination',10)
  wait(lambda:want.issubset(received) and want.issubset(ticked),'ordinary player view '+str(a),120)
  print('PLAYER VIEW',step,a,'received',len(received),'ticking',len(ticked),'targets',len(targets),flush=True)
  if step==1:
   # First join already visited the city spawn. A distant witness must
   # be determined geometrically from BOTH demand centers, not just the
   # latest teleport (which can nominate an already legitimately visited chunk).
   def dist(k,c):return max(abs(k[0]-c[0]),abs(k[1]-c[1]))
   distant=max(sorted(targets),key=lambda k:min(dist(k,a),dist(k,home)))
   assert min(dist(distant,a),dist(distant,home))>8,('no valid distant witness',distant,a,home)
   assert absent(*distant) and not (journal/f'c.{distant[0]}.{distant[1]}.wwlj').exists() and distant not in received,('distant target unexpectedly touched',distant,a,home)
   print('Distant city target physically absent/unclaimed after first actual view',distant,flush=True)
   if side=='west':restart_session()
 if side=='east':restart_session()
 assert set(received)==targets and ticked==targets and set(commits)==targets and all(received[k]==commits[k]['scope'] for k in targets)
finally:
 if bot is not None and bot.poll() is None:bot.terminate();bot.wait(timeout=20)
 if proc.poll() is None:
  cmd('stop')
  try:proc.wait(timeout=180)
  except subprocess.TimeoutExpired:proc.kill();proc.wait();raise
assert proc.returncode==0 and not errors
from cold_city_player import verify
proof=verify(runtime/world,base/'planned-protection',commits,seed)
artifact=out/'city-player-artifact';artifact.mkdir()
audit={'world_seed':seed,'world_generated_plan_sha256':hashlib.sha256(plan.read_bytes()).hexdigest(),
 'actual_normal_view_all_chunks':len(targets),'native_tick_release_all_chunks':len(ticked),'first_startup_wall_seconds':round(startup_elapsed,2),'first_spawn_packet_and_tick_seconds':round(first_ready,2),'cold_first_login_target_seconds':60 if fast else None,'cold_first_login_target_pass':first_ready<=60 if fast else None,'cold_protected_digest':proof,'native_gravity_ticks':sum(v['gravity'] for v in commits.values()),'native_gravity_falling':sum(v['falling'] for v in commits.values()),
 'spawn':doc['spawn'],'scope':'seed-based startup, no external plan or acceptance file; ordinary native player demand, restart and protected cold state'}
(artifact/'seed-player-audit.json').write_text(json.dumps(audit,sort_keys=True)+'\n')
for f in ('admission-agent.jar','admission-bridge.jar','fullcap-agent.jar','fullcap-bridge.jar'):shutil.copyfile(runtime/f,artifact/f)
shutil.copyfile(out/'probe.jar',artifact/'WWLNativeCityEngine.jar')
(artifact/'SHA256SUMS').write_text(''.join(hashlib.sha256(p.read_bytes()).hexdigest()+'  '+p.name+'\n' for p in sorted(artifact.iterdir())))
print('WWL ACTUAL SEED STARTUP AND NORMAL PLAYER CITY PASS',audit,flush=True)
if fast:assert first_ready<=60, 'actual cold spawn packet and tick exceeded 60 seconds'
