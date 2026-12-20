#!/system/bin/sh
# Only the short-lived, module-specific marker is removed.
if [ "$(/system/bin/getprop sys.boot_completed)" = 1 ]; then
    /system/bin/settings delete global zak_link_manual_ticket_v4 >/dev/null 2>&1 || :
    /system/bin/settings delete global zak_link_setup_v4 >/dev/null 2>&1 || :
    /system/bin/settings delete global zak_link_manual_ticket_v3 >/dev/null 2>&1 || :
    /system/bin/settings delete global zak_link_setup_v31 >/dev/null 2>&1 || :
fi
