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
    private IBinder coreBinder;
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
        button(actions,"Pausa",v->mediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE));
        button(actions,"Riprendi",v->mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY));
        alarmTest.setEnabled(false); volumeTest.setEnabled(false);
        ScrollView s=new ScrollView(this); output=new TextView(this); output.setTextSize(13); output.setTextIsSelectable(true); s.addView(output); l.addView(s,new LinearLayout.LayoutParams(-1,0,1)); setContentView(l);
        run();
    }
    private void line(int g,String s) { if(destroyed || g!=generation)return; report.append(s).append('\n'); output.setText(report.toString()); Log.i(TAG,s);
        try(FileOutputStream f=openFileOutput("probe.txt",MODE_PRIVATE)){ f.write(report.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)); }catch(IOException e){Log.e(TAG,"report",e);}
    }
    private void clearBindings(){for(ServiceConnection c:bound)try{unbindService(c);}catch(Exception ignored){} bound.clear();}
    private void run() {
        clearBindings(); coreBinder=null; final int g=++generation; report.setLength(0); start.setEnabled(false); alarmTest.setEnabled(false); volumeTest.setEnabled(false);
        line(g,"Helios Bridge Probe v0.2 | Android "+Build.VERSION.RELEASE+" | UID "+android.os.Process.myUid());
        try {AudioManager a=(AudioManager)getSystemService(AUDIO_SERVICE);
            line(g,"Android media="+a.getStreamVolume(AudioManager.STREAM_MUSIC)+"/"+a.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            line(g,"Android alarm="+a.getStreamVolume(AudioManager.STREAM_ALARM)+"/"+a.getStreamMaxVolume(AudioManager.STREAM_ALARM));
            line(g,"Android mic mute="+a.isMicrophoneMute());
            line(g,"Android brightness="+Settings.System.getInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,-1));
        }catch(Exception e){line(g,"Android readings: "+e);}
        probe(g,CORE,CORE+".AssistantCoreService",null,"com.google.assistant.libs.IAssistantUiClient",new int[]{23,17,14,15},new String[]{"volume A","volume B","brightness integer","brightness double"});
        probe(g,MEDIA,"com.google.assistant.AssistantService",null,null,null,null);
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
            @Override public void onServiceDisconnected(ComponentName n){if(CORE.equals(pkg)&&g==generation){coreBinder=null; alarmTest.setEnabled(false); volumeTest.setEnabled(false);} line(g,shortName+" disconnected");}
            @Override public void onNullBinding(ComponentName n){done[0]=true;line(g,shortName+" NULL binding");}
            @Override public void onBindingDied(ComponentName n){done[0]=true;if(CORE.equals(pkg)&&g==generation){coreBinder=null; alarmTest.setEnabled(false); volumeTest.setEnabled(false);} line(g,shortName+" binding died");}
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
        final int g=generation; final long id=System.currentTimeMillis();
        final byte[] payload=alarmRequest(when,id);
        line(g,"ALARM request "+id+" date="+when+" bytes="+hex(payload));
        worker.execute(()->{
            String result;
            try{callCore(b,5,p->p.writeByteArray(payload));result="Binder accepted; creation NOT verified. Open Google clock and inspect alarm list. Do not retry blindly.";}
            catch(Exception e){result="Binder error; outcome not confirmed: "+e;}
            final String r=result;ui.post(()->line(g,"ALARM "+r));
        });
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
    @Override protected void onDestroy(){destroyed=true;clearBindings();worker.shutdownNow();super.onDestroy();}
}