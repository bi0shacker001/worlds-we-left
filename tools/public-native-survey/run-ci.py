"""GitHub acceptance-only public native donor survey. No player server or private source."""
import collections,gzip,hashlib,json,os,pathlib,shutil,subprocess,sys,threading,time
assert os.environ.get('GITHUB_ACTIONS')=='true' and os.environ.get('WWL_DESIGNATED_BUILD')=='1'
out=pathlib.Path(os.environ['WWL_SURVEY_OUTPUT']).resolve(); assert out.is_relative_to(pathlib.Path(os.environ['RUNNER_TEMP']).resolve())
seed=int(os.environ['WWL_PUBLIC_SEED']); assert seed in (42,8675309,20261223,314159265)
bounds=[int(x) for x in os.environ['WWL_SURVEY_BOUNDS'].split(',')];city=[int(x) for x in os.environ['WWL_SURVEY_CITY'].split(',')]
assert len(bounds)==len(city)==4 and all(abs(x)<=8192 for x in bounds+city)
assert bounds[0]%16==bounds[2]%16==0 and bounds[1]%16==bounds[3]%16==15 and (bounds[1]-bounds[0]+1)*(bounds[3]-bounds[2]+1)==786432
runtime=out/'runtime'; assert not (runtime/'survey').exists() and not (runtime/'plugins').exists()
width=48
# Two-chunk halo only in this independent CI native evidence generator.
x0,x1,z0,z1=bounds; halo=[x0//16-2,x1//16+2,z0//16-2,z1//16+2]
plugins=runtime/'plugins';plugins.mkdir()
shutil.copyfile(out/'WWLDonorSampler.jar',plugins/'WWLDonorSampler.jar')
data=plugins/'WWLDonorSampler';data.mkdir()
(data/'config.yml').write_text(f'authorized-disposable-donor: true\nworld: survey\nseed: {seed}\n')
(runtime/'eula.txt').write_text('eula=true\n')
(runtime/'server.properties').write_text(f'level-name=survey\nlevel-seed={seed}\nserver-ip=127.0.0.1\nserver-port=25591\n'
 'generate-structures=false\nallow-nether=false\nview-distance=3\nsimulation-distance=3\nenable-rcon=false\nmax-tick-time=-1\nonline-mode=true\n')
(runtime/'bukkit.yml').write_text('settings:\n  allow-end: false\n')
proc=subprocess.Popen(['java','-Xms1G','-Xmx5G','-XX:ActiveProcessorCount=4','-jar','paper.jar','nogui'],cwd=runtime,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
lines=[]
def reader():
 for line in proc.stdout:
  lines.append(line)
  if any(s in line for s in ('WWL native donor','Done (','ERROR','Exception','Stopping server','Saved the game')):print(line.rstrip(),flush=True)
thread=threading.Thread(target=reader,daemon=True);thread.start()
def wait(sub,start=0,secs=180):
 end=time.monotonic()+secs
 while time.monotonic()<end:
  if any(sub in line for line in lines[start:]):return
  if any('WWL native donor FAILED' in line for line in lines[start:]):raise RuntimeError('native survey failed')
  if proc.poll() is not None:break
  time.sleep(.25)
 raise RuntimeError('timeout '+sub)
def cmd(s):proc.stdin.write(s+'\n');proc.stdin.flush()
try:
 wait('Done (',secs=300)
 cmd('gamerule randomTickSpeed 0');cmd('gamerule doWeatherCycle false');cmd('gamerule doDaylightCycle false')
 cmd('gamerule doMobSpawning false')
 start=len(lines);cmd('wwldonor start survey '+' '.join(str(v) for v in halo))
 wait('WWL native donor READY',start,1800)
 start=len(lines);cmd('save-all flush');wait('Saved the game',start,240)
finally:
 if proc.poll() is None:
  cmd('stop')
  try:proc.wait(timeout=120)
  except subprocess.TimeoutExpired:proc.kill();proc.wait();raise
 thread.join(timeout=5)
assert proc.returncode==0
manifest=out/'public-survey-parameters.json';manifest.write_text(json.dumps({'world_seed':seed,'city_bounds':city,'rules':{'transition_width':width}},sort_keys=True)+'\n')
profile=out/'numeric-profile.json'
subprocess.run([sys.executable,str(pathlib.Path(__file__).with_name('profile.py')),str(runtime/'survey'),str(manifest),str(profile),
 '--paper-build','Paper 1.21.1 build 133 / launcher SHA256 39bd8c00b9e18de91dcabd3cc3dcfa5328685a53b7187a2f63280c22e2d287b9',
 '--survey-bounds',*map(str,bounds),'--top-map',str(out/'top-block-map.json')],check=True)
j=json.loads(profile.read_bytes()); heights=collections.Counter();biomes=collections.Counter();water=0
for c in j['chunks'].values():
 assert len(c['columns'])==len(c['surface_biomes'])
 for row,biome in zip(c['columns'],c['surface_biomes']):
  heights[row[2]]+=1;biomes[biome]+=1;water+=row[5] is not None
assert sum(heights.values())==j['sampled_columns']==(x1-x0+1)*(z1-z0+1)
artifact=out/'artifact';artifact.mkdir()
p=artifact/'native-profile.json.gz'
with p.open('wb') as stream:
 with gzip.GzipFile(fileobj=stream,mode='wb',mtime=0) as z:
  with profile.open('rb') as f:shutil.copyfileobj(f,z)
top=artifact/'top-block-map.json.gz'
with top.open('wb') as stream:
 with gzip.GzipFile(fileobj=stream,mode='wb',mtime=0) as z:
  with (out/'top-block-map.json').open('rb') as f:shutil.copyfileobj(f,z)
prov={'top_block_map_sha256':hashlib.sha256((out/'top-block-map.json').read_bytes()).hexdigest(),'seed':seed,'native_build':133,'bounds':bounds,'sampled_columns':j['sampled_columns'],'full_chunks':len(j['chunks']),
      'height_range':[min(heights),max(heights)],'height_histogram':dict(heights),'surface_biomes':dict(biomes),
      'water_columns':water,'uncompressed_profile_sha256':hashlib.sha256(profile.read_bytes()).hexdigest(),
      'native_worldgen_nbt_sha256':j['native_worldgen_nbt_sha256'],'scope':'reproducible public CI donor, cold FULL numeric profile; not gameplay pregen or analytical virtual solver'}
(artifact/'PROVENANCE.json').write_text(json.dumps(prov,sort_keys=True,indent=2)+'\n')
(artifact/'SHA256SUMS').write_text(''.join(hashlib.sha256(f.read_bytes()).hexdigest()+'  '+f.name+'\n' for f in sorted(artifact.iterdir())))
print(json.dumps(prov,sort_keys=True))
