"""Hosted bare Youer baseline versus actual fast first-city cold/restart login.
A port or Done alone is not success: require ordinary client PLAY + map chunk.
Full-city exploration remains a separate qualification stage.
"""
import hashlib,json,os,pathlib,shutil,subprocess,threading,time,sys
assert os.environ.get('GITHUB_ACTIONS')=='true' and os.environ.get('WWL_DESIGNATED_BUILD')=='1'
r=pathlib.Path(os.environ['WWL_YOUER_PRIMARY_RUNTIME']).resolve();assert r.is_relative_to(pathlib.Path(os.environ['RUNNER_TEMP']).resolve())
seed=int(os.environ.get('WWL_CITY_SEED','123'));world='wwl-youer-city-public-scratch';base='wwl-bare-baseline-public-scratch';jar=r/'mods'/'WWLYouerNativeCity.jar';hold=r.parent/'wwl-test-held.jar'
client=r.parent/'login-client';client.mkdir();shutil.copyfile(pathlib.Path(__file__).with_name('bot.cjs'),client/'bot.cjs');subprocess.run(['npm','install','--ignore-scripts','--no-audit','--no-fund','--save-exact','minecraft-protocol@1.54.0'],cwd=client,check=True)
(r/'bukkit.yml').write_text('settings:\n  allow-end: false\n')
def visit(name,mod,repeat=False):
 (r/'server.properties').write_text(f'level-name={name}\nlevel-seed={seed}\nserver-ip=127.0.0.1\nserver-port=25593\ngenerate-structures=true\nallow-nether=false\nview-distance=4\nsimulation-distance=3\nenable-rcon=false\nmax-tick-time=-1\nonline-mode=false\nenforce-secure-profile=false\nallow-flight=true\nspawn-protection=0\nlevel-type=minecraft:normal\n')
 begin=time.monotonic();p=subprocess.Popen(['java','-Xms1G','-Xmx6G','-XX:ActiveProcessorCount=3','-Dterminal.jline=false','-Dterminal.ansi=false',f'-Dwwl.youer.world-root={r/name}','-jar','youer.jar','nogui'],cwd=r,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
 lines=[];botlogs=[];chunks=set();fail=[];bot=None
 def reader():
  for l in p.stdout:
   lines.append(l)
   if any(t in l for t in ('WWL YOUER CITY FAIL','Failed to start the minecraft server','Exception generating new chunk','WWL local native admission declined')):fail.append(l)
   if any(t in l for t in ('WWL FAST','WWL YOUER','Exception','Caused by','ERROR','Done (','Stopping server','Saved the game','logged in with entity id')):print(l.strip(),flush=True)
 threading.Thread(target=reader,daemon=True).start()
 def readbot(b):
  for l in b.stdout:
   botlogs.append(l)
   if 'BOT_CHUNK ' in l:
    _,x,z=l.strip().split();chunks.add((int(x),int(z)))
   else:print(l.strip(),flush=True)
 def wait(f,what,timeout=180):
  deadline=time.monotonic()+timeout
  while time.monotonic()<deadline and p.poll() is None and not fail:
   if f():return
   if bot is not None and bot.poll() is not None:break
   time.sleep(.1)
  raise RuntimeError(what+' '+str(fail)+' tail '+''.join(lines[-30:])+''.join(botlogs[-10:]))
 def cmd(s):p.stdin.write(s+'\n');p.stdin.flush()
 def seen(s):return any(s in l for l in lines)
 try:
  wait(lambda:seen('Done ('),'startup failed',240);done=time.monotonic()-begin
  plan=None;targets=set()
  if mod:
   plan=json.loads((r/name/'wwl-generated-city.json').read_text());assert plan['stage']=='coarse-reserved' and plan['origin_anchored'] and plan['spawn'][::2]==[0,0] and plan['program_counts']['home']>=50
   targets={tuple(map(int,k.split(','))) for k in plan['chunks']};assert seen('WWL FAST ORIGIN 16 exact plaza slices ready')
   far=max(targets,key=lambda k:abs(k[0])+abs(k[1]));f=r/name/'region'/f'r.{far[0]//32}.{far[1]//32}.mca'
   if f.exists():
    with f.open('rb') as stream:stream.seek((far[0]%32+32*(far[1]%32))*4);assert stream.read(4) in (b'',bytes(4)),far
  for rule in ('randomTickSpeed 0','doWeatherCycle false','doDaylightCycle false','doMobSpawning false'):cmd('gamerule '+rule)
  bot=subprocess.Popen(['node','bot.cjs'],cwd=client,env=dict(os.environ,WWL_BOT_SECONDS='240'),stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1);threading.Thread(target=readbot,args=(bot,),daemon=True).start()
  wait(lambda:any('BOT_PLAY' in l for l in botlogs) and ((0,0) in chunks if mod else bool(chunks)),'ordinary player play + first chunk',120);login=time.monotonic()-begin
  if mod:assert far not in chunks
  print('WWL LOGIN PROOF',name,'restart',repeat,'done_seconds',done,'ordinary_login_seconds',login,'first_chunks',len(chunks),flush=True)
  cmd('save-all flush');wait(lambda:seen('Saved the game'),'save')
 finally:
  if bot is not None and bot.poll() is None:bot.terminate();bot.wait(timeout=20)
  if p.poll() is None:
   if fail:p.terminate()
   else:cmd('stop')
   try:p.wait(timeout=120)
   except subprocess.TimeoutExpired:p.kill();p.wait();raise
 assert p.returncode==0 and not fail
 return {'done_seconds':done,'ordinary_login_seconds':login,'received_chunks':len(chunks)}
assert jar.exists() and not hold.exists();jar.rename(hold)
try:b=visit(base,False)
finally:hold.rename(jar)
a=visit(world,True);first=(r/world/'wwl-generated-city.json').read_bytes();pins={p.name:p.read_bytes() for p in (r/world/'wwl-generated-city-pins').glob('c.*.json')};assert pins
c=visit(world,True,True);assert first==(r/world/'wwl-generated-city.json').read_bytes();assert all((r/world/'wwl-generated-city-pins'/k).read_bytes()==v for k,v in pins.items())
proof={'seed':seed,'native_baseline':b,'first_login':a,'restart_login':c,'cold_plan_sha256':hashlib.sha256(first).hexdigest(),'persisted_slice_pins':len(pins),'incremental_seconds':a['ordinary_login_seconds']-b['ordinary_login_seconds'],'full_city_qualification':False,'scope':'actual ordinary first player origin protocol and saved restart; not full city demand'}
out=pathlib.Path(os.environ['WWL_YOUER_VERIFIED']);out.mkdir();(out/'fast-login-proof.json').write_text(json.dumps(proof,sort_keys=True)+'\n');print('WWL FAST LOGIN BENCHMARK',proof,flush=True)
assert proof['incremental_seconds']<=60,proof
