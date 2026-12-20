/** Parser for songyuan OS4.0.9. Ignores historical GATT events, ACL flags and phone settings as evidence of an active session. */
final class Signals {
    boolean adapter,profile,client,holder,voiceIdle,voiceBusy,bad;
    int owners;
    void read(String s){
        s=s.trim();
        if(s.contains("DUMP TIMEOUT")||s.contains("Permission Denial")||s.contains("DUMP OF SERVICE")&&s.contains("TIMEOUT"))bad=true;
        if(s.startsWith("State:")&&s.substring(6).trim().equals("ON"))adapter=true;
        if(s.equals("Profile: GattService"))profile=true;
        if(s.startsWith("app_if:")&&s.contains("appName: com.milink.service, transport: LE"))client=true;
        if(s.startsWith("id:")&&s.contains("transport: BT_TRANSPORT_LE")&&s.contains("ch_state: GATT_CH_OPEN, ACL holders gatt_if:")&&s.contains("com.milink.service (")){
            owners++;holder=true;
        }
        if(s.equals("SCO occupied: false"))voiceIdle=true;
        if(s.equals("SCO occupied: true"))voiceBusy=true;
    }
    boolean valid(){return !bad&&profile&&adapter;}
    boolean owned(){return valid()&&holder&&client&&owners==1;}
    boolean idle(){return valid()&&voiceIdle&&!voiceBusy;}
}
