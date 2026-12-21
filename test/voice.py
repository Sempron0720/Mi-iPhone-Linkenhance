"""Run the production Voice.check loop against an in-memory profile and clocks."""
from pathlib import Path
import tempfile,os,subprocess,sys
base=Path(__file__).resolve().parents[1]
tools=Path(os.environ.get('RELAY_TOOLS',str(base.parent/'work/dev'))).resolve()
java=os.environ.get('RELAY_JAVA',str(tools/'jre/Contents/Home/bin/java'))
with tempfile.TemporaryDirectory() as tmp:
    d=Path(tmp)
    text=(base/'src/Voice.java').read_text()
    # Mock the supervisor and read-only Settings provider, preserving real verification.
    text=text[:text.index('    static void sendMarker(')]+'''
    static String value,session;
    static boolean denyStandby,loseMarker,stopOnRead;
    static int lag;
    static void sendMarker(String op,String key,String data) {
        boolean add=op.equals("put");
        if(loseMarker&&add)return;
        if(Permit.SETUP_KEY.equals(key)){
            if(add)session=data;else if(data.equals(session))session=null;
        }else if(KEY.equals(key)){
            if(add)value=data;else if(data.equals(value))value=null;
        }else throw new AssertionError();
    }
    static String readSetting(String key){
        if(key.equals("boot_count"))return "4";
        if(stopOnRead)Voice.enable(false,"-");
        if(lag>0){lag--;return null;}
        if(key.equals(Permit.SETUP_KEY)){
            if(denyStandby)throw new SecurityException("sensitive");
            return session;
        }
        if(!key.equals(KEY))throw new AssertionError();
        return value;
    }
    static long elapsed(){return Link.wall;}
'''+text[text.index('    void publish('):]
    (d/'Voice.java').write_text(text)
    (d/'Test.java').write_text('''
import java.util.*;
import zak.relay.Permit;
class Link {
  static long wall=10;
  static boolean timed;
  static long now(){return timed?wall:10;} // Voice-only tests simulate suspended uptime.
  static String mode="auto";
  static boolean stop,busy,offline,otherOwner,dropDuringCheck,noGateway;
  static Class<?> device=Object.class,context;
  static Object shell,adapter,phone=new Object();
  static int revision;
  static void waitFor(int i,long t){}
  static boolean valid(){return !stop;}
  static Object get(Object o,String name)throws Exception{return o.getClass().getMethod(name).invoke(o);}
  static String address(Object d){return "AA:BB:CC:01:02:03";}
  static Object match(){return phone;}
  static Object low=phone;
  static void wake(){revision++;}
  static boolean samePhone(Object b,Object d){return b==low&&d==phone;}
  static boolean le(Object d){return !offline&&d==low;}
  static boolean enabled(){return true;}
  static boolean safe(){
    if(dropDuringCheck){Voice.nativeSession(null);Voice.nativeSession(phone);}
    return !busy;
  }
  static boolean reconnectReady(Object d,Voice v,Object phone)throws Exception{if(!v.inspectProfile(phone))return false;return le(d)&&!otherOwner;}
  static boolean controlCandidate(Object d){return !noGateway&&d==phone;}
  static boolean check(String n){return !busy;}
}
public class Test {
  int policy=100,state=0,audio=0,asked=0,conn=2,connects;
  boolean other,denyOnRecheck,refuse;
  UUID id=UUID.randomUUID();
  boolean out=true,multi,allowed=true,idle;
  public int getConnectionPolicy(Object d){int result=policy;if(denyOnRecheck)policy=0;return result;}
  public int getConnectionState(Object d){return conn;}
  public List<?> getConnectedDevices(){
    if(other)return Collections.singletonList(new Object());
    return conn==2?Collections.singletonList(Link.phone):Collections.emptyList();
  }
  public boolean connect(Object d){connects++;return !refuse;}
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
  static void recovery()throws Exception{
    Link.timed=true;
    Voice.enable(true,"-");Voice.nativeSession(Link.phone);
    Voice v=new Voice();Test p=new Test();v.proxy=p;p.policy=-1;p.conn=0;p.idle=true;
    ok(v.inspectProfile(Link.phone)&&p.asked==0&&p.connects==0);
    p.policy=44;ok(!v.inspectProfile(Link.phone));p.policy=-1;
    p.conn=77;ok(!v.inspectProfile(Link.phone));p.conn=0;
    v.lost=true;ok(!v.inspectProfile(Link.phone));v.lost=false;
    v.check();ok(v.previous.matches("V recover [a-f0-9]{16}"));
    String token=v.recoveryToken;
    for(int i=0;i<120;i++){Link.wall+=1600;Voice.nativeSession(Link.phone);v.check();}
    ok(p.connects==0&&p.asked==0&&Voice.session==null&&Voice.value==null);
    Voice.enable(true,token);v.check();ok(p.connects==0);
    Voice.enable(true,"r"+token);Voice.nativeSession(null);Voice.nativeSession(Link.phone);v.check();
    ok(!token.equals(v.recoveryToken)&&p.connects==0);
    Voice.enable(true,"r"+v.recoveryToken);Link.wall+=4500;v.check();
    ok(p.connects==0&&v.previous.startsWith("V expired "));
    Link.wall+=8100;v.check();token=v.recoveryToken;
    Voice.enable(true,"r"+token);v.check();
    ok(p.connects==1&&v.previous.equals("V recovering -")&&p.asked==0);
    p.conn=1;v.check();ok(p.connects==1);
    p.conn=0;Link.wall+=20001;v.check();ok(v.previous.equals("V recover_failed -"));
    Voice.enable(true,"r"+token);Link.wall+=40000;v.check();ok(p.connects==1&&!token.equals(v.recoveryToken));
    Voice.enable(true,"r"+v.recoveryToken);p.refuse=true;v.check();
    ok(p.connects==2&&v.previous.equals("V recover_failed -"));
    p.conn=2;v.check();ok(v.previous.equals("V ready -")&&Voice.session!=null);
    p.policy=100;v.check();ok(v.previous.equals("V ready -")&&Voice.session!=null);
    p.policy=0;v.check();ok(v.previous.equals("V forbidden -")&&Voice.session==null);
    p.policy=44;v.check();ok(v.previous.equals("V policy_error -"));
    for(int i=0;i<9;i++){
      p.conn=0;p.policy=-1;v=new Voice();v.proxy=p;v.check();
      Voice.enable(true,"r"+v.recoveryToken);
      switch(i){
        case 0:Link.busy=true;break;
        case 1:Link.offline=true;break;
        case 2:Link.otherOwner=true;break;
        case 3:Link.dropDuringCheck=true;break;
        case 4:p.denyOnRecheck=true;break;
        case 5:p.other=true;break;
        case 6:Link.noGateway=true;break;
        case 7:p.policy=0;break;
        case 8:Voice.enable(false,"-");break;
      }
      v.check();ok(p.connects==2&&p.asked==0&&Voice.value==null&&Voice.session==null);
      Link.busy=Link.offline=Link.otherOwner=Link.dropDuringCheck=Link.noGateway=p.denyOnRecheck=p.other=false;
    }
    Voice.enable(true,"-");Voice.nativeSession(Link.phone);v=new Voice();v.proxy=p;
    Link.noGateway=true;v.check();ok(v.previous.equals("V no_gateway -"));Link.noGateway=false;
    p.conn=2;p.policy=100;p.idle=false;p.out=false;v.check();ok(v.previous.equals("V incoming -"));
    p.out=true;p.multi=true;v.check();ok(v.previous.equals("V multi -"));
    p.multi=false;p.allowed=false;v.check();ok(v.previous.equals("V route_off -"));
    p.allowed=true;Link.busy=true;v.check();Link.wall+=111;v.check();ok(v.previous.equals("V sim_busy -"));
    ok(p.connects==2&&p.asked==0&&Voice.value==null&&Voice.session==null);
    Link.busy=false;Link.low=new Object();Voice.nativeSession(Link.phone,Link.low);
    v=new Voice();v.proxy=p;p.conn=0;p.policy=-1;p.idle=true;p.refuse=false;
    v.check();ok(v.previous.startsWith("V recover ")&&p.connects==2);
    Voice.enable(true,"r"+v.recoveryToken);v.check();ok(p.connects==3&&p.asked==0);
    p.conn=2;v.check();ok(v.previous.equals("V ready -")&&Voice.session!=null);
    p.idle=false;arm(v);ok(p.asked==0&&Voice.value!=null);
    Voice.enable(true,v.activeToken);p.policy=0;v.check();ok(p.asked==0&&Voice.value==null);
    p.policy=-1;p.idle=true;Link.offline=true;v.check();
    ok(Voice.session==null&&v.previous.equals("V policy_live -"));
    Link.offline=false;v.check();ok(Voice.session!=null);
    p.conn=0;Link.wall+=61000;Voice.nativeSession(Link.phone,Link.low);v.check();
    ok(p.connects==3&&Voice.session==null&&v.previous.startsWith("V recover "));
    Voice.denyStandby=true;p.conn=2;
    v.check();ok(v.previous.equals("V standby_error -")&&v.lastIssue.equals("D verify denied"));
    ok(v.proxy==p&&p.connects==3&&p.asked==0&&Voice.session==null&&Voice.value==null);
    Voice.denyStandby=false;Link.wall+=1000;v.check();
    ok(v.previous.equals("V standby_error -")&&Voice.session==null);
    Link.wall+=30001;v.check();ok(v.previous.equals("V ready -")&&Voice.session!=null&&v.lastIssue.equals(""));
    v.unwatch();Voice.lag=2;v.check();ok(Voice.lag==0&&Voice.session!=null&&v.previous.equals("V ready -"));
    v.unwatch();Voice.loseMarker=true;v.check();
    ok(v.lastIssue.equals("D verify io")&&Voice.session==null&&v.proxy==p&&p.asked==0);
    Link.wall+=31000;Voice.nativeSession(Link.phone,Link.low);Voice.loseMarker=false;Voice.stopOnRead=true;v.check();
    ok(!Voice.requested&&Voice.session==null&&!v.previous.equals("V ready -"));
    Voice.stopOnRead=false;Voice.enable(true,"-");Voice.nativeSession(Link.phone,Link.low);
    p.idle=false;v.check();Link.wall+=120;Voice.loseMarker=true;
    try{v.check();throw new AssertionError();}catch(java.io.IOException expected){v.failed(expected);}
    ok(v.lastIssue.equals("D permit io")&&Voice.value==null&&v.activeToken.equals("-")&&p.asked==0);
    Voice.loseMarker=false;
    ok(Voice.reason(new java.lang.reflect.InvocationTargetException(new SecurityException("private"))).equals("denied"));
    ok(Voice.reason(new NoSuchMethodException("private")).equals("api"));
    v.stage="calls";v.failed(new java.io.IOException("private"));ok(v.lastIssue.equals("D calls io")&&v.proxy==null);
    System.err.println("Pairing recovery checks passed: "+count);
  }
  public static void main(String[] args)throws Exception{
    if(args.length>0&&args[0].equals("recovery")){recovery();return;}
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
