package pl.mateusz.helios;
import org.junit.Test;
import org.json.*;
import static org.junit.Assert.*;
public class AlphaToolsTest {
    @Test public void fixedVoiceAndAllowlist()throws Exception{
        for(String voice:GeminiProtocol.VOICES){
            JSONObject gen=GeminiProtocol.setup(GeminiProtocol.DEFAULT_MODEL,false,voice).getJSONObject("setup").getJSONObject("generationConfig");
            assertEquals(voice,gen.getJSONObject("speechConfig").getJSONObject("voiceConfig").getJSONObject("prebuiltVoiceConfig").getString("voiceName"));
        }
        assertEquals("Kore",GeminiProtocol.setup(GeminiProtocol.DEFAULT_MODEL).getJSONObject("setup").getJSONObject("generationConfig").getJSONObject("speechConfig").getJSONObject("voiceConfig").getJSONObject("prebuiltVoiceConfig").getString("voiceName"));
        try{GeminiProtocol.setup(GeminiProtocol.DEFAULT_MODEL,false,"invalid");fail("invalid voice accepted");}catch(IllegalArgumentException expected){}
    }
    @Test public void nativeHotwordBooleanContract(){
        assertFalse(HotwordControl.decode(0));assertTrue(HotwordControl.decode(1));
        try{HotwordControl.decode(2);fail("invalid state accepted");}catch(IllegalStateException expected){}
        assertEquals(5,HotwordControl.GET);assertEquals(6,HotwordControl.SET);
    }
    @Test public void toolsAreOptIn()throws Exception{
        java.util.Set<String> basic=new java.util.HashSet<>(java.util.Arrays.asList("get_device_status","set_volume"));
        java.util.Set<String> extended=new java.util.HashSet<>(basic);
        extended.addAll(java.util.Arrays.asList("list_events","create_alarm","create_recurring_alarm","edit_alarm","disable_alarm","enable_alarm","delete_alarm","pause_timer","resume_timer","delete_timer"));
        for(boolean timed:new boolean[]{false,true}){
            java.util.Set<String> expected=timed?extended:basic;
            JSONArray declarations=DeviceTools.declarations(timed);
            assertEquals(expected,toolNames(declarations));
            JSONObject setup=GeminiProtocol.setup(GeminiProtocol.DEFAULT_MODEL,timed).getJSONObject("setup");
            assertEquals(expected,toolNames(setup.getJSONArray("tools").getJSONObject(0).getJSONArray("functionDeclarations")));
        }
    }
    private static java.util.Set<String> toolNames(JSONArray declarations)throws JSONException{
        java.util.Set<String> names=new java.util.HashSet<>();
        for(int i=0;i<declarations.length();i++){
            String name=declarations.getJSONObject(i).getString("name");
            assertTrue("Duplicate tool: "+name,names.add(name));
        }
        return names;
    }
    @Test public void integerValidation()throws Exception{
        assertEquals(30,DeviceTools.intArg(new JSONObject().put("percent",30),"percent",0,100));
        for(Object value:new Object[]{-1,101,2.5,"30"})try{DeviceTools.intArg(new JSONObject().put("percent",value),"percent",0,100);fail("accepted "+value);}catch(IllegalArgumentException expected){}
    }
    @Test public void listWireRoundTrip(){
        long id=1234567L;assertEquals(id,TimedProtocol.requestId(TimedProtocol.parse(TimedProtocol.list(id))));
    }
}
