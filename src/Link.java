import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import java.io.*;
import zak.relay.Platform;
import java.util.*;

public final class Link {
    static volatile String selection="missing";
    static Object shell,adapter,manager;
    static Class<?> device,context;
    static long now(){return System.nanoTime()/1000000;}
    static Object get(Object o,String name)throws Exception{return o.getClass().getMethod(name).invoke(o);}
    static String address(Object d)throws Exception{
        String a=(String)get(d,"getAddress");
        if(!Phones.address(a))throw new IllegalStateException("Device identity unavailable");
        return a;
    }
    static Object match()throws Exception{
        Phones candidates=new Phones();
        for(Object d:(Set<?>)get(adapter,"getBondedDevices")){
            Object cls=get(d,"getBluetoothClass");
            int major=cls==null?-1:(Integer)get(cls,"getMajorDeviceClass");
            String ids=Arrays.toString((Object[])get(d,"getUuids")).toLowerCase(Locale.ROOT);
            candidates.add(d,(Integer)get(d,"getBondState"),(Integer)get(d,"getType"),major,
                Objects.toString(get(d,"getName"),""),Objects.toString(get(d,"getAlias"),""),
                ids.contains("0000111f-0000-1000-8000-00805f9b34fb"),
                ids.contains("7905f431-b5ce-4e99-a40f-4b1e122d00d0"));
        }
        selection=candidates.status();
        return candidates.pick();
    }
    static boolean uniqueOwner(Signals s,Object d)throws Exception{
        if(!s.owned()||!Phones.matches(s.ownerAddress,address(d)))return false;
        List<?> live=(List<?>)manager.getClass().getMethod("getConnectedDevices",int.class).invoke(manager,7);
        if(!live.contains(d))return false;
        for(Object other:live)if(!d.equals(other)&&Phones.matches(s.ownerAddress,address(other)))return false;
        return true;
    }
    static boolean le(Object d)throws Exception{
        return ((List<?>)manager.getClass().getMethod("getConnectedDevices",int.class).invoke(manager,7)).contains(d);
    }
    static int setting(String ns,String key)throws Exception{
        Process p=new ProcessBuilder("/system/bin/settings","get",ns.toLowerCase(Locale.ROOT),key).start();
        try(BufferedReader r=new BufferedReader(new InputStreamReader(p.getInputStream()))){
            String value=r.readLine();
            return "1".equals(value)?1:"0".equals(value)?0:-1;
        }finally{p.destroy();}
    }
    static boolean enabled()throws Exception{
        return Boolean.TRUE.equals(get(adapter,"isEnabled"))&&setting("Global","airplane_mode_on")==0
            &&setting("Secure","interconnection_service")==1&&setting("Secure","pref_key_connectivity_share_notification_iphone_state")==1;
    }
    static Signals scan()throws Exception{
        Signals st=new Signals();
        Process p=new ProcessBuilder("/system/bin/dumpsys","-t","4","bluetooth_manager").start();
        try(BufferedReader in=new BufferedReader(new InputStreamReader(p.getInputStream()))){
            for(String s;(s=in.readLine())!=null;)st.read(s);
            if(p.waitFor()!=0)st.bad=true;
        }finally{p.destroy();}
        return st;
    }
    static boolean check(String service) throws Exception {
        Process proc=new ProcessBuilder("/system/bin/dumpsys","-t","3",service).start();
        boolean manager=false, seen=false, busy=false;
        try(BufferedReader r=new BufferedReader(new InputStreamReader(proc.getInputStream()))){
            String s;
            while((s=r.readLine())!=null){
                s=s.trim();
                if(s.contains("DUMP TIMEOUT")||s.contains("Permission Denial"))return false;
                if(service.equals("telecom")){
                    if(s.equals("CallsManager:"))manager=true;
                    if(manager&&s.equals("mCalls:")){
                        s=r.readLine();
                        return s!=null&&(s.trim().equals("mCallAudioManager:")||s.trim().equals("mInCallController:"));
                    }
                }else if(service.equals("telephony.registry")){
                    if(s.startsWith("mCallState=")){
                        seen=true;
                        if(!s.equals("mCallState=0"))busy=true;
                    }
                }
            }
            return seen&&!busy&&service.equals("telephony.registry")&&proc.waitFor()==0;
        }finally{proc.destroy();}
    }
    static boolean safe()throws Exception{return check("telephony.registry")&&check("telecom");}
    static boolean reconnectReady(Object d)throws Exception{
        Signals s=scan();
        return s.hfp&&s.idle()&&uniqueOwner(s,d);
    }
    static final class Ticket extends BluetoothGattCallback implements AutoCloseable {
        volatile int state=-1,code=-1;
        Object handle;
        public void onConnectionStateChange(BluetoothGatt g,int result,int value){code=result;state=value; wake();}
        void start(Object d)throws Exception{
            handle=device.getMethod("connectGatt",context,boolean.class,BluetoothGattCallback.class,int.class)
                .invoke(d,shell,true,this,2);
            if(handle==null)throw new IOException();
        }
        @Override public void close(){
            if(handle!=null)try { get(handle,"close"); }catch(Exception ignored){}finally{handle=null;}
        }
    }
    static final Object monitor=new Object();
    static volatile String mode="pause";
    static volatile boolean stop;
    static volatile long feed=-1;
    static volatile int revision;
    static void wake(){synchronized(monitor){revision++;monitor.notifyAll();}}
    static void waitFor(int rev,long ms)throws InterruptedException{
        synchronized(monitor){if(!stop&&revision==rev)monitor.wait(ms);}
    }
    static void input(){
        Thread read=new Thread(()->{
            try(BufferedReader in=new BufferedReader(new InputStreamReader(System.in))){
                String line;
                while((line=in.readLine())!=null){
                    String[] parts=line.split(" ");
                    line=parts[0];
                    if(!line.equals("auto")&&!line.equals("watch")&&!line.equals("pause"))break;
                    boolean manual=line.equals("auto")&&parts.length>=2&&"on".equals(parts[1]);
                    String order=parts.length>=3&&parts[2].matches("[a-f0-9]{16}")?parts[2]:"-";
                    boolean change=manual!=Voice.requested;
                    Voice.enable(manual,order);
                    if(parts.length==4&&parts[3].equals("refresh"))change=true;
                    if(change)wake();
                    feed=now();
                    if(!mode.equals(line)){mode=line;wake();}
                }
            }catch(IOException ignored){}finally{stop=true;wake();}
        });
        read.setDaemon(true);read.start();
    }
    static boolean valid(){return !stop&&feed>=0&&now()-feed<35000;}
    static String bit(boolean b){return b?"1":"0";}
    Ticket ticket;
    Object paired,locked;
    boolean profile;
    final Policy plan=new Policy();
    void release(){
        if(ticket!=null){ticket.close();ticket=null;}
        paired=null;
    }
    void emit(String tag,String ble,String nativeApp){
        String helper=ticket==null?"0":ticket.state==2?"2":"1";
        System.out.println("P "+selection+" "+(profile?"hfp":"ble"));
        System.out.println("R "+tag+" "+ble+" "+nativeApp+" "+helper);
        System.out.flush();
    }
    void unavailable(String tag){
        Voice.nativeSession(null);
        release();plan.reset();
        emit(tag,"x","x");
    }
    void run()throws Exception{
        input();
        for(int i=0;i<60&&feed<0&&!stop;i++)Thread.sleep(100);
        if(feed<0){emit("no_feed","x","x");return;}
        Thread voice=new Thread(new Voice(),"manual");
        voice.setDaemon(true);
        voice.start();
        try{
            while(valid()){
                int rev=revision;
                String current=mode;
                if(current.equals("pause")){
                    locked=null;selection="missing";unavailable("paused");waitFor(rev,25000);continue;
                }
                boolean auto="auto".equals(current);
                if(!auto){locked=null;release();plan.reset();}
                if(!Boolean.TRUE.equals(get(adapter,"isEnabled"))){unavailable("bt_off");return;}
                if(!enabled()){unavailable("settings");waitFor(rev,30000);continue;}
                Object d=match();
                if(d==null){unavailable("multiple".equals(selection)?"multiple":"no_target");waitFor(rev,45000);continue;}
                if((locked!=null&&!d.equals(locked))||(paired!=null&&!d.equals(paired))){unavailable("changed");waitFor(rev,30000);continue;}
                address(d);
                Signals s=scan();
                profile=s.hfp;
                if(!s.supported()){unavailable("format");waitFor(rev,45000);continue;}
                boolean physical=le(d);
                if(!s.valid()||s.owners>1){
                    unavailable("unknown");waitFor(rev,40000);continue;
                }
                if(s.owners>0&&(!physical||!uniqueOwner(s,d))){
                    unavailable("other_owner");waitFor(rev,25000);continue;
                }
                boolean owner=physical&&s.owned();
                if(auto)locked=d;
                Voice.nativeSession(auto&&owner&&profile?d:null);
                String b=bit(physical),m=bit(owner);
                if(!auto){
                    emit(owner?"online":physical?"partial":"lost",b,m);
                    waitFor(rev,40000);continue;
                }
                boolean active=ticket!=null&&ticket.state==2;
                boolean fault=ticket!=null&&ticket.state==0&&(ticket.code==133||ticket.code==257);
                long time=now();
                boolean idle=s.idle();
                Policy.Action action=plan.evaluate(time,true,idle,ticket!=null,fault,physical,owner,active);
                String tag=owner?"online":physical?"partial":"waiting";
                if(!idle)tag="busy";
                else if(action==Policy.Action.RELEASE){
                    if(safe()){release();tag=fault?"retry":"needs_app";}
                    else {tag="busy"; plan.retryAt=0;}
                }else if(action==Policy.Action.OPEN){
                    if(!safe())tag="busy";
                    else if(valid()&&rev==revision&&mode.equals("auto")&&enabled()&&d.equals(match())&&
                             (Integer)get(d,"getBondState")==12&&valid()&&rev==revision){
                        paired=d;ticket=new Ticket();ticket.start(d);
                        if(!owner)tag="waiting";
                    }
                }else if(plan.stalled(time))tag="needs_app";
                else if(ticket==null&&time<plan.retryAt&&!owner)tag="retry";
                else if(owner&&active)tag="guarded";
                if(rev!=revision)continue;
                emit(tag,b,m);
                // Callbacks wake this wait immediately. No wake lock or active BLE scanning.
                long delay=owner&&active?75000:physical&&!owner?17000:!physical?48000:20000;
                if(plan.awaitingOwner(time,Voice.requested,idle,active))delay=2000;
                waitFor(rev,delay);
            }
        }finally{stop=true;Voice.enable(false,"-");release();voice.interrupt();voice.join(2000);}
    }

    static void init()throws Exception{
        if((Integer)Class.forName("android.os.Process").getMethod("myUid").invoke(null)!=2000)throw new SecurityException();
        Class<?> build=Class.forName("android.os.Build"),version=Class.forName("android.os.Build$VERSION");
        if(!Platform.supports((String)build.getField("BRAND").get(null),
            (String)version.getField("INCREMENTAL").get(null),version.getField("SDK_INT").getInt(null)))
            throw new UnsupportedOperationException();
        Class<?> at=Class.forName("android.app.ActivityThread");
        context=Class.forName("android.content.Context");device=Class.forName("android.bluetooth.BluetoothDevice");
        Object sys=at.getMethod("getSystemContext").invoke(at.getMethod("systemMain").invoke(null));
        shell=context.getMethod("createPackageContext",String.class,int.class).invoke(sys,"com.android.shell",0);
        Class<?> init=Class.forName("android.bluetooth.BluetoothFrameworkInitializer");
        Class<?> svc=Class.forName("android.os.BluetoothServiceManager");
        if(init.getMethod("getBluetoothServiceManager").invoke(null)==null)
            init.getMethod("setBluetoothServiceManager",svc).invoke(null,svc.getConstructor().newInstance());
        manager=context.getMethod("getSystemService",String.class).invoke(shell,"bluetooth");
        adapter=get(manager,"getAdapter");
    }
    static void failure(Throwable t){
        while(t.getCause()!=null)t=t.getCause();
        System.err.println(t.getClass().getSimpleName());
        for(StackTraceElement st:t.getStackTrace())if(st.getClassName().startsWith("Link"))System.err.println("line "+st.getLineNumber());
        System.out.println(t instanceof SecurityException?"R denied":"R error");
    }
    public static void main(String[] args){
        try{
            Class<?> loop=Class.forName("android.os.Looper");
            if(loop.getMethod("getMainLooper").invoke(null)==null)loop.getMethod("prepareMainLooper").invoke(null);
            init();
            new Thread(()->{
                try{new Link().run();System.exit(0);}catch(Throwable t){failure(t);System.exit(4);}
            }).start();
            loop.getMethod("loop").invoke(null);
        }catch(Throwable t){failure(t);System.exit(2);}
    }
}
