package zak.relay;

/** Cross-model OS gate. Bluetooth builds are matched independently of the model. */
public final class Platform {
    public static final String BLUETOOTH_SHA256="63c452dc15a76bf49c874ee390c012aa482883461a01cd2c7442854b6326fe0c";
    private Platform(){}
    public static boolean supports(String brand,String build,int api){
        return ("Xiaomi".equalsIgnoreCase(brand)||"Redmi".equalsIgnoreCase(brand))
            &&api>=33&&api<=37&&build!=null&&build.startsWith("OS4.");
    }
    public static boolean relay(String brand,String build,int api){
        return api>=36&&supports(brand,build,api);
    }
}
