#!/system/bin/sh
set -eu
cd "${0%/*}"
umask 077
. ./compat.sh
cap=$(cat cap.status 2>/dev/null || :)
case "$cap" in matched|version|plugin|android|component|service|device) ;; *) cap=pending ;; esac
peer=missing; profile=unknown
if [ -r peer.status ]; then read -r peer profile < peer.status || :; fi
case "$cap:$peer:$profile" in matched:auto:ble|matched:pinned:ble) cap=profile ;; esac
case "$peer" in auto|pinned|multiple|missing) ;; *) peer=missing ;; esac
readmode() {
    m=$(cat mode 2>/dev/null || :)
    case "$m" in auto|watch|pause) ;; *) m=pause ;; esac
    want=$(cat manual 2>/dev/null || :)
    if [ "$m" != auto ] || [ "$want" != on ] || [ "$cap" != matched ]; then want=off; fi
}
save() { printf '%s\n' "$2" > "choice.$$" && mv -f "choice.$$" "$1"; }
age_ok() {
    case "$1" in ''|*[!0-9]*) return 1 ;; esac
    age=$((now - $1))
    [ "$age" -ge 0 ] && [ "$age" -le "$2" ]
}
readmode
now=$(date +%s)
voice=off; gate=-
if [ "$want" = on ]; then
    voice=waiting
    if [ -r voice.status ]; then
        read -r tick tag id < voice.status || :
        if age_ok "${tick:-}" 25; then voice=$tag; gate=$id; fi
    fi
fi
new=''; answer=ok
case "${1:-status}" in
    auto|watch|pause) new=$1 ;;
    toggle) if [ "$m" = pause ]; then new=auto; else new=pause; fi ;;
    status) ;;
    refresh) if [ "$m" != pause ]; then : > refresh; fi ;;
    allow)
        if [ "$m" != auto ] || [ -f disable ] || [ -f remove ]; then answer=mode
        elif [ "$cap" != matched ]; then answer=$cap
        elif [ "$profile" != hfp ] || { [ "$peer" != auto ] && [ "$peer" != pinned ]; }; then answer=changed
        elif [ "$(capability)" != matched ]; then answer=changed; : > refresh
        else
            save manual on; rm -f handover voice.status; voice=waiting; gate=-; readmode
        fi ;;
    refuse)
        save manual off; rm -f handover voice.status; voice=off; gate=-; readmode ;;
    take)
        code=${2:-}
        case "$code" in ''|*[!0-9a-f]*) exit 2 ;; esac
        if [ "${#code}" -eq 16 ] && [ "$want" = on ] && [ "$voice" = select ] && [ "$gate" = "$code" ] && [ ! -e disable ] && [ ! -e remove ]; then
            save handover "$now $code";answer=sent
        else answer=stale; fi ;;
    *) exit 2 ;;
esac
if [ -n "$new" ]; then
    if [ "$new" != auto ]; then save manual off; rm -f handover voice.status; gate=-; voice=off; fi
    save mode "$new";readmode
fi
result='offline x x 0 0'
if [ -f disable ] || [ -f remove ]; then result='disabled x x 0 0'
elif [ "$cap" = device ]; then result='device x x 0 0'
elif [ -r link.status ]; then
    read -r stamp event ble app aid < link.status || :
    if age_ok "${stamp:-}" 150; then result="$event $ble $app $aid $stamp"; fi
fi
printf '%s %s\n' "$m" "$result"
printf 'V %s %s %s %s\n' "$want" "$voice" "$gate" "$answer"
printf 'C %s %s\n' "$cap" "$peer"
if [ -r link.history ]; then tail -n 32 link.history; fi
