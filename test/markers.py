"""Exercise the production pipe parser and marker protocol using only in-memory settings."""
from pathlib import Path
import subprocess,tempfile
base=Path(__file__).resolve().parents[1]/'module'
supervisor=(base/'service.sh').read_text()
receiver='receive() {'+supervisor.split('receive() {',1)[1].split('\nwhile enabled;',1)[0]
markers=(base/'markers.sh').read_text().replace('/system/bin/settings ','mock_settings ').replace('/proc/uptime','uptime')
assert '/system/bin/settings' not in markers
preamble="""set -eu
enabled(){ [ ! -e disable ]; }
adapter_state(){ cat active; }
relay_ok(){ case "$1" in matched|standard|early|setup) return 0 ;; *) return 1 ;; esac; }
mock_settings(){
    [ "$2" = global ] || return 1
    case "$3" in
        boot_count) [ "$1" = get ] && echo 7; return ;;
        zak_link_setup_v4|zak_link_manual_ticket_v4) ;;
        *) echo rejected >> violation;return 1 ;;
    esac
    case "$1" in
        get) if [ -e "$3" ];then cat "$3";else echo null;fi ;;
        put) [ ! -e refuse ] || return 1; echo "$4" > "$3";echo put >> events
             if [ -f pause_in_write ];then echo off > manual;fi ;;
        delete) rm -f "$3";echo drop >> events ;;
        *) return 1 ;;
    esac
}
"""
tests="""
echo auto > mode
echo on > manual
echo matched > cap.status
echo matched > active
echo '3500000.00 0' > uptime
setup=zak_link_setup_v4
call=zak_link_manual_ticket_v4
x=7.3500000000.0123456789abcdef0123456789abcdef
y=7.3500000000.0123456789abcdef0123456789abcdea
: > events
for v in '7.3500000000.xx' '7.3500000000.abcdefghijklmnopqrstuvwx12345678' "8.${x#*.}" "7.3500001000.${x##*.}" "7.3400000000.${x##*.}" ; do
    if marker_request put setup "$v"; then exit 11; fi
done
if marker_request put arbitrary "$x";then exit 12;fi
for pair in 'manual off' 'mode watch' 'cap.status inactive' 'active unreadable';do
    set -- $pair
    v=$(cat "$1"); echo "$2" > "$1"
    if marker_request put setup "$x";then exit 13;fi
    echo "$v" > "$1"
done
touch disable
if marker_request put setup "$x";then exit 14;fi
rm -f disable
touch refuse
if marker_request put call "$x";then exit 15;fi
rm -f refuse
[ ! -s events ]
marker_request put setup "$x"
marker_request put call "$y"
[ "$(cat "$setup")" = "$x" ] && [ "$(cat "$call")" = "$y" ] || exit 16
marker_request drop setup "$y"
[ "$(cat "$setup")" = "$x" ]
echo "$x" > "$call"
markers_close
[ ! -f "$setup" ] && [ "$(cat "$call")" = "$x" ] || exit 17
rm -f "$call"
touch pause_in_write
marker_request put setup "$x"
[ ! -e "$setup" ]
echo on > manual
rm -f pause_in_write
: > events
receive <<EOF
M put setup $x extra
M put unknown $x
M put setup $x
M drop setup $x
M put call $y
EOF
[ "$(cat events)" = "$(printf 'put\\ndrop\\nput\\ndrop')" ]
[ ! -e "$call" ] && [ ! -e "$setup" ] && [ ! -e violation ] || exit 18
echo 'Marker protocol, consent, age, readback, interrupted writes and stream cleanup passed.'
"""
if __name__=='__main__':
    with tempfile.TemporaryDirectory() as d:
        subprocess.run(['sh','-c',preamble+markers+receiver+tests],check=True,cwd=d)
