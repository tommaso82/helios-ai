package pl.mateusz.helios;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;

/** Live API message framing, independent of Android audio. No credentials in protocol messages. */
final class GeminiProtocol {
    static final String DEFAULT_MODEL="gemini-3.1-flash-live-preview";
    static boolean validModel(String model){return model!=null&&model.matches("(models/)?gemini-[A-Za-z0-9._-]*live[A-Za-z0-9._-]*");}
    static JSONObject setup(String model) throws JSONException {
        if(!validModel(model))throw new IllegalArgumentException("Invalid Live model");
        String name=model.startsWith("models/")?model:"models/"+model;
        JSONObject gen=new JSONObject().put("responseModalities",new JSONArray().put("AUDIO"));
        JSONObject instruction=new JSONObject().put("parts",new JSONArray().put(new JSONObject().put("text",
                "Sei Helios, un assistente vocale. Rispondi in italiano naturale, in modo breve e utile. Non avviare conversazioni senza una richiesta.")));
        return new JSONObject().put("setup",new JSONObject().put("model",name).put("generationConfig",gen).put("systemInstruction",instruction));
    }
    static JSONObject audio(String encoded) throws JSONException {
        return new JSONObject().put("realtimeInput",new JSONObject().put("audio",new JSONObject()
                .put("mimeType","audio/pcm;rate=16000").put("data",encoded)));
    }
    static JSONObject endAudio() throws JSONException {
        return new JSONObject().put("realtimeInput",new JSONObject().put("audioStreamEnd",true));
    }
}
