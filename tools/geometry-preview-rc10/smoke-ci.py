"""Isolated synthetic comparison proof; never reads a player world."""
import hashlib,json,os,pathlib,shutil,subprocess,threading,time
assert os.environ.get('GITHUB_ACTIONS')=='true' and os.environ.get('WWL_DESIGNATED_BUILD')=='1'
out=pathlib.Path(os.environ['WWL_GEOMETRY_OUTPUT']).resolve()
assert out.is_relative_to(pathlib.Path(os.environ['RUNNER_TEMP']).resolve())
runtime=out/'runtime'; assert not (runtime/'seamtest').exists() and not (runtime/'plugins').exists()
plugins=runtime/'plugins'; plugins.mkdir()
shutil.copyfile(out/'artifact/WWLGenerationEngine-geometry-preview.jar',plugins/'WWLGenerationEngine-geometry-preview.jar')
data=plugins/'WWLGenerationEngine';data.mkdir()
def write(name,obj):
    raw=(json.dumps(obj,sort_keys=True,separators=(',',':'))+'\n').encode();(data/name).write_bytes(raw)
    return hashlib.sha256(raw).hexdigest()
layout=write('city-layout.json',{'fixture':'public geometry preview'})
state='minecraft:chest[facing=north,type=single,waterlogged=false]'
ops=[[0,64,0,15,64,15,'minecraft:grass_block'],[0,64,0,3,64,3,'minecraft:dirt_path'],
     [5,64,1,5,64,1,'minecraft:waxed_cut_copper'],[6,64,1,6,64,1,'minecraft:waxed_exposed_cut_copper'],
     [7,64,1,7,64,1,'minecraft:waxed_weathered_cut_copper'],[8,65,1,8,65,1,'minecraft:hay_block[axis=y]'],
     [10,65,1,10,65,1,'minecraft:stone_bricks'],[11,65,1,11,65,1,'minecraft:wall_torch[facing=east]'],
     [5,65,6,5,65,6,state],[7,65,6,7,65,6,state]]
def chest(x,metadata): return {'id':'minecraft:chest','x':x,'y':65,'z':6,'local_pos':[x,65,6],'block_state':state,'nbt':metadata}
city={'grade_mask':[[0,0,15,15]],'grade_columns':[[0,0,15,15,64]],'operations':ops,
      'block_entities':[chest(5,{'Items':[]}),chest(7,{'LootTable':'minecraft:chests/village/village_plains_house','LootTableSeed':42})]}
sha=write('city-operations.json',{'schema_version':2,'world_seed':42,'generator_version':'geometry-preview-synthetic/1',
    'ground_block_y':64,'city_layout_sha256':layout,'bounds':[0,15,0,15],'chunks':{'0,0':city}})
write('manifest.json',{'schema_version':1,'world_seed':42,'generator_version':'geometry-preview-synthetic/1',
    'city_bounds':[0,15,0,15],'city_grade_y':64,'city_layout_sha256':layout,'city_operations_sha256':sha,
    'rules':{'base_generator':'vanilla-seeded','transition_width':0,'seam':{'enabled':False,'band_blocks':4,'max_delta':4,'policy':'preview'},
    'city':{'generation_policy':'fresh-test','biome':'minecraft:plains','elevation_policy':'shared-graded-field-v1','basements':{'enabled':True,'min_y':-64}},
    'lifecycle':{'enabled':False,'mode':'protective','protected_city':True,'preserve_player_inventory':True,'rollover_seconds':None,'rules_version':1}}})
(data/'config.yml').write_text('worlds: [seamtest]\ndisposable-fresh-worlds: [seamtest]\nacknowledge-disposable-fresh-city: true\nacknowledge-disposable-fresh-finalize: true\nblock-logins-until-finalized: true\nacknowledge-experimental-apply: false\nacknowledge-disposable-fresh-transition: false\nfresh-preparation-mode: FULL\nfresh-preparation-concurrency: 2\nfresh-preparation-tick-budget-ms: 10\n')
(runtime/'eula.txt').write_text('eula=true\n')
flat={'biome':'minecraft:plains','layers':[{'block':'minecraft:bedrock','height':1},{'block':'minecraft:stone','height':124},{'block':'minecraft:dirt','height':3},{'block':'minecraft:grass_block','height':1}], 'structure_overrides':[]}
(runtime/'server.properties').write_text('level-name=seamtest\nlevel-seed=42\nlevel-type=minecraft\\:flat\ngenerator-settings='+json.dumps(flat,separators=(',',':'))+'\nserver-ip=127.0.0.1\nserver-port=25591\ngenerate-structures=false\nallow-nether=false\nview-distance=3\nsimulation-distance=3\nenable-rcon=false\nmax-tick-time=-1\n')
(runtime/'bukkit.yml').write_text('settings:\n  allow-end: false\n')
proc=subprocess.Popen(['java','-Xms512M','-Xmx3G','-XX:ActiveProcessorCount=2','-jar','paper.jar','nogui'],cwd=runtime,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
lines=[]
def reader():
 for line in proc.stdout:
  lines.append(line)
  if any(s in line for s in ('WWL','Done (','ERROR','Exception','Stopping server','Saved the game')): print(line.rstrip(),flush=True)
thread=threading.Thread(target=reader,daemon=True);thread.start()
def wait(sub,start=0,secs=180):
 end=time.monotonic()+secs
 while time.monotonic()<end:
  if any(sub in line for line in lines[start:]):return
  if any('WWL seamtest: FAILED' in line or 'City palette rejected' in line for line in lines[start:]):raise RuntimeError('fresh locked/failure')
  if proc.poll() is not None:break
  time.sleep(.15)
 raise RuntimeError('timeout '+sub)
def cmd(s):proc.stdin.write(s+'\n');proc.stdin.flush()
try:
 wait('Done (',secs=300)
 assert any('WWL prejoin gate armed' in line for line in lines)
 cmd('gamerule randomTickSpeed 0')
 cmd('wwlprepare status');wait('WAITING')
 start=len(lines);cmd('wwlprepare start seamtest')
 wait('READY 1/1',start,300)
 assert any('READY 1/1' in line and 'audit mismatches=0' in line for line in lines[start:])
 start=len(lines);cmd('save-all flush');wait('Saved the game',start)
finally:
 if proc.poll() is None:
  cmd('stop')
  try:proc.wait(timeout=90)
  except subprocess.TimeoutExpired:proc.kill();proc.wait();raise
 thread.join(timeout=5)
assert proc.returncode==0
(out/'artifact/TEST-REPORT.txt').write_text('Synthetic Paper 1.21.1-133 comparison: compiler/pure suites passed; fresh prejoin gate armed; exact palette and empty/loot chest fixture; READY 1/1, audit mismatches=0; clean stop. No real login, private plan, wild ecology or production verification.\n')
print('Geometry preview synthetic READY gate and exact native audit PASS')
