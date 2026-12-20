package zak.relay;

import java.util.UUID;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Short lease bound to one peer and, for audio, one already active call. */
public final class Permit {
    public static final String KEY="zak_link_manual_ticket_v4";
    public static final String SETUP_KEY="zak_link_setup_v4";
    private Permit(){}
    private static String token(int boot,long t,String address,UUID id){
        if(boot<0||t<0||address==null||!address.matches("(?i)([a-f0-9]{2}:){5}[a-f0-9]{2}")||
            "02:00:00:00:00:00".equals(address)||"00:00:00:00:00:00".equals(address))
            throw new IllegalArgumentException();
        String prefix=boot+"."+t+".";
        String data="ZakLink4/"+prefix+address.toUpperCase(Locale.ROOT)+"/"+(id==null?"setup":id.toString());
        try{
            byte[] raw=MessageDigest.getInstance("SHA-256").digest(data.getBytes(StandardCharsets.US_ASCII));
            StringBuilder text=new StringBuilder(prefix);
            for(int i=0;i<16;i++)text.append(Integer.toHexString(256+(raw[i]&255)).substring(1));
            return text.toString();
        }catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private static boolean valid(String value,int boot,long elapsed,String address,UUID id,long limit){
        if(value==null||boot<0||value.length()>68)return false;
        try{
            String[] p=value.split("[.]",-1);
            if(p.length!=3)return false;
            long t=Long.parseLong(p[1]);
            return t>=0&&elapsed>=t&&elapsed-t<limit&&token(boot,t,address,id).equals(value);
        }catch(RuntimeException e){return false;}
    }
    public static String setup(int boot,long t,String address){return token(boot,t,address,null);}
    public static boolean watching(String text,int boot,long elapsed,String address){
        return valid(text,boot,elapsed,address,null,240000);
    }
    public static String issue(int boot,long t,UUID id,String address){
        if(id==null)throw new IllegalArgumentException();
        return token(boot,t,address,id);
    }
    public static boolean matches(String text,int boot,long elapsed,UUID id,String address){
        return id!=null&&valid(text,boot,elapsed,address,id,60000);
    }
    public static boolean eligible(int count,boolean outgoing,int state,boolean multi,boolean route){
        return count==1&&outgoing&&state==0&&!multi&&route;
    }
}
