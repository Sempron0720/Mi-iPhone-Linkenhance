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
import java.io.FileInputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.util.List;
import java.util.UUID;

public final class ManualHook implements IXposedHookLoadPackage {
    private static final String PACKAGE="com.android.bluetooth";
    private static final String EXPECTED="63c452dc15a76bf49c874ee390c012aa482883461a01cd2c7442854b6326fe0c";
    private static final String BASE="com.android.bluetooth.hfpclient.";
    private static final String OWNER="zak.relay.manual.session";
    private static final String MODEL="iPhone 17 Pro Max";
    private static boolean loaded;
    private static boolean verified(String path)throws Exception{
        if(path==null||!path.startsWith("/apex/com.android.bt/"))return false;
        MessageDigest h=MessageDigest.getInstance("SHA-256");
        try(FileInputStream f=new FileInputStream(path)){
            byte[] buf=new byte[32768];
            for(int n;(n=f.read(buf))!=-1;)h.update(buf,0,n);
        }
        StringBuilder hex=new StringBuilder();
        for(byte b:h.digest())hex.append(Integer.toHexString((b&255)+256).substring(1));
        return EXPECTED.equals(hex.toString());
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
    private static void note(String text){
        try{Log.i("Redmi-iPhone-Link","v033 "+text);}catch(Throwable ignored){}
    }
    private static boolean match(BluetoothDevice d){
        return d!=null&&d.getBondState()==BluetoothDevice.BOND_BONDED&&
            (MODEL.equalsIgnoreCase(d.getName())||MODEL.equalsIgnoreCase(d.getAlias()));
    }
    @Override public void handleLoadPackage(XC_LoadPackage.LoadPackageParam p){
        if(!PACKAGE.equals(p.packageName)||p.appInfo==null||p.appInfo.uid!=1002||
           !"songyuan".equals(Build.DEVICE)||Build.VERSION.SDK_INT!=37||
           !"OS4.0.9.0.XGNCNXM".equals(Build.VERSION.INCREMENTAL))return;
        synchronized(ManualHook.class){
            if(loaded)return;
            try{
                if(!verified(p.appInfo.sourceDir)){XposedBridge.log("Redmi-iPhone-Link: unsupported Bluetooth build");return;}
                Class<?> sm=p.classLoader.loadClass(BASE+"HeadsetClientStateMachine");
                Class<?> handler=p.classLoader.loadClass(BASE+"HeadsetClientStateMachine$Connected");
                Class<?> call=p.classLoader.loadClass(BASE+"HfpClientCall");
                Field self=field(handler,"this$0"), target=field(sm,"mDevice");
                Field accepted=field(sm,"mAcceptCall"), route=field(sm,"mAudioRouteAllowed");
                if(accepted.getType()!=boolean.class||route.getType()!=boolean.class||self.getType()!=sm)return;
                Method list=method(sm,"getCurrentCalls"), id=method(call,"getUUID");
                Method outgoing=method(call,"isOutgoing"), state=method(call,"getState");
                Method multi=method(call,"isMultiParty"), phone=method(call,"getDevice");
                Class<?> ev=p.classLoader.loadClass(BASE+"StackEvent");
                Field type=field(ev,"type"), value=field(ev,"valueInt"), remote=field(ev,"device");
                Field active=field(sm,"mCallActive"), three=field(sm,"mAcceptThreeWayCall"), audio=field(sm,"mAudioState");
                int stack=field(ev,"STACK_EVENT").getInt(null);
                int sound=field(ev,"EVENT_TYPE_AUDIO_STATE_CHANGED").getInt(null);
                int setup=field(ev,"EVENT_TYPE_CALLSETUP").getInt(null);
                int query=field(sm,"QUERY_CURRENT_CALLS").getInt(null);
                if(stack!=100||sound!=2||setup!=10||query!=50)return;
                Field queue=null;
                try{
                    if(field(ev,"EVENT_TYPE_CALL").getInt(null)==9)queue=field(sm,"mQueuedActions");
                }catch(ReflectiveOperationException unavailable){note("early_unavailable");}
                final Field pending=queue;
                Method updates=method(sm,"getCurrentHFCalls");
                Method has=inherited(sm,"hasMessages"),send=inherited(sm,"sendMessage");
                Method dispatch=method(handler,"processMessage",Message.class);
                XposedBridge.hookMethod(dispatch,new XC_MethodHook(){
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
                            if(!Permit.matches(token,boot,SystemClock.elapsedRealtime(),(UUID)id.invoke(c))){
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
                            if(a.hasThrowable()||!Boolean.TRUE.equals(a.getResult()))return;
                            Object e=event(a,setup);
                            boolean answer=e==null;
                            if(answer){
                                if(pending==null||(e=event(a,9))==null||value.getInt(e)!=1)return;
                            }else if(value.getInt(e)!=2)return;
                            Object machine=self.get(a.thisObject);
                            BluetoothDevice d=(BluetoothDevice)target.get(machine);
                            if(!match(d)||!d.equals(remote.get(e)))return;
                            Application app=AndroidAppHelper.currentApplication();
                            if(app==null)return;
                            String session=Settings.Global.getString(app.getContentResolver(),Permit.SETUP_KEY);
                            long now=SystemClock.elapsedRealtime();
                            int boot=Settings.Global.getInt(app.getContentResolver(),"boot_count",-1);
                            if(!Permit.watching(session,boot,now))return;
                            if(answer){
                                // CALL=1 arrived before the scheduled list refresh. Use the same system
                                // queue once. Its normal handler removes the older delayed query.
                                if(!active.getBoolean(machine)||accepted.getBoolean(machine)||
                                   three.getBoolean(machine)||!route.getBoolean(machine)||audio.getInt(machine)!=0)return;
                                List<?> prior=(List<?>)list.invoke(machine);
                                if(prior==null||prior.size()!=1)return;
                                Object c=prior.get(0);
                                int old=(Integer)state.invoke(c);
                                if((old!=2&&old!=3)||!(Boolean)outgoing.invoke(c)||(Boolean)multi.invoke(c)||
                                   !d.equals(phone.invoke(c)))return;
                                UUID uuid=(UUID)id.invoke(c);
                                if(uuid==null)return;
                                Object inFlight=pending.get(machine);
                                if(!(inFlight instanceof java.util.Collection)||
                                   !((java.util.Collection<?>)inFlight).isEmpty()||
                                   !((List<?>)updates.invoke(machine)).isEmpty()){
                                    note("early_busy");return;
                                }
                                synchronized(accelerated){
                                    if(uuid.equals(accelerated.get(machine)))return;
                                    accelerated.put(machine,uuid);
                                }
                                send.invoke(machine,query);
                                note("early_query_once");
                                return;
                            }
                            if(!active.getBoolean(machine)){note("setup_native");return;}
                            if(accepted.getBoolean(machine)||three.getBoolean(machine)||audio.getInt(machine)!=0||
                               !route.getBoolean(machine)||!((List<?>)list.invoke(machine)).isEmpty()||
                               !((List<?>)updates.invoke(machine)).isEmpty()||!Boolean.FALSE.equals(has.invoke(machine,query))){
                                note("setup_busy");return;
                            }
                            synchronized(lastQuery){
                                Long then=lastQuery.get(machine);
                                if(then!=null&&now-then<4000)return;
                                lastQuery.put(machine,now);
                            }
                            // One normal state-machine query. No change to mCallActive or the audio route.
                            send.invoke(machine,query);
                            note("setup_query_once");
                        }catch(Throwable t){note("setup_skip_"+t.getClass().getSimpleName());}
                    }
                });
                loaded=true;
                note("ready");
                XposedBridge.log("Redmi-iPhone-Link: v033 Bluetooth manual route adapter ready");
            }catch(Throwable t){
                note("inactive_"+t.getClass().getSimpleName());
                XposedBridge.log("Redmi-iPhone-Link: v033 Bluetooth adapter inactive "+t.getClass().getSimpleName());
            }
        }
    }
}
