# Read only the remote-phone profile. A headset connected TO this phone also
# has mAudioState, and SCO occupied is shared by all Bluetooth profiles.
function finish() {
    if (!inMachine) return
    if (state=="Connected" || state=="AudioOn") {
        online++
        value=audio
        idle=(calls && update && !busy)
    } else if (state!="Disconnected") uncertain=1
    inMachine=0
}
/Permission Denial|DUMP TIMEOUT|DUMP OF SERVICE.*TIMEOUT/ {bad=1}
$1=="Profile:" {
    finish()
    profile=($2=="HeadsetClientService")
    if(profile)found=1
    next
}
$1=="SCO" && $2=="occupied:" && $3~/^(true|false)$/ {sco=$3;countSco++;next}
!profile {next}
$1=="name=HeadsetClientStateMachine" {
    finish()
    inMachine=1;state=$2;sub(/^state=/,"",state)
    audio="-";calls=update=busy=0
    next
}
inMachine && $1=="mAudioState:" {audio=($2~/^[012]$/ ? $2 : "-");next}
inMachine && $1=="mCalls:" {calls=1;if(NF>1)busy=1;next}
inMachine && calls && !update && NF {
    if($1=="mCallsUpdate:")update=1
    if(!update || NF>1)busy=1
}
END {
    finish()
    result="unknown";kind="none"
    if(!bad && found && !uncertain && online==0)result="down"
    if(!bad && found && !uncertain && online==1 && countSco==1 && value!="-"){
        if(value==0)result="idle"
        if(value==2)result=(sco=="true" ? "active" : "unconfirmed")
        if(value==1){
            result="pending"
            if(sco=="false"){
                if(idle && relay=="ready")kind="standby"
                if(relay=="asking" || relay=="failed")kind="transfer"
            }
        }
    }
    # /proc/uptime includes suspend. Never count a long sampling gap as evidence.
    if(kind=="none")since=0
    else {
        if(kind!=prior || last<=0 || now<=last || now-last>12 || since<=0 || since>last)since=now
        if(now-since >= (kind=="standby" ? 30 : 15))result=kind
    }
    print result,kind,int(since),int(now)
}
