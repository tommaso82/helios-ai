package pl.mateusz.helios;

import android.content.Context;
import android.os.Debug;
import android.util.Base64;
import io.homeassistant.companion.android.microwakeword.MicroWakeWord;
import java.io.*;
import java.nio.*;
import java.util.*;

/** All recording samples stay in bounded RAM; only numeric aggregates and rows are written. */
final class WakeLabAnalysis implements AutoCloseable {
    private static final int[] WARM={0,250,500,1000,1500,2000,2270,3000};
    private static final int[] COOLDOWN={0,250,500,600,1000,1500,3000};
    private static final int[] GAP={20,60,100,200};
    private final ByteBuffer[] models=new ByteBuffer[2];
    private final long[] handles=new long[2];
    private final Runnable check;
    private final TreeMap<String,Stat> stats=new TreeMap<>();
    private final StringBuilder rows=new StringBuilder("stage\tclip\tkey\texpected\tfound\tother_hits\tpeak\tfirst_from_cue_ms\n");
    private long traceCalls,traceCpu,traceWall,resetChecks,resetDiffs,parityChecks,parityDiffs;
    private int clipCount;
    private final TreeMap<String,Long> gainClips=new TreeMap<>();
    private final TreeMap<String,Signal> signal=new TreeMap<>();
    static final class Signal{
        int n;double l,r,m,c,lag;long clip;
    }
    static final class Stat{
        int clips,expected,found,other;double peak;long negativeMs;ArrayList<Integer> delays=new ArrayList<>();
    }
    WakeLabAnalysis(Context c,Runnable check)throws IOException{
        this.check=check;System.loadLibrary("microwakeword");
        for(int i=0;i<2;i++){
            byte[] b;
            try(InputStream in=c.getAssets().open(i==0?"wakeword/hey_friday.b64":"wakeword/okay_nabu.tflite");ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] tmp=new byte[8192];int n;while((n=in.read(tmp))!=-1)out.write(tmp,0,n);b=out.toByteArray();
            }
            if(i==0)b=Base64.decode(b,Base64.DEFAULT);
            models[i]=ByteBuffer.allocateDirect(b.length);models[i].put(b).rewind();
        }
    }
    private int window(int m){return m==0?10:5;}
    private float threshold(int m){return m==0?.66f:.85f;}
    private long create(int m){
        long h=MicroWakeWord.nativeCreate(models[m],16000,10,threshold(m),window(m));
        if(h==0)throw new IllegalStateException("native_create_failed");return h;
    }
    private long reset(int m){
        check.run();
        if(handles[m]==0)handles[m]=create(m);
        else if(!MicroWakeWord.labReset(handles[m])){
            MicroWakeWord.nativeDestroy(handles[m]);handles[m]=0;
            throw new IllegalStateException("native_reset_failed");
        }
        return handles[m];
    }
    private int[] feed(long h,short[] pcm){
        check.run();long c=Debug.threadCpuTimeNanos(),t=System.nanoTime();
        int[] out=MicroWakeWord.labTrace(h,pcm);
        traceCpu+=Debug.threadCpuTimeNanos()-c;traceWall+=System.nanoTime()-t;traceCalls++;
        if(out==null||out.length!=pcm.length/160)throw new IllegalStateException("trace_failed");
        return out;
    }
    private int[] trace(int m,short[] pcm){
        int[] x=feed(reset(m),pcm);if(WakeLabDecision.count(x)!=Math.max(0,(x.length-2)/3))throw new IllegalStateException("inference_count");return x;
    }
    private short[] mono(short[] stereo,int channel,int gain){
        StereoWakeFir fir=new StereoWakeFir(channel);
        short[] out=new short[stereo.length/6];
        int n=fir.process(stereo,stereo.length,out);if(n!=out.length)throw new IllegalStateException("FIR_count");
        if(gain!=1)for(int i=0;i<out.length;i++)out[i]=(short)Math.max(-32768,Math.min(32767,(int)out[i]*gain));
        return out;
    }
    private static short[] slice(short[] pcm,int fromMs,int toMs){return Arrays.copyOfRange(pcm,fromMs*16,toMs*16);}
    private static String f(double x){return String.format(Locale.US,"%.3f",x);}
    private void measure(String tag,short[] raw,int fromMs,int toMs){
        int start=fromMs*96,end=Math.min(raw.length,toMs*96);double ll=0,rr=0,lr=0,mm=0;long clip=0;
        for(int i=start;i<end;i+=2){double l=raw[i],r=raw[i+1];ll+=l*l;rr+=r*r;lr+=l*r;mm+=(l+r)*(l+r)/4;if(Math.abs(l)>=32767||Math.abs(r)>=32767)clip++;}
        int n=(end-start)/2;if(n==0)return;
        // Search small interchannel delays on a decimated subset of the speech interval.
        int bestLag=0;double best=-2;
        for(int lag=-48;lag<=48;lag++){
            double x=0,y=0,z=0;
            for(int i=start+96;i<end-96;i+=8){double l=raw[i],r=raw[i+lag*2+1];x+=l*l;y+=r*r;z+=l*r;}
            double c=x*y>0?z/Math.sqrt(x*y):0;if(c>best){best=c;bestLag=lag;}
        }
        Signal s=signal.computeIfAbsent(tag,k->new Signal());s.n++;s.l+=Math.sqrt(ll/n);s.r+=Math.sqrt(rr/n);s.m+=Math.sqrt(mm/n);s.c+=ll*rr>0?lr/Math.sqrt(ll*rr):0;s.lag+=bestLag;s.clip+=clip;
    }
    private void evaluate(String tag,int trial,String key,int m,int[] raw,int cue,int second,boolean negative,float threshold,int warm,int cooldown,int release,boolean legacy){
        int[] hits=WakeLabDecision.hits(raw,window(m),threshold,warm,cooldown,release,legacy);
        int expected=negative?0:second>=0?2:1,found=0,other=0,first=-1;boolean one=false,two=false;
        int end=raw.length*10;
        for(int hit:hits){
            if(!negative&&hit>=cue&&hit<=(second>=0?second-1:Math.min(end,cue+3000))){
                if(!one){one=true;found++;first=hit-cue;}else other++;
            }else if(!negative&&second>=0&&hit>=second&&hit<=Math.min(end,second+3000)){
                if(!two){two=true;found++;}else other++;
            }else other++;
        }
        double peak=WakeLabDecision.peak(raw,window(m),negative?0:cue,negative?end:Math.min(end,second>=0?second+3000:cue+3000));
        Stat s=stats.computeIfAbsent(tag+" "+key,k->new Stat());
        s.clips++;s.expected+=expected;s.found+=found;s.other+=other;s.peak=Math.max(s.peak,peak);
        if(negative)s.negativeMs+=end;if(first>=0)s.delays.add(first);
        rows.append(tag).append('\t').append(trial+1).append('\t').append(key).append('\t').append(expected).append('\t').append(found).append('\t').append(other).append('\t').append(f(peak)).append('\t').append(first).append('\n');
    }
    void clip(String tag,String kind,short[] stereo,int cue,int second,boolean negative,boolean profile,int trial){
        check.run();clipCount++;int seconds=stereo.length/96; // duration in ms (48 frames per ms x 2)
        int m=kind.equals("nabu")?1:0;
        measure(tag,stereo,negative?0:cue,negative?seconds:Math.min(seconds,cue+2000));
        short[] mix=mono(stereo,2,1);
        int[] baseline=trace(m,mix);
        checkParity(m,mix,baseline);
        evaluate(tag,trial,"legacy",m,baseline,cue,second,negative,threshold(m),0,0,0,true);
        evaluate(tag,trial,"reference_no_gate",m,baseline,cue,second,negative,threshold(m),0,600,3,false);
        if(profile)return;
        if(second>=0){
            for(int cool:COOLDOWN)for(int release:new int[]{1,3,10})
                evaluate(tag,trial,"cool="+cool+"/release="+release,m,baseline,cue,second,false,threshold(m),0,cool,release,false);
            return;
        }
        if(!negative){
            // Exact repeated PCM after full reset vs new engine, including a non-synthetic prime.
            int[] reused=trace(m,mix);long fresh=create(m);int[] cold;
            try{cold=feed(fresh,mix);}finally{MicroWakeWord.nativeDestroy(fresh);}
            resetChecks++;if(!Arrays.equals(reused,cold)){resetDiffs++;throw new IllegalStateException("speech_reset_divergence");}
            for(int pre:WARM){
                int from=cue-pre;short[] part=slice(mix,from,seconds);int[] raw=trace(m,part);
                evaluate(tag,trial,"pre="+pre+"/no_gate",m,raw,pre,-1,false,threshold(m),0,600,3,false);
                evaluate(tag,trial,"pre="+pre+"/legacy_gate",m,raw,pre,-1,false,threshold(m),0,0,0,true);
                if(pre==0)for(int gate:WARM)evaluate(tag,trial,"cold_gate="+gate,m,raw,0,-1,false,threshold(m),gate,600,3,false);
            }
            // Controlled gap during phrase. Drop samples, then reset or retain state experimentally.
            // Neither path is a proposal to accept stale input. Align gaps to 10ms.
            for(int gap:GAP){
                int at=cue+400;
                short[] before=slice(mix,0,at),after=slice(mix,at+gap,seconds);
                long h=reset(m);int[] left=feed(h,before),right=feed(h,after);
                int[] kept=joinGap(left,right,gap);
                evaluate(tag,trial,"gap="+gap+"/retain_experimental",m,kept,cue,-1,false,threshold(m),0,600,3,false);
                // Reset also clears the decision history: score only the post-gap trace.
                int[] restarted=trace(m,after);
                evaluate(tag,trial,"gap="+gap+"/reset_after",m,restarted,0,-1,false,threshold(m),0,600,3,false);
            }
        }
        // Matched channels and gains on identical captured input. Not a combinatorial cross product.
        for(int channel=0;channel<3;channel++){
            int[] raw=channel==2?baseline:trace(m,mono(stereo,channel,1));
            evaluate(tag,trial,"channel="+WakeCaptureOptions.channelName(channel),m,raw,cue,-1,negative,threshold(m),0,600,3,false);
        }
        for(int gain:new int[]{2,4}){
            short[] amplified=mono(stereo,2,gain);int[] raw=trace(m,amplified);
            int saturated=0;for(short v:amplified)if(v==32767||v==-32768)saturated++;
            gainClips.merge(tag+" gain="+gain,(long)saturated,Long::sum);
            rows.append(tag).append('\t').append(trial+1).append("\tgain=").append(gain).append("/clipped_samples\t0\t0\t").append(saturated).append("\t0\t-1\n");
            evaluate(tag,trial,"gain="+gain,m,raw,cue,-1,negative,threshold(m),0,600,3,false);
        }
        for(float th:m==0?new float[]{.55f,.60f,.66f,.72f,.80f}:new float[]{.75f,.80f,.85f,.90f})
            evaluate(tag,trial,"threshold="+th,m,baseline,cue,-1,negative,th,0,600,3,false);
        if(negative){
            int[] nabu=trace(1,mix);
            for(float th:new float[]{.75f,.80f,.85f,.90f})
                evaluate(tag,trial,"nabu_threshold="+th,1,nabu,0,-1,true,th,0,600,3,false);
        }else{
            int other=1-m;int[] cross=trace(other,mix);
            evaluate(tag,trial,"other_model="+other,other,cross,0,-1,true,threshold(other),0,600,3,false);
        }
    }
    private void checkParity(int m,short[] pcm,int[] baseline){
        int[] simulated=WakeLabDecision.hits(baseline,window(m),threshold(m),0,0,0,true);
        long h=create(m);ArrayList<Integer> actual=new ArrayList<>();short[] block=new short[160];
        try{
            for(int i=0;i<pcm.length/160;i++){
                if(i%100==0)check.run();
                System.arraycopy(pcm,i*160,block,0,160);
                if(MicroWakeWord.nativeProcessAudio(h,block))actual.add((i+1)*10);
            }
        }finally{MicroWakeWord.nativeDestroy(h);}
        parityChecks++;
        if(simulated.length!=actual.size()){parityDiffs++;throw new IllegalStateException("legacy_replay_divergence");}
        for(int i=0;i<simulated.length;i++)if(simulated[i]!=actual.get(i)){parityDiffs++;throw new IllegalStateException("legacy_replay_divergence");}
    }
    private static int[] joinGap(int[] a,int[] b,int gap){int[] x=new int[a.length+gap/10+b.length];Arrays.fill(x,-1);System.arraycopy(a,0,x,0,a.length);System.arraycopy(b,0,x,a.length+gap/10,b.length);return x;}
    String detail(){return rows.toString();}
    String summary(){
        StringBuilder o=new StringBuilder("analysis clips="+clipCount+" traces="+traceCalls+" cpu_ms="+traceCpu/1000000+" wall_ms="+traceWall/1000000+" speech_reset_checks="+resetChecks+" divergence="+resetDiffs+" legacy_parity_checks="+parityChecks+" parity_divergence="+parityDiffs+"\n");
        o.append("Latency from screen cue, not acoustic onset. Negative exposure short, no reliability claim. Gap retain is offline only.\n");
        for(Map.Entry<String,Signal> e:signal.entrySet()){Signal s=e.getValue();o.append("signal ").append(e.getKey()).append(" n=").append(s.n).append(" rms_L/R/mix=").append(f(s.l/s.n)).append("/").append(f(s.r/s.n)).append("/").append(f(s.m/s.n)).append(" corr=").append(f(s.c/s.n)).append(" mean_peak_lag_frames=").append(f(s.lag/s.n)).append(" clipped_frames=").append(s.clip).append("\n");}
        for(Map.Entry<String,Long> e:gainClips.entrySet())o.append("gain_clip ").append(e.getKey()).append(" samples=").append(e.getValue()).append("\n");
        for(Map.Entry<String,Stat> e:stats.entrySet()){
            Stat s=e.getValue();Collections.sort(s.delays);int median=s.delays.isEmpty()?-1:s.delays.get(s.delays.size()/2);
            o.append(e.getKey()).append(" n=").append(s.clips).append(" hit=").append(s.found).append("/").append(s.expected).append(" other=").append(s.other).append(" peak=").append(f(s.peak)).append(" cue_p50_ms=").append(median);
            if(s.negativeMs>0)o.append(" negative_s=").append(s.negativeMs/1000.0);o.append("\n");
        }
        return o.toString();
    }
    @Override public void close(){for(int i=0;i<handles.length;i++)if(handles[i]!=0){MicroWakeWord.nativeDestroy(handles[i]);handles[i]=0;}}
}
