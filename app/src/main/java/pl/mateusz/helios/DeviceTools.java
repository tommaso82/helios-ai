package pl.mateusz.helios;

import android.content.Context;
import android.media.AudioManager;
import android.os.SystemClock;
import android.provider.Settings;
import org.json.*;
import java.time.ZonedDateTime;

final class DeviceTools {
    private final Context ctx;private final boolean timed;
    DeviceTools(Context c,boolean t){ctx=c.getApplicationContext();timed=t;}
    static JSONObject prop(String type,String description)throws JSONException{return new JSONObject().put("type",type).put("description",description);}
    static JSONObject function(String name,String desc,JSONObject properties,String... required)throws JSONException{
        JSONObject schema=new JSONObject().put("type","OBJECT").put("properties",properties);
        if(required.length>0){JSONArray r=new JSONArray();for(String s:required)r.put(s);schema.put("required",r);}
        return new JSONObject().put("name",name).put("description",desc).put("parameters",schema);
    }
    static JSONArray declarations(boolean timed)throws JSONException{
        JSONArray a=new JSONArray();
        a.put(function("get_device_status","Leggi ora locale, volumi nativi, mute microfono e luminosità grezza",new JSONObject()));
        a.put(function("set_volume","Imposta volume multimediale o sveglia, ritorna valore verificato",new JSONObject()
          .put("stream",prop("STRING","media oppure alarm").put("enum",new JSONArray().put("media").put("alarm")))
          .put("percent",prop("INTEGER","Percentuale 0-100")),"stream","percent"));
        if(timed){
            a.put(function("list_events","Leggi sveglie e timer originali. I riferimenti sono opachi",new JSONObject()));
            a.put(function("create_alarm","Crea una sveglia singola futura; data ISO opzionale, altrimenti prossima occorrenza locale",new JSONObject().put("hour",prop("INTEGER","0-23")).put("minute",prop("INTEGER","0-59")).put("date",prop("STRING","YYYY-MM-DD, opzionale")),"hour","minute"));
            a.put(function("create_recurring_alarm","Crea sveglia ricorrente nativa; giorni 0 domenica, 1 lunedì, fino a 6 sabato",new JSONObject().put("hour",prop("INTEGER","0-23")).put("minute",prop("INTEGER","0-59")).put("days",prop("ARRAY","Giorni distinti 0-6").put("items",prop("INTEGER","Giorno 0-6"))),"hour","minute","days"));
            a.put(function("edit_alarm","Modifica solo ora e minuto di una sveglia esistente conservando data o ricorrenza e stato",new JSONObject().put("ref",prop("STRING","Riferimento esatto da list_events")).put("hour",prop("INTEGER","0-23")).put("minute",prop("INTEGER","0-59")),"ref","hour","minute"));
            for(String op:new String[]{"disable_alarm","enable_alarm","delete_alarm"})a.put(function(op,"Agisci sulla singola sveglia indicata esplicitamente dall'utente; cancella solo su richiesta esplicita",new JSONObject().put("ref",prop("STRING","Riferimento esatto da list_events")),"ref"));
            for(String op:new String[]{"pause_timer","resume_timer","delete_timer"})a.put(function(op,"Agisci sul timer esistente indicato dall'utente",new JSONObject().put("ref",prop("STRING","Riferimento esatto da list_events")),"ref"));
        }
        return a;
    }
    static JSONObject outcome(String status,String detail){try{return new JSONObject().put("status",status).put("detail",detail);}catch(JSONException impossible){throw new AssertionError(impossible);}}
    static int intArg(JSONObject a,String k,int lo,int hi)throws JSONException{
        Object o=a.opt(k);if(!(o instanceof Number))throw new IllegalArgumentException(k);
        double n=((Number)o).doubleValue();if(!Double.isFinite(n)||n!=Math.rint(n)||n<lo||n>hi)throw new IllegalArgumentException(k);return (int)n;
    }
    JSONObject execute(String name,JSONObject args){
        JSONObject a=args==null?new JSONObject():args;
        try{
            switch(name){
                case "get_device_status":
                    try(NativeBinding b=NativeBinding.core(ctx)){
                        AudioManager am=(AudioManager)ctx.getSystemService(Context.AUDIO_SERVICE);
                        return outcome("verified","Valori letti dal dispositivo").put("local_time",ZonedDateTime.now().toString()).put("media_volume",b.integer(NativeBinding.CORE,23)).put("alarm_volume",b.integer(NativeBinding.CORE,17)).put("microphone_muted",am.isMicrophoneMute()).put("brightness_raw",Settings.System.getInt(ctx.getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,-1)).put("brightness_native_raw",b.decimal(NativeBinding.CORE,15));
                    }
                case "set_volume":
                    Object stream=a.opt("stream");if(!"media".equals(stream)&&!"alarm".equals(stream))return outcome("rejected","stream non valido");
                    int n=intArg(a,"percent",0,100);boolean alarm="alarm".equals(stream);
                    try(NativeBinding b=NativeBinding.core(ctx)){
                        b.call(NativeBinding.CORE,alarm?16:22,p->{p.writeInt(n);p.writeInt(alarm?1:0);p.writeInt(alarm?0:1);});
                        SystemClock.sleep(250);int value=b.integer(NativeBinding.CORE,alarm?17:23);
                        return outcome("verified","Valore effettivo letto dopo il comando").put("requested",n).put("actual",value).put("exact",value==n);
                    }
                case "list_events":case "create_alarm":case "create_recurring_alarm":case "edit_alarm":case "enable_alarm":case "disable_alarm":case "delete_alarm":case "pause_timer":case "resume_timer":case "delete_timer":
                    if(!timed)return outcome("rejected","Bridge sperimentale disattivato");
                    return TimedBridgeClient.execute(ctx,name,a);
                default:return outcome("rejected","Funzione non disponibile");
            }
        }catch(IllegalArgumentException e){return outcome("rejected","Argomenti non validi");}
        catch(Exception e){return outcome("unknown","Operazione non verificata: "+e.getClass().getSimpleName()+". Non ripetere automaticamente.");}
    }
}
