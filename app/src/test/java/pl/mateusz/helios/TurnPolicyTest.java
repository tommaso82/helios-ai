package pl.mateusz.helios;

import org.junit.Test;
import static org.junit.Assert.*;
import static pl.mateusz.helios.TurnPolicy.FollowUpMode.*;
import static pl.mateusz.helios.TurnPolicy.UserMode.*;

public class TurnPolicyTest {
    private static TurnPolicy.TurnSignals signals(boolean mutating,boolean status,boolean list,
            boolean failure,boolean present,boolean question,boolean closing,boolean empty,boolean error){
        return new TurnPolicy.TurnSignals(mutating,status,list,failure,present,question,closing,empty,error);
    }
    private static TurnPolicy.TurnSignals discursive(){
        return signals(false,false,false,false,true,false,false,false,false);
    }
    private static TurnPolicy.TurnSignals question(){
        return signals(false,false,false,false,true,true,false,false,false);
    }
    private static void expect(TurnPolicy.Decision d,TurnPolicy.FollowUpMode mode,long window,String reason){
        assertEquals(mode,d.mode);assertEquals(window,d.listenWindowMs);assertEquals(reason,d.reason);
    }
    private static TurnPolicy.TurnSignals transcript(String... chunks){
        TurnPolicy.TranscriptTail b=new TurnPolicy.TranscriptTail();
        b.begin();for(String c:chunks)b.append(c);
        b.seal();return b.snapshot(false,false,false,false,false,false);
    }
    @Test public void terminalSignalsTakePrecedence(){
        TurnPolicy p=new TurnPolicy(NATURAL);
        expect(p.decide(signals(false,false,false,false,false,true,false,false,false),0),COMPLETE,0,"missing_transcript");
        expect(p.decide(signals(true,false,false,false,true,true,false,true,false),1),COMPLETE,0,"empty_or_error");
        expect(p.decide(signals(true,false,false,false,true,true,false,false,true),2),COMPLETE,0,"empty_or_error");
        expect(p.decide(signals(true,false,false,false,true,true,false,false,false),3),EXPECT_REPLY,5000,"question");
        expect(p.decide(signals(false,false,true,false,true,true,false,false,false),4),EXPECT_REPLY,5000,"question");
        expect(p.decide(transcript("Prego!"),5),COMPLETE,0,"closing_reply");
        expect(p.decide(transcript("Ciao, a presto."),6),COMPLETE,0,"closing_reply");
    }
    @Test public void toolResultsAndModes(){
        for(TurnPolicy.UserMode mode:TurnPolicy.UserMode.values()){
            TurnPolicy p=new TurnPolicy(mode);
            expect(p.decide(signals(true,false,false,false,true,false,false,false,false),0),COMPLETE,0,"tool_verified");
            expect(p.decide(signals(false,true,false,false,true,false,false,false,false),1),COMPLETE,0,"tool_verified");
            TurnPolicy.Decision list=p.decide(signals(false,false,true,false,true,false,false,false,false),2);
            if(mode==ESSENTIAL)expect(list,COMPLETE,0,"essential_mode");
            else expect(list,CONTINUE,mode==NATURAL?2500:4000,"conversational_continue");
            TurnPolicy.Decision failure=p.decide(signals(false,false,false,true,true,false,false,false,false),3);
            if(mode==ESSENTIAL)expect(failure,COMPLETE,0,"essential_mode");
            else expect(failure,CONTINUE,mode==NATURAL?2500:4000,"conversational_continue");
            expect(p.decide(question(),4),EXPECT_REPLY,mode==CONTINUOUS?6000:5000,"question");
        }
    }
    @Test public void consecutiveCapsAndQuestionReset(){
        TurnPolicy p=new TurnPolicy(NATURAL);
        expect(p.decide(discursive(),0),CONTINUE,2500,"conversational_continue");
        expect(p.decide(discursive(),1),CONTINUE,2500,"conversational_continue");
        expect(p.decide(discursive(),2),COMPLETE,0,"continue_cap");
        expect(p.decide(question(),3),EXPECT_REPLY,5000,"question");
        expect(p.decide(discursive(),4),CONTINUE,2500,"conversational_continue");
        expect(p.decide(discursive(),5),CONTINUE,2500,"conversational_continue");
        expect(p.decide(discursive(),6),COMPLETE,0,"continue_cap");
        TurnPolicy c=new TurnPolicy(CONTINUOUS);
        for(int i=0;i<6;i++)expect(c.decide(discursive(),i),CONTINUE,4000,"conversational_continue");
        expect(c.decide(discursive(),6),COMPLETE,0,"continue_cap");
        expect(c.decide(question(),7),EXPECT_REPLY,6000,"question");
        expect(c.decide(discursive(),8),CONTINUE,4000,"conversational_continue");
    }
    @Test public void slidingLimitExpiresAtExactBoundary(){
        for(TurnPolicy.UserMode mode:TurnPolicy.UserMode.values()){
            TurnPolicy p=new TurnPolicy(mode);
            int cap=mode==CONTINUOUS?12:6;
            long window=mode==CONTINUOUS?120_000L:60_000L;
            long reply=mode==CONTINUOUS?6000:5000;
            for(int i=0;i<cap;i++)expect(p.decide(question(),i*10),EXPECT_REPLY,reply,"question");
            expect(p.decide(question(),window-1),COMPLETE,0,"rate_limited");
            expect(p.decide(question(),window),EXPECT_REPLY,reply,"question");
            expect(p.decide(question(),window+1),COMPLETE,0,"rate_limited");
            expect(p.decide(question(),window+10),EXPECT_REPLY,reply,"question");
        }
    }
    @Test public void rateLimitAlsoBlocksSpontaneousReopen(){
        TurnPolicy p=new TurnPolicy(NATURAL);
        for(int i=0;i<6;i++)expect(p.decide(question(),i),EXPECT_REPLY,5000,"question");
        expect(p.decide(discursive(),6),COMPLETE,0,"rate_limited");
        expect(p.decide(discursive(),60_000),CONTINUE,2500,"conversational_continue");
    }
    @Test public void profilesAndPreferenceSanitization(){
        assertEquals(NATURAL,TurnPolicy.UserMode.fromPreference(null));
        assertEquals(NATURAL,TurnPolicy.UserMode.fromPreference("broken"));
        assertEquals(NATURAL,TurnPolicy.UserMode.fromPreference("natural"));
        assertEquals(ESSENTIAL,TurnPolicy.UserMode.fromPreference("essential"));
        assertEquals(CONTINUOUS,TurnPolicy.UserMode.fromPreference("continuous"));
        TurnPolicy.Decision initial=TurnPolicy.initial(true);
        assertEquals(12000,initial.listenWindowMs);assertTrue(initial.playCue);
        assertFalse(TurnPolicy.initial(false).playCue);
        TurnPolicy p=new TurnPolicy(NATURAL);
        TurnPolicy.Decision reply=p.decide(question(),0);
        TurnPolicy.Decision spontaneous=p.decide(discursive(),1);
        for(TurnPolicy.Decision d:new TurnPolicy.Decision[]{initial,reply}){
            assertEquals(2,d.vadMode);assertEquals(12,d.startWindowFrames);
            assertEquals(8,d.startVoicedFrames);assertEquals(90,d.endQuietFrames);
            assertEquals(20,d.leadFrames);assertEquals(30000,d.maxCaptureMs);
        }
        assertEquals(3,spontaneous.vadMode);assertEquals(25,spontaneous.startWindowFrames);
        assertEquals(14,spontaneous.startVoicedFrames);assertEquals(70,spontaneous.endQuietFrames);
        assertEquals(30,spontaneous.leadFrames);assertEquals(12000,spontaneous.maxCaptureMs);
        assertFalse(reply.playCue);assertFalse(spontaneous.playCue);
        for(TurnPolicy.Decision d:new TurnPolicy.Decision[]{initial,reply,spontaneous}){
            assertEquals(350,d.postPlaybackGuardMs);assertEquals(300,d.onsetGraceMs);
        }
    }
    @Test public void questionAndClosingExtraction(){
        TurnPolicy.TurnSignals q=transcript("A che"," ora?"," \u201d)  ");
        assertTrue(q.transcriptPresent);assertTrue(q.endedWithQuestion);assertFalse(q.closingReply);
        assertFalse(transcript("Che ora? Ho capito.").endedWithQuestion);
        assertFalse(transcript(" \t ").transcriptPresent);
        for(String c:new String[]{"Prego!","di nulla","Di niente.","Figurati.","A presto",
                "Alla prossima","BUONANOTTE","buona  notte!","Ciao, a presto.",
                "Va bene ciao","Perfetto ciao","OK CIAO"}){
            assertTrue(c,transcript(c).closingReply);
        }
        assertFalse(transcript("Ciao?").closingReply);
        assertFalse(transcript("ciaone").closingReply);
        assertFalse(transcript("Ciao, ti racconto una lunga storia che richiede molto tempo per essere raccontata.").closingReply);
        assertFalse(transcript("Grazie, ho impostato il timer.").closingReply);
    }
    @Test public void tailIsBoundedAcrossDeltasAndReset(){
        TurnPolicy.TranscriptTail b=new TurnPolicy.TranscriptTail();
        b.append("ignored");assertFalse(b.snapshot(false,false,false,false,false,false).transcriptPresent);
        b.begin();
        for(int i=0;i<1000;i++)b.append("abcdefghij");
        b.append("?");
        assertEquals(256,b.retainedLength());assertEquals(10001,b.nonSpaceCount());
        b.seal();b.append("late text");
        assertTrue(b.snapshot(false,false,false,false,false,false).endedWithQuestion);
        assertFalse(b.snapshot(false,false,false,false,false,false).closingReply);
        b.clear();assertEquals(0,b.retainedLength());assertEquals(0,b.nonSpaceCount());
        assertFalse(b.snapshot(false,false,false,false,false,false).transcriptPresent);
        b.begin();b.append("Prego.");
        assertTrue(b.snapshot(false,false,false,false,false,false).closingReply);
        b.clear();b.begin();b.append("Ciao");
        for(int i=0;i<300;i++)b.append(" ");
        assertFalse(b.snapshot(false,false,false,false,false,false).closingReply);
    }
    @Test public void allTwelveToolNamesAreClassified(){
        String[] mutations={"set_volume","create_alarm","create_recurring_alarm","edit_alarm",
                "enable_alarm","disable_alarm","delete_alarm","pause_timer","resume_timer","delete_timer"};
        for(String name:mutations){assertTrue(TurnPolicy.isMutatingTool(name));assertEquals(name,TurnPolicy.safeToolName(name));}
        for(String name:new String[]{"get_device_status","list_events"}){
            assertFalse(TurnPolicy.isMutatingTool(name));assertEquals(name,TurnPolicy.safeToolName(name));
        }
        assertEquals("unknown",TurnPolicy.safeToolName("arbitrary"));
        assertEquals("unknown",TurnPolicy.safeToolName(null));
    }
}
