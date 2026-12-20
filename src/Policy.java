/** No radio operations here. All times are monotonic milliseconds. */
final class Policy {
    enum Action { WAIT, OPEN, RELEASE }
    long retryAt, unowned=-1, stable=-1;
    int errors;
    // A link that belongs only to us must not hide a dead native client forever.
    Action evaluate(long now,boolean enable,boolean idle,boolean held,boolean failed,
                    boolean physical,boolean owner,boolean auxiliaryUp){
        if(!enable){reset();return held?Action.RELEASE:Action.WAIT;}
        if(physical&&owner){
            if(stable<0)stable=now;
            if(now-stable>=90000){errors=0;retryAt=0;}
        }else stable=-1;
        if(physical&&!owner){
            if(unowned<0)unowned=now;
        }else unowned=-1;
        if(!idle)return Action.WAIT;
        if(held&&(failed||(auxiliaryUp&&stalled(now)))){
            retryAt=now+Math.min(900000L,120000L<<Math.min(3,errors));
            errors=Math.min(4,errors+1);unowned=-1;
            return Action.RELEASE;
        }
        if(!held&&now>=retryAt)return Action.OPEN;
        return Action.WAIT;
    }
    boolean stalled(long now){return unowned>=0&&now-unowned>=120000;}
    void reset(){unowned=stable=-1;errors=0;retryAt=0;}
}
