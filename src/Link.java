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
    // Keep now() for the mode-feed watchdog and the existing voice worker.
    static long elapsed()throws Exception{
        return (Long)Class.forName("android.os.SystemClock").getMethod("elapsedRealtime").invoke(null);
    }
    static Object power;
    static boolean resumeCheck(Policy.Pulse pulse){
        try{
            long t=elapsed();
            if(!pulse.due(t))return false;
            Boolean interactive=null;
            if(power!=null)try{interactive=(Boolean)get(power,"isInteractive");}catch(Exception ignored){}
            return pulse.observe(t,now(),interactive);
        }catch(Exception ignored){return false;}
    }
    static Object get(Object o,String name)throws Exception{return o.getClass().getMethod(name).invoke(o);}
    static String address(Object d)throws Exception{
        String a=(String)get(d,"getAddress");
        if(!Phones.address(a))throw new IllegalStateException("Device identity unavailable");
        return a;
    }
    static Object match()throws Exception{
        return match(null);
    }
    static Object match(Signals known)throws Exception{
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
        Object canonical=candidates.pairedIdentity();
        if(canonical!=null&&(candidates.cached()||uniqueTransport(known==null?scan():known,canonical))){
            selection="auto";return canonical;
        }
        Object uncached=candidates.needsOwner();
        if(uncached!=null&&uniqueOwner(known==null?scan():known,uncached)){
            selection="auto";return uncached;
        }
        return candidates.pick();
    }
    static boolean uniqueOwner(Signals s,Object d)throws Exception{
        if(!s.owned()||!Phones.matches(s.ownerAddress,address(d)))return false;
        List<?> live=(List<?>)manager.getClass().getMethod("getConnectedDevices",int.class).invoke(manager,7);
        if(!live.contains(d))return false;
        for(Object other:live)if(!d.equals(other)&&Phones.matches(s.ownerAddress,address(other)))return false;
        return true;
    }
    // A dual-mode iPhone may have a private LE address and a second, public HFP
    // record. Trust only a bonded pair whose OS identity resolves to that HFP address.
    static boolean samePhone(Object low,Object phone){
        if(low==null||phone==null)return false;
        if(low.equals(phone))return true;
        try{
            String id=address(phone);
            return !id.equalsIgnoreCase("FF:FF:FF:FF:FF:FF")&&
                Integer.valueOf(12).equals(get(low,"getBondState"))&&
                Integer.valueOf(12).equals(get(phone,"getBondState"))&&
                id.equalsIgnoreCase((String)get(low,"getIdentityAddress"))&&
                id.equalsIgnoreCase((String)get(phone,"getIdentityAddress"));
        }catch(Exception unsupported){return false;}
    }
    static Object transport(Signals s,Object phone,Object previous)throws Exception{
        if(phone==null)return null;
        if(s.owners==0)return samePhone(previous,phone)?previous:phone;
        if(!s.owned())return null;
        Object owner=null;
        for(Object d:(Set<?>)get(adapter,"getBondedDevices")){
            if(!Phones.matches(s.ownerAddress,address(d)))continue;
            if(owner!=null)return null;
            owner=d;
        }
        return samePhone(owner,phone)&&uniqueOwner(s,owner)?owner:null;
    }
    static boolean uniqueTransport(Signals s,Object phone)throws Exception{
        return s.owned()&&transport(s,phone,null)!=null;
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
    static boolean reconnectReady(Object d,Voice voice,Object phone)throws Exception{
        Signals s=scan();
        return s.idle()&&uniqueOwner(s,d)&&(s.hfp||voice.inspectProfile(phone));
    }
    static boolean controlCandidate(Object d)throws Exception{
        if(!Integer.valueOf(12).equals(get(d,"getBondState")))return false;
        String ids=Arrays.toString((Object[])get(d,"getUuids")).toLowerCase(Locale.ROOT);
        if(ids.contains("0000111f-0000-1000-8000-00805f9b34fb"))return true;
        Object cls=get(d,"getBluetoothClass");
        return cls!=null&&Phones.phoneWithoutServices((Integer)get(d,"getType"),(Integer)get(cls,"getMajorDeviceClass"),
                Objects.toString(get(d,"getName"),""),Objects.toString(get(d,"getAlias"),""));
    }
    static final class Ticket extends BluetoothGattCallback implements AutoCloseable {
        volatile int state=-1,code=-1;
        Object handle;
        private String loss;
        public synchronized void onConnectionStateChange(BluetoothGatt g,int result,int value){
            if(state==2&&value==0){
                loss=result==8?"le_timeout":result==19?"le_remote":result==22?"le_local":"le_lost";
            }
            code=result;state=value;wake();
        }
        synchronized String takeLoss(){String event=loss;loss=null;return event;}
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
    static volatile int revision,refreshCount;
    static volatile boolean inspectAllowed;
    static void wake(){synchronized(monitor){revision++;monitor.notifyAll();}}
    static void waitFor(int rev,long ms)throws InterruptedException{
        synchronized(monitor){if(!stop&&revision==rev)monitor.wait(ms);}
    }
    static void input(){
        Thread read=new Thread(()->{
            try(BufferedReader in=new BufferedReader(new InputStreamReader(System.in))){
                Policy.Pulse pulse=new Policy.Pulse();
                String line;
                while((line=in.readLine())!=null){
                    String[] parts=line.split(" ");
                    line=parts[0];
                    if(!line.equals("auto")&&!line.equals("watch")&&!line.equals("pause"))break;
                    boolean manual=line.equals("auto")&&parts.length>=2&&"on".equals(parts[1]);
                    String order=parts.length>=3&&parts[2].matches("r?[a-f0-9]{16}")?parts[2]:"-";
                    boolean change=manual!=Voice.requested;
                    Voice.enable(manual,order);
                    boolean inspect=parts.length==5&&parts[4].equals("probe");
                    if(inspect!=inspectAllowed){inspectAllowed=inspect;change=true;}
                    if(parts.length>=4&&parts[3].equals("refresh")){refreshCount++;change=true;}
                    feed=now();
                    if(line.equals("auto")&&resumeCheck(pulse))change=true;
                    if(change)wake();
                    if(!mode.equals(line)){mode=line;wake();}
                }
            }catch(IOException ignored){}finally{stop=true;wake();}
        });
        read.setDaemon(true);read.start();
    }
    static boolean valid(){return !stop&&feed>=0&&now()-feed<35000;}
    static String bit(boolean b){return b?"1":"0";}
    Ticket ticket;
    Object locked;
    String profile="ble",cachedProfile;
    Object inspected;
    int lastRefresh;
    long retryProfile;
    String profileFor(Signals s,Object phone,boolean canInspect)throws InterruptedException{
        if(s.hfp){inspected=null;return "hfp";}
        if(!canInspect||!inspectAllowed){inspected=null;return "ble";}
        if(!phone.equals(inspected)||refreshCount!=lastRefresh||
           (!"direct".equals(cachedProfile)&&now()>=retryProfile)){
            // A successful check applies only to this peer and worker lifetime.
            lastRefresh=refreshCount;
            cachedProfile=Voice.inspect(phone);
            inspected=phone;
            retryProfile=now()+120000;
        }
        return cachedProfile;
    }
    final Policy plan=new Policy();
    void release(){
        if(ticket!=null){ticket.close();ticket=null;}
    }
    void emit(String tag,String ble,String nativeApp){
        String helper=ticket==null?"0":ticket.state==2?"2":"1";
        System.out.println("P "+selection+" "+profile);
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
                if(ticket!=null){
                    String loss=ticket.takeLoss();
                    if(loss!=null){
                        plan.clearWindow();
                        System.out.println("E "+loss);System.out.flush();
                    }
                }
                String current=mode;
                if(current.equals("pause")){
                    locked=null;selection="missing";unavailable("paused");waitFor(rev,25000);continue;
                }
                boolean auto="auto".equals(current);
                if(!auto){locked=null;release();plan.reset();}
                if(!Boolean.TRUE.equals(get(adapter,"isEnabled"))){unavailable("bt_off");return;}
                if(!enabled()){unavailable("settings");waitFor(rev,30000);continue;}
                Signals s=scan();
                Object phone=match(s);
                if(phone==null){unavailable("multiple".equals(selection)?"multiple":"no_target");waitFor(rev,45000);continue;}
                profile=s.hfp?"hfp":"ble";
                if(!s.supported()){unavailable("format");waitFor(rev,45000);continue;}
                if(!s.valid()||s.owners>1){
                    unavailable("unknown");waitFor(rev,40000);continue;
                }
                Object d=transport(s,phone,locked);
                if(d==null){unavailable("other_owner");waitFor(rev,25000);continue;}
                if(locked!=null&&!d.equals(locked)){
                    if(!samePhone(locked,phone)){unavailable("changed");waitFor(rev,30000);continue;}
                    release();plan.reset();
                }
                address(d);
                boolean physical=le(d);
                if(s.owners>0&&!physical){unavailable("other_owner");waitFor(rev,25000);continue;}
                boolean owner=physical&&s.owned();
                if(auto)locked=d;
                profile=profileFor(s,phone,auto&&owner);
                if(!valid()||rev!=revision)continue;
                if(auto&&owner&&("hfp".equals(profile)||"direct".equals(profile)))Voice.nativeSession(phone,d);
                else Voice.nativeSession(null);
                String b=bit(physical),m=bit(owner);
                if(!auto){
                    emit(owner?"online":physical?"partial":"lost",b,m);
                    waitFor(rev,40000);continue;
                }
                boolean active=ticket!=null&&ticket.state==2;
                boolean fault=ticket!=null&&ticket.state==0&&(ticket.code==133||ticket.code==257);
                long time=elapsed();
                boolean idle=s.idle();
                Policy.Action action=plan.evaluate(time,true,idle,ticket!=null,fault,physical,owner,active);
                String tag=owner?"online":physical?"partial":"waiting";
                if(!idle)tag="busy";
                else if(action==Policy.Action.RELEASE){
                    if(!safe()){tag="busy";plan.overdue=-1;}
                    else{
                        // The phone or MiLink may have rejoined during the idle checks.
                        Signals fresh=scan();
                        if(!valid()||rev!=revision||!mode.equals("auto"))continue;
                        if(!fresh.idle()||!fresh.supported()||(!fault&&fresh.owners!=0)){
                            plan.overdue=-1;waitFor(rev,2000);continue;
                        }
                        if(!fault&&(!le(d)||ticket.state!=2)){plan.clearWindow();continue;}
                        if(!valid()||rev!=revision||!"auto".equals(mode))continue;
                        release();plan.released(elapsed());
                        tag=fault?"gatt_error":"renew";
                        active=false;
                    }
                }else if(action==Policy.Action.OPEN){
                    if(!safe())tag="busy";
                    else if(valid()&&rev==revision&&mode.equals("auto")&&enabled()&&phone.equals(match())&&samePhone(d,phone)&&
                             (Integer)get(d,"getBondState")==12&&valid()&&rev==revision){
                        ticket=new Ticket();ticket.start(d);
                        if(!physical)tag="waiting";
                    }
                }else if(plan.stalled(time))tag=s.client?"needs_app":"native_wait";
                else if(ticket==null&&time<plan.retryAt&&!owner&&!physical)tag="retry";
                else if(owner&&active)tag="guarded";
                if(rev!=revision)continue;
                emit(tag,b,m);
                // Callbacks wake this wait immediately. No wake lock or active BLE scanning.
                long delay=plan.delay(elapsed(),physical,owner,active,plan.awaitingOwner(time,Voice.requested,idle,active));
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
        try{power=context.getMethod("getSystemService",String.class).invoke(shell,"power");}catch(Exception ignored){}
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
