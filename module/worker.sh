#!/system/bin/sh
# Executed under uid 2000. Read the exact DEX archive length before the mode feed.
set -eu
[ "$(/system/bin/id -u)" = 2000 ] || { echo 'R uid'; exit 1; }
case "$SIZE" in ''|*[!0-9]*) exit 2 ;; esac
[ "$SIZE" -gt 100 ] && [ "$SIZE" -lt 131072 ] || exit 2
umask 077
tmp=$(/system/bin/mktemp -d /data/local/tmp/mi_link_hold.XXXXXXXX) || exit 2
cleanup() {
    /system/bin/rm -f "$tmp/link.jar"
    /system/bin/rmdir "$tmp" || :
}
trap cleanup EXIT
trap 'exit 1' INT TERM HUP
/system/bin/dd bs=1 count="$SIZE" of="$tmp/link.jar" 2>/dev/null
[ "$(/system/bin/stat -c %s "$tmp/link.jar")" = "$SIZE" ] || exit 2
/system/bin/chmod 400 "$tmp/link.jar"
CLASSPATH="$tmp/link.jar" /system/bin/app_process /system/bin --nice-name=mi.iphonelinkenhance Link "${PROBE:-run}"
