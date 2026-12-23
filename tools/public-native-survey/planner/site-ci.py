"""CI acceptance of site eligibility on independent public native survey profiles."""
import gzip,hashlib,json,pathlib,subprocess,sys
seed=int(sys.argv[1]);p=pathlib.Path(sys.argv[2]).resolve();out=pathlib.Path(sys.argv[3])
expected={123:"053837ba363bbac6b36a21f65433fa5f48ceb5f703a5e3a4d64496118097928f",
 -987654321:"9297bbe802ff0fd2594bb7adb5d390cace7d24476f4898553441c7b29e91d159",
 20261223:"790d284ee3d9bd388cf79f060a0a1fc2044c231eedfc4ffa4b0b6afacfbd2835"}
for line in (p/'SHA256SUMS').read_text().splitlines():
 digest,name=line.split('  ');assert hashlib.sha256((p/name).read_bytes()).hexdigest()==digest
raw=gzip.decompress((p/'native-profile.json.gz').read_bytes())
assert hashlib.sha256(raw).hexdigest()==expected[seed]
meta=json.loads(raw);assert meta['world_seed']==seed and meta['sampled_columns']==786432
out.mkdir();profile=out/'native-profile.json';profile.write_bytes(raw)
for label in ['first','repeat']:
 subprocess.run([sys.executable,str(pathlib.Path(__file__).with_name('site_search12.py')),'--profile',str(profile),'--out',str(out/label)],check=True)
first=out/'first';repeat=out/'repeat'
assert (first/'site-qualification.json').read_bytes()==(repeat/'site-qualification.json').read_bytes()
a=json.loads((first/'site-qualification.json').read_text())
assert a['candidate_count']==61934 and a['production_qualification']==False
if seed==20261223:
 assert a['budget_pass_count']>0 and a['selected_site']
 assert (first/'preliminary-layout.json').read_bytes()==(repeat/'preliminary-layout.json').read_bytes()
 print('SITE PRELIMINARY ACCEPT/REPEAT PASS',seed,a['plan_sha256'],a['selected_site'])
else:
 assert a['budget_pass_count']==0 and not (first/'preliminary-layout.json').exists() and a['status'].startswith('declined')
 print('SITE DECLINE/REPEAT PASS',seed,a['status'])
print('No production terrain or physical structure qualification. No output plan published.')
