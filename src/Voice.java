import java.util.*;
import java.util.concurrent.*;
import java.lang.reflect.Proxy;
import java.io.*;
import zak.relay.Permit;

/** Opt-in. Only an explicit, unexpired command for the current call may request audio. */
final class Voice implements Runnable {
    static volatile boolean requested;
    static volatile String tap="-";
    static volatile Object peer;
    static volatile long tapAt,confirmed,sessionId;
    static final String KEY=Permit.KEY;
    static void enable(boolean mode,String click){
        requested=mode;
        if(!mode){tap="-";peer=null;}
        else if(!click.equals("-")){
            try{tapAt=elapsed();tap=click;}catch(Exception ignored){tap="-";}
        }
    }
    static boolean selected(){return requested&&"auto".equals(Link.mode)&&Link.valid();}
    static boolean available(){return selected()&&peer!=null&&Link.now()-confirmed<115000;}
    static void nativeSession(Object d){
        // Only the Link worker publishes native sessions. Refreshes keep the same ID.
        if(d!=null&&!d.equals(peer))sessionId++;
        confirmed=Link.now();peer=d;
    }
    static Object op(Object p,String name,Object d)throws Exception{return p.getClass().getMethod(name,Link.device).invoke(p,d);}
    static String setting(String...args)throws Exception{
        List<String> a=new ArrayList<>(Arrays.asList("/system/bin/settings"));
        Collections.addAll(a,args);Process p=new ProcessBuilder(a).start();
        try(BufferedReader r=new BufferedReader(new InputStreamReader(p.getInputStream()))){
            String result=r.readLine();
            if(p.waitFor()!=0)throw new IOException();
            return result;
        }finally{p.destroy();}
    }
    static long elapsed()throws Exception{return (Long)Class.forName("android.os.SystemClock").getMethod("elapsedRealtime").invoke(null);}
    Object proxy, bound;
    volatile boolean lost;
    int profileId;
    long readyAt,refreshed,lastMessage,checking,attempted;
    long probeAt,probeDelay,probeSession,requestAt,requestSession,fastAt;
    int boot=-1;
    UUID current;
    String activeToken="-",lease=null,previous="",result="";
    boolean sent=false,setup=false,empty=false;
    String watch=null;
    long watchAt,watchRetryAt;
    void unwatch(){
        String old=watch;watch=null;watchAt=0;
        if(old!=null)try{
            if(old.equals(setting("get","global",Permit.SETUP_KEY)))setting("delete","global",Permit.SETUP_KEY);
        }catch(Throwable ignored){}
    }
    void watch(Object d)throws Exception{
        long t=elapsed();
        if(watch!=null&&t-watchAt<180000)return;
        if(t<watchRetryAt)return;
        if(!Link.safe()||!Link.le(d)||!d.equals(Link.match())||!available()||!d.equals(peer)){
            unwatch();watchRetryAt=t+8000;return;
        }
        if(boot<0)boot=Integer.parseInt(setting("get","global","boot_count"));
        if(boot<0||!available())return;
        watch=Permit.setup(boot,t,Link.address(d));
        setting("put","global",Permit.SETUP_KEY,watch);
        if(!watch.equals(setting("get","global",Permit.SETUP_KEY))){unwatch();throw new IOException();}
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
    boolean bind()throws Exception{
        final Class<?> profile=Class.forName("android.bluetooth.BluetoothProfile");
        profileId=profile.getField("HEADSET_CLIENT").getInt(null);
        Class<?> listener=Class.forName("android.bluetooth.BluetoothProfile$ServiceListener");
        BlockingQueue<Object> q=new ArrayBlockingQueue<>(1);
        lost=false;
        Object callback=Proxy.newProxyInstance(listener.getClassLoader(),new Class<?>[]{listener},(obj,m,a)->{
            switch(m.getName()){
            case "onServiceConnected":if((Integer)a[0]==profileId)q.offer(a[1]);break;
            case "onServiceDisconnected":lost=true;break;
            case "hashCode":return System.identityHashCode(obj);
            case "equals":return obj==a[0];
            case "toString":return "ZakListener";
            }
            return null;
        });
        Object a=Link.adapter;
        if(!Boolean.TRUE.equals(a.getClass().getMethod("getProfileProxy",Link.context,listener,int.class).invoke(a,Link.shell,callback,profileId)))return false;
        proxy=q.poll(7,TimeUnit.SECONDS);
        return proxy!=null;
    }
    void clear(){
        String old=lease;lease=null;
        activeToken="-";tap="-";current=null;sent=false;result="";refreshed=0;checking=0;
        if(old!=null)try{if(old.equals(setting("get","global",KEY)))setting("delete","global",KEY);}catch(Throwable ignored){}
    }
    void close(){
        clear();unwatch();bound=null;
        Object p=proxy;proxy=null;
        if(p!=null)try{
            Link.adapter.getClass().getMethod("closeProfileProxy",int.class,Class.forName("android.bluetooth.BluetoothProfile"))
                    .invoke(Link.adapter,profileId,p);
        }catch(Throwable ignored){}
    }
    void emit(String msg){
        String str="V "+msg+" "+("select".equals(msg)?activeToken:"-");
        if(!previous.equals(str)||(!"off".equals(msg)&&Link.now()-lastMessage>=14000)){
            System.out.println(str);System.out.flush();previous=str;lastMessage=Link.now();
        }
    }
    UUID active(Object d)throws Exception{
        empty=false;
        if(!available()||!d.equals(peer)||lost||proxy==null)return null;
        List<?> live=(List<?>)Link.get(proxy,"getConnectedDevices");
        if(live==null||live.size()!=1||!live.contains(d))return null;
        List<?> calls=(List<?>)op(proxy,"getCurrentCalls",d);
        empty=calls!=null&&calls.isEmpty();
        if(calls==null||calls.size()!=1)return null;
        Object c=calls.get(0);
        boolean out=(Boolean)Link.get(c,"isOutgoing"),multi=(Boolean)Link.get(c,"isMultiParty");
        int state=(Integer)Link.get(c,"getState");
        setup=out&&!multi&&(state==2||state==3);
        if(!Permit.eligible(calls.size(),out,state,multi,(Boolean)op(proxy,"getAudioRouteAllowed",d)))return null;
        return (UUID)Link.get(c,"getUUID");
    }
    void reconnect(Object d)throws Exception{
        long t=elapsed(),session=sessionId;
        // One early request per minute after MiLink returns, never on a routine refresh.
        if(t<requestAt&&(session==requestSession||t<fastAt))return;
        if(session==probeSession&&t<probeAt)return;
        // Failed checks are not HFP requests. Back off if the phone stays busy.
        probeDelay=session!=probeSession||probeDelay==0?4000:Math.min(60000,probeDelay*2);
        probeSession=session;probeAt=t+probeDelay;
        List<?> all=(List<?>)Link.get(proxy,"getConnectedDevices");
        if(all==null||!all.isEmpty()||!d.equals(Link.match())||!Link.le(d)||!Link.enabled()||
            !Link.reconnectReady(d)||!Link.safe()||!Link.le(d)||lost||
            !Integer.valueOf(100).equals(op(proxy,"getConnectionPolicy",d))||
            !Integer.valueOf(0).equals(op(proxy,"getConnectionState",d))||
            !available()||!d.equals(peer)||session!=sessionId)return;
        t=elapsed();
        fastAt=t+(t<requestAt?60000:6000);
        requestAt=t+60000;requestSession=session;
        probeDelay=probeAt=0;
        op(proxy,"connect",d);
    }
    void check()throws Exception{
        setup=false;
        if(!available()){close();emit(selected()?"waiting":"off");return;}
        Object d=peer;
        if(d==null)return;
        if(lost||bound!=null&&!bound.equals(d))close();
        bound=d;
        if(proxy==null&&!bind()){emit("error");return;}
        if(!Integer.valueOf(100).equals(op(proxy,"getConnectionPolicy",d))){clear();unwatch();emit("blocked");return;}
        int conn=(Integer)op(proxy,"getConnectionState",d);
        if(conn!=2){
            clear();unwatch();emit("connecting");
            if(conn==0)reconnect(d);
            return;
        }
        probeDelay=probeAt=0;
        UUID id=active(d);
        if(id==null){
            clear();
            // Retain only the query marker while this phone is dialing. It cannot permit audio.
            if(empty)watch(d);else if(!setup)unwatch();
            emit(setup?"checking":empty&&watch!=null?"ready":"blocked");return;
        }
        // Keep the same time base as the plugin, including time spent in suspend.
        long t=elapsed();
        if(!id.equals(current)){clear();current=id;readyAt=t+110;}
        unwatch();
        t=elapsed();
        if(t<readyAt){emit("checking");return;}
        if(t>=checking||lease==null){
            checking=t+2400;
            if(!Link.check("telephony.registry")||!d.equals(Link.match())||!id.equals(active(d))){
                clear();emit("blocked");return;
            }
        }
        if(lease==null||t-refreshed>=35000){
            if(boot<0)boot=Integer.parseInt(setting("get","global","boot_count"));
            if(boot<0||!available()||!id.equals(active(d))){clear();emit("blocked");return;}
            lease=Permit.issue(boot,elapsed(),id,Link.address(d));
            setting("put","global",KEY,lease);
            if(!lease.equals(setting("get","global",KEY))){clear();emit("error");return;}
            refreshed=t;
            if(activeToken.equals("-"))activeToken=UUID.randomUUID().toString().replace("-","").substring(0,16);
        }
        int state=(Integer)op(proxy,"getAudioState",d);
        if(state==2){tap="-";if(sent)result="returned";emit("routed");return;}
        if(!sent&&state==0&&!"-".equals(activeToken)&&activeToken.equals(tap)&&t-tapAt>=0&&t-tapAt<4500){
            tap="-";
            if(!Link.check("telephony.registry")||!Link.le(d)||!d.equals(Link.match())||
                !Integer.valueOf(100).equals(op(proxy,"getConnectionPolicy",d))||
                !Integer.valueOf(0).equals(op(proxy,"getAudioState",d))||!id.equals(active(d))||
                !available()||elapsed()-tapAt>=4500){clear();emit("blocked");return;}
            sent=true;attempted=elapsed();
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
                catch(Throwable t){close();emit("error");try{Thread.sleep(6500);}catch(InterruptedException e){break;}}
            }
        }finally{close();}
    }
}
