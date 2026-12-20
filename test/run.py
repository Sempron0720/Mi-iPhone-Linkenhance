import tempfile,subprocess,shutil,time
from pathlib import Path
base=Path(__file__).resolve().parents[1]
def run(cmd,*args):
    return subprocess.check_output(['sh',str(cmd),*args],text=True,timeout=4).strip().splitlines()[0]
for f in (base/'module').glob('*.sh'):
    subprocess.run(['sh','-n',str(f)],check=True)
with tempfile.TemporaryDirectory() as tmp:
    d=Path(tmp)/'songyuan_relay'
    shutil.copytree(base/'module',d)
    ctl=d/'ctl.sh'
    assert run(ctl)=='auto offline x x 0 0'
    pin=ctl.read_text().replace('/system/bin/getprop ro.build.version.incremental','echo OS4.0.9.0.XGNCNXM').replace('/system/bin/pm path zak.relay.manual','echo package:fake').replace('/system/bin/dumpsys -t 4 package zak.relay.manual','echo versionCode=302 test')
    check=d/'version.sh'
    check.write_text(pin)
    run(check,'allow')
    assert (d/'manual').read_text().strip()=='off'
    check.write_text(pin.replace('echo versionCode=302','echo versionCode=303'))
    run(check,'allow')
    assert (d/'manual').read_text().strip()=='on'
    run(check,'refuse')
    assert run(ctl,'watch').startswith('watch offline')
    assert run(ctl,'toggle').startswith('pause offline')
    assert run(ctl,'toggle').startswith('auto offline')
    (d/'mode').write_text('audio\n')
    assert run(ctl).startswith('pause offline')
    assert run(ctl,'auto').startswith('auto offline')
    (d/'link.status').write_text('0 guarded 1 1 2\n')
    assert run(ctl).startswith('auto offline')
    (d/'link.status').unlink()
    assert run(ctl,'pause').startswith('pause')
    assert run(ctl,'auto').startswith('auto')
    (d/'manual').write_text('on\n')
    (d/'voice.status').write_text(str(int(time.time()))+' select 1234567890abcdef\n')
    run(ctl,'take','0000000000000000')
    assert not (d/'handover').exists()
    run(ctl,'take','1234567890abcdef')
    assert (d/'handover').read_text().endswith(' 1234567890abcdef\n')
    run(ctl,'watch')
    assert not (d/'handover').exists() and (d/'manual').read_text().strip()=='off'
    (d/'mode').write_text('auto\n')
    service=d/'service.sh'
    sh=service.read_text().replace('sleep "$delay"','sleep 0.06').replace('/system/bin/flock -n 0',':').replace('/system/bin/getprop sys.boot_completed','echo 1').replace('/system/bin/getprop ro.product.device','echo songyuan').replace('/system/bin/getprop ro.build.version.sdk','echo 37').replace('/system/bin/settings get global bluetooth_on','echo 1').replace('sleep 8','sleep 0.05').replace('sleep 6','sleep 0.06').replace('/system/bin/su 2000 -c "$worker"','python3 -u fake.py')
    service.write_text(sh)
    (d/'fake.py').write_text("""import sys,pathlib
jar=pathlib.Path('link.jar').read_bytes()
assert sys.stdin.buffer.read(len(jar))==jar
for line in sys.stdin.buffer:
    m=line.strip().decode().split()[0]
    if m=='stop':break
    print('R InvalidToken 0 0 0',flush=True)
    print('R '+{'auto':'guarded 1 1 2','pause':'paused x x 0','watch':'online 1 1 0'}[m],flush=True)
""")
    proc=subprocess.Popen(['sh',str(service)])
    try:
        for m,event in [('auto','guarded 1 1 2'),('watch','online 1 1 0'),('pause','paused x x 0')]*11:
            run(ctl,m)
            for n in range(100):
                if run(ctl).startswith(m+' '+event+' '):break
                time.sleep(.02)
            else:raise AssertionError((m,event,run(ctl)))
    finally:
        (d/'disable').touch()
        proc.wait(timeout=4)
    assert run(ctl).startswith('pause disabled')
    log=(d/'link.history').read_text()
    assert len(log.splitlines())==32 and 'InvalidToken' not in log
    print('Supervisor, mode switching, pause, disabled, stale status and last 32 entries passed.')
