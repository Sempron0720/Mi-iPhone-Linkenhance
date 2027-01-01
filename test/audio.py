"""Exercise real shell/awk with synthetic dumps, simulated boots and no live phone."""
import tempfile, subprocess, shutil, time, os
from pathlib import Path
base=Path(__file__).resolve().parents[1]
policy=""" Available output devices (2):
  1. Port ID: 3; "speaker"; {AUDIO_DEVICE_OUT_SPEAKER, @:}
  2. Port ID: 49; "PRIVATE"; {AUDIO_DEVICE_OUT_BLUETOOTH_A2DP, @:AA:BB:CC:DD:EE:FF}
 Available input devices (1):
"""
def media(dst='49',route='bt_a2dp',vol=10,ev=''):
    return f"""  AudioPlaybackConfiguration piid:3 deviceIds:[{dst}] type:android.media.AudioTrack u/pid:123/456 state:started attr:AudioAttributes: usage=USAGE_MEDIA content=CONTENT_TYPE_UNKNOWN tags=PRIVATE
- STREAM_MUSIC:
  Muted: false
  Max: 150
  Current: 2 (speaker): 11, 80 (bt_a2dp): {vol}, 40000000 (default): 100
  Devices: {route}(80)
12-25 23:17:30:000 new player piid:3 uid/pid:123/456 package:PRIVATE type:android.media.AudioTrack attr:AudioAttributes: usage=USAGE_MEDIA tags=PRIVATE
12-25 23:17:31:001 player piid:3 event:started
{ev}"""
event="""12-25 23:17:46:463 handleBluetoothActiveDeviceChanged for A2DP, device update AA:BB:CC:DD:EE:FF -> null, Volume: -1
12-25 23:17:48:694 player piid:3 event:device updated deviceIds:[3]
12-25 23:17:49:000 setAvrcpVolume: index:10"""
with tempfile.TemporaryDirectory() as temp:
    d=Path(temp)
    shutil.copy(base/'module/audio.awk',d)
    shutil.copy(base/'module/speech.awk',d)
    (d/'fake.bluetooth_manager').write_text('Profile: HeadsetClientService\n')
    script=(base/'module/audio.sh').read_text().replace('/system/bin/awk',shutil.which('awk')).replace('/proc/sys/kernel/random/boot_id','boot')
    script=script.replace('/proc/uptime','uptime')
    (d/'uptime').write_text('100.0 100.0\n')
    script=script.replace('umask 077','''umask 077
flock() { :; }
dumpsys() { cat "fake.$3"; }
sleep() { exit 0; }
''')
    def put(name,val): (d/name).write_text(val)
    put('audio.sh',script);put('boot','one');put('manual','on');put('module.prop','');put('mode','auto')
    put('voice.status',str(int(time.time()))+' ready PRIVATE\n')
    put('fake.media.audio_policy',policy)
    def run(*cmd):
        return subprocess.check_output(['sh','./audio.sh',*cmd],cwd=d,text=True,timeout=5)
    def observe(dump,init=False):
        put('fake.audio',dump)
        put('audio.sh',script if init else script.replace('    rm -f audio.cache audio.pulse\n) <audio.lock','    :\n) <audio.lock'))
        run()
        return run('audio_read')
    s=observe(media(),True)
    assert 'sample ok bt bt 1 11 10 150 1 0 ready' in s and 'player started' not in s,s
    assert 'speech down' in s and observe(media())==s
    assert 'jump bt 10 145 150' in observe(media(vol=145))
    observe(media())
    s=observe(media('3',ev=event))
    assert 'sample mismatch bt speaker' in s and 'output speaker' in s and 'a2dp off' in s and 'avrcp 10' in s,s
    assert 'transition speaker' in s
    assert 'PRIVATE' not in s and 'AA:BB' not in s
    assert 'PRIVATE' not in (d/'audio.cache').read_text()
    s=observe(media('3','speaker',ev=event))
    assert 'sample fallback speaker speaker' in s and s.count('a2dp off')==1,s
    assert 'sample unknown unavailable' in observe(''),s
    put('audio.log','12-25 23:11:01 sample unknown unavailable off\n'*512)
    s=observe(media())
    assert s.count('sample ')==512 and (d/'audio.log').stat().st_mode&0o077==0
    put('boot','two');s=observe(media('3','speaker'),True)
    assert 'audio.previous' in s and 'audio.log' in s and s.count('sample ')==513
    assert 'sample check speaker speaker' in s
    assert run('audio_off').startswith('A off')
    assert observe(media()).startswith('A off')
    assert run('audio_clear')=='A off\n'
    assert not (d/'audio.cache').exists()
    assert run('audio_on')=='A starting\n'
    assert 'a2dp off' not in observe(media(ev=event))
    put('mode','pause\n');assert run('audio_read').startswith('A paused')
    put('disable','');assert run('audio_read').startswith('A disabled')
    print('Audio parsing, privacy, relay status, overlap, fallback, rotation, boot retention and controls passed.')

# Exercise the actual polling loop, including subshell commits and timer carry.
with tempfile.TemporaryDirectory() as temp:
    d=Path(temp)
    for name in ('audio.awk','speech.awk'):
        shutil.copy(base/'module'/name,d)
    put('mode','auto\n');put('manual','on\n');put('module.prop','');put('boot','three')
    put('fake.media.audio_policy',policy);put('fake.audio',media())
    put('voice.status',str(int(time.time()))+' ready -\n')
    put('uptime','100.0 0.0\n')
    dump="""Profile: HeadsetClientService
    name=HeadsetClientStateMachine state=Connected
    mAudioState: 1
    mCalls:
    mCallsUpdate:
Profile: HearingAidService
  SCO occupied: false
"""
    put('fake.bluetooth_manager',dump)
    put('restored',dump.replace('mAudioState: 1','mAudioState: 0'))
    put('audio.sh',script.replace('sleep() { exit 0; }','''tick=100
sleep() {
    tick=$((tick+5))
    if [ "$tick" -gt 145 ]; then exit 0; fi
    echo "$tick.0 0.0" >uptime
    if [ "$tick" -eq 140 ]; then cp restored fake.bluetooth_manager; fi
}'''))
    run()
    def speechlog():
        return [s.split()[-1] for s in run('audio_read').splitlines() if ' speech ' in s]
    assert speechlog()==['pending','standby','idle'],speechlog()
    put('boot','four');put('manual','off\n')
    run()
    assert 'speech standby' in (d/'audio.previous').read_text()
    assert 'speech standby' not in (d/'audio.log').read_text()
    print('Continuous monitor, warning deduplication, recovery and previous boot passed.')
