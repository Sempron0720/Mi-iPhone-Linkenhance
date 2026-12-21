#!/system/bin/sh
# Shared by the installer, daemon, and WebUI. Never source a writable status file.
platform_ok() {
    case "$(/system/bin/getprop ro.product.brand | tr '[:upper:]' '[:lower:]')" in xiaomi|redmi) ;; *) return 1 ;; esac
    case "$(/system/bin/getprop ro.build.version.incremental)" in OS4.*) ;; *) return 1 ;; esac
    case "$(/system/bin/getprop ro.build.version.sdk)" in 33|34|35|36|37) return 0 ;; *) return 1 ;; esac
}
# Read one versioned marker in the live Bluetooth process. Never parse other thread names as commands.
adapter_state() {
    bp=$(/system/bin/pidof com.android.bluetooth 2>/dev/null) || bp=''
    case "$bp" in '') echo starting_bt; return ;; *[!0-9]*) echo unreadable; return ;; esac
    dir=/proc/$bp
    if ! grep -Eq '^Uid:[[:space:]]+1002[[:space:]]+1002[[:space:]]' "$dir/status" 2>/dev/null ||
       [ ! -r "$dir/task/$bp/comm" ]; then echo unreadable; return; fi
    state=$(grep -h '^MiL052_' "$dir"/task/*/comm 2>/dev/null) || :
    case "$state" in
        MiL052_matched|MiL052_setup|MiL052_early|MiL052_standard|MiL052_classes|MiL052_fields|MiL052_methods|MiL052_events|MiL052_hook|MiL052_path)
            if [ "$(/system/bin/pidof com.android.bluetooth 2>/dev/null)" = "$bp" ]; then echo "${state#MiL052_}"
            else echo starting_bt; fi ;;
        '') echo inactive ;;
        *) echo unreadable ;;
    esac
}
relay_ok() {
    case "$1" in matched|setup|early|standard) return 0 ;; *) return 1 ;; esac
}
capability() {
    if ! platform_ok; then echo device
    elif ! /system/bin/pm path com.milink.service 2>/dev/null | grep -q '^package:'; then echo service
    elif [ "$(/system/bin/getprop ro.build.version.sdk)" -lt 36 ]; then echo android
    elif ! /system/bin/pm path zak.relay.manual 2>/dev/null | grep -q '^package:'; then echo plugin
    elif ! /system/bin/dumpsys -t 4 package zak.relay.manual 2>/dev/null | grep -Eq '^[[:space:]]*versionCode=502([[:space:]]|$)'; then echo version
    else adapter_state; fi
}
