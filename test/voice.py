"""Run the production Voice.check loop against an in-memory profile and clocks."""
from pathlib import Path
import tempfile,os,subprocess,sys
base=Path(__file__).resolve().parents[1]
tools=Path(os.environ.get('RELAY_TOOLS',str(base.parent/'work/dev'))).resolve()
java=os.environ.get('RELAY_JAVA',str(tools/'jre/Contents/Home/bin/java'))
with tempfile.TemporaryDirectory() as tmp:
    d=Path(tmp)
    text=(base/'src/Voice.java').read_text()
    # Only the Android settings transport and clock are replaced in the worker.
    text=text[:text.index('    static String setting(')]+'''
    static String value,session;
    static String setting(String...a) {
        if(a[2].equals("boot_count"))return "4";
        if(a[2].equals(Permit.SETUP_KEY)){
            if(a[0].equals("put"))session=a[3];
            if(a[0].equals("delete"))session=null;
            return session;
        }
        if(!KEY.equals(a[2]))throw new AssertionError();
        if(a[0].equals("put"))value=a[3];
        if(a[0].equals("delete"))value=null;
        return value;
    }
    static long elapsed(){return Link.wall;}
'''+text[text.index('    Object proxy, bound;'):]
    (d/'Voice.java').write_text(text)
    (d/'Test.java').write_text('''
import java.util.*;
import zak.relay.Permit;
class Link {
  static long wall=10;
  static boolean timed;
  static long now(){return timed?wall:10;} // Voice-only tests simulate suspended uptime.
  static String mode="auto";
  static boolean stop,busy,offline,otherOwner,dropDuringCheck;
  static Class<?> device=Object.class,context;
  static Object shell,adapter,phone=new Object();
  static int revision;
  static void waitFor(int i,long t){}
  static boolean valid(){return !stop;}
  static Object get(Object o,String name)throws Exception{return o.getClass().getMethod(name).invoke(o);}
  static String address(Object d){return "AA:BB:CC:01:02:03";}
  static Object match(){return phone;}
  static boolean le(Object d){return !offline&&d==phone;}
  static boolean enabled(){return true;}
  static boolean safe(){
    if(dropDuringCheck){Voice.nativeSession(null);Voice.nativeSession(phone);}
    return !busy;
  }
  static boolean reconnectReady(Object d){return le(d)&&!otherOwner;}
  static boolean check(String n){return !busy;}
}
public class Test {
  int policy=100,state=0,audio=0,asked=0,conn=2,connects;
  boolean other;
  UUID id=UUID.randomUUID();
  boolean out=true,multi,allowed=true,idle;
  public int getConnectionPolicy(Object d){return policy;}
  public int getConnectionState(Object d){return conn;}
  public List<?> getConnectedDevices(){
    if(other)return Collections.singletonList(new Object());
    return conn==2?Collections.singletonList(Link.phone):Collections.emptyList();
  }
  public boolean connect(Object d){connects++;return true;}
  public List<?> getCurrentCalls(Object d){return idle?Collections.emptyList():Collections.singletonList(this);}
  public boolean isOutgoing(){return out;}
  public boolean isMultiParty(){return multi;}
  public UUID getUUID(){return id;}
  public int getState(){return state;}
  public boolean getAudioRouteAllowed(Object d){return allowed;}
  public int getAudioState(Object d){return audio;}
  public boolean connectAudio(Object d){asked++;return true;}
  static int count;
  static void ok(boolean b){if(!b)throw new AssertionError("case "+count);count++;}
  static void arm(Voice v)throws Exception{
    v.check();ok(Voice.value==null);
    ok(v.delay()==110);Link.wall+=109;v.check();ok(Voice.value==null);
    Link.wall+=1;v.check();ok(v.previous.startsWith("V select ")&&!v.activeToken.equals("-"));
  }
  static void reconnect()throws Exception{
    Link.timed=true;
    Policy policy=new Policy();
    policy.evaluate(100,true,true,true,false,true,false,true);
    ok(policy.awaitingOwner(100,true,true,true));
    ok(!policy.awaitingOwner(100,false,true,true)&&!policy.awaitingOwner(100,true,false,true));
    ok(!policy.awaitingOwner(100,true,true,false));
    policy.evaluate(6100,true,true,true,false,true,false,true);
    ok(policy.awaitingOwner(6100,true,true,true)&&!policy.awaitingOwner(8100,true,true,true));
    policy.evaluate(7100,true,true,true,false,true,true,true);
    ok(!policy.awaitingOwner(7100,true,true,true));
    Voice v=new Voice();Test p=new Test();p.idle=true;p.conn=0;
    Voice.enable(true,"-");Voice.nativeSession(Link.phone);v.proxy=p;
    // HFP drops before the LE callback. A skipped request must not cost a minute.
    Link.offline=true;v.check();ok(p.connects==0);
    Voice.nativeSession(null);v.check();Link.wall+=13000;
    Link.offline=false;Voice.nativeSession(Link.phone);v.proxy=p;
    v.check();ok(p.connects==1);
    Link.wall+=9000;Voice.nativeSession(Link.phone);v.check();ok(p.connects==1);
    // Only a new session can shorten a real cooldown, once per minute.
    Voice.nativeSession(null);Voice.nativeSession(Link.phone);v.check();ok(p.connects==2);
    Link.wall+=13000;Voice.nativeSession(null);Voice.nativeSession(Link.phone);
    v.check();ok(p.connects==2);
    Link.wall+=46999;v.check();ok(p.connects==2);
    Link.wall++;v.check();ok(p.connects==3);
    Voice.nativeSession(null);Voice.nativeSession(Link.phone);
    Link.wall+=5999;v.check();ok(p.connects==3);
    Link.wall++;v.check();ok(p.connects==4);
    p.conn=2;v.check();ok(Voice.session!=null&&p.asked==0&&Voice.value==null);
    Voice.nativeSession(null);v.check();ok(Voice.session==null);
    // A failed preflight can be checked again, but must never initiate audio.
    v=new Voice();v.proxy=p;Voice.nativeSession(Link.phone);p.conn=0;
    Link.busy=true;v.check();ok(p.connects==4);
    Link.busy=false;Link.wall+=3999;v.check();ok(p.connects==4);
    Link.wall++;v.check();ok(p.connects==5);
    v=new Voice();v.proxy=p;Link.otherOwner=true;v.check();ok(p.connects==5);
    Link.otherOwner=false;Link.wall+=60000;p.other=true;v.check();ok(p.connects==5);
    p.other=false;Link.wall+=60000;p.conn=1;v.check();ok(p.connects==5);
    p.conn=0;p.policy=0;v.check();ok(p.connects==5);
    p.policy=100;Link.dropDuringCheck=true;v.check();ok(p.connects==5);
    Link.dropDuringCheck=false;Voice.enable(false,"-");v.check();
    ok(p.connects==5&&p.asked==0&&Voice.value==null);
    System.err.println("Reconnect checks passed: "+count);
  }
  public static void main(String[] args)throws Exception{
    if(args.length>0){if(!args[0].equals("reconnect"))throw new AssertionError();reconnect();return;}
    Voice v=new Voice(); Test p=new Test();
    v.check();ok(Voice.value==null);
    v.proxy=p;Voice.enable(true,"-");Voice.nativeSession(Link.phone);
    p.idle=true;
    v.check();ok(Permit.watching(Voice.session,4,Link.wall,Link.address(Link.phone))&&Voice.value==null&&v.delay()==1600);
    String first=Voice.session;Link.wall+=180001;v.check();ok(!first.equals(Voice.session));
    Voice.enable(false,"-");v.check();ok(Voice.session==null);
    v.proxy=p;Voice.enable(true,"-");Voice.nativeSession(Link.phone);v.check();ok(Voice.session!=null);
    p.idle=false;p.state=3;v.check();ok(Voice.value==null&&Voice.session!=null);
    p.state=0;v.check();ok(Voice.value==null&&Voice.session==null&&v.delay()==110);
    Link.wall+=109;v.check();ok(Voice.value==null);
    Link.wall+=1;v.check();ok(Permit.matches(Voice.value,4,Link.wall,p.id,Link.address(Link.phone))&&p.asked==0);
    p.idle=true;v.check();ok(Voice.value==null&&Voice.session!=null);
    p.idle=false;p.state=2;v.check();ok(Voice.value==null&&Voice.session!=null&&v.delay()==150);
    p.state=3;v.check();ok(Voice.value==null&&v.delay()==150);p.state=0;
    p.out=false;v.check();ok(Voice.value==null&&Voice.session==null);p.out=true;
    p.multi=true;v.check();ok(Voice.value==null);p.multi=false;
    p.allowed=false;v.check();ok(Voice.value==null);p.allowed=true;
    p.policy=0;v.check();ok(Voice.value==null);p.policy=100;
    arm(v);String old=v.activeToken;
    ok(Permit.matches(Voice.value,4,Link.wall,p.id,Link.address(Link.phone))&&p.asked==0);
    Voice.enable(true,old);Link.wall+=65000;v.check();
    ok(Permit.matches(Voice.value,4,Link.wall,p.id,Link.address(Link.phone))&&p.asked==0);
    Voice.enable(true,old);p.id=UUID.randomUUID();arm(v);ok(p.asked==0&&!old.equals(v.activeToken));
    Voice.enable(true,old);v.check();ok(p.asked==0);
    Voice.enable(true,v.activeToken);Link.busy=true;v.check();ok(p.asked==0&&Voice.value==null);
    Link.busy=false;arm(v);
    Voice.enable(true,v.activeToken);v.check();ok(p.asked==1&&v.sent);
    Voice.enable(true,v.activeToken);v.check();ok(p.asked==1);
    p.audio=2;v.check();ok(v.previous.startsWith("V routed"));
    p.audio=0;v.check();ok(v.previous.startsWith("V returned")&&p.asked==1);
    p.state=7;v.check();ok(Voice.value==null&&p.asked==1);p.state=0;
    arm(v);Voice.enable(true,v.activeToken);Voice.enable(false,"-");v.check();
    ok(Voice.value==null&&p.asked==1);
    System.err.println("Simulated voice checks passed: "+count);
  }
}
''')
    cmd=[java,'-jar',str(tools/'ecj.jar'),'-proc:none','-source','1.8','-target','1.8','-encoding','UTF-8','-d',str(d),str(base/'shared/zak/relay/Permit.java'),str(base/'src/Policy.java'),str(d/'Voice.java'),str(d/'Test.java')]
    subprocess.run(cmd,check=True)
    subprocess.run([java,'-cp',str(d),'Test',*sys.argv[1:]],check=True,stdout=subprocess.DEVNULL)
