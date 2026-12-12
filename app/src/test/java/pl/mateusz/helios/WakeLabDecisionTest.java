package pl.mateusz.helios;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
public class WakeLabDecisionTest {
    @Test public void strictThresholdAndWindow(){
        assertArrayEquals(new int[]{30},WakeLabDecision.hits(new int[]{168,168,169},1,.66f,0,0,0,false));
        assertEquals(0,WakeLabDecision.hits(new int[]{255},10,.66f,0,0,0,false).length);
    }
    @Test public void legacyBelowCount(){
        int[] x=new int[110];Arrays.fill(x,100,110,255);
        assertEquals(1,WakeLabDecision.hits(x,10,.66f,0,0,0,true).length);
        x[0]=255;assertEquals(0,WakeLabDecision.hits(x,10,.66f,0,0,0,true).length);
    }
    @Test public void warmGateAndRelease(){
        int[] x={255,255,255,0,0,255,255,0,0,255};
        assertArrayEquals(new int[]{30,60,100},WakeLabDecision.hits(x,1,.66f,30,30,2,false));
        assertArrayEquals(new int[]{30,100},WakeLabDecision.hits(x,1,.66f,30,70,2,false));
    }
    @Test public void interruptedReleaseAndLatch(){
        int[] x={255,0,255,0,0,255,255,255,0,0,255};
        assertArrayEquals(new int[]{10,60,110},WakeLabDecision.hits(x,1,.66f,0,0,2,false));
        assertArrayEquals(new int[]{10,80},WakeLabDecision.hits(x,1,.66f,0,70,2,false));
    }
    @Test public void noReleaseDuringSustainedHigh(){
        assertArrayEquals(new int[]{10},WakeLabDecision.hits(new int[]{255,255,255,255},1,.66f,0,0,1,false));
        assertArrayEquals(new int[]{10,20,30,40},WakeLabDecision.hits(new int[]{255,255,255,255},1,.66f,0,0,0,false));
    }
    @Test public void emptyInferenceDoesNotCount(){
        assertArrayEquals(new int[]{40},WakeLabDecision.hits(new int[]{-1,255,-1,255},1,.66f,40,0,0,false));
        assertEquals(2,WakeLabDecision.count(new int[]{-1,255,-1,0}));
    }
}
