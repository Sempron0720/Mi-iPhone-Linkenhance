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
    # Exercise the actual installer and capability checks with local OS fixtures.
    compat=d/'compat.sh'
    original=compat.read_text()
    fp='63c452dc15a76bf49c874ee390c012aa482883461a01cd2c7442854b6326fe0c'
    assert fp in original and fp in (base/'shared/zak/relay/Platform.java').read_text()
    def fixture(brand='Xiaomi',fw='OS4.1.1.0.OTHER',sdk=37,digest=fp,plugin=402,service=True):
        def package(present):return 'echo package:fixture' if present else 'echo missing'
        fake=original.replace('/system/bin/getprop ro.product.brand','echo '+brand).replace('/system/bin/getprop ro.build.version.incremental','echo '+fw).replace('/system/bin/getprop ro.build.version.sdk','echo '+str(sdk))
        fake=fake.replace('/system/bin/pm path com.milink.service',package(service)).replace('/system/bin/pm path com.android.bluetooth','echo package:/apex/com.android.bt/app/other/Bluetooth.apk').replace('/system/bin/sha256sum "$bt_path"','cat fixture-digest')
        fake=fake.replace('/system/bin/pm path zak.relay.manual',package(plugin>0)).replace('/system/bin/dumpsys -t 4 package zak.relay.manual','echo versionCode='+str(plugin)+' test')
        (d/'fixture-digest').write_text(digest+' bt\n')
        compat.write_text(fake)
        return subprocess.check_output(['sh','-c','. ./compat.sh; capability'],cwd=d,text=True).strip()
    def install():
        return subprocess.run(['sh','-c','MODPATH=$PWD; abort(){ exit 47; }; ui_print(){ :; }; set_perm(){ :; }; . ./customize.sh'],cwd=d).returncode
    for kw,expected in [({'brand':'POCO'},'device'),({'fw':'OS3.9'},'device'),({'sdk':38},'device'),({'service':False},'service'),({'sdk':35},'android'),({'digest':'abc'},'component'),({'plugin':303},'version'),({'plugin':400},'version'),({'plugin':401},'version'),({'plugin':4020},'version'),({'plugin':0},'plugin')]:
        assert fixture(**kw)==expected
        assert install()==(47 if expected=='device' else 0)
        (d/'cap.status').write_text(expected+'\n')
        run(ctl,'allow')
        assert (d/'manual').read_text().strip()=='off'
        # A stale cached capability must never arm an incompatible runtime.
        (d/'cap.status').write_text('matched\n')
        run(ctl,'allow')
        assert (d/'manual').read_text().strip()=='off'
    assert fixture(brand='Redmi',fw='OS4.0.9.0.XGNCNXM')=='matched'
    assert fixture(brand='Xiaomi',sdk=36)=='matched'
    assert install()==0
    (d/'peer.status').write_text('auto ble\n')
    run(ctl,'allow')
    assert 'C profile auto' in subprocess.check_output(['sh',str(ctl)],text=True)
    assert (d/'manual').read_text().strip()=='off'
    (d/'peer.status').write_text('multiple hfp\n')
    run(ctl,'allow')
    assert (d/'manual').read_text().strip()=='off'
    (d/'peer.status').write_text('auto hfp\n')
    run(ctl,'allow')
    assert (d/'manual').read_text().strip()=='on'
    run(ctl,'refuse')
    print("OS, Bluetooth build, missing service, plugin and stale compatibility checks passed.")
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
    sh=service.read_text().replace('sleep "$delay"','sleep 0.06').replace('/system/bin/flock -n 0',':').replace('/system/bin/getprop sys.boot_completed','echo 1').replace('/system/bin/settings get global bluetooth_on','echo 1').replace('sleep 8','sleep 0.05').replace('sleep 6','sleep 0.06').replace('/system/bin/su 2000 -c "$worker"','python3 -u fake.py')
    service.write_text(sh)
    (d/'fake.py').write_text("""import sys,pathlib
jar=pathlib.Path('link.jar').read_bytes()
assert sys.stdin.buffer.read(len(jar))==jar
for line in sys.stdin.buffer:
    m=line.strip().decode().split()[0]
    if m=='stop':break
    print('P auto hfp',flush=True)
    print('R InvalidToken 0 0 0',flush=True)
    if 'refresh' in line.decode().split():pathlib.Path('refreshed').touch()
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
        run(ctl,'auto')
        run(ctl,'refresh')
        for n in range(100):
            if (d/'refreshed').exists():break
            time.sleep(.025)
        assert (d/'refreshed').exists()
        assert 'C matched auto' in subprocess.check_output(['sh',str(ctl)],text=True)
        run(ctl,'allow')
        assert (d/'manual').read_text().strip()=='on'
        fixture(digest='bad')
        run(ctl,'refresh')
        for n in range(100):
            if (d/'manual').read_text().strip()=='off':break
            time.sleep(.025)
        assert (d/'manual').read_text().strip()=='off'
        assert 'C component auto' in subprocess.check_output(['sh',str(ctl)],text=True)
        run(ctl,'pause')
    finally:
        (d/'disable').touch()
        proc.wait(timeout=4)
    assert run(ctl).startswith('pause disabled')
    log=(d/'link.history').read_text()
    assert len(log.splitlines())==32 and 'InvalidToken' not in log
    print('Supervisor, mode switching, pause, disabled, stale status and last 32 entries passed.')
