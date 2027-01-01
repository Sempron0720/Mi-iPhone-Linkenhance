#!/system/bin/sh
# Separate, read-only observer. No Bluetooth calls, no changes to audio policy.
cd "${0%/*}" || exit 1
umask 077
alive() { [ -f module.prop ] && [ ! -e disable ] && [ ! -e remove ]; }
active() { alive && [ ! -e audio.off ] && ! grep -qx pause mode; }
: >>audio.lock
lock() { flock -x 0; }
# Writers serialize rotation and erasure. Each replacement stays on the same filesystem.
report() (
    lock || exit 1
    case "$1" in
        audio_on) rm -f audio.off ;;
        audio_off) : >audio.off; rm -f audio.cache audio.pulse ;;
        audio_clear) rm -f audio.log audio.previous audio.cache audio.pulse audio.next audio.tmp ;;
        audio_read) ;;
        *) exit 2 ;;
    esac
    case "$1" in audio_read) ;; *) echo "$$" >audio.generation ;; esac
    status=starting
    if ! alive; then status=disabled
    elif [ -e audio.off ]; then status=off
    elif ! active; then status=paused
    elif [ -f audio.pulse ]; then
        read -r stamp state <audio.pulse
        age=$(( $(date +%s) - stamp ))
        if [ "$age" -gt 95 ] || [ "$age" -lt 0 ]; then status=stale; else status=$state; fi
    fi
    echo "A $status"
    for f in audio.previous audio.log; do
        if [ -s "$f" ]; then echo "$f"; cat "$f"; fi
    done
) <audio.lock
if [ "$#" -gt 0 ]; then report "$1"; exit $?; fi
: >>audio.run
exec 0<audio.run
flock -n 0 || exit 0
if [ -x /system/bin/awk ]; then
    parse() { /system/bin/awk "$@"; }
elif [ -x /data/adb/ksu/bin/busybox ]; then
    parse() { /data/adb/ksu/bin/busybox awk "$@"; }
else
    echo "$(date +%s) unavailable" > audio.pulse; exit 1
fi
boot=$(cat /proc/sys/kernel/random/boot_id 2>/dev/null || /system/bin/settings get global boot_count)
(
    lock || exit 1
    if [ -n "$boot" ] && [ "$boot" != "$(cat audio.boot 2>/dev/null)" ]; then
        if [ -s audio.log ]; then mv -f audio.log audio.previous || exit 1; fi
        echo "$boot" > audio.boot
    fi
    rm -f audio.cache audio.pulse
) <audio.lock || exit 1
# Cache only sanitized events. The initial sample after a clear or pause is a baseline.
commit() (
    lock && active || exit 1
    [ "$generation" = "$(cat audio.generation 2>/dev/null)" ] || exit 1
    now=$(date +%s)
    last=0; oldHealth=none
    if [ -r audio.pulse ]; then read -r last oldHealth <audio.pulse; fi
    previous=
    if [ -r audio.cache ]; then read -r prefix previous <audio.cache; fi
    interval=45
    case "$speech" in pending|active|standby|transfer|unconfirmed) interval=10 ;; esac
    if [ "$previous" != "$speech" ] || [ "$oldHealth" != "$health" ] || [ $((now-last)) -ge "$interval" ] || [ "$now" -lt "$last" ]; then
        echo "$now $health" >audio.tmp && mv -f audio.tmp audio.pulse
    fi
    if [ -r audio.cache ] && [ "$(cat audio.cache)" = "$sample" ]; then exit 0; fi
    printf '%s\n' "$sample" >audio.next || exit 1
    touch audio.cache || exit 1
    {
        if [ -f audio.log ]; then cat audio.log; fi
        parse -v at="$(date '+%m-%d %H:%M:%S')" '
          FILENAME=="audio.cache" {
              old[$0]=1
              if($1=="E" && $4=="output")priorEvent[$2 " " $3 " " $4]=1
              if($1=="S" && $2!="unavailable"){
                  seen=1;prev=$2;was=$3;wasPlaying=$8;sp=$5;bt=$6;mx=$7
              }
              next
          }
          $1=="B" && !($0 in old) && ($2!="off" || seen) {print at,"speech",$2}
          $1=="E" && seen && !($0 in old) && !(($2 " " $3 " " $4) in priorEvent) {
              print substr($0,3)
              if($4=="output" && $5=="speaker" && (prev=="bt" || was=="bt" || was=="le" || prev=="le"))print $2,$3,"transition speaker"
          }
          $1=="S" {
              alarm="ok"
              if ($2=="unavailable")alarm="unknown"
              else if ($3=="both" || $2=="both" || ($3=="speaker" && ($2=="bt" || $2=="le")))alarm="mismatch"
              else if ((prev=="bt" || prev=="le" || was=="bt" || was=="le") && ($2=="speaker" || $3=="speaker") && ($8==1 || wasPlaying==1))alarm="fallback"
              else if ($3=="speaker" && $4==1)alarm="check"
              if($8==1 && $7==mx && mx>0 && $9==0){
                  dst=($3=="-"?$2:$3)
                  if(dst=="speaker" && sp!="-" && $5!="-" && $5>=0.8*mx && $5-sp>=0.4*mx)print at,"jump speaker",sp,$5,mx
                  if(dst=="bt" && bt!="-" && $6!="-" && $6>=0.8*mx && $6-bt>=0.4*mx)print at,"jump bt",bt,$6,mx
              }
              if(!($0 in old))print at,"sample",alarm,substr($0,3)
          }' audio.cache audio.next
    } | tail -n 512 >audio.tmp && mv -f audio.tmp audio.log && mv -f audio.next audio.cache
) <audio.lock
prior=none; since=0; lastProbe=0; previousGeneration=
while alive && [ -f audio.sh ]; do
    if ! active; then
        if [ -f audio.cache ]; then (lock && ! active && rm -f audio.cache audio.pulse) <audio.lock; fi
        prior=none; sleep 12; continue
    fi
    generation=$(cat audio.generation 2>/dev/null)
    relay=off
    if grep -qx on manual; then
        relay=unknown
        if read -r stamp tag rest <voice.status; then
            case "$tag" in ready|routed|select|incoming|asking|failed|checking|connecting|waiting|returned|off|blocked|recovering)
                case "$stamp" in ""|*[!0-9]*) ;; *)
                    elapsed=$(( $(date +%s) - stamp ))
                    if [ "$elapsed" -ge 0 ] && [ "$elapsed" -le 25 ]; then relay=$tag; fi ;;
                esac ;;
            esac
        fi
    fi
    sample=$({
        dumpsys -t 3 media.audio_policy
        echo '@@audio'
        dumpsys -t 3 audio
    } | parse -f audio.awk) || sample='S unavailable'
    sample="${sample:-S unavailable} $relay"
    health=ok; delay=20
    row=${sample##*S }
    set -- $row
    case "$sample" in
        *'S unavailable '*) health=unavailable; delay=30 ;;
        *) if [ "$1" = bt ] || [ "$1" = le ] || [ "$3" = 1 ] || [ "$7" = 1 ]; then delay=5; fi ;;
    esac
    # Independent from the relay worker. Never send commands to Bluetooth.
    if [ "$generation" != "$previousGeneration" ]; then prior=none; fi
    previousGeneration=$generation
    speech=off
    if [ "$relay" != off ]; then
        read -r up rest </proc/uptime || up=0
        probe=$(dumpsys -t 3 bluetooth_manager | parse -v now="${up%%.*}" -v relay="$relay" \
            -v prior="$prior" -v since="$since" -v last="$lastProbe" -f speech.awk)
        set -- $probe
        case "$1" in
            idle|active|down|pending|unconfirmed|unknown|standby|transfer)
                speech=$1; prior=$2; since=$3; lastProbe=$4 ;;
            *) speech=unknown; prior=none ;;
        esac
        case "$speech" in pending|active|unconfirmed|standby|transfer) delay=5 ;; esac
        case "$relay" in checking|incoming|asking|failed|routed|select) delay=5 ;; esac
    else prior=none; fi
    sample="B $speech
$sample"
    commit
    sleep "$delay"
done
