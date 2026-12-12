package pl.mateusz.helios;
import java.util.Locale;
import java.util.function.Consumer;

/** Opt-in numeric diagnostics; no PCM saved. */
final class WakeMonitor {
    private final Consumer<String> log;
    private long start;
    private int frames,inferences,blocked,unknown,peak,blockFrames,blockRms,remaining=-1,readyInferences,scoreRemaining=-1;
    private double energy;
    private float maxScore=-1;
    WakeMonitor(long now,Consumer<String> log){start=now;this.log=log;}
    void frame(short[] frame,float score,int ignore,String silenced){
        frames++;
        if("true".equals(silenced))blocked++;else if("unknown".equals(silenced))unknown++;
        if(score>=0){
            inferences++;remaining=WakeOptions.remaining(ignore);if(remaining==0)readyInferences++;
            if(score>maxScore){maxScore=score;scoreRemaining=remaining;}
        }
        for(short s:frame){energy+=(double)s*s;peak=Math.max(peak,Math.abs((int)s));}
        if(++blockFrames==10){blockRms=Math.max(blockRms,rms());blockFrames=0;energy=0;}
    }
    private int rms(){return blockFrames==0?0:(int)Math.round(Math.sqrt(energy/(160.0*blockFrames)));}
    boolean due(long now){return now-start>=1000;}
    void report(long now,boolean hit,String details){
        log.accept("monitor elapsed_ms="+(now-start)+" frames="+frames+" inferences="+inferences+
            " max_mean="+(maxScore<0?"n/d":String.format(Locale.ROOT,"%.4f",maxScore))+
            " max_rms100="+blockRms+" partial_rms="+rms()+" peak="+peak+
            " rearm_remaining="+remaining+" rearm_at_max="+scoreRemaining+" ready_inferences="+readyInferences+
            " silenced_frames="+blocked+" unknown_policy_frames="+unknown+" detected="+hit+" "+details);
        start=now;frames=inferences=blocked=unknown=peak=blockFrames=blockRms=readyInferences=0;
        energy=0;maxScore=-1;scoreRemaining=-1;
    }
}
