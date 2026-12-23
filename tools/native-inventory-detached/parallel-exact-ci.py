"""Hosted exact detached CARVERS worker parity; no physical target generation."""
import os,pathlib,shutil,subprocess,threading,time,zipfile
assert os.environ.get('GITHUB_ACTIONS')=='true' and os.environ.get('WWL_DESIGNATED_BUILD')=='1'
out=pathlib.Path(os.environ['WWL_NATIVE_OUTPUT']).resolve()
assert out.is_relative_to(pathlib.Path(os.environ['RUNNER_TEMP']).resolve())
r=out/'runtime';name='wwl-virtual-scratch';assert not (r/name).exists()
(r/'plugins').mkdir()
# Temporary test harness uses the native reference command rather than the
# production NativeCityEngine entrypoint. No modified plugin is published.
with zipfile.ZipFile(out/'probe.jar') as source,zipfile.ZipFile(r/'plugins/probe.jar','w',zipfile.ZIP_DEFLATED) as probe:
 for info in source.infolist():
  if info.filename!='plugin.yml':probe.writestr(info,source.read(info.filename))
 probe.writestr('plugin.yml',"name: WWLDetachedTerrainProbe\nversion: 0.1\nmain: com.oniimediaworks.wwlboundary.detached.NativeReferenceProbe\napi-version: '1.21'\nload: STARTUP\ncommands:\n  wwlvirtual:\n    description: Read-only scratch probe\n")
(r/'eula.txt').write_text('eula=true\n')
(r/'server.properties').write_text(f'level-name={name}\nlevel-seed=20261223\nserver-ip=127.0.0.1\nserver-port=25591\ngenerate-structures=false\nallow-nether=false\nview-distance=3\nsimulation-distance=3\nonline-mode=true\nmax-tick-time=-1\n')
(r/'bukkit.yml').write_text('settings:\n  allow-end: false\nworlds:\n  wwl-virtual-scratch:\n    generator: WWLDetachedTerrainProbe:detached-reference\n')
p=subprocess.Popen(['java','-Xms512M','-Xmx4G','-XX:ActiveProcessorCount=4','-Dwwl.admission.managed-worlds=unused-scratch','-javaagent:admission-agent.jar','-javaagent:fullcap-agent.jar','-Dwwl.virtual.scratch=true','-Dwwl.virtual.registry.sha256=063653af24cad54635f980cd3c3584626d7d0d41728363dd33f6a4683a41915d','-jar','paper.jar','nogui'],cwd=r,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
lines=[]
def read():
 for l in p.stdout:
  lines.append(l)
  if any(s in l for s in ['Done (','WWL PARALLEL EXACT','Exception','Caused by','ERROR']):print(l.rstrip(),flush=True)
threading.Thread(target=read,daemon=True).start()
def wait(s):
 end=time.monotonic()+240
 while time.monotonic()<end:
  if any('WWL PARALLEL EXACT FAILED' in l for l in lines):raise RuntimeError('native parallel parity failed')
  if any(s in l for l in lines):return
  if p.poll() is not None:break
  time.sleep(.1)
 raise RuntimeError('timeout '+s)
try:
 wait('Done (');p.stdin.write('wwlvirtual parallel\n');p.stdin.flush();wait('WWL PARALLEL EXACT PASS')
finally:
 if p.poll() is None:p.stdin.write('stop\n');p.stdin.flush();p.wait(timeout=120)
assert p.returncode==0
