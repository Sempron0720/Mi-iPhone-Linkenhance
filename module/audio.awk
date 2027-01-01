# Never print free-form dump fields. Only timestamps, bounded indices and enums.
function indexofvol(label, v) {
    if(!match($0,"\\(" label "\\): *[0-9]+"))return "-"
    v=substr($0,RSTART,RLENGTH);sub(/^.*: */,"",v)
    return v+0<=1000 ? v+0 : "-"
}
function event(kind,value, t) {
    t=$1 " " $2
    if(length(t)!=18 || t !~ /^[0-9][0-9]-[0-9][0-9] [0-9][0-9]:[0-9][0-9]:[0-9][0-9][:\.][0-9][0-9][0-9]$/)return
    print "E",substr(t,1,14) "." substr(t,16),kind,value
}
function route(s) {
    s=tolower(s)
    if(s~/speaker/ && s~/a2dp|ble_headset/)return "both"
    if(s~/speaker/)return "speaker"
    if(s~/a2dp/)return "bt"
    if(s~/ble_headset/)return "le"
    if(s~/wired|usb/)return "wired"
    return "other"
}
function playerRoute(line,ids,n,i,a,r,out) {
    out="-"
    if(match(line,/deviceIds:\[[0-9, ]+\]/)){
        ids=substr(line,RSTART+11,RLENGTH-12)
        n=split(ids,a,/, */)
        for(i=1;i<=n;i++)if(a[i] in dev){
            r=dev[a[i]]; out=(out=="-"||out==r)?r:"multi"
        }
    }
    return out
}
BEGIN { sp=bt=mx=selected=actual="-"; playing=0; avail="-"; muted="-" }
/^ Available output devices \([0-9]+\)/ {ports=1;avail=0;next}
/^ Available input devices/ {ports=0}
ports && /Port ID: [0-9]+;.*AUDIO_DEVICE_OUT_/ {
    id=$0; sub(/^.*Port ID: /,"",id); sub(/;.*/,"",id)
    dev[id]=route(substr($0,index($0,"AUDIO_DEVICE_OUT_")))
    if(dev[id]=="bt")avail=1
}
/^@@audio$/ {ports=0; audio=1; next}
!audio {next}
/^[ ]*AudioPlaybackConfiguration .*state:started .*usage=USAGE_(MEDIA|GAME|UNKNOWN)( |$)/ {
    playing=1
    dst=playerRoute($0)
    if(dst!="-")actual=(actual=="-"||actual==dst)?dst:"multi"
}
/^- STREAM_MUSIC:/ {music=1; next}
/^- STREAM_/ {music=0}
music && $1=="Max:" && $2~/^[0-9]+$/ && $2+0<=1000 {mx=$2+0}
music && $1=="Muted:" && $2~/^(true|false)$/ {muted=($2=="true"?1:0)}
music && $1=="Current:" {sp=indexofvol("speaker");bt=indexofvol("bt_a2dp")}
music && $1=="Devices:" {selected=route($0);music=0}
/handleBluetoothActiveDeviceChanged for A2DP, device update/ {
    event("a2dp",/ -> null/?"off":/null -> /?"on":"change")
}
/setAvrcpVolume: index:[0-9]+/ {
    v=$0; sub(/^.*setAvrcpVolume: index:/,"",v);sub(/[^0-9].*/,"",v)
    if(v+0<=1000)event("avrcp",v+0)
}
/setStreamVolume\(stream:STREAM_MUSIC .*index:[0-9]+/ {
    v=$0;sub(/^.*index:/,"",v);sub(/[^0-9].*/,"",v)
    if(v+0<=1000)event("request",v+0)
}
/new player piid:.*usage=USAGE_(MEDIA|GAME|UNKNOWN)( |$)/ {media[$5]=1}
$3=="player" && ($4 in media) && $5~/^event:(started|paused|stopped)$/ {event("player",substr($5,7))}
$3=="player" && ($4 in media) && $5=="event:device" {event("output",playerRoute($0))}
$3=="releasing" && $4=="player" {sub(/,.*/,"",$5);if($5 in media){event("player","released");delete media[$5]}}
END {
    if(selected=="-" || mx=="-")print "S unavailable"
    else print "S",selected,actual,avail,sp,bt,mx,playing,muted
}
