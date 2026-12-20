#!/system/bin/sh
res=$(/system/bin/sh "${0%/*}/ctl.sh" toggle) || exit 1
case "$res" in
 pause*) echo '已暂停增强，系统连接保持不变。' ;;
 auto*) echo '已恢复自动保连。' ;;
esac
