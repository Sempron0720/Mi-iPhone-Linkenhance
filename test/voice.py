"""Run the production Voice.check loop against an in-memory profile and clocks."""
from pathlib import Path
import tempfile,os,subprocess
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
'''+text[text.index('    Object proxy;'):]
    (d/'Voice.java').write_text(text)
    (d/'Test.java').write_text('''
import java.util.*;
import zak.relay.Permit;
class Link {
  static long wall=10;
  static long now(){return 10;} // Simulate suspended uptime while elapsed time advances.
  static String mode="auto";
  static boolean stop,busy;
  static Class<?> device=Object.class,context;
  static Object shell,adapter,phone=new Object();
  static int revision;
  static void waitFor(int i,long t){}
  static boolean valid(){return !stop;}
  static Object get(Object o,String name)throws Exception{return o.getClass().getMethod(name).invoke(o);}
  static Object match(){return phone;}
  static boolean le(Object d){return d==phone;}
  static boolean enabled(){return true;}
  static boolean safe(){return !busy;}
  static boolean check(String n){return !busy;}
  static Link scan(){return new Link();}
  boolean idle(){return true;}
}
public class Test {
  int policy=100,state=0,audio=0,asked=0;
  UUID id=UUID.randomUUID();
  boolean out=true,multi,allowed=true,idle;
  public int getConnectionPolicy(Object d){return policy;}
  public int getConnectionState(Object d){return 2;}
  public List<?> getConnectedDevices(){return Collections.singletonList(Link.phone);}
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
  public static void main(String[] args)throws Exception{
    Voice v=new Voice(); Test p=new Test();
    v.check();ok(Voice.value==null);
    v.proxy=p;Voice.enable(true,"-");Voice.nativeSession(Link.phone);
    p.idle=true;
    v.check();ok(Permit.watching(Voice.session,4,Link.wall)&&Voice.value==null&&v.delay()==1600);
    String first=Voice.session;Link.wall+=180001;v.check();ok(!first.equals(Voice.session));
    Voice.enable(false,"-");v.check();ok(Voice.session==null);
    v.proxy=p;Voice.enable(true,"-");Voice.nativeSession(Link.phone);v.check();ok(Voice.session!=null);
    p.idle=false;p.state=3;v.check();ok(Voice.value==null&&Voice.session!=null);
    p.state=0;v.check();ok(Voice.value==null&&Voice.session==null&&v.delay()==110);
    Link.wall+=109;v.check();ok(Voice.value==null);
    Link.wall+=1;v.check();ok(Permit.matches(Voice.value,4,Link.wall,p.id)&&p.asked==0);
    p.idle=true;v.check();ok(Voice.value==null&&Voice.session!=null);
    p.idle=false;p.state=2;v.check();ok(Voice.value==null&&Voice.session!=null&&v.delay()==150);
    p.state=3;v.check();ok(Voice.value==null&&v.delay()==150);p.state=0;
    p.out=false;v.check();ok(Voice.value==null&&Voice.session==null);p.out=true;
    p.multi=true;v.check();ok(Voice.value==null);p.multi=false;
    p.allowed=false;v.check();ok(Voice.value==null);p.allowed=true;
    p.policy=0;v.check();ok(Voice.value==null);p.policy=100;
    arm(v);String old=v.activeToken;
    ok(Permit.matches(Voice.value,4,Link.wall,p.id)&&p.asked==0);
    Voice.enable(true,old);Link.wall+=65000;v.check();
    ok(Permit.matches(Voice.value,4,Link.wall,p.id)&&p.asked==0);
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
    cmd=[java,'-jar',str(tools/'ecj.jar'),'-proc:none','-source','1.8','-target','1.8','-encoding','UTF-8','-d',str(d),str(base/'shared/zak/relay/Permit.java'),str(d/'Voice.java'),str(d/'Test.java')]
    subprocess.run(cmd,check=True)
    subprocess.run([java,'-cp',str(d),'Test'],check=True,stdout=subprocess.DEVNULL)
