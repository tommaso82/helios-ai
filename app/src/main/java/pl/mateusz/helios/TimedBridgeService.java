package pl.mateusz.helios;

import android.app.*;
import android.content.Intent;
import android.os.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.time.*;

/** One experimental operation in a disposable private process. No long-lived Google callback. */
public final class TimedBridgeService extends Service {
    private HandlerThread thread;
    private Messenger endpoint;
    private boolean used;
    @Override public void onCreate(){super.onCreate();thread=new HandlerThread("timed-bridge");thread.start();endpoint=new Messenger(new Handler(thread.getLooper(),this::handle));}
    @Override public IBinder onBind(Intent i){return endpoint.getBinder();}
    private boolean handle(Message m){
        if(m.what!=1||m.replyTo==null)return true;
        JSONObject result;
        if(used)result=DeviceTools.outcome("unknown","Bridge occupato");
        else{
            used=true;
            try{
                if(!AlphaPrefs.timed(this))result=DeviceTools.outcome("rejected","Bridge disattivato");
                else try(NativeBinding core=NativeBinding.core(this);NativeBinding media=NativeBinding.media(this)){
                    Callback cb=new Callback();
                    media.call(NativeBinding.MEDIA,1,p->p.writeStrongBinder(cb));
                    result=new Operations(core,cb).execute(m.getData().getString("name",""),new JSONObject(m.getData().getString("args","{}")));
                }
            }catch(IllegalArgumentException e){result=DeviceTools.outcome("rejected","Argomenti non validi");}
            catch(Exception e){result=DeviceTools.outcome("unknown","Esito non verificato: "+e.getClass().getSimpleName()+". Non ripetere");}
        }
        try{Message reply=Message.obtain(null,1);Bundle data=new Bundle();data.putString("result",result.toString());reply.setData(data);m.replyTo.send(reply);}catch(RemoteException ignored){}
        return true;
    }
    // Process death removes the registered Binder from the vendor dispatcher. This is
    // containment, not proof of callback correctness or an undocumented unregister call.
    @Override public boolean onUnbind(Intent i){terminate();return false;}
    @Override public void onDestroy(){if(thread!=null)thread.quitSafely();super.onDestroy();terminate();}
    private void terminate(){
        if(Build.VERSION.SDK_INT>=28&&Application.getProcessName().equals(getPackageName()+":timed"))
            android.os.Process.killProcess(android.os.Process.myPid());
    }
    private static final class Callback extends Binder {
        final ArrayBlockingQueue<byte[]> results=new ArrayBlockingQueue<>(16);
        volatile boolean overflow;
        Callback(){attachInterface(null,"com.google.assistant.IAssistantCallback");}
        @Override protected boolean onTransact(int code,Parcel data,Parcel reply,int flags)throws RemoteException{
            if(code==INTERFACE_TRANSACTION){if(reply!=null)reply.writeString("com.google.assistant.IAssistantCallback");return true;}
            if(code<1||code>11)return super.onTransact(code,data,reply,flags);
            data.enforceInterface("com.google.assistant.IAssistantCallback");
            if(code==10){if(reply!=null){reply.writeNoException();reply.writeInt(1);}return true;}
            if(code==9)try{
                byte[] raw=data.createByteArray();
                if(raw!=null&&raw.length<=TimedProtocol.MAX_BYTES){
                    byte[] result=TimedProtocol.first(TimedProtocol.parse(raw),4);
                    if(result!=null&&!results.offer(result))overflow=true;
                }
            }catch(RuntimeException ignored){}
            if(reply!=null&&(flags&IBinder.FLAG_ONEWAY)==0)reply.writeNoException();
            return true;
        }
    }
    private static final class Snapshot{
        final List<TimedProtocol.Event> alarms,timers;
        Snapshot(List<TimedProtocol.Event> a,List<TimedProtocol.Event> t){alarms=a;timers=t;}
    }
    private static final class Operations{
        final NativeBinding core;final Callback cb;long last=0;
        Operations(NativeBinding b,Callback c){core=b;cb=c;}
        long id(){return last=Math.max(last+1,System.currentTimeMillis());}
        List<TimedProtocol.Field> request(long id,byte[] payload)throws Exception{
            core.call(NativeBinding.CORE,5,p->p.writeByteArray(payload));
            long until=SystemClock.elapsedRealtime()+3500;
            while(SystemClock.elapsedRealtime()<until){
                if(cb.overflow)throw new IllegalStateException("callback overflow");
                byte[] bytes=cb.results.poll(100,TimeUnit.MILLISECONDS);if(bytes==null)continue;
                List<TimedProtocol.Field> f=TimedProtocol.parse(bytes);if(TimedProtocol.requestId(f)==id)return f;
            }
            throw new TimeoutException("No correlated reply");
        }
        Snapshot list()throws Exception{
            long n=id();byte[][] pair=TimedProtocol.listResponse(request(n,TimedProtocol.list(n)));
            if(pair==null||pair[0]==null||pair[1]==null)throw new IllegalStateException("Incomplete snapshot");
            return new Snapshot(TimedProtocol.events(pair[0],true),TimedProtocol.events(pair[1],false));
        }
        static String ref(TimedProtocol.Event e){return Integer.toHexString(Arrays.hashCode(e.idBytes));}
        static JSONArray json(List<TimedProtocol.Event> events)throws JSONException{
            JSONArray out=new JSONArray();for(TimedProtocol.Event e:events)out.put(new JSONObject().put("ref",ref(e)).put("label",e.label).put("state",e.state));return out;
        }
        static TimedProtocol.Event find(List<TimedProtocol.Event> events,String ref){
            TimedProtocol.Event match=null;
            for(TimedProtocol.Event e:events)if(ref(e).equals(ref)){if(match!=null)throw new IllegalArgumentException("Ambiguous ID");match=e;}return match;
        }
        static TimedProtocol.Event same(List<TimedProtocol.Event> events,TimedProtocol.Event x){for(TimedProtocol.Event e:events)if(Arrays.equals(e.idBytes,x.idBytes))return e;return null;}
        static boolean matchesTime(TimedProtocol.Event e,ZonedDateTime t)throws Exception{
            List<TimedProtocol.Field> f=TimedProtocol.parse(e.raw);byte[] time=TimedProtocol.first(f,2),date=TimedProtocol.first(f,3);
            if(time==null||date==null)return false;
            List<TimedProtocol.Field> tm=TimedProtocol.parse(time),dt=TimedProtocol.parse(date);
            return TimedProtocol.integer(tm,1,0)==t.getHour()&&TimedProtocol.integer(tm,2,0)==t.getMinute()&&TimedProtocol.integer(dt,1,-1)==t.getYear()&&TimedProtocol.integer(dt,2,-1)==t.getMonthValue()&&TimedProtocol.integer(dt,3,-1)==t.getDayOfMonth();
        }
        JSONObject execute(String op,JSONObject args)throws Exception{
            Snapshot before=list();
            if("list_events".equals(op))return DeviceTools.outcome("verified","Snapshot nativo correlato").put("alarms",json(before.alarms)).put("timers",json(before.timers));
            if("create_alarm".equals(op)){
                int h=DeviceTools.intArg(args,"hour",0,23),m=DeviceTools.intArg(args,"minute",0,59);
                ZonedDateTime now=ZonedDateTime.now(),when=now.withHour(h).withMinute(m).withSecond(0).withNano(0);
                if(args.has("date"))when=LocalDate.parse(args.getString("date")).atTime(h,m).atZone(now.getZone());
                else if(!when.isAfter(now))when=when.plusDays(1);
                if(!when.isAfter(now)||when.isAfter(now.plusYears(1)))return DeviceTools.outcome("rejected","Data futura non valida");
                for(TimedProtocol.Event e:before.alarms)if(matchesTime(e,when))return DeviceTools.outcome("rejected","Esiste già una sveglia a questo orario");
                long n=id();request(n,TimedProtocol.create(n,when));
                Snapshot after=list();
                for(TimedProtocol.Event e:after.alarms)if(same(before.alarms,e)==null&&matchesTime(e,when)&&e.state==1)return DeviceTools.outcome("verified","Sveglia presente nell'elenco nativo").put("when",when.toString()).put("ref",ref(e));
                return DeviceTools.outcome("unknown","Creazione non verificata; non ripetere");
            }
            boolean alarm="disable_alarm".equals(op);
            if(!alarm&&!Arrays.asList("pause_timer","resume_timer","delete_timer").contains(op))return DeviceTools.outcome("rejected","Comando non disponibile");
            String ref=args.optString("ref");if(ref.isEmpty())return DeviceTools.outcome("rejected","Riferimento mancante");
            TimedProtocol.Event event=find(alarm?before.alarms:before.timers,ref);
            if(event==null)return DeviceTools.outcome("rejected","Evento non trovato");
            long n=id();long expected=alarm?4:"pause_timer".equals(op)?2:1;
            boolean delete="delete_timer".equals(op);
            if(!delete&&event.state==expected)return DeviceTools.outcome("verified","Evento già nello stato richiesto").put("state",event.state);
            request(n,delete?TimedProtocol.delete(n,event):TimedProtocol.toggle(n,event,"pause_timer".equals(op)));
            Snapshot after=list();TimedProtocol.Event current=same(alarm?after.alarms:after.timers,event);
            if(delete?current==null:current!=null&&current.state==expected)return DeviceTools.outcome("verified","Cambiamento verificato nell'elenco nativo");
            return DeviceTools.outcome("unknown","Cambiamento non verificato; non ripetere");
        }
    }
}
