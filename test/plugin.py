"""Host-only test: simulate Bluetooth and LSPosed dispatch. No call or device required."""
from pathlib import Path
import tempfile,os,subprocess
base=Path(__file__).resolve().parents[1]
tools=Path(os.environ.get('RELAY_TOOLS',str(base.parent/'work/dev'))).resolve()
java=os.environ.get('RELAY_JAVA',str(tools/'jre/Contents/Home/bin/java'))
src={
'android.content.pm.ApplicationInfo':'''public class ApplicationInfo{public static final int FLAG_SYSTEM=1;}''',
'android.os.Message':'''public class Message{public int what=100;public Object obj;}''',
'android.util.Log':'''public class Log{public static int i(String tag,String code){return 0;}}''',
'com.android.bluetooth.hfpclient.StackEvent':'''public class StackEvent{public static final int STACK_EVENT=100,EVENT_TYPE_CALL=9,EVENT_TYPE_AUDIO_STATE_CHANGED=2,EVENT_TYPE_CALLSETUP=10;public int type,valueInt;public android.bluetooth.BluetoothDevice device;}''',
'com.android.bluetooth.hfpclient.BaseMachine':'''public class BaseMachine{public boolean queued; public int requests; protected final boolean hasMessages(int x){return queued;} public void sendMessage(int x){if(x!=50)throw new AssertionError();requests++;}}''',
'android.os.Build':'''public class Build{public static String BRAND="Redmi";public static class VERSION{public static int SDK_INT=37;public static String INCREMENTAL="OS4.0.9.0.XGNCNXM";}}''',
'android.os.SystemClock':'''public class SystemClock{public static long elapsedRealtime(){return 55;}}''',
'android.provider.Settings':'''public class Settings{public static class Global{public static String ticket,watch;public static String getString(Object ctx,String name){return name.equals(zak.relay.Permit.KEY)?ticket:watch;} public static int getInt(Object ctx,String name,int fallback){return 26;}}}''',
'android.app.AndroidAppHelper':'''public class AndroidAppHelper{public static Application currentApplication(){return new Application();}}''',
'android.app.Application':'''public class Application{public Object getContentResolver(){return this;}}''',
'android.bluetooth.BluetoothDevice':'''public class BluetoothDevice{public static final int BOND_BONDED=12;public String name="iPhone 17 Pro Max";public int bond=12;public String getAddress(){return name.startsWith("iPhone")?"AA:BB:CC:01:02:03":"AA:BB:CC:01:02:04";}public int getBondState(){return bond;}public String getName(){return name;}public String getAlias(){return name;}}''',
'de.robv.android.xposed.callbacks.XC_LoadPackage':'''public class XC_LoadPackage{public static class LoadPackageParam{public String processName="com.android.bluetooth";public String packageName="com.android.bluetooth";public ClassLoader classLoader=getClass().getClassLoader();public Info appInfo=new Info();}public static class Info{public int uid=1002,flags=1;public String sourceDir="";}}''',
'de.robv.android.xposed.IXposedHookLoadPackage':'''public interface IXposedHookLoadPackage{void handleLoadPackage(de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam p);}''',
'de.robv.android.xposed.XposedBridge':'''public class XposedBridge{public static XC_MethodHook listener;public static Object hookMethod(java.lang.reflect.Method m,XC_MethodHook v){if(Boolean.getBoolean("nohook"))return null;listener=v;return v;}public static void log(String x){}}''',
'de.robv.android.xposed.XC_MethodHook':'''public abstract class XC_MethodHook{public static class MethodHookParam{public Object[] args;public Object thisObject,x;public boolean thrown,handled=true;public boolean hasThrowable(){return thrown;}public Object getResult(){return handled;}public void setObjectExtra(String key,Object v){x=v;}public Object getObjectExtra(String key){return x;}}protected abstract void beforeHookedMethod(MethodHookParam p);protected abstract void afterHookedMethod(MethodHookParam p);}''',
'com.android.bluetooth.hfpclient.HfpClientCall':'''public class HfpClientCall{public java.util.UUID id=java.util.UUID.randomUUID();public android.bluetooth.BluetoothDevice phone=new android.bluetooth.BluetoothDevice();public int state;public boolean out=true,multi=false;public android.bluetooth.BluetoothDevice getDevice(){return phone;}public java.util.UUID getUUID(){return id;}public int getState(){return state;}public boolean isOutgoing(){return out;} public boolean isMultiParty(){return multi;}}''',
'com.android.bluetooth.hfpclient.HeadsetClientStateMachine':'''public class HeadsetClientStateMachine extends BaseMachine{
public static final int QUERY_CURRENT_CALLS=50;
public java.util.ArrayDeque<Object> mQueuedActions=new java.util.ArrayDeque<>();
public boolean mCallActive=true,mAcceptThreeWayCall;public int mAudioState;public java.util.List<HfpClientCall> updates=new java.util.ArrayList<>();
public java.util.List<HfpClientCall> getCurrentHFCalls(){return updates;}public HfpClientCall c=new HfpClientCall();public android.bluetooth.BluetoothDevice mDevice=c.phone;public boolean mAcceptCall,mAudioRouteAllowed=true;public java.util.List<HfpClientCall> calls=new java.util.ArrayList<>();public java.util.List<HfpClientCall> getCurrentCalls(){return calls;} public class Connected{public boolean processMessage(android.os.Message m){return true;}}}''',
'de.robv.android.xposed.Suite':'''import zak.relay.*;import android.provider.Settings.Global;import com.android.bluetooth.hfpclient.*;
public class Suite {
 static int n;static final String A="AA:BB:CC:01:02:03";
 static void ok(boolean x){if(!x)throw new AssertionError("failed at "+n);n++;}
 public static void main(String[] args)throws Exception{
   de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam p=new de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam();
   ManualHook hook=new ManualHook();
   p.appInfo.uid=1000;hook.handleLoadPackage(p);ok(XposedBridge.listener==null);
   p.appInfo.uid=1002;p.packageName="android";hook.handleLoadPackage(p);ok(XposedBridge.listener==null);
   p.packageName="com.android.bluetooth";
   android.os.Build.BRAND="Other";hook.handleLoadPackage(p);ok(XposedBridge.listener==null);
   android.os.Build.BRAND="Xiaomi";android.os.Build.VERSION.INCREMENTAL="OS3.0.0";
   hook.handleLoadPackage(p);ok(XposedBridge.listener==null);
   android.os.Build.VERSION.INCREMENTAL="OS4.0.7.0.OTHER";
   p.processName="com.android.bluetooth:other";hook.handleLoadPackage(p);ok(XposedBridge.listener==null);
   p.processName="com.android.bluetooth";
   String grade=args[0];
   p.appInfo.sourceDir=grade.equals("path")?"/data/app/other.apk":"/apex/com.android.bt/app/NewBT/Bluetooth.apk";
   hook.handleLoadPackage(p);
   boolean setup=grade.equals("matched")||grade.equals("setup");
   boolean early=grade.equals("matched")||grade.equals("early");
   boolean live=setup||early||grade.equals("standard");
   ok((XposedBridge.listener!=null)==live);
   boolean reported=false;
   for(Thread t:Thread.getAllStackTraces().keySet())if(t.getName().equals("MiL052_"+grade)&&t.isDaemon())reported=true;
   ok(reported);
   if(!live){System.out.println("Rejected "+grade);return;}
   for(int i=0;i<20;i++){
     HeadsetClientStateMachine sm=new HeadsetClientStateMachine();HfpClientCall c=sm.c;sm.calls.add(c);
     if(i==2)c.phone.name="iPhone 13";
     int event=3;Global.ticket=Permit.issue(26,50,c.id,A);
     switch(i){
        case 0:break;case 1:event=2;break;case 2:event=4;break;
        case 3:event=1;break;case 4:Global.ticket=null;break;case 5:c.multi=true;break;
        case 6:c.out=false;break;case 7:c.state=4;break;case 8:sm.calls.add(new HfpClientCall());break;
        case 9:sm.mAudioRouteAllowed=false;break;case 10:c.phone.name="other";break;
        case 11:c.phone.bond=10;break;case 12:c.id=java.util.UUID.randomUUID();break;
        case 13:sm.mAcceptCall=true;break;case 14:sm.calls.clear();break;case 15:c.state=2;break;case 16:sm.mAcceptThreeWayCall=true;break;
     }
     XC_MethodHook.MethodHookParam a=new XC_MethodHook.MethodHookParam();
     a.thisObject=sm.new Connected();android.os.Message m=new android.os.Message();StackEvent e=new StackEvent();
     e.type=2;e.valueInt=event;e.device=sm.mDevice;m.obj=e;
     if(i==17)e.device=new android.bluetooth.BluetoothDevice();if(i==18)m.what=22;if(i==19)e.type=10;
     a.args=new Object[]{m};
     XposedBridge.listener.beforeHookedMethod(a);
     try{ok(sm.mAcceptCall==(i<3||i==13));if(i==2){a.thrown=true;throw new IllegalStateException();}}
     catch(IllegalStateException expected){}finally{XposedBridge.listener.afterHookedMethod(a);}
     ok(sm.mAcceptCall==(i==13));
   }
   for(int i=0;i<19;i++){
     HeadsetClientStateMachine sm=new HeadsetClientStateMachine();
     android.os.Message m=new android.os.Message();StackEvent e=new StackEvent();
     e.type=10;e.valueInt=2;e.device=sm.mDevice;m.obj=e;
     XC_MethodHook.MethodHookParam a=new XC_MethodHook.MethodHookParam();
     a.thisObject=sm.new Connected();a.args=new Object[]{m};
     Global.watch=Permit.setup(26,50,A);Global.ticket=null;
     switch(i){
        case 0:break;case 1:sm.mCallActive=false;break;case 2:Global.watch=null;break;
        case 3:sm.queued=true;break;case 4:sm.calls.add(sm.c);break;case 5:sm.updates.add(sm.c);break;
        case 6:sm.mAudioState=2;break;case 7:sm.mAcceptThreeWayCall=true;break;case 8:sm.mAcceptCall=true;break;
        case 9:e.device=new android.bluetooth.BluetoothDevice();break;case 10:e.type=9;break;
        case 11:e.valueInt=1;break;case 12:e.valueInt=3;break;case 13:m.what=50;break;
        case 14:a.thrown=true;break;case 15:a.handled=false;break;case 16:Global.watch=Permit.setup(25,50,A);break;
        case 17:sm.mAudioRouteAllowed=false;break;case 18:sm.mDevice.name="not target";break;
     }
     for(int repeat=0;repeat<2;repeat++){
        XposedBridge.listener.beforeHookedMethod(a);
        XposedBridge.listener.afterHookedMethod(a);
        ok(sm.requests==(setup&&i==0?1:0));ok(sm.mAcceptCall==(i==8));ok(sm.mCallActive==(i!=1));
     }
   }
   for(int i=0;i<23;i++){
     HeadsetClientStateMachine sm=new HeadsetClientStateMachine();sm.calls.add(sm.c);
     sm.c.state=3;sm.queued=true;
     android.os.Message m=new android.os.Message();StackEvent e=new StackEvent();
     e.type=9;e.valueInt=1;e.device=sm.mDevice;m.obj=e;
     XC_MethodHook.MethodHookParam a=new XC_MethodHook.MethodHookParam();
     a.thisObject=sm.new Connected();a.args=new Object[]{m};
     Global.watch=Permit.setup(26,50,A);Global.ticket=null;
     switch(i){
        case 0:break;case 1:sm.c.state=2;break;case 2:sm.queued=false;break;
        case 3:sm.c.state=0;break;case 4:sm.c.state=4;break;case 5:sm.c.multi=true;break;
        case 6:sm.c.out=false;break;case 7:sm.mQueuedActions.add(new Object());break;
        case 8:sm.updates.add(sm.c);break;case 9:sm.mCallActive=false;break;case 10:sm.calls.clear();break;
        case 11:sm.calls.add(sm.c);break;case 12:e.valueInt=0;break;case 13:sm.c.id=null;break;
        case 14:sm.mAcceptThreeWayCall=true;break;case 15:sm.mAcceptCall=true;break;
        case 16:sm.mAudioRouteAllowed=false;break;case 17:sm.mAudioState=2;break;case 18:Global.watch=null;break;
        case 19:e.device=new android.bluetooth.BluetoothDevice();break;case 20:sm.c.phone=e.device=new android.bluetooth.BluetoothDevice();break;
        case 21:Global.watch=Permit.setup(25,50,A);break;case 22:sm.mDevice.name="other";break;
     }
     for(int repeat=0;repeat<2;repeat++){
        XposedBridge.listener.beforeHookedMethod(a);XposedBridge.listener.afterHookedMethod(a);
        ok(sm.requests==(early&&i<3?1:0));ok(sm.mAcceptCall==(i==15));ok(Global.ticket==null);
     }
     if(i==0){
       sm.c.id=java.util.UUID.randomUUID();XposedBridge.listener.afterHookedMethod(a);ok(sm.requests==(early?2:0));
       sm.c.state=0;e.type=2;e.valueInt=3;XposedBridge.listener.beforeHookedMethod(a);ok(!sm.mAcceptCall);
       Global.ticket=Permit.issue(26,50,sm.c.id,A);
       XposedBridge.listener.beforeHookedMethod(a);ok(sm.mAcceptCall);
       XposedBridge.listener.afterHookedMethod(a);ok(!sm.mAcceptCall);
     }
   }
   System.out.println("Simulated LSPosed checks passed: "+grade+" "+n);
 }
}'''
}
with tempfile.TemporaryDirectory() as tmp:
    td=Path(tmp)
    for cls,s in src.items():
        path=td/(cls.split('.')[-1]+'.java');path.write_text('package '+cls.rsplit('.',1)[0]+';\n'+s)
    code=(base/'plugin/src/zak/relay/ManualHook.java').read_text()
    (td/'Platform.java').write_text((base/'shared/zak/relay/Platform.java').read_text())
    (td/'ManualHook.java').write_text(code)
    cmd=[java,'-jar',str(tools/'ecj.jar'),'-proc:none','-source','1.8','-target','1.8','-encoding','UTF-8','-d',str(td),str(base/'shared/zak/relay/Permit.java')]+[str(x) for x in td.glob('*.java')]
    subprocess.run(cmd,check=True)
    def check(grade,*opts):
        subprocess.run([java,*opts,'-cp',str(td),'de.robv.android.xposed.Suite',grade],check=True)
    check("matched")
    check("path")
    check("hook","-Dnohook=true")
    # Compile only the changed framework fixture. The production plugin stays identical.
    for grade,cls,old,new in [
        ('setup','StackEvent','EVENT_TYPE_CALL=9','EVENT_TYPE_CALL=8'),
        ('early','StackEvent','EVENT_TYPE_CALLSETUP=10','EVENT_TYPE_CALLSETUP=11'),
        ('events','StackEvent','AUDIO_STATE_CHANGED=2','AUDIO_STATE_CHANGED=7'),
        ('standard','HeadsetClientStateMachine','QUERY_CURRENT_CALLS=50','QUERY_CURRENT_CALLS=42'),
        ('fields','HeadsetClientStateMachine','boolean mAcceptCall,','static boolean mAcceptCall,'),
        ('methods','HeadsetClientStateMachine','boolean processMessage','Boolean processMessage'),
    ]:
        path=td/(cls+'.java')
        original=path.read_text()
        assert old in original
        for code in (original.replace(old,new),original):
            path.write_text(code)
            subprocess.run(cmd[:cmd.index('-d')]+['-d',str(td),'-cp',str(td),str(path)],check=True)
            if code!=original:check(grade)
    (td/'com/android/bluetooth/hfpclient/StackEvent.class').unlink()
    check("classes")
