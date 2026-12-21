package zak.relay;

import android.app.AndroidAppHelper;
import android.app.Application;
import android.bluetooth.BluetoothDevice;
import android.os.Build;
import android.os.Message;
import android.util.Log;
import android.os.SystemClock;
import android.provider.Settings;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.UUID;

public final class ManualHook implements IXposedHookLoadPackage {
    private static final String PACKAGE="com.android.bluetooth";
    private static final String BASE="com.android.bluetooth.hfpclient.";
    private static final String OWNER="zak.relay.manual.session";
    private static boolean loaded;
    private static boolean stockPath(String path){
        if(path==null||!path.endsWith(".apk")||path.contains("/../"))return false;
        return path.startsWith("/apex/")||path.startsWith("/system/")||
            path.startsWith("/system_ext/")||path.startsWith("/product/")||path.startsWith("/vendor/");
    }
    private static Field field(Class<?> cls,String name)throws Exception{
        Field f=cls.getDeclaredField(name);f.setAccessible(true);return f;
    }
    private static Method method(Class<?> cls,String name,Class<?>...args)throws Exception{
        Method m=cls.getDeclaredMethod(name,args);m.setAccessible(true);return m;
    }

    private static Method inherited(Class<?> cls,String name)throws Exception{
        while(cls!=null){
            try{return method(cls,name,int.class);}
            catch(NoSuchMethodException e){cls=cls.getSuperclass();}
        }
        throw new NoSuchMethodException(name);
    }
    private static void require(boolean check)throws ReflectiveOperationException{
        if(!check)throw new ReflectiveOperationException();
    }
    private static void instance(Field f,Class<?> type)throws Exception{
        require(!Modifier.isStatic(f.getModifiers())&&f.getType()==type);
    }
    private static void returns(Method m,Class<?> type)throws Exception{
        require(!Modifier.isStatic(m.getModifiers())&&!Modifier.isAbstract(m.getModifiers())&&
            type.isAssignableFrom(m.getReturnType()));
    }
    private static int constant(Class<?> cls,String key)throws Exception{
        Field f=field(cls,key);
        require(Modifier.isStatic(f.getModifiers())&&f.getType()==int.class);
        return f.getInt(null);
    }
    // A versioned process-local marker, read only under the current Bluetooth UID/PID.
    // No polling, sockets, privileged settings or persisted "ready" from a prior boot.
    private static void report(String state){
        try{
            Thread marker=new Thread(()->{
                Object lock=new Object();
                synchronized(lock){for(;;)try{lock.wait();}catch(InterruptedException done){return;}}
            },"MiL052_"+state);
            marker.setDaemon(true);
            marker.start();
        }catch(Throwable ignored){note("report_unavailable");}
    }
    private static final class Speed {
        final Field active,audio,pending;
        final int setup,query;
        final Method updates,has,send;
        Speed(Class<?> sm,Class<?> ev)throws Exception{
            active=field(sm,"mCallActive");audio=field(sm,"mAudioState");
            instance(active,boolean.class);instance(audio,int.class);
            query=constant(sm,"QUERY_CURRENT_CALLS");
            require(query==50);
            updates=method(sm,"getCurrentHFCalls");send=inherited(sm,"sendMessage");
            returns(updates,List.class);returns(send,void.class);
            // Resolve each optional trigger independently. Never guess a method or event.
            Method check=null;
            try{
                require(constant(ev,"EVENT_TYPE_CALLSETUP")==10);
                Method m=inherited(sm,"hasMessages");returns(m,boolean.class);
                check=m;
            }catch(Exception | LinkageError unavailable){note("setup_unavailable");}
            has=check;setup=10;
            Field queue=null;
            try{
                require(constant(ev,"EVENT_TYPE_CALL")==9);
                Field q=field(sm,"mQueuedActions");
                require(!Modifier.isStatic(q.getModifiers())&&java.util.Collection.class.isAssignableFrom(q.getType()));
                queue=q;
            }catch(Exception | LinkageError unavailable){note("early_unavailable");}
            pending=queue;
        }
        String mode(){
            if(has==null)return pending==null?"standard":"early";
            return pending==null?"setup":"matched";
        }
    }
    private static Speed speed(Class<?> sm,Class<?> ev){
        try{return new Speed(sm,ev);}
        catch(Exception | LinkageError ignored){note("standard_refresh");return null;}
    }
    private static void note(String text){
        try{Log.i("Mi-iPhone-Linkenhance","v052 "+text);}catch(Throwable ignored){}
    }
    private static boolean match(BluetoothDevice d){
        return d!=null&&d.getBondState()==BluetoothDevice.BOND_BONDED;
    }
    @Override public void handleLoadPackage(XC_LoadPackage.LoadPackageParam p){
        if(!PACKAGE.equals(p.packageName)||p.appInfo==null||p.appInfo.uid!=1002||
           !Platform.relay(Build.BRAND,Build.VERSION.INCREMENTAL,Build.VERSION.SDK_INT))return;
        synchronized(ManualHook.class){
            if(loaded||!PACKAGE.equals(p.processName))return;
            loaded=true;
            String stage="path";
            try{
                require((p.appInfo.flags&android.content.pm.ApplicationInfo.FLAG_SYSTEM)!=0&&stockPath(p.appInfo.sourceDir));
                stage="classes";
                Class<?> sm=p.classLoader.loadClass(BASE+"HeadsetClientStateMachine");
                Class<?> handler=p.classLoader.loadClass(BASE+"HeadsetClientStateMachine$Connected");
                Class<?> call=p.classLoader.loadClass(BASE+"HfpClientCall");
                stage="fields";
                Field self=field(handler,"this$0"), target=field(sm,"mDevice");
                Field accepted=field(sm,"mAcceptCall"), route=field(sm,"mAudioRouteAllowed");
                instance(self,sm);instance(target,BluetoothDevice.class);
                instance(accepted,boolean.class);instance(route,boolean.class);
                require(!Modifier.isFinal(accepted.getModifiers()));
                Field three=field(sm,"mAcceptThreeWayCall");instance(three,boolean.class);
                stage="methods";
                Method list=method(sm,"getCurrentCalls"), id=method(call,"getUUID");
                Method outgoing=method(call,"isOutgoing"), state=method(call,"getState");
                Method multi=method(call,"isMultiParty"), phone=method(call,"getDevice");
                returns(list,List.class);returns(id,UUID.class);returns(outgoing,boolean.class);
                returns(state,int.class);returns(multi,boolean.class);returns(phone,BluetoothDevice.class);
                Method dispatch=method(handler,"processMessage",Message.class);
                returns(dispatch,boolean.class);
                require(!Modifier.isNative(dispatch.getModifiers()));
                stage="classes";
                Class<?> ev=p.classLoader.loadClass(BASE+"StackEvent");
                stage="fields";
                Field type=field(ev,"type"), value=field(ev,"valueInt"), remote=field(ev,"device");
                instance(type,int.class);instance(value,int.class);instance(remote,BluetoothDevice.class);
                stage="events";
                int stack=constant(ev,"STACK_EVENT"),sound=constant(ev,"EVENT_TYPE_AUDIO_STATE_CHANGED");
                require(stack==100&&sound==2);
                final Speed speed=speed(sm,ev);
                stage="hook";
                require(XposedBridge.hookMethod(dispatch,new XC_MethodHook(){
                    private final java.util.WeakHashMap<Object,Long> lastQuery=new java.util.WeakHashMap<>();
                    private final java.util.WeakHashMap<Object,UUID> accelerated=new java.util.WeakHashMap<>();
                    private Object event(MethodHookParam a,int kind)throws Exception{
                        Message m=(Message)a.args[0];
                        return m!=null&&m.what==stack&&ev.isInstance(m.obj)&&type.getInt(m.obj)==kind?m.obj:null;
                    }
                    @Override protected void beforeHookedMethod(MethodHookParam a){
                        try{
                            Object e=event(a,sound);
                            if(e==null)return;
                            int code=value.getInt(e);
                            if(code!=2&&code!=3&&code!=4)return;
                            Object machine=self.get(a.thisObject);
                            if(accepted.getBoolean(machine)||three.getBoolean(machine)||!route.getBoolean(machine))return;
                            List<?> calls=(List<?>)list.invoke(machine);
                            if(calls==null||calls.size()!=1)return;
                            Object c=calls.get(0);
                            if(!Permit.eligible(1,(Boolean)outgoing.invoke(c),(Integer)state.invoke(c),
                                    (Boolean)multi.invoke(c),true))return;
                            BluetoothDevice d=(BluetoothDevice)target.get(machine);
                            if(!match(d)||!d.equals(phone.invoke(c))||!d.equals(remote.get(e)))return;
                            Application app=AndroidAppHelper.currentApplication();
                            if(app==null){note("context_unavailable");return;}
                            String token=Settings.Global.getString(app.getContentResolver(),Permit.KEY);
                            if(token==null){note("route_too_early_or_disabled");return;}
                            int boot=Settings.Global.getInt(app.getContentResolver(),"boot_count",-1);
                            if(!Permit.matches(token,boot,SystemClock.elapsedRealtime(),(UUID)id.invoke(c),d.getAddress())){
                                note("route_ticket_mismatch");return;
                            }
                            // Restrict the temporary flag to this audio event. Never issue a call command.
                            a.setObjectExtra(OWNER,machine);
                            accepted.setBoolean(machine,true);
                            note("route_permitted");
                        }catch(Throwable t){note("route_skip_"+t.getClass().getSimpleName());}
                    }
                    @Override protected void afterHookedMethod(MethodHookParam a){
                        try{
                            Object machine=a.getObjectExtra(OWNER);
                            if(machine!=null){accepted.setBoolean(machine,false);note("route_restored");return;}
                        }catch(Throwable t){note("restore_failed");return;}
                        try{
                            if(speed==null||a.hasThrowable()||!Boolean.TRUE.equals(a.getResult()))return;
                            Object e=event(a,speed.setup);
                            boolean answer=e==null;
                            if(answer){
                                if(speed.pending==null||(e=event(a,9))==null||value.getInt(e)!=1)return;
                            }else if(speed.has==null||value.getInt(e)!=2)return;
                            Object machine=self.get(a.thisObject);
                            BluetoothDevice d=(BluetoothDevice)target.get(machine);
                            if(!match(d)||!d.equals(remote.get(e)))return;
                            Application app=AndroidAppHelper.currentApplication();
                            if(app==null)return;
                            String session=Settings.Global.getString(app.getContentResolver(),Permit.SETUP_KEY);
                            long now=SystemClock.elapsedRealtime();
                            int boot=Settings.Global.getInt(app.getContentResolver(),"boot_count",-1);
                            if(!Permit.watching(session,boot,now,d.getAddress()))return;
                            if(answer){
                                // CALL=1 arrived before the scheduled list refresh. Use the same system
                                // queue once. Its normal handler removes the older delayed query.
                                if(!speed.active.getBoolean(machine)||accepted.getBoolean(machine)||
                                   three.getBoolean(machine)||!route.getBoolean(machine)||speed.audio.getInt(machine)!=0)return;
                                List<?> prior=(List<?>)list.invoke(machine);
                                if(prior==null||prior.size()!=1)return;
                                Object c=prior.get(0);
                                int old=(Integer)state.invoke(c);
                                if((old!=2&&old!=3)||!(Boolean)outgoing.invoke(c)||(Boolean)multi.invoke(c)||
                                   !d.equals(phone.invoke(c)))return;
                                UUID uuid=(UUID)id.invoke(c);
                                if(uuid==null)return;
                                Object inFlight=speed.pending.get(machine);
                                if(!(inFlight instanceof java.util.Collection)||
                                   !((java.util.Collection<?>)inFlight).isEmpty()||
                                   !((List<?>)speed.updates.invoke(machine)).isEmpty()){
                                    note("early_busy");return;
                                }
                                synchronized(accelerated){
                                    if(uuid.equals(accelerated.get(machine)))return;
                                    accelerated.put(machine,uuid);
                                }
                                speed.send.invoke(machine,speed.query);
                                note("early_query_once");
                                return;
                            }
                            if(!speed.active.getBoolean(machine)){note("setup_native");return;}
                            if(accepted.getBoolean(machine)||three.getBoolean(machine)||speed.audio.getInt(machine)!=0||
                               !route.getBoolean(machine)||!((List<?>)list.invoke(machine)).isEmpty()||
                               !((List<?>)speed.updates.invoke(machine)).isEmpty()||!Boolean.FALSE.equals(speed.has.invoke(machine,speed.query))){
                                note("setup_busy");return;
                            }
                            synchronized(lastQuery){
                                Long then=lastQuery.get(machine);
                                if(then!=null&&now-then<4000)return;
                                lastQuery.put(machine,now);
                            }
                            // One normal state-machine query. No change to mCallActive or the audio route.
                            speed.send.invoke(machine,speed.query);
                            note("setup_query_once");
                        }catch(Throwable t){note("setup_skip_"+t.getClass().getSimpleName());}
                    }
                })!=null);
                report(speed==null?"standard":speed.mode());
                note("ready");
                XposedBridge.log("Mi-iPhone-Linkenhance: v052 Bluetooth manual route adapter ready");
            }catch(Throwable t){
                report(stage);
                note("inactive_"+stage);
                XposedBridge.log("Mi-iPhone-Linkenhance: v052 Bluetooth adapter inactive "+t.getClass().getSimpleName());
            }
        }
    }
}
