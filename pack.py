from pathlib import Path
import hashlib,zipfile,io
import xml.etree.ElementTree as ET
root=Path(__file__).resolve().parent
out=root.parent/'outputs'
out.mkdir(exist_ok=True)
props=dict(i.split('=',1) for i in (root/'module/module.prop').read_text().splitlines())
manifest=ET.parse(root/'plugin/AndroidManifest.xml').getroot()
ns='{http://schemas.android.com/apk/res/android}'
assert manifest.get(ns+'versionCode')==props['versionCode']
assert 'v'+manifest.get(ns+'versionName')==props['version']
assert 'versionCode='+props['versionCode']+'(' in (root/'module/compat.sh').read_text()
base=props['name']+'-'+props['version']
def package(path,pairs):
    with zipfile.ZipFile(path,'w') as z:
        for name,f in sorted(pairs):
            assert f.is_file() and not f.is_symlink()
            info=zipfile.ZipInfo(name)
            info.create_system=3
            info.external_attr=(0o100755 if name.endswith('.sh') else 0o100644)<<16
            z.writestr(info,f.read_bytes(),compress_type=zipfile.ZIP_DEFLATED)
    with zipfile.ZipFile(path) as z:
        assert z.testzip() is None
        assert all('..' not in s and not s.startswith('/') for s in z.namelist())
    print(path.name,len(path.read_bytes()),hashlib.sha256(path.read_bytes()).hexdigest())
module=root/'module'
files=['audio.sh','audio.awk','speech.awk','compat.sh','markers.sh','action.sh','ctl.sh','customize.sh','mode','manual','module.prop','link.jar','service.sh','skip_mount','uninstall.sh','webroot/control.js','webroot/index.html','worker.sh']
def restricted(raw):
    for tag in [b'removeBond',b'setConnectionPolicy',b'acceptCall',b'terminateCall',b'rejectCall',b'disconnectAudio',b'getNumber',b'screencap',b'bt_auto_reconnect',b'RelayAudio',b'discoverServices',b'getCharacteristic',b'writeDescriptor',b'startRecording']:
        assert tag not in raw,tag
package(out/(base+'.zip'),[(i,module/i) for i in files])
with zipfile.ZipFile(out/(base+'.zip')) as z:
    assert z.read('mode')==b'auto\n' and z.read('manual')==b'off\n'
    assert b'./markers.sh' in z.read('service.sh')
    markers=z.read('markers.sh')
    assert all(key in markers for key in (b'zak_link_setup_v4',b'zak_link_manual_ticket_v4'))
    props=dict(i.split('=',1) for i in z.read('module.prop').decode().splitlines())
    assert props['id']=='songyuan_relay' and props['author']=='Sempron闪龙' and props['versionCode']=='505'
    assert props['version']=='v0.5.5-beta' and props['name']=='Mi-iPhone-Linkenhance'
    for name in files:
        assert '外呼'.encode() not in z.read(name)
    with zipfile.ZipFile(io.BytesIO(z.read('link.jar'))) as jar:
        assert jar.namelist()==['classes.dex']
        raw=jar.read('classes.dex')
        assert raw.startswith(b'dex\n') and '外呼'.encode() not in raw
        assert all(s in raw for s in [b'LLink;',b'connectGatt',b'LSignals;',b'LVoice;',b'connectAudio',b'getCurrentCalls',b'zak_link_manual_ticket_v4',b'zak_link_setup_v4'])
        restricted(raw)
apk=out/(props['name']+'-LSPosed-'+props['version']+'.apk')
assert apk.name in (root/'plugin/build.sh').read_text()
if apk.is_file():
    with zipfile.ZipFile(apk) as z:
        assert z.testzip() is None and z.read('assets/xposed_init').strip()==b'zak.relay.ManualHook'
        assert not any(k.endswith(('.jks','.pem','.p12','.keystore','.so')) for k in z.namelist())
        raw=z.read('classes.dex')
        assert all(s in raw for s in [b'Lzak/relay/ManualHook;',b'v055 Bluetooth manual route adapter ready',b'MiL055_',b'standard',b'early',b'setup',b'processMessage',b'zak_link_setup_v4',b'setup_query_once',b'early_query_once',b'zak_link_manual_ticket_v4',b'mAcceptCall'])
        assert b'connectAudio' not in raw
        restricted(raw)
        built=root/'build/apk/aligned.apk'
        if built.exists():
            with zipfile.ZipFile(built) as unsigned:
                for name in unsigned.namelist():
                    assert unsigned.read(name)==z.read(name),name
    print(apk.name,apk.stat().st_size,hashlib.sha256(apk.read_bytes()).hexdigest())
src=['README.md','.gitignore','shared/zak/relay/Platform.java','src/Phones.java','build.sh','pack.py','使用说明.md','BUILD.md','src/Link.java','src/Signals.java','src/Policy.java','src/Voice.java',
     'stub/android/bluetooth/BluetoothGatt.java','stub/android/bluetooth/BluetoothGattCallback.java',
     'shared/zak/relay/Permit.java','plugin/build.sh','plugin/AndroidManifest.xml','plugin/assets/xposed_init',
     'plugin/res/drawable/ic_link.xml','plugin/src/zak/relay/ManualHook.java',
     'test/audio.py','test/speech.py','test/device.py','test/markers.py','test/ui.cjs','test/RulesTest.java','test/run.py','test/plugin.py','test/voice.py']+['module/'+p for p in files if p!='link.jar']
package(out/(base+'-source.zip'),[('Mi-iPhone-Linkenhance/'+i,root/i) for i in src])
