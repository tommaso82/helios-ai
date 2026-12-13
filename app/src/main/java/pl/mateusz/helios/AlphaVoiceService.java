package pl.mateusz.helios;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.*;
import android.util.Log;
import java.util.concurrent.atomic.AtomicBoolean;

public final class AlphaVoiceService extends Service {
    private static final String CHANNEL="friday_alpha";
    static volatile boolean running;
    static volatile String status="Fermo";
    private static final Object WORKER_LOCK=new Object();
    private final AtomicBoolean manual=new AtomicBoolean();
    private volatile boolean stopped;
    private volatile WakeWordListener wake;
    private volatile GeminiLiveClient voice;
    private volatile ConversationController persistent;
    private Thread loop;
    private boolean trialMode;
    private PowerManager.WakeLock lock;
    @Override public void onCreate(){
        super.onCreate();
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Friday",NotificationManager.IMPORTANCE_LOW));
        startForeground(17,notification("Avvio assistente"));
        running=true;
        PowerManager pm=getSystemService(PowerManager.class);
        lock=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"helios:FridayAlpha");lock.setReferenceCounted(false);lock.acquire();
    }
    private Notification notification(String s){
        PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,AlphaActivity.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,AlphaVoiceService.class).setAction("stop"),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,CHANNEL).setContentTitle("Friday · Alpha").setContentText(s).setSmallIcon(R.drawable.ic_helios).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open).addAction(new Notification.Action.Builder(null,"Ferma",stop).build()).build();
    }
    private void state(String value){if(stopped)return;status=value;Log.i("HeliosAlpha",value);getSystemService(NotificationManager.class).notify(17,notification(value));}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        String action=intent==null?"":intent.getAction();
        if("stop".equals(action)){stopSelf();return START_NOT_STICKY;}
        if ("trial".equals(action)) {
            if (loop == null) {
                trialMode = true;
                loop = new Thread(() -> {
                    synchronized (WORKER_LOCK) { if (!stopped) runTrial(); }
                }, "friday-wake-trial");
                loop.start();
            }
            return START_NOT_STICKY;
        }
        if (trialMode) return START_NOT_STICKY;
        if(AlphaPrefs.key(this).isEmpty()){stopSelf();return START_NOT_STICKY;}
        if("talk".equals(action)){
            ConversationController p=persistent;
            if(voice!=null||(p!=null&&p.busy()))return START_NOT_STICKY;
            manual.set(true);WakeWordListener w=wake;if(w!=null&&p==null)w.stop();
        }
        else if(loop!=null){manual.set(false);ConversationController p=persistent;if(p!=null)p.invalidate("restart_requested");WakeWordListener w=wake;if(w!=null)w.stop();}
        if(loop==null){loop=new Thread(()->{synchronized(WORKER_LOCK){if(!stopped)work();}},"friday-voice");loop.start();}
        return START_NOT_STICKY;
    }
    private void runTrial() {
        String model = AlphaPrefs.wake(this);
        int source = AlphaPrefs.wakeSource(this);
        WakeTrial trial = new WakeTrial(line -> Log.i("HeliosAlpha", "trial " + line));
        String result = "Prova interrotta";
        try {
            WakeWordListener listener = new WakeWordListener();
            wake = listener;
            if (stopped) return;
            state("Prova locale · " + AlphaPrefs.wakeLabel(this) + " · "+WakeCaptureOptions.name(AlphaPrefs.wakeProfile(this))+" · src " + source);
            listener.listen(this, () -> {}, line -> Log.i("HeliosAlpha", "trial " + line),
                model, null, source, trial);
            result = trial.result();
        } catch (Exception | LinkageError error) {
            result = "Errore prova: " + error.getClass().getSimpleName();
        } finally {
            wake = null;
            String summary = AlphaPrefs.wakeLabel(this) + " · "+WakeCaptureOptions.name(AlphaPrefs.wakeProfile(this))+" · src " + source + " · " + result;
            AlphaPrefs.get(this).edit().putString("trial_result", summary).apply();
            Log.i("HeliosAlpha", "trial result " + summary);
            if (!stopped) stopSelf();
        }
    }
    private AssistClient.Listener sessionListener(){
        return new AssistClient.Listener(){
            public void onState(String value){state(value);}
            public void onEvent(String name,String detail){
                boolean include=java.util.Arrays.asList("gemini_connected","native_tool_start","native_tool","capture_policy",
                    "microphone_started","microphone_released","playback_completed","listen_cue","capture_end","audio_end",
                    "response_started","conversation_state","local_vad","server_vad","server_event","follow_up_quiet","no_response",
                    "ready","turn_policy").contains(name);
                Log.i("HeliosAlpha","session "+name+(include?" "+detail:""));
            }
        };
    }
    private void persistentWork() throws Exception{
        String selected=AlphaPrefs.wake(this);int source=AlphaPrefs.wakeSource(this);
        state("Avvio audio persistente · src "+source);
        Log.i("HeliosAlpha","persistent mode native wake_and_live_source="+source+" saved_legacy_live_source="+AlphaPrefs.liveSource(this));
        ConversationController controller=new ConversationController(this,sessionListener(),
            d->Log.i("HeliosAlpha","audio "+d),()->manual.getAndSet(false));
        persistent=controller;
        WakeWordListener w=new WakeWordListener();wake=w;
        if(stopped)w.stop();
        try{
            w.listenPersistent(this,()->state("Pronto · "+WakeOptions.label(selected)+" · persistente src "+source),
                d->Log.i("HeliosAlpha","wake "+d),selected,
                silenced->state(silenced?"Microfono silenziato da Android · src "+source:"Microfono disponibile · riarmo wake · src "+source),
                source,controller);
        }finally{
            controller.shutdown();wake=null;persistent=null;
        }
    }
    private void work(){
        AudioManager audio=(AudioManager)getSystemService(Context.AUDIO_SERVICE);
        while(!stopped){
            try{
                if(audio.isMicrophoneMute()){manual.set(false);state("Microfono disattivato");SystemClock.sleep(1200);continue;}
                if(AlphaPrefs.persistentAudio(this)&&AlphaPrefs.wakeProfile(this)==WakeCaptureOptions.NATIVE){
                    persistentWork();if(!stopped)SystemClock.sleep(200);continue;
                }
                boolean go=manual.getAndSet(false);
                String activation=go?"manual":"wake";
                if(!go){
                    WakeWordListener w=new WakeWordListener();wake=w;
                    if(stopped||manual.get())w.stop();
                    String selected=AlphaPrefs.wake(this);int source=AlphaPrefs.wakeSource(this);int profile=AlphaPrefs.wakeProfile(this);
                    state("Avvio wake · "+WakeCaptureOptions.name(profile)+" · src "+source);
                    go=w.listen(this,()->state("Pronto · "+AlphaPrefs.wakeLabel(this)+" · src "+source),d->Log.i("HeliosAlpha","wake "+d),selected,
                            silenced->state(silenced?"Microfono silenziato da Android · src "+source:profile==WakeCaptureOptions.LEGACY?"Pronto · "+AlphaPrefs.wakeLabel(this)+" · src "+source:"Microfono disponibile · riarmo wake · src "+source),source);
                    wake=null;
                    boolean requested=manual.getAndSet(false);
                    if(requested){activation="manual";go=true;}
                }
                if(stopped)break;
                if(!go){SystemClock.sleep(200);continue;}
                if(audio.isMicrophoneMute())continue;
                state("Attivato · "+activation+" · Gemini src "+AlphaPrefs.liveSource(this));
                GeminiLiveClient client=new GeminiLiveClient(this,AlphaPrefs.key(this),AlphaPrefs.model(this),sessionListener(),AlphaPrefs.timed(this));
                voice=client;if(stopped)client.cancel();client.run();voice=null;
                SystemClock.sleep(400);
            }catch(Exception|LinkageError e){wake=null;voice=null;state("Errore · "+e.getClass().getSimpleName()+" · wake src "+AlphaPrefs.wakeSource(this)+" / Gemini src "+AlphaPrefs.liveSource(this));SystemClock.sleep(2000);}
        }
    }
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public void onDestroy(){
        stopped=true;running=false;status="Fermo";
        ConversationController p=persistent;if(p!=null)p.invalidate("service_stop");
        WakeWordListener w=wake;if(w!=null)w.stop();GeminiLiveClient v=voice;if(v!=null)v.cancel();
        if(lock!=null&&lock.isHeld())lock.release();
        stopForeground(true);super.onDestroy();
    }
}
