#!/system/bin/sh
set -eu
cd "${0%/*}"
umask 077
case "${1:-}" in
    audio_read|audio_clear|audio_off|audio_on) exec /system/bin/sh ./audio.sh "$1" ;;
esac
. ./compat.sh
cap=$(cat cap.status 2>/dev/null || :)
case "$cap" in matched|setup|early|standard|version|plugin|android|starting_bt|unreadable|inactive|path|classes|fields|methods|events|hook|service|device) ;; *) cap=pending ;; esac
peer=missing; profile=unknown
if [ -r peer.status ]; then read -r peer profile < peer.status || :; fi
if relay_ok "$cap"; then
    case "$peer" in auto|pinned)
        case "$profile" in
            hfp|direct) ;;
            no_proxy|bad_proxy|proxy_denied) cap=$profile ;;
            ble) if [ "$(cat manual 2>/dev/null)" != on ]; then cap=profile; fi ;;
            *) cap=profile ;;
        esac ;;
    esac
fi
case "$peer" in auto|pinned|multiple|missing) ;; *) peer=missing ;; esac
readmode() {
    m=$(cat mode 2>/dev/null || :)
    case "$m" in auto|watch|pause) ;; *) m=pause ;; esac
    want=$(cat manual 2>/dev/null || :)
    if [ "$m" != auto ] || [ "$want" != on ] || ! relay_ok "$cap"; then want=off; fi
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
        elif ! relay_ok "$cap"; then answer=$cap
        elif { [ "$profile" != hfp ] && [ "$profile" != direct ]; } || { [ "$peer" != auto ] && [ "$peer" != pinned ]; }; then answer=changed
        elif [ "$(capability)" != "$cap" ]; then answer=changed; : > refresh
        else
            save manual on; rm -f handover voice.status voice.issue; voice=waiting; gate=-; readmode
        fi ;;
    refuse)
        save manual off; rm -f handover voice.status voice.issue; voice=off; gate=-; readmode ;;
    take|recover)
        code=${2:-}
        case "$code" in ''|*[!0-9a-f]*) exit 2 ;; esac
        if [ "${#code}" -eq 16 ] && [ "$want" = on ] && [ "$gate" = "$code" ] && [ ! -e disable ] && [ ! -e remove ]; then
            case "$1:$voice" in
                take:select)
                    if [ "$(capability)" = "$cap" ]; then
                        save handover "$now $code";answer=sent
                    else answer=changed; : > refresh; fi ;;
                recover:recover)
                    if [ "$(capability)" = "$cap" ]; then
                        save handover "$now r$code";answer=sent
                    else answer=changed; : > refresh; fi ;;
                *) answer=stale ;;
            esac
        else answer=stale; fi ;;
    *) exit 2 ;;
esac
if [ -n "$new" ]; then
    if [ "$new" != auto ]; then save manual off; rm -f handover voice.status voice.issue; gate=-; voice=off; fi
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
if [ "$profile" = direct ] && relay_ok "$cap"; then printf 'H direct\n'; fi
if [ "$want" = on ] && [ -r voice.issue ]; then
    if read -r occurred phase reason < voice.issue && age_ok "$occurred" 600; then
        case "$phase$reason" in ''|*[!a-z_]*) ;; *) printf 'D %s %s %s\n' "$occurred" "$phase" "$reason" ;; esac
    fi
fi
# Only report the observer's last enum. Never treat it as a relay command.
if [ "$want" = on ] && [ ! -e audio.off ] && [ -r audio.cache ] && [ -r audio.pulse ]; then
    if read -r prefix sample <audio.cache && [ "$prefix" = B ] && read -r tick health <audio.pulse; then
        case "$sample" in
            pending|active|standby|transfer|unconfirmed) limit=22 ;;
            idle|down|unknown) limit=90 ;;
            *) limit=0 ;;
        esac
        if [ "$limit" -gt 0 ] && age_ok "$tick" "$limit"; then printf 'B %s\n' "$sample"
        else echo 'B unknown'; fi
    fi
elif [ "$want" = on ] && [ -e audio.off ]; then echo 'B off'; fi
if [ -r link.history ]; then tail -n 512 link.history; fi
