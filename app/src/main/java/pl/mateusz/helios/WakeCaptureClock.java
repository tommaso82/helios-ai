package pl.mateusz.helios;

/** Interpolate positions in AudioTimestamp's TIMEBASE_MONOTONIC domain. */
final class WakeCaptureClock {
    private final int rate;
    private long frame=-1,nanos,driftNs;
    long driftNs(){return driftNs;}
    WakeCaptureClock(int rate){this.rate=rate;}
    long duration(long frames){return frames*1_000_000_000L/rate;}
    boolean update(long frame,long nanos,long now){
        if(frame<0||nanos<=0||nanos>now+50_000_000L||now-nanos>2_000_000_000L)return false;
        if(this.frame>=0&&(frame<=this.frame||nanos<=this.nanos))return false;
        driftNs=this.frame<0?0:nanos-time(frame);
        this.frame=frame;this.nanos=nanos;return true;
    }
    long time(long firstFrame){return nanos+duration(firstFrame-frame);}
    boolean anchored(long firstFrame,long now){
        if(frame<0||now-nanos>2_000_000_000L)return false;
        long time=time(firstFrame);
        return time>0&&time<=now+50_000_000L&&now-time<=2_000_000_000L;
    }
    long estimate(long readEnd,int frames){return readEnd-duration(frames);}
}
