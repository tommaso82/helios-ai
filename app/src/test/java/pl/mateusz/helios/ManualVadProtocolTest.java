package pl.mateusz.helios;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;
public class ManualVadProtocolTest {
    @Test public void manualAndLegacySetupAreSeparate() throws Exception{
        JSONObject manual=GeminiProtocol.setup(GeminiProtocol.DEFAULT_MODEL,false,"Aoede",true).getJSONObject("setup");
        assertTrue(manual.getJSONObject("realtimeInputConfig").getJSONObject("automaticActivityDetection").getBoolean("disabled"));
        assertEquals("NO_INTERRUPTION",manual.getJSONObject("realtimeInputConfig").getString("activityHandling"));
        JSONObject legacy=GeminiProtocol.setup(GeminiProtocol.DEFAULT_MODEL,false,"Aoede",false).getJSONObject("setup");
        assertFalse(legacy.has("realtimeInputConfig"));
        for(JSONObject setup:new JSONObject[]{manual,legacy}){
            assertEquals(0,setup.getJSONObject("outputAudioTranscription").length());
            assertEquals("AUDIO",setup.getJSONObject("generationConfig").getJSONArray("responseModalities").getString(0));
            assertFalse(setup.has("inputAudioTranscription"));
        }
    }
    @Test public void activitySignalsAreNotStreamEnd() throws Exception{
        JSONObject start=GeminiProtocol.activityStart().getJSONObject("realtimeInput");
        JSONObject end=GeminiProtocol.activityEnd().getJSONObject("realtimeInput");
        assertTrue(start.has("activityStart"));assertFalse(start.has("audioStreamEnd"));
        assertTrue(end.has("activityEnd"));assertFalse(end.has("audioStreamEnd"));
        assertTrue(GeminiProtocol.endAudio().getJSONObject("realtimeInput").getBoolean("audioStreamEnd"));
    }
    @Test public void transcriptionDeltasCannotConsumeQueueSlots() throws Exception{
        TurnPolicy.TranscriptTail tail=new TurnPolicy.TranscriptTail();
        tail.begin();
        for(int i=0;i<512;i++){
            JSONObject content=new JSONObject().put("outputTranscription",new JSONObject().put("text","x"));
            assertFalse(GeminiProtocol.retainServerMessage(new JSONObject().put("serverContent",content),tail));
            assertFalse(content.has("outputTranscription"));
        }
        JSONObject last=new JSONObject().put("outputTranscription",new JSONObject().put("text","?"))
                .put("turnComplete",true);
        assertTrue(GeminiProtocol.retainServerMessage(new JSONObject().put("serverContent",last),tail));
        assertTrue(last.getBoolean("turnComplete"));
        assertFalse(last.has("outputTranscription"));
        assertEquals(256,tail.retainedLength());
        assertEquals(513,tail.nonSpaceCount());
        tail.append("late");
        assertTrue(tail.snapshot(false,false,false,false,false,false).endedWithQuestion);
    }
    @Test public void mixedTranscriptionPreservesControlAndAudioFields() throws Exception{
        for(String field:new String[]{"modelTurn","generationComplete","interrupted","waitingForInput","voiceActivity"}){
            TurnPolicy.TranscriptTail tail=new TurnPolicy.TranscriptTail();tail.begin();
            JSONObject content=new JSONObject().put("outputTranscription",new JSONObject().put("text","Prego!")).put(field,true);
            assertTrue(field,GeminiProtocol.retainServerMessage(new JSONObject().put("serverContent",content),tail));
            assertTrue(content.has(field));assertFalse(content.has("outputTranscription"));
            assertTrue(tail.snapshot(false,false,false,false,false,false).closingReply);
        }
        for(String field:new String[]{"toolCall","goAway","voiceActivity","setupComplete"}){
            TurnPolicy.TranscriptTail tail=new TurnPolicy.TranscriptTail();tail.begin();
            JSONObject content=new JSONObject().put("outputTranscription",new JSONObject().put("text","?"));
            JSONObject message=new JSONObject().put("serverContent",content).put(field,new JSONObject());
            assertTrue(field,GeminiProtocol.retainServerMessage(message,tail));
            assertTrue(message.has(field));assertFalse(content.has("outputTranscription"));
        }
        assertTrue(GeminiProtocol.retainServerMessage(new JSONObject().put("serverContent",new JSONObject().put("turnComplete",true)),new TurnPolicy.TranscriptTail()));
    }
}
