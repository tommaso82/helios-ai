package pl.mateusz.helios;
import org.junit.Test;
import static org.junit.Assert.*;
public class SpeechTurnGateTest {
    @Test public void silenceAndShortNoiseDoNotStart(){
        SpeechTurnGate g=new SpeechTurnGate();
        for(int i=0;i<600;i++)assertEquals(SpeechTurnGate.Event.WAIT,g.step(false));
        for(int i=0;i<7;i++)assertEquals(SpeechTurnGate.Event.WAIT,g.step(true));
        for(int i=0;i<12;i++)assertEquals(SpeechTurnGate.Event.WAIT,g.step(false));
        assertFalse(g.started());
    }
    @Test public void speechStartsAndEndsExactlyOnce(){
        SpeechTurnGate g=new SpeechTurnGate();
        for(int i=0;i<7;i++)assertEquals(SpeechTurnGate.Event.WAIT,g.step(true));
        assertEquals(SpeechTurnGate.Event.START,g.step(true));
        for(int i=0;i<89;i++)assertEquals(SpeechTurnGate.Event.SPEECH,g.step(false));
        assertEquals(SpeechTurnGate.Event.SPEECH,g.step(true));
        for(int i=0;i<89;i++)assertEquals(SpeechTurnGate.Event.SPEECH,g.step(false));
        assertEquals(SpeechTurnGate.Event.END,g.step(false));
        g.reset();assertEquals(SpeechTurnGate.Event.WAIT,g.step(false));
    }
}
