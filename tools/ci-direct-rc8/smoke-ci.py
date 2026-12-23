"""Public synthetic native smoke only; no existing saves, no uploads, no access to real server."""
import hashlib, json, os, pathlib, shutil, struct, subprocess, threading, time
if os.environ.get('GITHUB_ACTIONS')!='true' or os.environ.get('WWL_DESIGNATED_BUILD')!='1':
    raise SystemExit('GitHub designated hosted CI only')
out=pathlib.Path(os.environ['WWL_CI_OUTPUT']).resolve()
runner=pathlib.Path(os.environ['RUNNER_TEMP']).resolve()
assert out.is_relative_to(runner)
base_runtime=out/'runtime'
seed=json.loads((out/'synthetic/data/fixture.json').read_text())['world_seed']
def trial(label,reverse):
    runtime=out/('runtime-'+label)
    shutil.copytree(base_runtime,runtime)
    assert not (runtime/'seamtest').exists() and not (runtime/'plugins').exists()
    plugins=runtime/'plugins'; plugins.mkdir()
    shutil.copyfile(out/'WWLDirectSyntheticProbe.jar', plugins/'WWLDirectSyntheticProbe.jar')
    shutil.copytree(out/'synthetic/data',plugins/'WWLDirectRC8LedgerProbe')
    (runtime/'eula.txt').write_text('eula=true\n')
    (runtime/'server.properties').write_text('level-name=seamtest\nlevel-seed='+str(seed)+'\nserver-ip=127.0.0.1\nserver-port=25591\n'
        'enable-rcon=false\nenable-query=false\ngenerate-structures=false\nallow-nether=false\n'
        'view-distance=3\nsimulation-distance=3\nmax-players=1\nonline-mode=true\nspawn-protection=0\n'
        'max-tick-time=-1\n')
    (runtime/'bukkit.yml').write_text('settings:\n  allow-end: false\nworlds:\n  seamtest:\n'
        '    generator: WWLDirectRC8LedgerProbe:disposable-direct-rc8-ledger\n')
    proc=subprocess.Popen(['java','-Xms512M','-Xmx3G','-XX:ActiveProcessorCount=2','-jar','paper.jar','nogui'],
        cwd=runtime,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1)
    lines=[]
    def reader():
        with (runtime/'synthetic.log').open('w') as log:
            for line in proc.stdout:
                lines.append(line); log.write(line); log.flush()
                if any(x in line for x in ('DIRECT RC6','Done (','ERROR','Exception','Stopping server','Saved the game')):
                    print(line.rstrip(),flush=True)
    thread=threading.Thread(target=reader,daemon=True);thread.start()
    def wait(sub,start=0,secs=180):
        stop=time.monotonic()+secs
        while time.monotonic()<stop:
            if any(sub in line for line in lines[start:]): return
            if any('DIRECT RC6 FAILED' in line for line in lines[start:]): raise RuntimeError('semantic verification failed')
            if proc.poll() is not None: break
            time.sleep(.15)
        raise RuntimeError(f'wait failed: {sub}; process={proc.poll()}')
    def command(s):
        proc.stdin.write(s+'\n');proc.stdin.flush()
    targets=[(32,0),(33,0),(34,0),(31,0),(96,0)]
    if reverse:targets.reverse()
    try:
        wait('Done (',secs=300)
        command('gamerule randomTickSpeed 0')
        command('gamerule doWeatherCycle false')
        command('gamerule doDaylightCycle false')
        assert any('LAZY OPEN targets=5 claims=0' in line for line in lines)
        journal=plugins/'WWLDirectRC8LedgerProbe/publication-ledger'
        assert not list(journal.glob('c.*.wwlj')), 'startup generated managed targets'
        def absent(x,z):
            region=runtime/'seamtest/region'/f'r.{x//32}.{z//32}.mca'
            if not region.exists():return True
            header=region.read_bytes()[:4096]
            offset=((x%32)+(z%32)*32)*4
            return len(header)>=4096 and header[offset:offset+4]==bytes(4)
        assert all(absent(x,z) for x,z in targets)
        for ix,(x,z) in enumerate(targets):
            start=len(lines);command(f'wwldirectrc6 {x} {z}')
            wait(f'DIRECT RC6 FULL {x},{z}',start)
            assert any(f'DIRECT RC6 LEDGER COMMITTED {x},{z} ' in line for line in lines[start:])
            if ix==0:
                start=len(lines);command('save-all flush');wait('Saved the game',start)
                distant=targets[-1]
                assert absent(*distant), 'distant planned chunk physically generated before request'
                assert not (journal/f'c.{distant[0]}.{distant[1]}.wwlj').exists(), 'distant claim not lazy'
                print('LAZY FIRST FULL verified, distant planned chunk absent and unclaimed',flush=True)
        for x,z in targets:
            start=len(lines);command(f'wwldirectrc6 recheck {x} {z}');wait(f'DIRECT RC6 RECHECK {x},{z} ',start)
        start=len(lines); command('save-all flush');wait('Saved the game',start)
    finally:
        if proc.poll() is None:
            command('stop')
            try: proc.wait(timeout=90)
            except subprocess.TimeoutExpired:
                proc.kill();proc.wait();raise
        thread.join(timeout=5)
    assert proc.returncode==0
    journal=plugins/'WWLDirectRC8LedgerProbe/publication-ledger'
    records={}
    for p in journal.glob('c.*.wwlj'):
        buf=p.read_bytes(); raw=buf[:-32]
        assert hashlib.sha256(raw).digest()==buf[-32:]
        magic,ver,cx,cz=struct.unpack_from('>iiii',raw)
        assert (magic,ver)==(0x57574c4a,1)
        offset=16; fields=[]
        for _ in range(5):
            n=struct.unpack_from('>H',raw,offset)[0];offset+=2
            fields.append(raw[offset:offset+n].decode('ascii'));offset+=n
        assert fields[-1]=='COMMITTED' and len(raw)-offset==16
        assert any(f'DIRECT RC6 LEDGER COMMITTED {cx},{cz} {fields[-2]}' in line for line in lines)
        records[(cx,cz)]=fields[-2]
    assert set(records)==set(targets)
    for (x,z),digest in records.items():
        assert any(f'DIRECT RC6 RECHECK {x},{z} {digest}' in line for line in lines)
    return records
first=trial('A',False)
second=trial('B',True)
assert first==second, 'reverse request order changed actual FULL semantic digest'
print('Synthetic native FULL semantic verification, reverse request order, temporal recheck and checksummed COMMITTED records PASS (5 targets per order; distant target initially absent)')
print('Not an exact RC8 private-plan test, cold block re-read, open-world proof or deployable release.')
