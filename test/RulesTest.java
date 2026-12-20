import zak.relay.Permit;
import java.util.UUID;
public class RulesTest {
    static int n;
    static void ok(boolean x){if(!x)throw new AssertionError(n);n++;}
    static void status(Signals s){
        s.read("    State:         ON");
        s.read("Profile: GattService");
        s.read("  SCO occupied: false");
        s.read("  iphone_link: true");
        s.read("  [Packages  ]: [com.milink.service]");
        s.read("  => (public) [ACL BR/EDR:Y LE:Y] phone");
        s.read("stack::gatt  01-01-2026 old id:0 transport: BT_TRANSPORT_LE  ch_state: GATT_CH_OPEN, ACL holders gatt_if: com.milink.service (59), ");
    }
    public static void main(String[] args)throws Exception{
        String holder="  id: 0  address: xxx transport: BT_TRANSPORT_LE  ch_state: GATT_CH_OPEN, ACL holders gatt_if: GattServer (57), com.milink.service (59), ";
        Signals s=new Signals();ok(!s.idle());status(s);ok(s.idle());ok(!s.owned());
        s.read("  app_if: 59, appName: com.milink.service, transport: LE");
        ok(!s.owned());s.read(holder.replace("com.milink.service","com.android.shell"));ok(!s.owned());
        s.read(holder);ok(s.owned());s.read("SCO occupied: true");ok(!s.idle());
        s.read(holder);ok(!s.owned());s.read("DUMP TIMEOUT");ok(!s.valid());
        Policy p=new Policy();
        ok(p.evaluate(0,true,true,false,false,true,true,false)==Policy.Action.OPEN);
        ok(p.evaluate(10,true,true,true,false,true,true,true)==Policy.Action.WAIT);
        ok(p.evaluate(20,true,true,true,false,false,false,false)==Policy.Action.WAIT);
        ok(p.evaluate(30,true,true,true,false,true,false,true)==Policy.Action.WAIT);
        ok(p.evaluate(120029,true,true,true,false,true,false,true)==Policy.Action.WAIT);
        ok(p.evaluate(120031,true,false,true,false,true,false,true)==Policy.Action.WAIT);
        ok(p.evaluate(120032,true,true,true,false,true,false,true)==Policy.Action.RELEASE);
        ok(p.evaluate(130000,true,true,false,false,false,false,false)==Policy.Action.WAIT);
        ok(p.evaluate(240033,true,true,false,false,false,false,false)==Policy.Action.OPEN);
        ok(p.evaluate(240034,false,true,true,false,false,false,false)==Policy.Action.RELEASE);
        ok(p.evaluate(240035,false,true,false,false,true,true,false)==Policy.Action.WAIT);
        ok(p.evaluate(240036,true,false,false,false,true,true,false)==Policy.Action.WAIT);
        for(int i=0;i<8;i++){
            long t=300000+i*1000000L;
            ok(p.evaluate(t,true,true,true,true,false,false,false)==Policy.Action.RELEASE);
            ok(p.retryAt>t&&p.retryAt-t<=900000);
        }
        ok(p.evaluate(9000000,true,true,true,false,true,true,true)==Policy.Action.WAIT);
        ok(p.evaluate(9090001,true,true,true,false,true,true,true)==Policy.Action.WAIT);
        ok(p.errors==0&&p.retryAt==0);
        UUID id=UUID.randomUUID();
        String code=Permit.issue(26,2000,id);
        String pending=Permit.setup(26,2000);
        ok(Permit.watching(pending,26,2000));ok(!Permit.watching(pending,26,1999));
        ok(Permit.watching(pending,26,241999));ok(!Permit.watching(pending,26,242000));
        ok(!Permit.watching(pending,27,2100));ok(!Permit.watching(code,26,2100));
        ok(!Permit.matches(pending,26,2100,id));ok(!Permit.watching(null,26,2000));
        ok(Permit.matches(code,26,2001,id));ok(!Permit.matches(code,26,1999,id));
        ok(!Permit.matches(code,26,62000,id));ok(!Permit.matches(code,27,2030,id));
        ok(!Permit.matches(code,26,2040,UUID.randomUUID()));ok(!Permit.matches(null,26,2040,id));
        ok(!Permit.matches("bad",26,2300,id));ok(!Permit.matches(code,26,2400,null));
        for(int count=0;count<4;count++)for(int state=0;state<8;state++)for(int flags=0;flags<8;flags++)
            ok(Permit.eligible(count,(flags&1)!=0,state,(flags&2)!=0,(flags&4)!=0)==(flags==5&&state==0&&count==1));
        System.out.println("Link checks passed: "+n);
    }
}
