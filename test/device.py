"""ADB (no root): exercise the service, skipping only the uid change; no audio mode."""
from pathlib import Path
import base64,subprocess,os
base=Path(__file__).resolve().parents[1]/'module'
adb=os.environ.get('ADB','adb')
assert subprocess.check_output([adb,'-d','shell','getprop ro.product.device']).strip()==b'songyuan'
script="""set -eu
[ "$(id -u)" = 2000 ]
[ "$(getprop ro.product.device)" = songyuan ]
umask 077
d=$(mktemp -d /data/local/tmp/zak_smoke.XXXXXXXX)
cd "$d" || exit
cleanup() {
  touch disable
  if [ -n "${p:-}" ]; then wait "$p" || :; fi
  rm -f manual voice.status refresh handover disable mode link.status link.history .link-lock link.jar module.prop service.sh ctl.sh worker.sh action.sh
  cd / && rmdir "$d"
}
trap cleanup EXIT
trap 'exit 1' HUP INT TERM
"""
for filename in ['link.jar','module.prop','mode','manual','service.sh','worker.sh','ctl.sh','action.sh']:
    data=(base/filename).read_bytes()
    if filename=='mode': data=b'watch\n'
    if filename=='service.sh':
        assert data.count(b'/system/bin/su 2000 -c')==1
        data=data.replace(b'/system/bin/su 2000 -c',b'/system/bin/sh -c')
    script+="echo "+base64.b64encode(data).decode()+" | base64 -d > "+filename+"\n"
script+="""
/system/bin/sh "$d/service.sh" </dev/null &
p=$!
sleep 15
/system/bin/sh "$d/ctl.sh" status
echo 'request fresh scan'
/system/bin/sh "$d/ctl.sh" refresh >/dev/null
sleep 7
/system/bin/sh "$d/ctl.sh" status | head -1
echo 'watch -> pause'
/system/bin/sh "$d/action.sh"
sleep 7
/system/bin/sh "$d/ctl.sh" status
echo 'pause -> watch'
/system/bin/sh "$d/ctl.sh" watch >/dev/null
sleep 8
/system/bin/sh "$d/ctl.sh" status
touch disable
wait "$p"
p=''
/system/bin/sh "$d/ctl.sh" status
echo "Worker temporary paths remaining:"
ls -d /data/local/tmp/mi_link_hold.* 2>/dev/null | wc -l
"""
subprocess.run([adb,'-d','shell','-T','sh'],input=script.encode(),check=True,timeout=65)
