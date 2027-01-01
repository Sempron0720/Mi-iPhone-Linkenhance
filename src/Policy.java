/** BLE only. Times are Android elapsedRealtime milliseconds, including suspend. */
final class Policy {
    enum Action { WAIT, OPEN, RELEASE }
    static final long HOLD=480000, NOTICE=120000, CONFIRM=15000;
    long retryAt, unowned=-1, stable=-1, overdue=-1;
    int errors;
    // Never charge time spent disconnected or in backoff to the next BLE link.
    void clearWindow(){ unowned=overdue=-1; }
    Action evaluate(long now,boolean enable,boolean idle,boolean held,boolean failed,
                    boolean physical,boolean owner,boolean auxiliaryUp){
        if(!enable){reset();return held?Action.RELEASE:Action.WAIT;}
        if(physical&&owner){
            if(stable<0)stable=now;
            if(now-stable>=90000){errors=0;retryAt=0;}
        }else stable=-1;
        if(held&&auxiliaryUp&&physical&&!owner){
            if(unowned<0)unowned=now;
        }else clearWindow();
        if(!idle){overdue=-1;return Action.WAIT;}
        if(held&&failed)return Action.RELEASE;
        if(unowned>=0&&now-unowned>=HOLD){
            // After a long sleep, give MiLink a fresh observation window.
            if(overdue<0||now-overdue>45000)overdue=now;
            if(now-overdue>=CONFIRM)return Action.RELEASE;
        }
        if(!held&&now>=retryAt)return Action.OPEN;
        return Action.WAIT;
    }
    // Commit backoff only after a checked, actual release of our own handle.
    void released(long now){
        retryAt=now+(30000L<<Math.min(2,errors));
        errors=Math.min(2,errors+1);
        clearWindow();
    }
    boolean stalled(long now){return unowned>=0&&now-unowned>=NOTICE;}
    boolean awaitingOwner(long now,boolean manual,boolean idle,boolean active){
        return manual&&idle&&active&&unowned>=0&&now>=unowned&&now-unowned<8000;
    }
    long delay(long now,boolean physical,boolean owner,boolean active,boolean fast){
        if(fast)return 2000;
        long ms=owner?(active?75000:20000):physical?15000:48000;
        if(retryAt>now)ms=Math.min(ms,retryAt-now);
        return Math.max(1000,ms);
    }
    void reset(){clearWindow();stable=-1;errors=0;retryAt=0;}

    // Called by the existing mode feed. No wake lock, alarm, or new polling thread.
    static final class Pulse {
        long previous=-1,lastCheck=-1;
        boolean dark;
        boolean due(long elapsed){return lastCheck<0||elapsed-lastCheck>=4000;}
        boolean observe(long elapsed,long uptime,Boolean interactive){
            long slept=elapsed-uptime;
            boolean resume=previous>=0&&slept-previous>=15000;
            previous=slept;lastCheck=elapsed;
            boolean screen=dark&&Boolean.TRUE.equals(interactive);
            if(interactive!=null)dark=!interactive;
            return screen||resume;
        }
    }
}
