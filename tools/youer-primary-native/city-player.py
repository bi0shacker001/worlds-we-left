"""Public hosted Youer full-city player visit with an independent stopped-world audit."""
import collections,hashlib,json,os,pathlib,re,shutil,subprocess,sys,threading,time
assert os.environ.get('GITHUB_ACTIONS')=='true' and os.environ.get('WWL_DESIGNATED_BUILD')=='1'
r=pathlib.Path(os.environ['WWL_YOUER_PRIMARY_RUNTIME']).resolve()
assert r.is_relative_to(pathlib.Path(os.environ['RUNNER_TEMP']).resolve())
seed=int(os.environ.get('WWL_CITY_SEED','123'))
world='wwl-youer-city-public-scratch'
plan=r/world/'wwl-generated-city.json'
doc=None;targets=set();perimeter=os.environ.get('WWL_PERIMETER_TEST')=='1';explicit=os.environ.get('WWL_PERIMETER_EXPLICIT')=='1'
assert not (r/world).exists()
if perimeter:
 # Explicit Cycle-owned test region; not a prebuilt city/map or certificate.
 # Same arbitrary-seed normal planner selects site within actual ownership.
 (r/world).mkdir()
 (r/world/'worldcycle.properties').write_text('enabled=true\nmode=protective\nintervalMinutes=1440\nlethalCycle=false\n'+('wwlProtectedRegion.starting-city=-36,-28,27,43\n' if explicit else 'wwlProtectionExteriorBlocks=128\n'))
 (r/'wwl-city').mkdir(exist_ok=True)
 (r/'wwl-city'/'planner.json').write_text('{"site_attempts":4}\n')
(r/'server.properties').write_text(f'level-name={world}\nlevel-seed={seed}\nserver-ip=127.0.0.1\nserver-port=25593\ngenerate-structures=true\nallow-nether=false\nview-distance=4\nsimulation-distance=3\nenable-rcon=false\nmax-tick-time=-1\nonline-mode=false\nenforce-secure-profile=false\nallow-flight=true\nspawn-protection=0\nlevel-type=minecraft:normal\n')
(r/'bukkit.yml').write_text('settings:\n  allow-end: false\n')
client=r.parent/'client';client.mkdir();shutil.copyfile(pathlib.Path(__file__).with_name('bot.cjs'),client/'bot.cjs')
subprocess.run(['npm','install','--ignore-scripts','--no-audit','--no-fund','--save-exact','minecraft-protocol@1.54.0'],cwd=client,check=True)
def absent(k):
 x,z=k;p=r/world/'region'/f'r.{x//32}.{z//32}.mca'
 if not p.exists():return True
 with p.open('rb') as f:f.seek((x%32+32*(z%32))*4);header=f.read(4)
 print('WWL far-slot probe',k,p.name,p.stat().st_size,header.hex(),flush=True)
 return header in (b'',bytes(4))
def visit(restart):
 global doc,targets
 opts=['-Dwwl.youer.protected-perimeter=true','-Dwwl.youer.survey-width=1152','-Dwwl.youer.survey-depth=1280','-Dwwl.youer.site-attempts=1'] if perimeter else []
 if perimeter and explicit:opts.append('-Dwwl.youer.explicit-cycle-region=true')
 proc=subprocess.Popen(['java','-Xms1G','-Xmx6G','-XX:ActiveProcessorCount=3','-Dterminal.jline=false','-Dterminal.ansi=false',
   '-Dwwl.youer.site-center-x=-64','-Dwwl.youer.site-center-z=128','-Dwwl.youer.survey-width=768','-Dwwl.youer.survey-depth=1024','-Dwwl.youer.site-attempts=2',f'-Dwwl.youer.world-root={r/world}',*opts,'-jar','youer.jar','nogui'],cwd=r,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
 lines=[];botlogs=[];received=set();fail=[];bot=None
 def reader():
  for l in proc.stdout:
   lines.append(l)
   if 'WWL YOUER CITY FAIL' in l or 'Failed to start the minecraft server' in l or 'Exception generating new chunk' in l:fail.append(l)
   if any(v in l for v in ('WWL YOUER','WWL seed','Exception','Caused by','ERROR','Done (','Stopping server','Saved the game','WWLCIProbe joined','logged in with entity id')):print(l.strip(),flush=True)
 threading.Thread(target=reader,daemon=True).start()
 def clientreader(b):
  for l in b.stdout:
   botlogs.append(l)
   if 'BOT_CHUNK ' in l:
    _,x,z=l.strip().split();received.add((int(x),int(z)))
   else:print(l.strip(),flush=True)
 def wait(pred,msg,timeout=180):
  end=time.monotonic()+timeout
  while time.monotonic()<end and proc.poll() is None and not fail:
   if pred():return
   if bot is not None and bot.poll() is not None:break
   time.sleep(.2)
  print('Server diagnostics',''.join(lines[-40:]),''.join(botlogs[-12:]),flush=True)
  raise RuntimeError(msg+' received='+str(len(received&targets))+' fail='+str(fail[:4]))
 def cmd(s):proc.stdin.write(s+'\n');proc.stdin.flush()
 def seen(s):return any(s in l for l in lines)
 try:
  wait(lambda:seen('Done ('),'server startup',3600)
  doc=json.loads(plan.read_text());assert doc['world_seed']==seed and doc['runtime_planner_version']=='wwl-runtime-plan-v41'
  targets={tuple(map(int,k.split(','))) for k in doc['chunks']};assert targets and doc['program_counts']['home']>=50
  if perimeter:
   ownership={tuple(k) for k in doc['cycle_authority_binding']['protected_chunks']}
   assert targets<=ownership and doc['perimeter_audit']['wall']['closed_loop']
   assert doc['perimeter_audit']['wall']['gates']>=2
   routes=doc['exploration_endpoints']
   assert routes and any(t['length_blocks']>=100 for t in routes),'no actual 100-block exploration route'
   assert all(all((x//16,z//16) not in ownership for x,z in t['exact_boundary_next_row']) for t in routes)
   assert (r/world/'worldcycle'/'protected-chunks.bin').is_file()
   if not restart and not explicit:assert seen('WWL native plan confirmed and Cycle protection durably adopted')
   print('WWL authoritative perimeter routes',len(routes),'gates',doc['perimeter_audit']['wall']['gates'],'owned chunks',len(ownership),flush=True)
  assert seen('3b807bbe') and seen('WWL YOUER CITY READY '+str(len(targets)))
  if not restart:assert seen('WWL YOUER CITY PLAZA')
  for rule in ('randomTickSpeed 0','doWeatherCycle false','doDaylightCycle false','doMobSpawning false','spectatorsGenerateChunks true'):cmd('gamerule '+rule)
  sx,sy,sz=doc['spawn'];home=sx//16,sz//16
  if not restart:
   far=max(targets,key=lambda k:abs(k[0]-home[0])+abs(k[1]-home[1]))
   assert absent(far),('far slot already present immediately at startup',far)
  bot=subprocess.Popen(['node','bot.cjs'],cwd=client,env=dict(os.environ,WWL_BOT_SECONDS='4000'),stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
  threading.Thread(target=clientreader,args=(bot,),daemon=True).start()
  wait(lambda:any('BOT_PLAY' in l for l in botlogs),'ordinary player join')
  cmd('gamemode spectator WWLCIProbe')
  wait(lambda:home in received,'first join plaza')
  if restart:
   assert not seen('WWL YOUER CITY APPLIED')
  else:
   far=max(targets,key=lambda k:abs(k[0]-home[0])+abs(k[1]-home[1]))
   print('WWL far client membership',far,far in received,flush=True)
   assert far not in received and absent(far)
   print('WWL ordinary first join',home,'far slot absent',far,flush=True)
   xmin=min(x for x,z in targets);xmax=max(x for x,z in targets);zmin=min(z for x,z in targets);zmax=max(z for x,z in targets)
   anchors=[(x,z) for z in range(zmin,zmax+1) for x in range(xmin,xmax+1)]
   around={a:{(a[0]+dx,a[1]+dz) for dx in range(-3,4) for dz in range(-3,4) if dx*dx+dz*dz<=12}&targets for a in anchors}
   while targets-received:
    todo=targets-received
    a=max(anchors,key=lambda k:len(around[k]&todo));want=around[a];assert want&todo
    cmd(f'tp WWLCIProbe {a[0]*16+8.5} 200 {a[1]*16+8.5}')
    wait(lambda:want<=received,'player view '+str(a),210)
    print('WWL ordinary demand',a,'delivered',len(received&targets),flush=True)
   assert seen('WWL YOUER CITY APPLIED '+str(len(targets))+'/'+str(len(targets)))
   cmd(f'tp WWLCIProbe {sx+0.5} {sy} {sz+0.5}')
   time.sleep(3)
  cmd('save-all flush');wait(lambda:seen('Saved the game'),'save')
 finally:
  if bot is not None and bot.poll() is None:bot.terminate();bot.wait(timeout=20)
  if proc.poll() is None:
   if fail:proc.terminate()
   else:cmd('stop')
   try:proc.wait(timeout=180)
   except subprocess.TimeoutExpired:proc.kill();proc.wait();raise
 assert not fail and proc.returncode==0
 return len(received&targets)
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parent.parent/'native-inventory-detached'))
from cold_city_player import verify
def audit(label):
 pins=json.loads((r/world/'wwl-generated-city-proof.json').read_text());assert pins['plan_sha256']==hashlib.sha256(plan.read_bytes()).hexdigest() and set(pins['chunks'])==set(doc['chunks'])
 proof=r.parent/label;proof.mkdir();commits={}
 for k,v in pins['chunks'].items():
  x,z=map(int,k.split(','));commits[x,z]={'protected':v['protected_digest'],'marks':v['native_marks']}
  (proof/f'c.{x}.{z}.json').write_text(json.dumps({'digest':v['protected_digest'],'mask':v['protected_mask'],'native_marks':v['native_marks']}))
 result=verify(r/world,proof,commits,seed)
 print('WWL YOUER COLD ALL PROTECTED CELLS AND BIOMES',result,flush=True)
 return result
try:
 n=visit(False);a=audit('first');m=visit(True);b=audit('restart')
except BaseException:
 # Small planner diagnostic artifacts only, never region records, raw
 # native survey data, auth, or real user worlds.
 diagnostic=r.parent/'perimeter-diagnostics';diagnostic.mkdir(exist_ok=True)
 state={'generated_plan_exists':plan.exists(),'durable_cycle_registry_exists':(r/world/'worldcycle'/'protected-chunks.bin').exists(),'physical_region_file_count':len(list((r/world/'region').glob('*.mca')))}
 (diagnostic/'startup-state.json').write_text(json.dumps(state,sort_keys=True)+'\n');print('WWL disposable startup state',state,flush=True)
 for src in (r/world).glob('wwl-seed-planning-*'):
  for f in src.rglob('*'):
   if f.is_file() and (f.name in ('runtime-report.json','wall-contour-analysis.json','gate-records.json','audit.json') or f.name.startswith('planner-') and f.suffix=='.log'):
    if f.stat().st_size>2_000_000:continue
    dst=diagnostic/src.name/f.relative_to(src);dst.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(f,dst)
 raise
assert n==len(targets) and a==b
art=r.parent/'city-verified';art.mkdir()
(art/'proof.json').write_text(json.dumps({'plan_sha256':hashlib.sha256(plan.read_bytes()).hexdigest(),'first_received':n,'restart_received':m,'before_restart':a,'after_restart':b,'runtime':'public Youer 1055 native player qualification with authoritative perimeter' if perimeter else 'public Youer 1055 bare native player qualification'},sort_keys=True)+'\n')
shutil.copyfile(r/world/'wwl-generated-city-proof.json',art/'youer-preflight.json')
shutil.copyfile(plan,art/'city-plan.json')
shutil.copyfile(r/'mods'/'WWLYouerNativeCity.jar',art/'WWLYouerNativeCity.jar')
shutil.copyfile(plan,art/'city-plan.json')
print('WWL YOUER FULL CITY PLAYER AND RESTART PASS' ,n,a,flush=True)
from cold_perimeter_map import render
try:
 print('WWL actual saved overhead map',render(r/world,targets,seed,art),flush=True)
except Exception as exc:
 (art/'map-error.txt').write_text(str(exc)+'\n')
 raise
finally:
 (art/'SHA256SUMS').write_text(''.join(hashlib.sha256(f.read_bytes()).hexdigest()+'  '+f.name+'\n' for f in sorted(art.iterdir()) if f.is_file() and f.name!='SHA256SUMS'))
