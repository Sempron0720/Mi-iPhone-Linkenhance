#!/system/bin/sh
[ "$(getprop ro.product.device)" = songyuan ] || abort '仅支持 REDMI K100 Pro Max'
[ "$(getprop ro.build.version.sdk)" = 37 ] || abort '仅支持 Android 17'
if [ -d /data/adb/modules/bt_auto_reconnect ] && [ ! -e /data/adb/modules/bt_auto_reconnect/disable ] && [ ! -e /data/adb/modules/bt_auto_reconnect/remove ]; then
  abort '请先停用 bt_auto_reconnect，避免同时运行。'
fi
ui_print 'Zak · Redmi-iPhone-Link 0.3.3'
ui_print '重启并解锁后在 WebUI 查看连接。'
last=$(cat /data/adb/modules/songyuan_relay/mode 2>/dev/null)
case "$last" in auto|watch|pause) ;; *) last=auto ;; esac
printf '%s\n' "$last" > "$MODPATH/mode"
printf 'off\n' > "$MODPATH/manual"
for f in mode manual; do set_perm "$MODPATH/$f" 0 0 0600; done
for f in service.sh ctl.sh action.sh worker.sh uninstall.sh; do set_perm "$MODPATH/$f" 0 0 0755; done
set_perm "$MODPATH/link.jar" 0 0 0444
