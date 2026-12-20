package zak.relay;
import java.util.UUID;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
/** Short lease for a single, already active call. No phone number or address. */
public final class Permit {
    public static final String KEY="zak_link_manual_ticket_v3";
    // Valid for call-list queries only: a missing dial or an answer waiting for details.
    public static final String SETUP_KEY="zak_link_setup_v31";
    public static String setup(int boot,long elapsed){
        if(boot<0||elapsed<0)throw new IllegalArgumentException();
        return boot+"."+elapsed;
    }
    public static boolean watching(String text,int boot,long elapsed){
        if(text==null||boot<0)return false;
        try{
            String[] p=text.split("\\.",-1);
            if(p.length!=2||Integer.parseInt(p[0])!=boot)return false;
            long since=Long.parseLong(p[1]);
            return since>=0&&elapsed>=since&&elapsed-since<240000;
        }catch(Exception e){return false;}
    }
    private Permit(){}
    public static String digest(UUID id) throws Exception {
        if(id==null)throw new IllegalArgumentException();
        byte[] raw=MessageDigest.getInstance("SHA-256").digest(("ZakLinkV3/"+id.toString()).getBytes(StandardCharsets.US_ASCII));
        StringBuilder b=new StringBuilder();
        for(int i=0;i<16;i++)b.append(Integer.toHexString(256+(raw[i]&255)).substring(1));
        return b.toString();
    }
    public static String issue(int boot,long elapsed,UUID id)throws Exception{
        if(boot<0||elapsed<0)throw new IllegalArgumentException();
        return boot+"."+elapsed+"."+digest(id);
    }
    public static boolean matches(String value,int boot,long elapsed,UUID id){
        if(value==null||id==null||boot<0)return false;
        try{
            String[] p=value.split("\\.",-1);
            if(p.length!=3||Integer.parseInt(p[0])!=boot)return false;
            long since=Long.parseLong(p[1]);
            return since>=0&&elapsed>=since&&elapsed-since<60000&&digest(id).equals(p[2]);
        }catch(Exception e){return false;}
    }
    public static boolean eligible(int count,boolean outgoing,int state,boolean multi,boolean route){
        return count==1&&outgoing&&state==0&&!multi&&route;
    }
}
