package pl.mateusz.helios;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;
public class ManualVadProtocolTest {
    @Test public void manualAndLegacySetupAreSeparate() throws Exception{
        JSONObject manual=GeminiProtocol.setup(GeminiProtocol.DEFAULT_MODEL,false,"Aoede",true).getJSONObject("setup");
        assertTrue(manual.getJSONObject("realtimeInputConfig").getJSONObject("automaticActivityDetection").getBoolean("disabled"));
        assertEquals("NO_INTERRUPTION",manual.getJSONObject("realtimeInputConfig").getString("activityHandling"));
        assertFalse(GeminiProtocol.setup(GeminiProtocol.DEFAULT_MODEL,false,"Aoede",false).getJSONObject("setup").has("realtimeInputConfig"));
    }
    @Test public void activitySignalsAreNotStreamEnd() throws Exception{
        JSONObject start=GeminiProtocol.activityStart().getJSONObject("realtimeInput");
        JSONObject end=GeminiProtocol.activityEnd().getJSONObject("realtimeInput");
        assertTrue(start.has("activityStart"));assertFalse(start.has("audioStreamEnd"));
        assertTrue(end.has("activityEnd"));assertFalse(end.has("audioStreamEnd"));
        assertTrue(GeminiProtocol.endAudio().getJSONObject("realtimeInput").getBoolean("audioStreamEnd"));
    }
}
