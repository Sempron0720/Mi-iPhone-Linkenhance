package zak.relay;

/** Cross-model OS gate. The Bluetooth plugin also checks the live HFP interface. */
public final class Platform {
    private Platform(){}
    public static boolean supports(String brand,String build,int api){
        return ("Xiaomi".equalsIgnoreCase(brand)||"Redmi".equalsIgnoreCase(brand))
            &&api>=33&&api<=37&&build!=null&&build.startsWith("OS4.");
    }
    public static boolean relay(String brand,String build,int api){
        return api>=36&&supports(brand,build,api);
    }
}
