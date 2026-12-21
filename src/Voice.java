import java.util.*;
import java.util.concurrent.*;
import java.lang.reflect.Proxy;
import java.io.*;
import zak.relay.Permit;

/** Opt-in. Only an explicit, unexpired command for the current call may request audio. */
final class Voice implements Runnable {
    static volatile boolean requested;
    static volatile String tap="-";
    static volatile Object peer,lowPeer;
    static volatile long tapAt,confirmed,sessionId;
    // Recovery and in-call audio use disjoint commands. A recovery click is consumed once.
    static String recoveryClick="-";
    static long recoveryAt;
    static final String KEY=Permit.KEY;
    static synchronized void enable(boolean mode,String click){
        requested=mode;
        if(!mode){tap=recoveryClick="-";peer=lowPeer=null;}
        else if(click.startsWith("r")){
            try{recoveryAt=elapsed();recoveryClick=click.substring(1);}catch(Exception ignored){recoveryClick="-";}
        }
        else if(!click.equals("-")){
            try{tapAt=elapsed();tap=click;}catch(Exception ignored){tap="-";}
        }
    }
    static synchronized long consumeRecovery(String expected){
        String click=recoveryClick;recoveryClick="-";
        return !"-".equals(expected)&&click.equals(expected)?recoveryAt:-1;
    }
    static boolean selected(){return requested&&"auto".equals(Link.mode)&&Link.valid();}
    static boolean available(){return selected()&&peer!=null&&Link.now()-confirmed<115000;}
    static void nativeSession(Object d){nativeSession(d,d);}
    static void nativeSession(Object d,Object low){
        // Only the Link worker publishes native sessions. Refreshes keep the same ID.
        if(d!=null&&(!d.equals(peer)||!Objects.equals(low,lowPeer)))sessionId++;
        lowPeer=low;
        confirmed=Link.now();peer=d;
    }
    static boolean lowLive(Object d)throws Exception{
        Object low=lowPeer;
        return d.equals(peer)&&Link.samePhone(low,d)&&Link.le(low);
    }
    static Object op(Object p,String name,Object d)throws Exception{return p.getClass().getMethod(name,Link.device).invoke(p,d);}
    // The worker remains UID 2000. It never writes settings or requests extra permissions.
    static void sendMarker(String action,String key,String value){
        String slot;
        if(Permit.SETUP_KEY.equals(key))slot="setup";
        else if(KEY.equals(key))slot="call";
        else throw new IllegalArgumentException();
        System.out.println("M "+action+" "+slot+" "+value);
        System.out.flush();
    }
    static String readSetting(String key)throws Exception{
        List<String> a=new ArrayList<>(Arrays.asList("/system/bin/settings"));
        Collections.addAll(a,"get","global",key);Process p=new ProcessBuilder(a).redirectErrorStream(true).start();
        try(BufferedReader r=new BufferedReader(new InputStreamReader(p.getInputStream()))){
            String result=r.readLine();
            boolean denied=false;
            for(String line=result;line!=null;line=r.readLine()){
                if(line.contains("SecurityException")||line.contains("Permission Denial"))denied=true;
            }
            int exit=p.waitFor();
            if(denied)throw new SecurityException();
            if(exit!=0)throw new IOException();
            return result;
        }finally{p.destroy();}
    }
    static long elapsed()throws Exception{return (Long)Class.forName("android.os.SystemClock").getMethod("elapsedRealtime").invoke(null);}
    void publish(String key,String value,Object d)throws Exception{
        long session=sessionId;
        if(!available()||!d.equals(peer)||boundSession!=session||lost)throw new IOException();
        sendMarker("put",key,value);
        stage=KEY.equals(key)?"permit":"verify";
        // The supervisor consumes the pipe asynchronously. A queued line is not proof.
        for(int attempt=0;attempt<6;attempt++){
            if(attempt!=0)Thread.sleep(15L<<attempt);
            if(!available()||sessionId!=session||!d.equals(peer)||lost)break;
            if(value.equals(readSetting(key))&&available()&&sessionId==session&&d.equals(peer)&&!lost)return;
        }
        throw new IOException();
    }
    Object proxy, bound;
    String stage="bind";
    String watchFailure,lastIssue="";
    long issueAt;
    // Report fixed labels only. Bluetooth exception text may contain device or call data.
    static String reason(Throwable error){
        while(error instanceof java.lang.reflect.InvocationTargetException&&error.getCause()!=null)
            error=error.getCause();
        if(error instanceof SecurityException||error instanceof IllegalAccessException)return "denied";
        if(error instanceof ReflectiveOperationException||error instanceof LinkageError)return "api";
        if(error instanceof IOException)return "io";
        if(error instanceof NumberFormatException||error instanceof ClassCastException||error instanceof NullPointerException)return "value";
        return "exception";
    }
    void issue(String cause){
        String item="D "+stage+" "+cause;
        if(item.equals(lastIssue)&&Link.now()-issueAt<15000)return;
        lastIssue=item;issueAt=Link.now();
        System.out.println(item);System.out.flush();
    }
    void failed(Throwable t){
        issue(reason(t));close();emit("error");
    }
    volatile boolean lost;
    int profileId;
    long readyAt,refreshed,lastMessage,checking,attempted;
    long probeAt,probeDelay,probeSession,requestAt,requestSession,fastAt;
    String recoveryToken="-",skipReason="blocked",recoveryHint;
    long recoverySession,retryRecoveryAt,openingUntil,hintUntil,recheckAt,boundSession;
    int boot=-1;
    UUID current;
    String activeToken="-",lease=null,previous="",result="";
    boolean sent=false,setup=false,empty=false;
    String watch=null;
    long watchAt,watchRetryAt;
    void unwatch(){
        String old=watch;watch=null;watchAt=0;
        if(old!=null)sendMarker("drop",Permit.SETUP_KEY,old);
    }
    void watch(Object d)throws Exception{
        long t=elapsed();
        if(watch!=null&&t-watchAt<180000)return;
        if(t<watchRetryAt)return;
        watchFailure=null;stage="idle";
        if(!Link.safe()||!lowLive(d)||!d.equals(Link.match())||!available()||!d.equals(peer)){
            unwatch();watchRetryAt=t+8000;return;
        }
        stage="boot";
        if(boot<0)boot=Integer.parseInt(readSetting("boot_count"));
        if(boot<0||!available())return;
        stage="standby";
        t=elapsed();
        watch=Permit.setup(boot,t,Link.address(d));
        publish(Permit.SETUP_KEY,watch,d);
        watchAt=t;
        if(!available())unwatch();
    }
    // Recheck quickly only during call setup. Idle connections keep their normal cadence.
    int delay(){
        if(proxy==null&&selected()&&peer!=null)return 6500;
        if(current!=null&&lease==null)return 110;
        if(setup)return 150;
        return current!=null?580:1600;
    }
    // Read-only fallback for ROMs whose dumpsys omits the HeadsetClientService header.
    // No connection, pairing, settings access or audio command from this probe.
    boolean inspectProfile(Object d)throws Exception{
        if(lost||proxy==null||!(Link.get(proxy,"getConnectedDevices") instanceof List))return false;
        int policy=(Integer)op(proxy,"getConnectionPolicy",d);
        int conn=(Integer)op(proxy,"getConnectionState",d);
        return !lost&&(policy==-1||policy==0||policy==100)&&conn>=0&&conn<=3;
    }
    static String inspect(Object phone)throws InterruptedException{
        Voice test=new Voice();
        try{
            if(!test.bind())return "no_proxy";
            return test.inspectProfile(phone)?"direct":"bad_proxy";
        }catch(InterruptedException stop){throw stop;}
        catch(Exception | LinkageError e){
            return "denied".equals(reason(e))?"proxy_denied":"bad_proxy";
        }finally{test.releaseProxy();}
    }
    boolean bind()throws Exception{
        final Class<?> profile=Class.forName("android.bluetooth.BluetoothProfile");
        profileId=profile.getField("HEADSET_CLIENT").getInt(null);
        Class<?> listener=Class.forName("android.bluetooth.BluetoothProfile$ServiceListener");
        BlockingQueue<Object> q=new ArrayBlockingQueue<>(1);
        lost=false;
        boolean[] expired={false};
        Object callback=Proxy.newProxyInstance(listener.getClassLoader(),new Class<?>[]{listener},(obj,m,a)->{
            switch(m.getName()){
            case "onServiceConnected":
                if((Integer)a[0]==profileId){
                    synchronized(q){if(!expired[0]){q.offer(a[1]);break;}}
                    release(a[1]);
                }
                break;
            case "onServiceDisconnected":lost=true;break;
            case "hashCode":return System.identityHashCode(obj);
            case "equals":return obj==a[0];
            case "toString":return "ZakListener";
            }
            return null;
        });
        Object a=Link.adapter;
        if(!Boolean.TRUE.equals(a.getClass().getMethod("getProfileProxy",Link.context,listener,int.class).invoke(a,Link.shell,callback,profileId)))return false;
        try{proxy=q.poll(7,TimeUnit.SECONDS);return proxy!=null;}
        finally{
            if(proxy==null){
                Object late;
                synchronized(q){expired[0]=true;late=q.poll();}
                if(late!=null)release(late);
            }
        }
    }
    void clear(){
        String old=lease;lease=null;
        activeToken="-";tap="-";current=null;sent=false;result="";refreshed=0;checking=0;
        if(old!=null)sendMarker("drop",KEY,old);
    }
    void close(){
        recoveryToken="-";consumeRecovery("-");
        clear();unwatch();bound=null;watchFailure=null;watchRetryAt=0;
        releaseProxy();
    }
    void releaseProxy(){
        Object p=proxy;proxy=null;release(p);
    }
    void release(Object p){
        if(p!=null)try{
            Link.adapter.getClass().getMethod("closeProfileProxy",int.class,Class.forName("android.bluetooth.BluetoothProfile"))
                    .invoke(Link.adapter,profileId,p);
        }catch(Throwable ignored){}
    }
    void emit(String msg){
        String str="V "+msg+" "+("select".equals(msg)?activeToken:"recover".equals(msg)?recoveryToken:"-");
        if(msg.equals("ready")||msg.equals("off")||msg.equals("routed"))lastIssue="";
        if(!previous.equals(str)||(!"off".equals(msg)&&Link.now()-lastMessage>=14000)){
            System.out.println(str);System.out.flush();previous=str;lastMessage=Link.now();
        }
    }
    UUID active(Object d)throws Exception{
        empty=false;skipReason="blocked";
        if(!available()||!d.equals(peer)||lost||proxy==null)return null;
        stage="devices";
        List<?> live=(List<?>)Link.get(proxy,"getConnectedDevices");
        if(live==null||live.size()!=1||!live.contains(d))return null;
        stage="calls";
        List<?> calls=(List<?>)op(proxy,"getCurrentCalls",d);
        if(calls==null){issue("value");skipReason="error";return null;}
        empty=calls!=null&&calls.isEmpty();
        if(calls.size()!=1){if(calls.size()>1)skipReason="multi";return null;}
        Object c=calls.get(0);
        boolean out=(Boolean)Link.get(c,"isOutgoing"),multi=(Boolean)Link.get(c,"isMultiParty");
        int state=(Integer)Link.get(c,"getState");
        setup=out&&!multi&&(state==2||state==3);
        stage="route";
        boolean route=(Boolean)op(proxy,"getAudioRouteAllowed",d);
        if(!Permit.eligible(calls.size(),out,state,multi,route)){
            skipReason=multi?"multi":!out?"incoming":!route?"route_off":"blocked";
            return null;
        }
        return (UUID)Link.get(c,"getUUID");
    }
    void reconnect(Object d)throws Exception{
        stage="precheck";
        long t=elapsed(),session=sessionId;
        // One early request per minute after MiLink returns, never on a routine refresh.
        if(t<requestAt&&(session==requestSession||t<fastAt))return;
        if(session==probeSession&&t<probeAt)return;
        // Failed checks are not HFP requests. Back off if the phone stays busy.
        probeDelay=session!=probeSession||probeDelay==0?4000:Math.min(60000,probeDelay*2);
        probeSession=session;probeAt=t+probeDelay;
        List<?> all=(List<?>)Link.get(proxy,"getConnectedDevices");
        if(all==null||!all.isEmpty()||!d.equals(Link.match())||!lowLive(d)||!Link.enabled()||
            !Link.reconnectReady(lowPeer,this,d)||!Link.safe()||!lowLive(d)||lost||
            !Integer.valueOf(100).equals(op(proxy,"getConnectionPolicy",d))||
            !Integer.valueOf(0).equals(op(proxy,"getConnectionState",d))||
            !available()||!d.equals(peer)||session!=sessionId)return;
        t=elapsed();
        fastAt=t+(t<requestAt?60000:6000);
        requestAt=t+60000;requestSession=session;
        probeDelay=probeAt=0;
        stage="connect";
        op(proxy,"connect",d);
    }
    // An uninitialized policy can trigger a system pairing prompt. Never loop on it.
    void recoverySkipped(String reason,long now){
        recoveryHint=reason;hintUntil=now+8000;
        emit(reason);
    }
    void recover(Object d,int conn)throws Exception{
        clear();unwatch();
        long t=elapsed(),session=sessionId;
        if(session!=recoverySession){recoverySession=session;recoveryToken="-";hintUntil=0;}
        if(conn!=0||t<retryRecoveryAt){
            recoveryToken="-";consumeRecovery("-");
            if(conn==2)openingUntil=0;
            emit(conn==2?"policy_live":conn==1||t<openingUntil?"recovering":"recover_failed");
            return;
        }
        if(t<hintUntil){consumeRecovery("-");emit(recoveryHint);return;}
        long clicked=consumeRecovery(recoveryToken);
        if(clicked<0){
            if("-".equals(recoveryToken)){
                if(!Link.controlCandidate(d)){recoverySkipped("no_gateway",t);return;}
                recoveryToken=UUID.randomUUID().toString().replace("-","").substring(0,16);
            }
            emit("recover");return;
        }
        recoveryToken="-";
        if(t<clicked||t-clicked>=4500){recoverySkipped("expired",t);return;}
        if(!Link.controlCandidate(d)){recoverySkipped("no_gateway",t);return;}
        if(!Link.enabled()||!d.equals(Link.match())||!lowLive(d)||!Link.reconnectReady(lowPeer,this,d)||
            !Link.safe()){recoverySkipped("not_idle",t);return;}
        stage="devices";
        List<?> live=(List<?>)Link.get(proxy,"getConnectedDevices");
        if(live==null||!live.isEmpty()||!lowLive(d)||!Link.controlCandidate(d)||lost||
            !Integer.valueOf(-1).equals(op(proxy,"getConnectionPolicy",d))||
            !Integer.valueOf(0).equals(op(proxy,"getConnectionState",d))||
            !available()||sessionId!=session||!d.equals(peer)||elapsed()-clicked>=4500){
            recoverySkipped("expired",t);return;
        }
        t=elapsed();
        retryRecoveryAt=t+60000;openingUntil=t+20000;
        requestSession=session;requestAt=fastAt=retryRecoveryAt;
        stage="connect";
        if(!Boolean.TRUE.equals(op(proxy,"connect",d))){openingUntil=0;issue("rejected");}
        else recheckAt=openingUntil;
        emit(openingUntil==0?"recover_failed":"recovering");
    }
    // UNKNOWN is not permission to connect automatically. A live, unique HFP
    // connection can still be used with the opted-in user's current MiLink peer.
    boolean usable(Object d,int policy,int state)throws Exception{
        return policy==100||(policy==-1&&state==2&&lowLive(d)&&Link.controlCandidate(d));
    }
    void check()throws Exception{
        stage="bind";setup=false;
        if(!available()){close();emit(selected()?"waiting":"off");return;}
        Object d=peer;
        if(d==null)return;
        if(recheckAt!=0&&elapsed()>=recheckAt){recheckAt=0;Link.wake();}
        if(lost||bound!=null&&!bound.equals(d))close();
        else if(bound!=null&&boundSession!=sessionId){clear();unwatch();watchFailure=null;watchRetryAt=0;recoveryToken="-";}
        bound=d;boundSession=sessionId;
        if(proxy==null&&!bind()){issue("unavailable");emit("error");return;}
        stage="policy";
        int policy=(Integer)op(proxy,"getConnectionPolicy",d);
        if(policy!=100&&policy!=-1){
            recoveryToken="-";consumeRecovery("-");clear();unwatch();
            emit(policy==0?"forbidden":"policy_error");return;
        }
        stage="state";
        int conn=(Integer)op(proxy,"getConnectionState",d);
        stage="precheck";
        if(!usable(d,policy,conn)){recover(d,conn);return;}
        recoveryToken="-";consumeRecovery("-");
        if(conn!=2){
            clear();unwatch();emit("connecting");
            if(conn==0)reconnect(d);
            return;
        }
        probeDelay=probeAt=0;
        openingUntil=0;
        UUID id=active(d);
        if(id==null){
            clear();
            // Retain only the query marker while this phone is dialing. It cannot permit audio.
            if(empty){
                // A failed standby marker does not mean the Bluetooth proxy died.
                // Keep the confirmed link, revoke any incomplete marker, and back off.
                try{watch(d);}
                catch(InterruptedException stop){throw stop;}
                catch(Exception e){
                    watchFailure=reason(e);issue(watchFailure);
                    unwatch();watchRetryAt=elapsed()+30000;
                }
                if(watchFailure!=null){emit("standby_error");return;}
            }else if(!setup)unwatch();
            emit(setup?"checking":empty?(watch!=null?"ready":"not_idle"):skipReason);return;
        }
        // Keep the same time base as the plugin, including time spent in suspend.
        long t=elapsed();
        if(!id.equals(current)){clear();current=id;readyAt=t+110;}
        unwatch();
        t=elapsed();
        if(t<readyAt){emit("checking");return;}
        if(t>=checking||lease==null){
            checking=t+2400;
            if(!Link.check("telephony.registry")){clear();emit("sim_busy");return;}
            if(!lowLive(d)||!d.equals(Link.match())||!id.equals(active(d))){
                clear();emit("blocked");return;
            }
        }
        if(lease==null||t-refreshed>=35000){
            stage="boot";
            if(boot<0)boot=Integer.parseInt(readSetting("boot_count"));
            if(boot<0||!available()||!id.equals(active(d))){clear();emit("blocked");return;}
            stage="permit";
            lease=Permit.issue(boot,elapsed(),id,Link.address(d));
            publish(KEY,lease,d);
            if(!id.equals(active(d))){clear();emit("blocked");return;}
            refreshed=t;
            if(activeToken.equals("-"))activeToken=UUID.randomUUID().toString().replace("-","").substring(0,16);
        }
        stage="audio";
        int state=(Integer)op(proxy,"getAudioState",d);
        if(state==2){tap="-";if(sent)result="returned";emit("routed");return;}
        if(!sent&&state==0&&!"-".equals(activeToken)&&activeToken.equals(tap)&&t-tapAt>=0&&t-tapAt<4500){
            tap="-";
            if(!Link.check("telephony.registry")||!lowLive(d)||!d.equals(Link.match())||
                !usable(d,(Integer)op(proxy,"getConnectionPolicy",d),(Integer)op(proxy,"getConnectionState",d))||
                !Integer.valueOf(0).equals(op(proxy,"getAudioState",d))||!id.equals(active(d))||
                !available()||elapsed()-tapAt>=4500){clear();emit("blocked");return;}
            sent=true;attempted=elapsed();
            stage="transfer";
            result=Boolean.TRUE.equals(op(proxy,"connectAudio",d))?"asking":"failed";
        }
        if(sent&&!result.equals("returned")&&elapsed()-attempted>7000)result="failed";
        emit(sent?result:state==1?"asking":"select");
    }
    public void run(){
        try{
            while(!Link.stop){
                try{
                    check();
                    if(!requested)Link.waitFor(Link.revision,60000);
                    else Thread.sleep(delay());
                }catch(InterruptedException e){break;}
                catch(Throwable t){failed(t);try{Thread.sleep(6500);}catch(InterruptedException e){break;}}
            }
        }finally{close();}
    }
}
