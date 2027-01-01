import zak.relay.*;
import java.util.UUID;
public class RulesTest {
    static int n;
    static final String A="AA:BB:CC:01:02:03",B="AA:BB:CC:01:02:04";
    public static class FakeBluetooth {
        String address,name,alias="";
        String identity;
        public String getIdentityAddress(){return identity;}
        boolean uncached;
        FakeBluetooth(String addr,String label){address=addr;name=label;}
        public String getAddress(){return address;}
        public FakeBluetooth getBluetoothClass(){return this;}
        public int getMajorDeviceClass(){return 512;}
        public String[] getUuids(){return uncached?null:new String[]{"0000111f-0000-1000-8000-00805f9b34fb"};}
        public int getType(){return 3;}
        public String getName(){return name;}
        public String getAlias(){return alias;}
        public int getBondState(){return 12;}
        java.util.Set<FakeBluetooth> bonded=new java.util.HashSet<>();
        public java.util.Set<FakeBluetooth> getBondedDevices(){return bonded;}
        public java.util.List<FakeBluetooth> getConnectedDevices(int profile){return new java.util.ArrayList<>(bonded);}
    }
    static void compatibility()throws Exception{
        for(String brand:new String[]{"Xiaomi","REDMI","Redmi","xiaomi"}){
            ok(Platform.supports(brand,"OS4.0.9.0.XGNCNXM",37));
            ok(Platform.supports(brand,"OS4.1.1.0.OTHER",36));
            ok(!Platform.supports(brand,"OS40.1",37));
            ok(!Platform.supports(brand,"OS3.0.0",36));
            ok(!Platform.supports(brand,"OS4.1.2",38));
            ok(!Platform.relay(brand,"OS4.0.3",35));
            ok(Platform.relay(brand,"OS4.0.3",36));
        }
        ok(!Platform.supports("unrelated","OS4.0.0",37));
        ok(Phones.matches("xx:xx:xx:xx:02:03",A));
        ok(!Phones.matches("xx:xx:xx:xx:02:03",B));
        ok(!Phones.matches("xx:xx:xx:xx:xx:03",A));
        ok(Phones.matches(A.toLowerCase(),A));
        ok(!Phones.matches(null,A));
        for(String name:new String[]{"iPhone","iPhone 17 Pro Max","iPhone 14","小王的iPhone","iPhone SE","Sam’s iPhone","iphone16e"}){
            Phones f=new Phones();f.add(A,12,3,512,name,"",true,false);
            ok(A.equals(f.pick()));ok("auto".equals(f.status()));
            f.add(B,12,3,512,"iPhone 15","",true,false);
            ok(f.ambiguous()&&f.pick()==null);
        }
        Phones f=new Phones();
        f.add(B,12,3,1024,"iPhone AirPods","",true,true);
        f.add(B,12,1,512,"iPhone","",true,true);
        f.add(B,12,3,512,"Android","",true,false);
        f.add(B,10,3,512,"iPhone","",true,true);
        f.add(B,12,3,512,"iPhone","",false,false);
        ok(f.pick()==null);
        f.add(A,12,3,512,"Renamed","",true,true);ok(A.equals(f.pick()));
        f.add(B,12,3,512,"custom","MiLink-iPhone",true,false);ok(B.equals(f.pick()));
        f.add(A,12,3,512,"custom","milink-iphone",true,false);ok(f.pick()==null&&f.ambiguous());
        Signals s=new Signals();ok(!s.supported());status(s);ok(s.supported()&&!s.hfp);s.read("Profile: HeadsetClientService");ok(s.supported()&&s.hfp);
        s.read("id: 1 address: xx:xx:xx:xx:02:03 transport: BT_TRANSPORT_LE ch_state: GATT_CH_OPEN, ACL holders gatt_if: com.milink.service (1)");
        ok(Phones.matches(s.ownerAddress,A));
        s.read("app_if: 23, appName: com.milink.service, transport: LE");
        FakeBluetooth a=new FakeBluetooth(A,"iPhone 15 Pro"),b=new FakeBluetooth(B,"iPhone 12");
        Link.manager=Link.adapter=a;a.bonded.add(a);
        ok(Link.match()==a&&Link.uniqueOwner(s,a));
        a.bonded.add(b);
        ok(Link.match()==null&&"multiple".equals(Link.selection));
        b.alias="MiLink-iPhone";
        ok(Link.match()==b&&!Link.uniqueOwner(s,b));
        b.address="02:11:33:44:02:03";
        ok(!Link.uniqueOwner(s,b));
        a.bonded.remove(b);
        ok(!Link.uniqueOwner(s,b));
        Link.manager=Link.adapter=null;
    }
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
    static void missingServices()throws Exception{
        Signals s=new Signals();status(s);s.read("Profile: HeadsetClientService");
        FakeBluetooth a=new FakeBluetooth(A,""),b=new FakeBluetooth(B,"Android");
        a.uncached=true;a.alias="iPhone 17 Pro Max";
        Link.manager=Link.adapter=a;a.bonded.add(a);
        ok(Link.match(s)==null);
        s.read("id: 1 address: xx:xx:xx:xx:02:03 transport: BT_TRANSPORT_LE ch_state: GATT_CH_OPEN, ACL holders gatt_if: com.milink.service (1)");
        ok(Link.match(s)==null);
        s.read("app_if: 23, appName: com.milink.service, transport: LE");
        ok(Link.match(s)==a&&Link.controlCandidate(a)&&Link.selection.equals("auto"));
        a.alias="Android";ok(Link.match(s)==null&&!Link.controlCandidate(a));
        a.name="iPhone";ok(Link.match(s)==a);
        s.ownerAddress=B;ok(Link.match(s)==null);s.ownerAddress="xx:xx:xx:xx:02:03";
        b.uncached=true;b.address="AB:CD:EE:AA:02:03";a.bonded.add(b);
        ok(Link.match(s)==null);
        b.address=B;b.name="iPhone";ok(Link.match(s)==null);
        a.bonded.remove(b);s.owners=2;ok(Link.match(s)==null);
        s.owners=1;b.uncached=false;a.bonded.add(b);
        ok(Link.match(s)==b);
        ok(Link.transport(s,b,null)==null);
        a.identity=B;b.identity=B;
        ok(Link.transport(s,b,null)==a&&Link.samePhone(a,b));
        ok(Link.match(s)==b&&Link.controlCandidate(b));
        a.uncached=false;ok(Link.match(s)==b);
        a.uncached=true;b.uncached=true;ok(Link.match(s)==b);
        s.owners=0;ok(Link.transport(s,b,a)==a&&Link.match(s)==null);
        b.uncached=false;
        s.owners=1;b.identity=A;ok(Link.transport(s,b,a)==null);
        a.identity=A;ok(Link.transport(s,b,a)==null);
        a.identity=B;b.identity=B;s.owners=2;ok(Link.transport(s,b,a)==null);
        s.owners=1;b.address="10:11:12:13:02:03";ok(Link.transport(s,b,null)==null);
        ok(!Phones.phoneWithoutServices(2,512,"iPhone",""));
        ok(!Phones.phoneWithoutServices(3,1024,"iPhone",""));
        Link.manager=Link.adapter=null;
    }
    public static void main(String[] args)throws Exception{
        missingServices();
        if(args.length==1&&args[0].equals("recovery")){System.out.println("Uncached phone checks passed: "+n);return;}
        compatibility();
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
        ok(!p.stalled(120029)&&p.stalled(120030));
        ok(p.evaluate(120032,true,true,true,false,true,false,true)==Policy.Action.WAIT);
        ok(p.evaluate(480030,true,true,true,false,true,false,true)==Policy.Action.WAIT);
        ok(p.evaluate(495030,true,false,true,false,true,false,true)==Policy.Action.WAIT);
        ok(p.evaluate(510030,true,true,true,false,true,false,true)==Policy.Action.WAIT);
        ok(p.evaluate(525029,true,true,true,false,true,false,true)==Policy.Action.WAIT);
        ok(p.evaluate(525030,true,true,true,false,true,false,true)==Policy.Action.RELEASE);
        ok(p.retryAt==0);
        p.released(525030);
        ok(p.evaluate(535030,true,true,false,false,false,false,false)==Policy.Action.WAIT);
        ok(p.delay(535030,false,false,false,false)==20000);
        ok(p.evaluate(555030,true,true,false,false,false,false,false)==Policy.Action.OPEN);
        ok(p.evaluate(555031,false,true,true,false,false,false,false)==Policy.Action.RELEASE);
        ok(p.evaluate(555032,false,true,false,false,true,true,false)==Policy.Action.WAIT);
        ok(p.evaluate(555033,true,false,false,false,true,true,false)==Policy.Action.WAIT);
        for(int i=0;i<8;i++){
            long t=600000+i*1000000L;
            ok(p.evaluate(t,true,true,true,true,false,false,false)==Policy.Action.RELEASE);
            p.released(t);
            ok(p.retryAt-t==(i==0?30000:i==1?60000:120000));
        }
        ok(p.evaluate(9000000,true,true,true,false,true,true,true)==Policy.Action.WAIT);
        ok(p.evaluate(9090001,true,true,true,false,true,true,true)==Policy.Action.WAIT);
        ok(p.errors==0&&p.retryAt==0);
        // 04:50 incident: BLE has existed for minutes without our handle.
        p.reset();
        p.evaluate(100,true,true,false,false,true,false,false);
        p.evaluate(1000100,true,true,true,false,true,false,true);
        ok(p.unowned==1000100&&!p.stalled(1000200));
        ok(p.evaluate(3600000,true,true,true,false,true,false,true)==Policy.Action.WAIT);
        ok(p.evaluate(7200000,true,true,true,false,true,false,true)==Policy.Action.WAIT);
        ok(p.evaluate(7215000,true,true,true,false,true,true,true)==Policy.Action.WAIT);
        ok(p.unowned==-1&&p.overdue==-1);
        ok(p.delay(7215000,true,true,true,false)==75000);
        ok(p.evaluate(7300000,true,true,true,false,true,false,true)==Policy.Action.WAIT);
        ok(p.evaluate(7400000,true,true,true,false,false,false,false)==Policy.Action.WAIT);
        ok(p.unowned==-1);
        Policy.Pulse pulse=new Policy.Pulse();
        ok(!pulse.observe(1000,900,false)&&!pulse.due(4999)&&pulse.due(5000));
        ok(pulse.observe(5000,4900,true));
        ok(!pulse.observe(10000,9900,true));
        ok(pulse.observe(400000,10000,null));
        ok(!pulse.observe(405000,15000,true));
        Link.Ticket ticket=new Link.Ticket();
        ticket.onConnectionStateChange(null,0,2);
        ticket.onConnectionStateChange(null,8,0);
        ticket.onConnectionStateChange(null,0,2);
        ok("le_timeout".equals(ticket.takeLoss())&&ticket.takeLoss()==null);
        ticket.close();
        // Simulate eight hours of absent MiLink with immediate BLE returns.
        p.reset();int renewals=0;boolean held=false;long lastRelease=-1;
        for(long ms=0;ms<28800000;ms+=15000){
            Policy.Action act=p.evaluate(ms,true,true,held,false,held,false,held);
            if(act==Policy.Action.OPEN){
                if(lastRelease>=0)ok(ms-lastRelease<=120000);
                held=true;
            }else if(act==Policy.Action.RELEASE){
                ok(held&&ms-p.unowned>=495000);p.released(ms);
                held=false;lastRelease=ms;renewals++;
            }
        }
        ok(renewals>0&&renewals<=48);
        ok(p.evaluate(28800000,true,true,true,false,true,true,true)==Policy.Action.WAIT);
        UUID id=UUID.randomUUID();
        String code=Permit.issue(26,2000,id,A);
        String pending=Permit.setup(26,2000,A);
        ok(Permit.watching(pending,26,2000,A));ok(!Permit.watching(pending,26,1999,A));
        ok(Permit.watching(pending,26,241999,A));ok(!Permit.watching(pending,26,242000,A));
        ok(!Permit.watching(pending,27,2100,A));ok(!Permit.watching(code,26,2100,A));
        ok(!Permit.matches(pending,26,2100,id,A));ok(!Permit.watching(null,26,2000,A));
        ok(Permit.matches(code,26,2001,id,A));ok(!Permit.matches(code,26,1999,id,A));
        ok(!Permit.matches(code,26,62000,id,A));ok(!Permit.matches(code,27,2030,id,A));
        ok(!Permit.matches(code,26,2040,UUID.randomUUID(),A));ok(!Permit.matches(null,26,2040,id,A));
        ok(!Permit.matches("bad",26,2300,id,A));ok(!Permit.matches(code,26,2400,null,A));
        ok(!Permit.watching(pending,26,2010,B));ok(!Permit.matches(code,26,2001,id,B));
        ok(!code.contains(A)&&!pending.contains(A));
        for(int count=0;count<4;count++)for(int state=0;state<8;state++)for(int flags=0;flags<8;flags++)
            ok(Permit.eligible(count,(flags&1)!=0,state,(flags&2)!=0,(flags&4)!=0)==(flags==5&&state==0&&count==1));
        System.out.println("Link checks passed: "+n);
    }
}
