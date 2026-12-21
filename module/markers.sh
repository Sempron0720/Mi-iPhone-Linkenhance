#!/system/bin/sh
# Private protocol for two short-lived module markers. No caller-selected setting names.
setup_owned=''
call_owned=''
marker_boot=''
marker_enabled() {
    enabled && [ "$(cat mode 2>/dev/null)" = auto ] && [ "$(cat manual 2>/dev/null)" = on ] &&
        relay_ok "$(cat cap.status 2>/dev/null)" && relay_ok "$(adapter_state)"
}
marker_drop() {
    case "$1" in
        setup) mk_key=zak_link_setup_v4; mk_old=$setup_owned ;;
        call) mk_key=zak_link_manual_ticket_v4; mk_old=$call_owned ;;
        *) return 1 ;;
    esac
    [ -n "$mk_old" ] && [ "$2" = "$mk_old" ] || return 0
    mk_live=$(/system/bin/settings get global "$mk_key" </dev/null 2>/dev/null) || return 1
    if [ "$mk_live" = "$mk_old" ]; then
        /system/bin/settings delete global "$mk_key" </dev/null >/dev/null 2>&1 || return 1
    fi
    case "$1" in setup) setup_owned='' ;; call) call_owned='' ;; esac
}
markers_close() {
    marker_drop setup "$setup_owned" || :
    marker_drop call "$call_owned" || :
}
marker_request() {
    case "$1:$2" in
        put:setup) mk_key=zak_link_setup_v4 ;;
        put:call) mk_key=zak_link_manual_ticket_v4 ;;
        drop:setup|drop:call) marker_drop "$2" "$3"; return ;;
        *) return 1 ;;
    esac
    [ "${#3}" -le 60 ] || return 1
    case "$3" in ''|*[!0-9a-f.]*) return 1 ;; esac
    printf '%s\n' "$3" | grep -Eq '^(0|[1-9][0-9]{0,9})[.](0|[1-9][0-9]{0,11})[.][0-9a-f]{32}$' || return 1
    marker_enabled || return 1
    if [ -z "$marker_boot" ]; then
        marker_boot=$(/system/bin/settings get global boot_count </dev/null 2>/dev/null) || return 1
    fi
    [ "${3%%.*}" = "$marker_boot" ] || return 1
    mk_ms=${3#*.}
    mk_ms=${mk_ms%%.*}
    read -r mk_up mk_unused < /proc/uptime || return 1
    mk_sec=${mk_up%%.*}
    case "$mk_sec" in ''|*[!0-9]*) return 1 ;; esac
    # Reject old or future requests before writing. Plugin checks exact age and peer again.
    # Android mksh may use 32-bit arithmetic. Strip milliseconds as text.
    case "$mk_ms" in ?|??|???) mk_start=0 ;; *) mk_start=${mk_ms%???} ;; esac
    mk_age=$((mk_sec - mk_start))
    [ "$mk_age" -ge 0 ] && [ "$mk_age" -le 5 ] || return 1
    /system/bin/settings put global "$mk_key" "$3" </dev/null >/dev/null 2>&1 || return 1
    case "$2" in setup) setup_owned=$3 ;; call) call_owned=$3 ;; esac
    # A pause/disable may race the settings provider.
    if ! enabled || [ "$(cat mode 2>/dev/null)" != auto ] || [ "$(cat manual 2>/dev/null)" != on ]; then
        marker_drop "$2" "$3"
    fi
}
