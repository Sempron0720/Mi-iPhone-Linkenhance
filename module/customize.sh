#!/system/bin/sh
. "$MODPATH/compat.sh"
platform_ok || abort '需要小米或 REDMI 的澎湃 OS 4（Android API 33～37）'
if [ -d /data/adb/modules/bt_auto_reconnect ] && [ ! -e /data/adb/modules/bt_auto_reconnect/disable ] && [ ! -e /data/adb/modules/bt_auto_reconnect/remove ]; then
  abort '请先停用 bt_auto_reconnect，避免同时运行。'
fi
ui_print 'Sempron闪龙 · Mi-iPhone-Linkenhance 0.5.5'
ui_print '重启并解锁后，WebUI 将显示兼容性检测结果。'
ui_print '通话接力默认关闭，插件加载并通过通话接口检查后可启用。'
last=$(cat /data/adb/modules/songyuan_relay/mode 2>/dev/null)
case "$last" in auto|watch|pause) ;; *) last=auto ;; esac
printf '%s\n' "$last" > "$MODPATH/mode"
printf 'off\n' > "$MODPATH/manual"
for f in mode manual; do set_perm "$MODPATH/$f" 0 0 0600; done
ui_print '启用只读音频监测，可在 WebUI 查看或关闭，重启后保留上次记录。'
if [ -e /data/adb/modules/songyuan_relay/audio.off ]; then : > "$MODPATH/audio.off"; fi
set_perm "$MODPATH/speech.awk" 0 0 0600
set_perm "$MODPATH/audio.awk" 0 0 0600
for f in audio.sh compat.sh markers.sh service.sh ctl.sh action.sh worker.sh uninstall.sh; do set_perm "$MODPATH/$f" 0 0 0755; done
set_perm "$MODPATH/link.jar" 0 0 0444
