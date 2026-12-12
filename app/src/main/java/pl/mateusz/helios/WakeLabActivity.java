package pl.mateusz.helios;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.*;
import android.media.audiofx.AcousticEchoCanceler;
import android.os.*;
import android.view.WindowManager;
import android.widget.*;
import java.util.*;
import java.nio.*;
import java.io.*;

public final class WakeLabActivity extends Activity {
    private static final int RATE=48000, BLOCK=960, CUE=3500;
    private static final int PERMISSION=41;
    private TextView status,cue;
    private Button core,profiles,stop,show;
    private volatile boolean cancelled, running, resumed;
    private volatile boolean muteChanged;
    private volatile String captureFault, route;
    private volatile long lastRead;
    private volatile boolean policyReady;
    private final BroadcastReceiver muteReceiver=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){if(running)muteChanged=true;}
    };
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);layout.setPadding(8,4,8,4);
        status=new TextView(this);status.setTextSize(13);status.setText("Ferma Friday prima del test. Google rimane attivo. Solo microfono locale.");
        cue=new TextView(this);cue.setTextSize(25);cue.setGravity(android.view.Gravity.CENTER);cue.setText("Friday Wake Lab");
        layout.addView(status);layout.addView(cue);
        core=button(layout,"1. Suite voce (20 Friday / 10 Nabu / 5 coppie / 60s negativi)",()->start(false));
        profiles=button(layout,"2. Sorgenti e AEC (5 richiami per profilo)",()->start(true));
        stop=button(layout,"Annulla",()->{cancelled=true;setStatus("Annullamento...");});stop.setEnabled(false);
        show=button(layout,"Ultimo report",()->displayReport());
        ScrollView s=new ScrollView(this);s.addView(layout);setContentView(s);
        registerReceiver(muteReceiver,new IntentFilter(AudioManager.ACTION_MICROPHONE_MUTE_CHANGED));
    }
    private Button button(LinearLayout l,String text,Runnable r){Button b=new Button(this);b.setText(text);b.setTextSize(12);b.setOnClickListener(v->r.run());l.addView(b);return b;}
    @Override protected void onResume(){super.onResume();resumed=true;}
    @Override protected void onPause(){resumed=false;cancelled=true;super.onPause();}
    @Override protected void onDestroy(){cancelled=true;unregisterReceiver(muteReceiver);super.onDestroy();}
    private void setStatus(String s){runOnUiThread(()->status.setText(s));}
    private void setCue(String s){runOnUiThread(()->cue.setText(s));}
    private void check(){if(cancelled||!resumed||muteChanged)throw new IllegalStateException("cancelled_or_mute_transition");}
    private void start(boolean compare){
        if(running||!resumed)return;
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},PERMISSION);return;
        }
        cancelled=false;muteChanged=false;running=true;
        core.setEnabled(false);profiles.setEnabled(false);show.setEnabled(false);stop.setEnabled(true);
        new Thread(()->runSuite(compare),"wake-lab-suite").start();
    }
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){
        super.onRequestPermissionsResult(r,p,g);
        if(r==PERMISSION)setStatus("Premi nuovamente il test dopo aver autorizzato il microfono.");
    }
    private void runSuite(boolean compare){
        StringBuilder meta=new StringBuilder("FRIDAY_WAKE_LAB v1\nmode="+(compare?"profiles":"core")+"\n");
        WakeLabAnalysis a=null;
        try{
            a=new WakeLabAnalysis(this,this::check);
            boolean complete=true;
            if(compare){
                for(int source:new int[]{7,1,6,9})complete &= stage(a,meta,"friday",source,false,5,7,false,false,true);
                complete &= stage(a,meta,"friday",7,true,5,7,false,false,true);
            }else{
                complete &= stage(a,meta,"friday",7,false,20,7,false,false,false);
                complete &= stage(a,meta,"nabu",7,false,10,7,false,false,false);
                complete &= stage(a,meta,"friday",7,false,5,10,true,false,false);
                complete &= stage(a,meta,"negative",7,false,4,15,false,true,false);
            }
            check();meta.append("suite_complete=").append(complete).append("\n");
        }catch(Exception|LinkageError e){meta.append("suite_complete=false reason=").append(e.getClass().getSimpleName()).append(" ").append(e.getMessage()).append("\n");}
        finally{
            try{
                if(a!=null){meta.append(a.summary());write("wake-lab-detail.tsv",a.detail());}
                write("wake-lab-report.txt",meta.toString());
                android.util.Log.i("FridayWakeLab","REPORT_READY "+(compare?"profiles":"core"));
                setStatus("Report disponibile. Nessun PCM salvato. Puoi riavviare Friday.");
                setCue("FINE");
            }catch(Exception e){setStatus("Errore salvataggio: "+e);}
            if(a!=null)a.close();
            running=false;
            runOnUiThread(()->{core.setEnabled(true);profiles.setEnabled(true);show.setEnabled(true);stop.setEnabled(false);});
        }
    }
    private void write(String name,String s)throws IOException{
        File tmp=new File(getFilesDir(),name+".tmp"),dst=new File(getFilesDir(),name);
        try(FileOutputStream f=new FileOutputStream(tmp)){f.write(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
        if(!tmp.renameTo(dst))throw new IOException("report rename");
    }
    private void displayReport(){
        try{
            ByteArrayOutputStream o=new ByteArrayOutputStream();try(InputStream in=openFileInput("wake-lab-report.txt")){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)o.write(b,0,n);}
            new android.app.AlertDialog.Builder(this).setTitle("Report (anche via adb run-as)").setMessage(o.toString("UTF-8")).setPositiveButton("OK",null).show();
        }catch(IOException e){setStatus("Nessun report ancora.");}
    }
    private boolean stage(WakeLabAnalysis a,StringBuilder meta,String kind,int source,boolean off,int n,int seconds,boolean pair,boolean negative,boolean profile){
        check();String tag=kind+"_s"+source+(off?"_off":"_auto")+(pair?"_pair":"")+(profile?"_profile":"");
        ArrayList<short[]> clips=new ArrayList<>(n);
        try{
            capture(meta,tag,kind,source,off,n,seconds,pair,negative,clips);
            check();setCue("ANALISI");setStatus(tag+": analisi locale");
            meta.append("memory_before_analysis ").append(tag).append(" pss_kb=").append(Debug.getPss()).append("\n");
            for(int i=0;i<clips.size();i++){check();a.clip(tag,kind,clips.get(i),CUE,pair?secondCue(i):-1,negative,profile,i);clips.set(i,null);}
            meta.append("stage=").append(tag).append(" complete=").append(n).append(" pss_kb=").append(Debug.getPss()).append("\n");
            return true;
        }catch(Exception e){
            meta.append("stage=").append(tag).append(" INCOMPLETE captured=").append(clips.size()).append(" reason=").append(e.getMessage()).append("\n");
            if(cancelled||muteChanged||!resumed)throw new IllegalStateException("cancelled_or_mute_transition",e);
            if(e.getMessage()!=null&&(e.getMessage().contains("divergence")||e.getMessage().startsWith("native_")||e.getMessage().equals("inference_count")))throw new IllegalStateException("analysis_invariant_failed",e);
            return false;
        }finally{clips.clear();}
    }
    private void capture(StringBuilder meta,String tag,String kind,int source,boolean off,int n,int seconds,boolean pair,boolean negative,ArrayList<short[]> clips)throws Exception{
        AudioManager am=(AudioManager)getSystemService(AUDIO_SERVICE);
        if(am.isMicrophoneMute())throw new IllegalStateException("microphone_muted");
        int mask=AudioFormat.CHANNEL_IN_STEREO;
        int min=AudioRecord.getMinBufferSize(RATE,mask,AudioFormat.ENCODING_PCM_16BIT);
        if(min<=0)throw new IllegalStateException("unsupported_format");
        AudioRecord r=new AudioRecord(source,RATE,mask,AudioFormat.ENCODING_PCM_16BIT,Math.max(38400,min*5));
        AcousticEchoCanceler effect=null;boolean restore=false,original=false;
        Thread control=null;java.util.concurrent.atomic.AtomicBoolean done=new java.util.concurrent.atomic.AtomicBoolean(false);
        captureFault=null;route=null;policyReady=false;
        int shortReads=0,zeros=0,tsOk=0,tsRejected=0,tsExceptions=0,tsAccepted=0,tsAnchored=0;
        TreeMap<Integer,Integer> tsStatus=new TreeMap<>();
        long maxDrift=0,framePosition=0,nextTs=0;
        double minRate=Double.POSITIVE_INFINITY,maxRate=0;
        WakeCaptureClock clock=new WakeCaptureClock(RATE);
        AudioTimestamp stamp=new AudioTimestamp();
        try{
            if(r.getState()!=AudioRecord.STATE_INITIALIZED||r.getAudioSource()!=source||r.getSampleRate()!=RATE||r.getChannelCount()!=2||r.getAudioFormat()!=AudioFormat.ENCODING_PCM_16BIT)throw new IllegalStateException("format_mismatch");
            boolean preferred=false;for(AudioDeviceInfo d:am.getDevices(AudioManager.GET_DEVICES_INPUTS))if(d.getType()==AudioDeviceInfo.TYPE_BUILTIN_MIC){preferred=r.setPreferredDevice(d);break;}
            if(off){
                if(!AcousticEchoCanceler.isAvailable())throw new IllegalStateException("AEC_unavailable");
                effect=AcousticEchoCanceler.create(r.getAudioSessionId());
                if(effect==null||!effect.hasControl())throw new IllegalStateException("AEC_no_control");
                original=effect.getEnabled();restore=true;
                if(effect.setEnabled(false)!=AudioEffectSuccess()||effect.getEnabled())throw new IllegalStateException("AEC_disable_failed");
            }
            check();r.startRecording();
            if(r.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException("not_recording");
            lastRead=System.nanoTime();final long start=lastRead;
            control=new Thread(()->{
                try{
                    while(!done.get()){
                        if(cancelled||muteChanged||!resumed||am.isMicrophoneMute()){captureFault="mute_or_cancel";break;}
                        String policy=WakeWordListener.clientSilenced(r), rr=WakeWordListener.routed(r);
                        if("true".equals(policy)){captureFault="policy_silenced";break;}
                        if("false".equals(policy)&&!rr.equals("none")&&!rr.equals("?")){
                            if(route!=null&&!route.equals(rr)){captureFault="route_changed";break;}
                            route=rr;policyReady=true;
                        }else if(policyReady||System.nanoTime()-start>2_000_000_000L){captureFault="policy_or_route_unknown";break;}
                        if(System.nanoTime()-lastRead>2_000_000_000L){captureFault="read_watchdog";break;}
                        Thread.sleep(100);
                    }
                }catch(Exception e){if(!done.get())captureFault="control_"+e.getClass().getSimpleName();}
                finally{if(!done.get()&&captureFault!=null)try{r.stop();}catch(RuntimeException ignored){}}
            },"wake-lab-policy");control.start();
            try{android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);}catch(Exception ignored){}
            ByteBuffer direct=ByteBuffer.allocateDirect(BLOCK*4).order(ByteOrder.nativeOrder());ShortBuffer sb=direct.asShortBuffer();
            short[] block=new short[BLOCK*2];
            setStatus(tag+" — preparazione");setCue("ATTENDI");
            // Discard the first second, including HAL startup burst; no unknown-policy PCM is retained.
            long discarded=0;
            while(discarded<RATE||!policyReady){
                check();if(captureFault!=null)throw new IllegalStateException(captureFault);
                direct.clear();int b=r.read(direct,BLOCK*4,AudioRecord.READ_BLOCKING);
                if(b<0||b>BLOCK*4||b%4!=0)throw new IllegalStateException("startup_read_"+b);
                if(b==0){Thread.sleep(5);continue;}lastRead=System.nanoTime();discarded+=b/4;framePosition+=b/4;
                if(lastRead-start>3_000_000_000L&&!policyReady)throw new IllegalStateException("startup_policy_timeout");
            }
            if(off&&(!effect.hasControl()||effect.getEnabled()))throw new IllegalStateException("AEC_off_not_retained");
            meta.append("capture=").append(tag).append(" session=").append(r.getAudioSessionId()).append(" actual=").append(r.getSampleRate()).append("/").append(r.getChannelCount()).append(" preferred=").append(preferred).append(" buffer_frames=").append(r.getBufferSizeInFrames()).append(" route=").append(route).append(" active=").append(WakeWordListener.activeRecordings(this)).append("\n");
            try{AudioRecordingConfiguration cfg=r.getActiveRecordingConfiguration();if(cfg!=null){
                meta.append("effects ").append(tag).append(" client=");for(android.media.audiofx.AudioEffect.Descriptor d:cfg.getClientEffects())meta.append(d.name).append(";");
                meta.append(" stream=");for(android.media.audiofx.AudioEffect.Descriptor d:cfg.getEffects())meta.append(d.name).append(";");meta.append("\n");
            }}catch(RuntimeException ignored){}
            try{for(MicrophoneInfo m:r.getActiveMicrophones())meta.append("microphone ").append(tag).append(" id=").append(m.getDescription()).append(" group=").append(m.getGroup()).append(" index=").append(m.getIndexInTheGroup()).append(" mapping=").append(m.getChannelMapping()).append("\n");}catch(Exception ignored){}
            for(int trial=0;trial<n;trial++){
                check();if(captureFault!=null)throw new IllegalStateException(captureFault);
                short[] pcm=new short[seconds*RATE*2];int pos=0,phase=-1;long clipStart=System.nanoTime();
                setStatus(tag+" "+(trial+1)+"/"+n);
                while(pos<pcm.length){
                    check();if(captureFault!=null)throw new IllegalStateException(captureFault);
                    int ms=pos/2*1000/RATE;
                    int nextPhase=negative?0:ms<CUE?Math.min(3,ms/1000):pair&&ms>=secondCue(trial)?6:ms>=CUE+(pair?1000:2500)?5:4;
                    if(nextPhase!=phase){phase=nextPhase;
                        if(negative)setCue(trial<2?"SILENZIO":"PARLA NORMALE (no wake word)");
                        else if(phase<=3)setCue("Attendi "+Math.max(1,4-phase));
                        else if(phase==4||phase==6)setCue(kind.equals("nabu")?"OKAY NABU — ORA":"HEY FRIDAY — ORA");
                        else setCue("Silenzio");
                    }
                    direct.clear();int bytes=r.read(direct,Math.min(BLOCK*4,(pcm.length-pos)*2),AudioRecord.READ_BLOCKING);
                    long now=System.nanoTime();
                    if(bytes<0||bytes%4!=0||bytes>BLOCK*4||bytes/2>pcm.length-pos)throw new IllegalStateException("read_"+bytes);
                    if(bytes==0){zeros++;Thread.sleep(5);continue;}
                    lastRead=now;
                    if(bytes!=BLOCK*4)shortReads++;
                    sb.position(0);sb.get(block,0,bytes/2);System.arraycopy(block,0,pcm,pos,bytes/2);pos+=bytes/2;
                    if(now>=nextTs){
                        nextTs=now+250_000_000L;
                        try{
                            int rc=r.getTimestamp(stamp,AudioTimestamp.TIMEBASE_MONOTONIC);tsStatus.put(rc,tsStatus.getOrDefault(rc,0)+1);
                            if(rc==AudioRecord.SUCCESS){tsOk++;if(clock.update(stamp.framePosition,stamp.nanoTime,now)){tsAccepted++;maxDrift=Math.max(maxDrift,Math.abs(clock.driftNs()));}else tsRejected++;}
                        }catch(RuntimeException e){tsExceptions++;}
                    }
                    if(clock.anchored(framePosition,now))tsAnchored++;
                    framePosition+=bytes/4;
                    if(pos>=RATE*4&&now-clipStart>0&&pos/2*1e9/(now-clipStart)>RATE*1.5)throw new IllegalStateException("sample_flood");
                }
                check();if(captureFault!=null)throw new IllegalStateException(captureFault);
                long clipEnd=System.nanoTime();
                if(am.isMicrophoneMute()||!"false".equals(WakeWordListener.clientSilenced(r))||!WakeWordListener.routed(r).equals(route))throw new IllegalStateException("end_policy_or_route_invalid");
                double rate=seconds*RATE*1e9/(clipEnd-clipStart);
                if(Math.abs(rate/RATE-1)>.05)throw new IllegalStateException("clip_rate_mismatch "+Math.round(rate));
                if(off&&(!effect.hasControl()||effect.getEnabled()))throw new IllegalStateException("AEC_changed");
                minRate=Math.min(minRate,rate);maxRate=Math.max(maxRate,rate);clips.add(pcm);
            }
            meta.append("capture_end=").append(tag).append(" rate_min=").append(Math.round(minRate)).append(" rate_max=").append(Math.round(maxRate)).append(" short_reads=").append(shortReads).append(" zero_reads=").append(zeros).append(" timestamp_status=").append(tsStatus).append(" timestamp_success=").append(tsOk).append(" accepted=").append(tsAccepted).append(" rejected=").append(tsRejected).append(" exceptions=").append(tsExceptions).append(" anchored_blocks=").append(tsAnchored).append(" max_drift_us=").append(maxDrift/1000).append(" end_active=").append(WakeWordListener.activeRecordings(this)).append("\n");
        }finally{
            done.set(true);
            try{r.stop();}catch(RuntimeException ignored){}
            if(control!=null){control.interrupt();try{control.join(1500);}catch(InterruptedException ignored){}}
            if(effect!=null){try{if(restore&&effect.hasControl())effect.setEnabled(original);}catch(RuntimeException ignored){}finally{effect.release();}}
            r.release();
            try{android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);}catch(Exception ignored){}
        }
    }
    private static int AudioEffectSuccess(){return android.media.audiofx.AudioEffect.SUCCESS;}
    private static int secondCue(int trial){return CUE+new int[]{1500,2000,2500,3000,3500}[trial%5];}
}
