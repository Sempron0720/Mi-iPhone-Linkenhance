import java.util.Locale;
import java.util.regex.Pattern;

/** Resolve only bonded phones. Never start discovery, SDP or a GATT service search. */
final class Phones {
    static final String PIN="MiLink-iPhone";
    static final Pattern IPHONE=Pattern.compile("(?i)(?<![a-z0-9])iphone(?![a-z])");
    static final Pattern ADDRESS=Pattern.compile("(?i)([0-9a-f]{2}:){5}[0-9a-f]{2}");
    static boolean address(String a){
        return a!=null&&ADDRESS.matcher(a).matches()&&!"02:00:00:00:00:00".equals(a)&&!"00:00:00:00:00:00".equals(a);
    }
    static boolean matches(String reported,String actual){
        if(!address(actual)||reported==null)return false;
        if(actual.equalsIgnoreCase(reported))return true;
        String s=reported.toUpperCase(Locale.ROOT);
        if(!s.matches("(XX:){1,4}([A-F0-9]{2}:){1,4}[A-F0-9]{2}")||s.length()!=17)return false;
        return actual.toUpperCase(Locale.ROOT).endsWith(s.substring(s.lastIndexOf('X')+1));
    }
    private Object unique,pinned;
    private int count,pins;
    void add(Object d,int bond,int type,int major,String name,String alias,boolean gateway,boolean ancs){
        if(bond!=12)return;
        boolean pin=PIN.equalsIgnoreCase(alias.trim());
        if(pin)pins++;
        if(type!=2&&type!=3)return;
        if(major!=512&&(!gateway||major!=0&&major!=7936&&major!=-1))return;
        if(pin){pinned=d;return;}
        if(ancs||gateway&&(IPHONE.matcher(name).find()||IPHONE.matcher(alias).find())){
            count++;unique=d;
        }
    }
    boolean ambiguous(){return pins>1||pins==0&&count>1;}
    Object pick(){return ambiguous()?null:pins==1?pinned:unique;}
    String status(){return ambiguous()?"multiple":pick()==null?"missing":pins==1?"pinned":"auto";}
}
