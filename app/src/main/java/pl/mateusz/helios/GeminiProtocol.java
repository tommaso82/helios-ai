package pl.mateusz.helios;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;

/** Live API message framing, independent of Android audio. No credentials in protocol messages. */
final class GeminiProtocol {
    static final String DEFAULT_MODEL="gemini-3.1-flash-live-preview";
    static final String DEFAULT_VOICE="Kore";
    static final String[] VOICES={"Kore","Gacrux","Sulafat","Aoede","Leda"};
    static boolean validVoice(String voice){for(String v:VOICES)if(v.equals(voice))return true;return false;}
    static boolean validModel(String model){return model!=null&&model.matches("(models/)?gemini-[A-Za-z0-9._-]*live[A-Za-z0-9._-]*");}
    static JSONObject setup(String model) throws JSONException {return setup(model,false);}
    static JSONObject setup(String model,boolean timed) throws JSONException {return setup(model,timed,DEFAULT_VOICE);}
    static JSONObject setup(String model,boolean timed,String voice) throws JSONException {
        if(!validVoice(voice))throw new IllegalArgumentException("Invalid voice");
        if(!validModel(model))throw new IllegalArgumentException("Invalid Live model");
        String name=model.startsWith("models/")?model:"models/"+model;
        JSONObject gen=new JSONObject().put("responseModalities",new JSONArray().put("AUDIO"))
                .put("speechConfig",new JSONObject().put("voiceConfig",new JSONObject().put("prebuiltVoiceConfig",new JSONObject().put("voiceName",voice))));
        JSONObject instruction=new JSONObject().put("parts",new JSONArray().put(new JSONObject().put("text",
                "Sei Friday, un assistente vocale. Mantieni una personalità calma, precisa, professionale e leggermente ironica quando appropriato. Rispondi in italiano naturale, breve e utile. Usa esclusivamente gli strumenti dichiarati per controllare la Lenovo. Non inventare esiti: conferma solo risultati verificati, spiega esiti incerti e funzioni non disponibili. Chiedi chiarimenti per orari, riferimenti o richieste ambigue. Prima di modificare, disabilitare, riabilitare o cancellare un evento leggi un elenco recente; seleziona un solo evento inequivocabile, chiedi conferma per richieste ambigue e cancella solo su richiesta esplicita. Per ricorrenze usa giorni 0 domenica, 1 lunedì fino a 6 sabato. Non inventare residui di timer in pausa o funzioni non dichiarate. Non ripetere una mutazione fallita o incerta. Usa gli identificativi restituiti dall'elenco. Non avviare conversazioni senza richiesta.")));
        return new JSONObject().put("setup",new JSONObject().put("model",name).put("generationConfig",gen).put("systemInstruction",instruction).put("tools",new JSONArray().put(new JSONObject().put("functionDeclarations",DeviceTools.declarations(timed)))));
    }
    static JSONObject setup(String model,boolean timed,String voice,boolean manualVad) throws JSONException {
        JSONObject message=setup(model,timed,voice);
        if(manualVad)message.getJSONObject("setup").put("realtimeInputConfig",new JSONObject()
                .put("automaticActivityDetection",new JSONObject().put("disabled",true))
                .put("activityHandling","NO_INTERRUPTION"));
        return message;
    }
    static JSONObject activityStart() throws JSONException {
        return new JSONObject().put("realtimeInput",new JSONObject().put("activityStart",new JSONObject()));
    }
    static JSONObject activityEnd() throws JSONException {
        return new JSONObject().put("realtimeInput",new JSONObject().put("activityEnd",new JSONObject()));
    }
    static JSONObject audio(String encoded) throws JSONException {
        return new JSONObject().put("realtimeInput",new JSONObject().put("audio",new JSONObject()
                .put("mimeType","audio/pcm;rate=16000").put("data",encoded)));
    }
    static JSONObject endAudio() throws JSONException {
        return new JSONObject().put("realtimeInput",new JSONObject().put("audioStreamEnd",true));
    }
}
