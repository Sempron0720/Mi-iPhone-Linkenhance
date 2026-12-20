#!/system/bin/sh
# KernelSU service. Do not start another instance over the first.
set -u
MODDIR=${0%/*}
cd "$MODDIR" || exit 1
umask 077
: >> .link-lock
exec 0< .link-lock
/system/bin/flock -n 0 || exit 0
enabled() { [ -f module.prop ] && [ ! -e disable ] && [ ! -e remove ]; }
old_running() { [ -d /data/adb/modules/bt_auto_reconnect ] && [ ! -e /data/adb/modules/bt_auto_reconnect/disable ]; }
read_mode() {
    value=$(cat mode 2>/dev/null) || value=pause
    case "$value" in auto|watch|pause) ;; *) value=pause ;; esac
}
record() {
    entry="$1 ${2:-x} ${3:-x} ${4:-0}"
    stamp=$(date +%s)
    prior=''
    if [ -r link.status ]; then read -r previous prior < link.status || :; fi
    printf '%s %s\n' "$stamp" "$entry" > "state.$$" && mv -f "state.$$" link.status
    if [ "$prior" != "$entry" ]; then
        { if [ -f link.history ]; then tail -n 31 link.history; fi
          printf '%s %s\n' "$stamp" "$entry"
        } > "events.$$" && mv -f "events.$$" link.history
    fi
}
while enabled && [ "$(/system/bin/getprop sys.boot_completed)" != 1 ]; do sleep 5; done
enabled || exit 0
[ "$(/system/bin/getprop ro.product.device)" = songyuan ] && [ "$(/system/bin/getprop ro.build.version.sdk)" = 37 ] || { record device; exit 0; }
sleep 8
rm -f handover voice.status refresh
stream() {
    cat link.jar || return
    while enabled && ! old_running; do
        read_mode
        choice=off
        delay=6
        if [ "$value" = auto ] && [ "$(cat manual 2>/dev/null)" = on ]; then choice=on; delay=1; fi
        transfer=-
        request=-
        if [ -r handover ]; then
            read -r at code < handover || :
            rm -f handover
            case "${at:-}" in ''|*[!0-9]*) ;; *)
                delta=$(( $(date +%s) - at ))
                if [ "$choice" = on ] && [ "$delta" -ge 0 ] && [ "$delta" -le 3 ]; then transfer=${code:--}; fi ;;
            esac
        fi
        if [ -f refresh ]; then request=refresh; rm -f refresh; fi
        echo "$value $choice $transfer $request" || return
        sleep "$delay"
    done
    echo stop
}
size=$(wc -c < link.jar | tr -d ' ')
case "$size" in ''|*[!0-9]*) record error; exit 1 ;; esac
worker="SIZE=$size; PROBE=run; $(cat worker.sh)"
drop_to_shell() {
    /system/bin/su 2000 -c "$worker"
}
receive() {
    while read -r prefix token ble app aid rest; do
        if [ "$prefix" = V ]; then
            case "$token" in off|waiting|connecting|blocked|ready|checking|select|routed|asking|returned|failed|error) ;; *) continue ;; esac
            case "$ble" in -) ;; *[!0-9a-f]*) continue ;; *) [ "${#ble}" = 16 ] || continue ;; esac
            printf '%s %s %s\n' "$(date +%s)" "$token" "$ble" > "voice.$$" && mv -f "voice.$$" voice.status
            continue
        fi
        [ "$prefix" = R ] || continue
        case "$token" in
            denied|error) record "$token"; continue ;;
            paused|settings|no_target|bt_off|busy|retry|changed|unknown|partial|lost|waiting|online|guarded|needs_app|no_feed) ;;
            *) continue ;;
        esac
        case "$ble$app$aid" in [01x][01x][012]) ;; *) continue ;; esac
        [ "${#ble}" = 1 ] && [ "${#app}" = 1 ] && [ "${#aid}" = 1 ] || continue
        record "$token" "$ble" "$app" "$aid"
    done
}
while enabled; do
    read_mode
    if old_running; then record conflict; sleep 30; continue; fi
    if [ "$value" = pause ]; then
        record paused
        n=0
        while enabled && [ "$n" -lt 12 ]; do
            sleep 6; read_mode; [ "$value" = pause ] || break; n=$((n+1))
        done
        continue
    fi
    if [ "$(/system/bin/settings get global bluetooth_on)" != 1 ]; then record bt_off; sleep 30; continue; fi
    record starting
    stream | drop_to_shell 2>/dev/null | receive
    enabled || exit 0
    read -r stamp token rest < link.status || token=error
    case "$token" in
        starting) record launcher; sleep 90 ;;
        error|denied|no_feed|device) sleep 90 ;;
        *) sleep 10 ;;
    esac
done
