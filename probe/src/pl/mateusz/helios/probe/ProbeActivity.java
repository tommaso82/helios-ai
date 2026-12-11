package pl.mateusz.helios.probe;

import android.app.Activity;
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
    private Button start;
    private final StringBuilder report=new StringBuilder();
    private int generation;
    private boolean destroyed;
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout l=new LinearLayout(this); l.setOrientation(1); l.setPadding(12,8,12,8);
        start=new Button(this); start.setText("Esegui tutti i test"); l.addView(start);
        Button copy=new Button(this); copy.setText("Copia report"); l.addView(copy);
        ScrollView s=new ScrollView(this); output=new TextView(this); output.setTextSize(13); output.setTextIsSelectable(true); s.addView(output); l.addView(s,new LinearLayout.LayoutParams(-1,0,1)); setContentView(l);
        copy.setOnClickListener(v -> ((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Helios Probe",report.toString())));
        start.setOnClickListener(v -> run()); run();
    }
    private void line(int g,String s) { if(destroyed || g!=generation)return; report.append(s).append('\n'); output.setText(report.toString()); Log.i(TAG,s);
        try(FileOutputStream f=openFileOutput("probe.txt",MODE_PRIVATE)){ f.write(report.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)); }catch(IOException e){Log.e(TAG,"report",e);}
    }
    private void clearBindings(){for(ServiceConnection c:bound)try{unbindService(c);}catch(Exception ignored){} bound.clear();}
    private void run() {
        clearBindings(); final int g=++generation; report.setLength(0); start.setEnabled(false);
        line(g,"Helios Bridge Probe v0.1 | Android "+Build.VERSION.RELEASE+" | UID "+android.os.Process.myUid());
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
        ui.postDelayed(()->{if(g==generation&&!destroyed){clearBindings(); line(g,"END (deadline 15 s)"); start.setEnabled(true);}},15000);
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
            @Override public void onServiceDisconnected(ComponentName n){line(g,shortName+" disconnected");}
            @Override public void onNullBinding(ComponentName n){done[0]=true;line(g,shortName+" NULL binding");}
            @Override public void onBindingDied(ComponentName n){done[0]=true;line(g,shortName+" binding died");}
        };
        try {boolean ok=bindService(i,c,BIND_AUTO_CREATE);line(g,shortName+" bind="+ok);if(ok){bound.add(c);ui.postDelayed(()->{if(!done[0] && g==generation)line(g,shortName+" connection timeout");},7000);}}
        catch(Exception e){line(g,shortName+" bind exception: "+e);}
    }
    private static String read(IBinder b,String descriptor,int code,boolean decimal)throws RemoteException{
        Parcel data=Parcel.obtain(),reply=Parcel.obtain();
        try {data.writeInterfaceToken(descriptor); if(!b.transact(code,data,reply,0))return "transaction not handled";reply.readException();return decimal?Double.toString(reply.readDouble()):Integer.toString(reply.readInt());}
        finally{data.recycle();reply.recycle();}
    }
    @Override protected void onDestroy(){destroyed=true;clearBindings();worker.shutdownNow();super.onDestroy();}
}