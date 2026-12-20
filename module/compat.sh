#!/system/bin/sh
# Shared by the installer, daemon, and WebUI. Never source a writable status file.
platform_ok() {
    case "$(/system/bin/getprop ro.product.brand | tr '[:upper:]' '[:lower:]')" in xiaomi|redmi) ;; *) return 1 ;; esac
    case "$(/system/bin/getprop ro.build.version.incremental)" in OS4.*) ;; *) return 1 ;; esac
    case "$(/system/bin/getprop ro.build.version.sdk)" in 33|34|35|36|37) return 0 ;; *) return 1 ;; esac
}
bluetooth_match() {
    bt_path=$(/system/bin/pm path com.android.bluetooth 2>/dev/null | sed -n 's/^package://p' | head -n 1)
    case "$bt_path" in /apex/com.android.bt/*/Bluetooth.apk) ;; *) return 1 ;; esac
    sum=$(/system/bin/sha256sum "$bt_path" 2>/dev/null) || return 1
    [ "${sum%% *}" = 63c452dc15a76bf49c874ee390c012aa482883461a01cd2c7442854b6326fe0c ]
}
capability() {
    if ! platform_ok; then echo device
    elif ! /system/bin/pm path com.milink.service 2>/dev/null | grep -q '^package:'; then echo service
    elif [ "$(/system/bin/getprop ro.build.version.sdk)" -lt 36 ]; then echo android
    elif ! bluetooth_match; then echo component
    elif ! /system/bin/pm path zak.relay.manual 2>/dev/null | grep -q '^package:'; then echo plugin
    elif ! /system/bin/dumpsys -t 4 package zak.relay.manual 2>/dev/null | grep -Eq '^[[:space:]]*versionCode=402([[:space:]]|$)'; then echo version
    else echo matched; fi
}
