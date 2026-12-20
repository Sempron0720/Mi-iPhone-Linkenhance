/** HyperOS 4 capability probe. Ignores historical GATT events, ACL flags and phone settings as evidence of an active session. */
final class Signals {
    boolean adapter,profile,client,holder,voiceIdle,voiceBusy,bad;
    int owners;
    String ownerAddress;
    boolean hfp;
    void read(String s){
        s=s.trim();
        if(s.contains("DUMP TIMEOUT")||s.contains("Permission Denial")||s.contains("DUMP OF SERVICE")&&s.contains("TIMEOUT"))bad=true;
        if(s.startsWith("State:")&&s.substring(6).trim().equals("ON"))adapter=true;
        if(s.equals("Profile: GattService"))profile=true;
        if(s.equals("Profile: HeadsetClientService"))hfp=true;
        if(s.startsWith("app_if:")&&s.contains("appName: com.milink.service, transport: LE"))client=true;
        if(s.startsWith("id:")&&s.contains("transport: BT_TRANSPORT_LE")&&s.contains("ch_state: GATT_CH_OPEN, ACL holders gatt_if:")&&s.contains("com.milink.service (")){
            owners++;holder=true;
            int start=s.indexOf("address:");
            if(start>=0)ownerAddress=s.substring(start+8).trim().split("\\s+",2)[0];
        }
        if(s.equals("SCO occupied: false"))voiceIdle=true;
        if(s.equals("SCO occupied: true"))voiceBusy=true;
    }
    boolean supported(){return profile&&(voiceIdle||voiceBusy);}
    boolean valid(){return !bad&&profile&&adapter;}
    boolean owned(){return valid()&&holder&&client&&owners==1;}
    boolean idle(){return valid()&&voiceIdle&&!voiceBusy;}
}
