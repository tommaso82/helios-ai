package pl.mateusz.helios.probe;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.view.KeyEvent;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.os.*;
import android.provider.Settings;
import android.widget.*;
import android.util.Log;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public final class ProbeActivity extends Activity {
    private static final String TAG="HeliosProbe";
    private static final String CORE="com.google.assistant.core";
    private static final String MEDIA="com.google.android.apps.mediashell";
    private static final String OEM="com.google.assistant.oemapp";
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final ArrayList<ServiceConnection> bound=new ArrayList<>();
    private TextView output;
    private Button start, alarmTest, volumeTest;
    private IBinder coreBinder, mediaBinder;
    private NativeEvents eventsCallback;
    private final Map<Long,String> pending=new HashMap<>();
    private List<TimedProtocol.Event> alarms=Collections.emptyList(),timers=Collections.emptyList();
    private long alarmSnapshot=-1,timerSnapshot=-1,listRequest=-1;
    private boolean readingEvents;
    private long eventWindow;
    private Button listButton,stopButton,alarmManage,timerManage;
    private boolean alarmSubmitted;
    private static final String CORE_DESC="com.google.assistant.libs.IAssistantUiClient";
    private final StringBuilder report=new StringBuilder();
    private int generation;
    private boolean destroyed;
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout l=new LinearLayout(this); l.setOrientation(1); l.setPadding(12,8,12,8);
        LinearLayout top=new LinearLayout(this); l.addView(top);
        start=button(top,"Diagnostica",v->run());
        Button copy=button(top,"Copia report",v->((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Helios Probe",report.toString())));
        button(top,"Orologio Google",v->openClock());
        LinearLayout actions=new LinearLayout(this); l.addView(actions);
        alarmTest=button(actions,"Sveglia prova",v->chooseAlarm());
        volumeTest=button(actions,"Test volumi",v->testVolumes());
        listButton=button(actions,"Leggi eventi",v->readEvents());
        stopButton=button(actions,"Stop suoneria",v->confirmStop());
        LinearLayout management=new LinearLayout(this);l.addView(management);
        alarmManage=button(management,"Gestisci sveglie",v->chooseEvent(true));
        timerManage=button(management,"Gestisci timer",v->chooseEvent(false));
        button(management,"Stato media",v->mediaState());
        LinearLayout playback=new LinearLayout(this);l.addView(playback);
        button(playback,"Prec.",v->mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        button(playback,"Pausa",v->mediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE));
        button(playback,"Riprendi",v->mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY));
        button(playback,"Succ.",v->mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT));
        button(playback,"Stop",v->mediaKey(KeyEvent.KEYCODE_MEDIA_STOP));
        alarmTest.setEnabled(false); volumeTest.setEnabled(false);
        ScrollView s=new ScrollView(this); output=new TextView(this); output.setTextSize(13); output.setTextIsSelectable(true); s.addView(output); l.addView(s,new LinearLayout.LayoutParams(-1,0,1)); setContentView(l);
        run();
    }
    private void line(int g,String s) { if(destroyed || g!=generation)return; report.append(s).append('\n'); output.setText(report.toString()); Log.i(TAG,s);
        try(FileOutputStream f=openFileOutput("probe.txt",MODE_PRIVATE)){ f.write(report.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)); }catch(IOException e){Log.e(TAG,"report",e);}
    }
    private void clearBindings(){for(ServiceConnection c:bound)try{unbindService(c);}catch(Exception ignored){} bound.clear();}
    private void run() {
        clearBindings(); if(eventsCallback!=null){eventsCallback.detach();eventsCallback=null;} coreBinder=null;mediaBinder=null;
        pending.clear();alarms=Collections.emptyList();timers=Collections.emptyList();alarmSnapshot=timerSnapshot=-1;readingEvents=false;listRequest=-1;eventWindow=0;
        final int g=++generation; report.setLength(0); start.setEnabled(false); alarmTest.setEnabled(false); volumeTest.setEnabled(false); refreshControls();
        line(g,"Helios Bridge Probe v0.3 | Android "+Build.VERSION.RELEASE+" | UID "+android.os.Process.myUid());
        try {AudioManager a=(AudioManager)getSystemService(AUDIO_SERVICE);
            line(g,"Android media="+a.getStreamVolume(AudioManager.STREAM_MUSIC)+"/"+a.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            line(g,"Android alarm="+a.getStreamVolume(AudioManager.STREAM_ALARM)+"/"+a.getStreamMaxVolume(AudioManager.STREAM_ALARM));
            line(g,"Android mic mute="+a.isMicrophoneMute());
            line(g,"Android brightness="+Settings.System.getInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,-1));
        }catch(Exception e){line(g,"Android readings: "+e);}
        probe(g,CORE,CORE+".AssistantCoreService",null,"com.google.assistant.libs.IAssistantUiClient",new int[]{23,17,14,15},new String[]{"volume A","volume B","brightness integer","brightness double"});
        probe(g,MEDIA,"com.google.assistant.AssistantService",null,"com.google.assistant.IAssistantService",new int[]{5},new String[]{"hotword enabled (0/1)"});
        probe(g,MEDIA,"com.google.android.apps.cast.manager.CastManagerService",null,null,null,null);
        probe(g,MEDIA,"com.google.android.apps.cast.manager.RemoteControlManagerService",null,null,null,null);
        probe(g,OEM,OEM+".ScoriaAssistantOemService","com.google.assistant.START_OEM_SERVICE","com.google.assistant.IAssistantOemService",new int[]{14,11},new String[]{"max output volume","mic sensitivity"});
        probe(g,OEM,OEM+".ScoriaAssistantOemAccessoryService","com.google.assistant.START_OEM_ACCESSORY_SERVICE","com.google.assistant.IAssistantOemAccessoryService",new int[]{6},new String[]{"base LED on (0/1)"});
        ui.postDelayed(()->{if(g==generation&&!destroyed){line(g,"END diagnostics (services retained until close)"); start.setEnabled(true);}},15000);
    }
    private void probe(int g,String pkg,String cls,String action,String expected,int[] codes,String[] labels){
        ComponentName name=new ComponentName(pkg,cls);
        final String shortName=cls.substring(cls.lastIndexOf('.')+1);
        try {ServiceInfo s=getPackageManager().getServiceInfo(name,0); line(g,shortName+" exported="+s.exported+" permission="+s.permission);}
        catch(Exception e){line(g,shortName+" metadata: "+e);return;}
        Intent i=new Intent().setComponent(name); if(action!=null)i.setAction(action);
        final boolean[] done={false};
        ServiceConnection c=new ServiceConnection(){
            @Override public void onServiceConnected(ComponentName n,IBinder b){if(done[0])return; done[0]=true;
                if(CORE.equals(pkg)&&g==generation){coreBinder=b; alarmTest.setEnabled(!alarmSubmitted); volumeTest.setEnabled(true);}
                if("com.google.assistant.AssistantService".equals(cls)&&g==generation)mediaBinder=b;
                refreshControls();
                worker.execute(()->{
                    try {
                        String descriptor=b.getInterfaceDescriptor();
                        ui.post(()->line(g,shortName+" CONNECTED descriptor="+descriptor));
                        if(codes!=null && expected.equals(descriptor)){
                            for(int j=0;j<codes.length;j++){
                                final int code=codes[j]; final String label=labels[j]; String result;
                                try{result=read(b,descriptor,code,expected.equals("com.google.assistant.libs.IAssistantUiClient")&&code==15);}
                                catch(Exception e){result=e.getClass().getSimpleName()+": "+e.getMessage();}
                                final String value=result;ui.post(()->line(g,shortName+" "+label+" = "+value));
                            }
                        } else if(codes!=null)ui.post(()->line(g,shortName+" descriptor mismatch; no calls"));
                    }catch(Exception e){ui.post(()->line(g,shortName+" descriptor: "+e));}
                });
            }
            @Override public void onServiceDisconnected(ComponentName n){if(CORE.equals(pkg)&&g==generation){coreBinder=null; alarmTest.setEnabled(false); volumeTest.setEnabled(false);} if("com.google.assistant.AssistantService".equals(cls)&&g==generation)mediaBinder=null; refreshControls(); line(g,shortName+" disconnected");}
            @Override public void onNullBinding(ComponentName n){done[0]=true;line(g,shortName+" NULL binding");}
            @Override public void onBindingDied(ComponentName n){done[0]=true;if(CORE.equals(pkg)&&g==generation){coreBinder=null; alarmTest.setEnabled(false); volumeTest.setEnabled(false);} if("com.google.assistant.AssistantService".equals(cls)&&g==generation)mediaBinder=null; refreshControls(); line(g,shortName+" binding died");}
        };
        try {boolean ok=bindService(i,c,BIND_AUTO_CREATE);line(g,shortName+" bind="+ok);if(ok){bound.add(c);ui.postDelayed(()->{if(!done[0] && g==generation)line(g,shortName+" connection timeout");},7000);}}
        catch(Exception e){line(g,shortName+" bind exception: "+e);}
    }
    private static String read(IBinder b,String descriptor,int code,boolean decimal)throws RemoteException{
        Parcel data=Parcel.obtain(),reply=Parcel.obtain();
        try {data.writeInterfaceToken(descriptor); if(!b.transact(code,data,reply,0))return "transaction not handled";reply.readException();return decimal?Double.toString(reply.readDouble()):Integer.toString(reply.readInt());}
        finally{data.recycle();reply.recycle();}
    }

    private Button button(LinearLayout row,String label,android.view.View.OnClickListener listener){
        Button b=new Button(this); b.setText(label); b.setTextSize(12); b.setAllCaps(false); b.setOnClickListener(listener);
        row.addView(b,new LinearLayout.LayoutParams(0,-2,1)); return b;
    }
    private void openClock(){
        try{startActivity(new Intent("launch_quartz_action").setClassName("com.google.assistant.launcher","com.google.assistant.surfaces.clock.launcher.AssistantLauncherActivity"));}
        catch(Exception e){line(generation,"Open clock: "+e);}
    }
    private void chooseAlarm(){
        if(coreBinder==null||alarmSubmitted)return;
        ZonedDateTime suggested=ZonedDateTime.now().plusMinutes(10);
        new TimePickerDialog(this,(view,hour,minute)->{
            ZonedDateTime now=ZonedDateTime.now();
            ZonedDateTime target=now.withHour(hour).withMinute(minute).withSecond(0).withNano(0);
            if(!target.isAfter(now))target=target.plusDays(1);
            final ZonedDateTime when=target;
            new AlertDialog.Builder(this).setTitle("Crea una sola sveglia di prova")
              .setMessage(when.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm z"))+"\nLa sveglia e' reale. Controllala ed eliminala manualmente nel quadrante Google dopo la prova. Non verranno toccate le sveglie esistenti.")
              .setNegativeButton("Annulla",null).setPositiveButton("Invia",(d,w)->sendAlarm(when)).show();
        },suggested.getHour(),suggested.getMinute(),true).show();
    }
    private void sendAlarm(ZonedDateTime when){
        final IBinder b=coreBinder; if(b==null||alarmSubmitted)return;
        alarmSubmitted=true; alarmTest.setEnabled(false);
        final long id=nextId();
        dispatch("ALARM CREATE "+when,id,alarmRequest(when,id));
    }
    private interface ParcelWriter{void write(Parcel p);}
    private static void callCore(IBinder b,int code,ParcelWriter writer)throws RemoteException{
        if(!CORE_DESC.equals(b.getInterfaceDescriptor()))throw new RemoteException("Wrong descriptor");
        Parcel data=Parcel.obtain(),reply=Parcel.obtain();
        try{data.writeInterfaceToken(CORE_DESC);writer.write(data);
            if(!b.transact(code,data,reply,0))throw new RemoteException("Unhandled transaction "+code);
            reply.readException();
        }finally{data.recycle();reply.recycle();}
    }
    private static void varint(ByteArrayOutputStream o,long n){while((n&~127L)!=0){o.write((int)(n&127)|128);n>>>=7;}o.write((int)n);}
    private static void number(ByteArrayOutputStream o,int field,long n){varint(o,field*8L);varint(o,n);}
    private static void bytes(ByteArrayOutputStream o,int field,byte[] b){varint(o,field*8L+2);varint(o,b.length);o.write(b,0,b.length);}
    // Schema reconstructed independently in launcher and core; no copied Google code.
    private static byte[] alarmRequest(ZonedDateTime t,long id){
        ByteArrayOutputStream date=new ByteArrayOutputStream(),time=new ByteArrayOutputStream(),alarm=new ByteArrayOutputStream(),operation=new ByteArrayOutputStream(),request=new ByteArrayOutputStream(),rid=new ByteArrayOutputStream();
        number(date,1,t.getYear());number(date,2,t.getMonthValue());number(date,3,t.getDayOfMonth());
        number(time,1,t.getHour());number(time,2,t.getMinute());
        bytes(alarm,2,time.toByteArray());bytes(alarm,3,date.toByteArray());
        bytes(operation,5,alarm.toByteArray());number(rid,1,id);
        bytes(request,1,rid.toByteArray());bytes(request,23,operation.toByteArray());return request.toByteArray();
    }
    private static String hex(byte[] data){StringBuilder s=new StringBuilder();for(byte b:data)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    private void testVolumes(){
        final IBinder b=coreBinder;if(b==null)return;
        new AlertDialog.Builder(this).setTitle("Test reversibile dei volumi")
          .setMessage("Riduce di 5 punti il volume multimedia e sveglia, uno alla volta, poi ripristina i valori originali. Non eseguire durante una sveglia.")
          .setNegativeButton("Annulla",null).setPositiveButton("Esegui",(d,w)->{
            final int g=generation;volumeTest.setEnabled(false);worker.execute(()->{
                volumeOne(g,b,AudioManager.STREAM_MUSIC,23,22,false,true,"MEDIA");
                volumeOne(g,b,AudioManager.STREAM_ALARM,17,16,true,false,"ALARM");
                ui.post(()->{if(g==generation&&!destroyed)volumeTest.setEnabled(coreBinder!=null);});
            });
          }).show();
    }
    private void volumeOne(int g,IBinder b,int stream,int getter,int setter,boolean flag1,boolean flag2,String name){
        AudioManager audio=(AudioManager)getSystemService(AUDIO_SERVICE);int old=-1;boolean attempted=false;String msg;
        try{
            if(audio.isStreamMute(stream)){ui.post(()->line(g,name+" skip: muted"));return;}
            old=Integer.parseInt(read(b,CORE_DESC,getter,false));
            if(old<6||old>100){ui.post(()->line(g,name+" skip: no safe decrease"));return;}
            final int target=old-5; attempted=true;
            callCore(b,setter,p->{p.writeInt(target);p.writeInt(flag1?1:0);p.writeInt(flag2?1:0);});
            Thread.sleep(250);
            String after=read(b,CORE_DESC,getter,false);
            msg=name+" before="+old+" requested="+target+" native="+after+" Android="+audio.getStreamVolume(stream)+" (write test)";
        }catch(Exception e){msg=name+" test error: "+e;}
        finally{
            if(attempted && old>=0){final int original=old;
                try{
                    callCore(b,setter,p->{p.writeInt(original);p.writeInt(flag1?1:0);p.writeInt(flag2?1:0);});
                    String restored=read(b,CORE_DESC,getter,false);
                    ui.post(()->line(g,name+" restored="+restored+" expected="+original));
                }catch(Exception e){ui.post(()->line(g,name+" RESTORE FAILED; set manually to "+original+" : "+e));}
            }
        }
        final String result=msg;ui.post(()->line(g,result));
    }
    private void mediaKey(int code){
        final int g=generation;
        try{AudioManager audio=(AudioManager)getSystemService(AUDIO_SERVICE);
            if(code==KeyEvent.KEYCODE_MEDIA_PAUSE&&!audio.isMusicActive()){line(g,"MEDIA pause skipped: no active music detected");return;}
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,code));
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,code));
            line(g,"MEDIA key="+code+" dispatched through Android; verify actual playback");
        }catch(Exception e){line(g,"MEDIA error "+e);}
    }

    private long lastId;
    private long nextId(){return lastId=Math.max(System.currentTimeMillis(),lastId+1);}
    private void refreshControls(){
        boolean ready=coreBinder!=null&&mediaBinder!=null;
        if(listButton!=null)listButton.setEnabled(ready&&!readingEvents);
        if(stopButton!=null)stopButton.setEnabled(coreBinder!=null);
        if(alarmManage!=null)alarmManage.setEnabled(ready&&!alarms.isEmpty()&&fresh(alarmSnapshot));
        if(timerManage!=null)timerManage.setEnabled(ready&&!timers.isEmpty()&&fresh(timerSnapshot));
    }
    private static boolean fresh(long t){return t>=0&&SystemClock.elapsedRealtime()-t<=60000;}
    private void readEvents(){
        if(coreBinder==null||mediaBinder==null||readingEvents)return;
        alarms=Collections.emptyList();timers=Collections.emptyList();alarmSnapshot=timerSnapshot=-1;
        readingEvents=true;listRequest=nextId();refreshControls();dispatch("LIST",listRequest,TimedProtocol.list(listRequest));
    }
    private void confirmStop(){
        if(coreBinder==null)return;
        new AlertDialog.Builder(this).setTitle("Ferma suoneria")
          .setMessage("Invia Stop al motore originale. Usalo solo se sta suonando la sveglia o il timer di prova.")
          .setNegativeButton("Annulla",null).setPositiveButton("Stop",(d,w)->{long id=nextId();dispatch("STOP RINGING",id,TimedProtocol.stop(id));}).show();
    }
    private void dispatch(String operation,long id,byte[] payload){
        final IBinder core=coreBinder,media=mediaBinder;final int g=generation;
        if(core==null){line(g,"Not connected: "+operation);return;}
        pending.put(id,operation);eventWindow=SystemClock.elapsedRealtime()+15000;
        line(g,operation+" request="+id);
        worker.execute(()->{
            // Register only MediaShell's multi-client callback, not the original UI's exclusive callback.
            if(media!=null)try{
                NativeEvents cb=NativeEvents.attach(media,bytes->ui.post(()->handleEvent(g,bytes)));
                cb.captureFor(15000);
                ui.post(()->{if(g==generation&&!destroyed){eventsCallback=cb;eventWindow=SystemClock.elapsedRealtime()+15000;line(g,"MediaShell callback ready");}else cb.detach();});
            }catch(Exception e){ui.post(()->line(g,"Callback registration failed: "+e));}
            try{callCore(core,5,p->p.writeByteArray(payload));ui.post(()->line(g,operation+" Binder accepted; awaiting native result"));}
            catch(Exception e){ui.post(()->line(g,operation+" Binder error; outcome unknown: "+e));}
        });
        ui.postDelayed(()->{if(g!=generation||destroyed)return;
            String unfinished=pending.remove(id);if(unfinished!=null)line(g,unfinished+" NO correlated result after 15s; verify manually, no auto retry");
            if(id==listRequest&&readingEvents){readingEvents=false;line(g,"LIST window ended. Alarms="+(alarmSnapshot>=0?alarms.size():"unknown")+" Timers="+(timerSnapshot>=0?timers.size():"unknown"));refreshControls();}
        },15000);
    }
    private void handleEvent(int g,byte[] raw){
        if(destroyed||g!=generation||SystemClock.elapsedRealtime()>eventWindow)return;
        try{
            List<TimedProtocol.Field> top=TimedProtocol.parse(raw);
            byte[] result=TimedProtocol.first(top,4);
            if(result!=null){
                List<TimedProtocol.Field> fields=TimedProtocol.parse(result);
                long id=TimedProtocol.requestId(fields);
                String op=pending.remove(id);
                if(op!=null){
                    long status=TimedProtocol.integer(fields,2,0);
                    line(g,op+" NATIVE RESULT id="+id+" status="+status+(status==0?" (success status)":" (nonzero status)"));
                    if(id==listRequest&&readingEvents&&status==0){
                        byte[] result7=TimedProtocol.first(fields,7);
                        if(result7!=null){byte[] lists=TimedProtocol.first(TimedProtocol.parse(result7),1);
                            if(lists!=null){List<TimedProtocol.Field> pair=TimedProtocol.parse(lists);
                                byte[] a=TimedProtocol.first(pair,1),t=TimedProtocol.first(pair,2);
                                if(a!=null)storeEvents(g,a,true);if(t!=null)storeEvents(g,t,false);
                            }
                        }
                    }
                }
            }
            // Only keep timed event list messages, during an explicit list request.
            byte[] timed=TimedProtocol.first(top,20);
            if(timed!=null&&readingEvents){List<TimedProtocol.Field> f=TimedProtocol.parse(timed);
                byte[] a=TimedProtocol.first(f,1),t=TimedProtocol.first(f,2);
                if(a!=null)storeEvents(g,a,true);if(t!=null)storeEvents(g,t,false);
            }
            if(readingEvents&&alarmSnapshot>=0&&timerSnapshot>=0){readingEvents=false;line(g,"LIST complete");refreshControls();}
        }catch(RuntimeException e){line(g,"Timed callback parse error: "+e.getClass().getSimpleName());}
    }
    private void storeEvents(int g,byte[] list,boolean alarm){
        List<TimedProtocol.Event> values=TimedProtocol.events(list,alarm);
        if(alarm){alarms=values;alarmSnapshot=SystemClock.elapsedRealtime();}
        else{timers=values;timerSnapshot=SystemClock.elapsedRealtime();}
        line(g,(alarm?"ALARMS":"TIMERS")+" list count="+values.size());
        for(TimedProtocol.Event e:values)line(g,e.label);
        refreshControls();
    }
    private void chooseEvent(boolean alarm){
        if(!fresh(alarm?alarmSnapshot:timerSnapshot)){line(generation,"Refresh list first");refreshControls();return;}
        final List<TimedProtocol.Event> values=new ArrayList<>(alarm?alarms:timers);
        if(values.isEmpty()){line(generation,"No event received. Use Leggi eventi.");return;}
        String[] labels=new String[values.size()];for(int i=0;i<values.size();i++)labels[i]=values.get(i).label;
        new AlertDialog.Builder(this).setTitle(alarm?"Seleziona sveglia di prova":"Seleziona timer di prova").setItems(labels,(d,i)->chooseOperation(values.get(i))).setNegativeButton("Annulla",null).show();
    }
    private void chooseOperation(TimedProtocol.Event e){
        final String[] ops=e.alarm?new String[]{"Snooze (se sta suonando)","Abilita","Disabilita","Elimina"}:new String[]{"Pausa","Riprendi","Elimina"};
        new AlertDialog.Builder(this).setTitle(e.label).setItems(ops,(d,i)->{
            new AlertDialog.Builder(this).setTitle(ops[i]).setMessage("Solo evento selezionato: "+e.label+"\nUsa esclusivamente gli eventi di prova.")
              .setNegativeButton("Annulla",null).setPositiveButton("Esegui",(q,w)->{
                if(!fresh(e.alarm?alarmSnapshot:timerSnapshot)||coreBinder==null){line(generation,"Snapshot expired: refresh");refreshControls();return;}
                long id=nextId();byte[] payload;
                if(e.alarm){payload=i==0?TimedProtocol.snooze(id,e):i==3?TimedProtocol.delete(id,e):TimedProtocol.toggle(id,e,i==1);}
                else{payload=i==2?TimedProtocol.delete(id,e):TimedProtocol.toggle(id,e,i==0);}
                alarmSnapshot=timerSnapshot=-1;alarms=Collections.emptyList();timers=Collections.emptyList();refreshControls();
                dispatch((e.alarm?"ALARM ":"TIMER ")+ops[i],id,payload);
              }).show();
        }).setNegativeButton("Annulla",null).show();
    }
    private void mediaState(){
        AudioManager a=(AudioManager)getSystemService(AUDIO_SERVICE);
        line(generation,"MEDIA Android isMusicActive="+a.isMusicActive()+" volume="+a.getStreamVolume(AudioManager.STREAM_MUSIC));
    }
    @Override protected void onDestroy(){destroyed=true;if(eventsCallback!=null)eventsCallback.detach();clearBindings();worker.shutdownNow();super.onDestroy();}
}