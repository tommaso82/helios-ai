package pl.mateusz.helios;

/** Local, deterministic follow-up policy. One instance per Live session. */
final class TurnPolicy {
    enum UserMode {
        ESSENTIAL, NATURAL, CONTINUOUS;
        static UserMode fromPreference(String value){
            if("essential".equals(value))return ESSENTIAL;
            if("continuous".equals(value))return CONTINUOUS;
            return NATURAL;
        }
        String preference(){return name().toLowerCase(java.util.Locale.ROOT);}
    }
    enum FollowUpMode { COMPLETE, CONTINUE, EXPECT_REPLY }

    static final class TurnSignals {
        final boolean hadMutatingToolVerified,hadStatusToolVerified,hadListToolVerified,hadToolFailure;
        final boolean transcriptPresent,endedWithQuestion,closingReply,emptyTurn,errorOrCancelled;
        TurnSignals(boolean mutating,boolean status,boolean list,boolean failure,
                boolean present,boolean question,boolean closing,boolean empty,boolean error){
            hadMutatingToolVerified=mutating;hadStatusToolVerified=status;hadListToolVerified=list;
            hadToolFailure=failure;transcriptPresent=present;endedWithQuestion=question;
            closingReply=closing;emptyTurn=empty;errorOrCancelled=error;
        }
    }

    static final class Decision {
        final FollowUpMode mode;
        final long listenWindowMs,maxCaptureMs,postPlaybackGuardMs,onsetGraceMs;
        final int vadMode,startWindowFrames,startVoicedFrames,endQuietFrames,leadFrames;
        final boolean playCue;
        final String reason;
        private Decision(FollowUpMode mode,long window,boolean playCue,String reason){
            this.mode=mode;listenWindowMs=window;this.playCue=playCue;this.reason=reason;
            boolean spontaneous=mode==FollowUpMode.CONTINUE;
            vadMode=spontaneous?3:2;
            startWindowFrames=spontaneous?25:12;
            startVoicedFrames=spontaneous?14:8;
            endQuietFrames=spontaneous?70:90;
            leadFrames=spontaneous?30:20;
            maxCaptureMs=spontaneous?12_000:30_000;
            postPlaybackGuardMs=350;
            onsetGraceMs=300;
        }
    }

    private final UserMode userMode;
    private final long[] reopenTimes;
    private final long reopenWindowMs;
    private final int continueCap;
    private int consecutiveContinue,oldest,count;

    TurnPolicy(UserMode userMode){
        if(userMode==null)throw new IllegalArgumentException("user mode");
        this.userMode=userMode;
        boolean continuous=userMode==UserMode.CONTINUOUS;
        reopenTimes=new long[continuous?12:6];
        reopenWindowMs=continuous?120_000L:60_000L;
        continueCap=continuous?6:2;
    }

    /** Initial capture uses the reply profile, not a counted microphone reopening. */
    static Decision initial(boolean playCue){
        return new Decision(FollowUpMode.EXPECT_REPLY,12_000,playCue,"initial");
    }
    private static Decision complete(String reason){
        return new Decision(FollowUpMode.COMPLETE,0,false,reason);
    }
    private boolean allowReopen(long nowMs){
        while(count>0&&nowMs-reopenTimes[oldest]>=reopenWindowMs){
            oldest=(oldest+1)%reopenTimes.length;count--;
        }
        if(count==reopenTimes.length)return false;
        reopenTimes[(oldest+count)%reopenTimes.length]=nowMs;count++;
        return true;
    }
    Decision decide(TurnSignals s,long nowMs){
        if(s.emptyTurn||s.errorOrCancelled)return complete("empty_or_error");
        if(!s.transcriptPresent)return complete("missing_transcript");
        if(s.endedWithQuestion){
            if(!allowReopen(nowMs))return complete("rate_limited");
            consecutiveContinue=0;
            return new Decision(FollowUpMode.EXPECT_REPLY,userMode==UserMode.CONTINUOUS?6000:5000,false,"question");
        }
        if(s.closingReply)return complete("closing_reply");
        if(s.hadMutatingToolVerified||s.hadStatusToolVerified)return complete("tool_verified");
        if(userMode==UserMode.ESSENTIAL)return complete("essential_mode");
        if(consecutiveContinue>=continueCap)return complete("continue_cap");
        if(!allowReopen(nowMs))return complete("rate_limited");
        consecutiveContinue++;
        return new Decision(FollowUpMode.CONTINUE,userMode==UserMode.CONTINUOUS?4000:2500,false,"conversational_continue");
    }

    static boolean isMutatingTool(String name){
        if(name==null)return false;
        switch(name){
            case "set_volume":case "create_alarm":case "create_recurring_alarm":
            case "edit_alarm":case "enable_alarm":case "disable_alarm":case "delete_alarm":
            case "pause_timer":case "resume_timer":case "delete_timer":return true;
            default:return false;
        }
    }
    static String safeToolName(String name){
        return isMutatingTool(name)||"get_device_status".equals(name)||"list_events".equals(name)?name:"unknown";
    }

    /** Socket callback and conversation worker share only this bounded, erasable tail.
     * No transcript strings are returned, logged or retained by the policy. */
    static final class TranscriptTail {
        private static final String[] CLOSINGS={"prego","di nulla","di niente","figurati","a presto",
                "alla prossima","buonanotte","buona notte","ciao","va bene ciao","perfetto ciao","ok ciao"};
        private final char[] tail=new char[256];
        private int head,size;
        private long nonSpace;
        private boolean present,active;

        synchronized void begin(){clear();active=true;}
        synchronized void clear(){
            java.util.Arrays.fill(tail,'\0');head=size=0;nonSpace=0;present=active=false;
        }
        synchronized void seal(){active=false;}
        synchronized void append(String delta){
            if(!active||delta==null)return;
            for(int i=0;i<delta.length();i++){
                char c=delta.charAt(i);
                if(!space(c)){present=true;if(nonSpace<Long.MAX_VALUE)nonSpace++;}
                if(size<tail.length){tail[(head+size)%tail.length]=c;size++;}
                else{tail[head]=c;head=(head+1)%tail.length;}
            }
        }
        synchronized int retainedLength(){return size;}
        synchronized long nonSpaceCount(){return nonSpace;}
        private char at(int i){return tail[(head+i)%tail.length];}
        private static boolean space(char c){return Character.isWhitespace(c)||Character.isSpaceChar(c);}
        private static boolean closingWrapper(char c){
            return c=='"'||c=='\''||c=='\u2019'||c=='\u201d'||c=='\u00bb'||c==')'||c==']'||c=='}';
        }
        private static boolean punctuation(char c){
            int t=Character.getType(c);
            return t==Character.CONNECTOR_PUNCTUATION||t==Character.DASH_PUNCTUATION||
                    t==Character.START_PUNCTUATION||t==Character.END_PUNCTUATION||
                    t==Character.INITIAL_QUOTE_PUNCTUATION||t==Character.FINAL_QUOTE_PUNCTUATION||
                    t==Character.OTHER_PUNCTUATION;
        }
        private boolean question(){
            for(int i=size-1;i>=0;i--){
                char c=at(i);
                if(!space(c)&&!closingWrapper(c))return c=='?';
            }
            return false;
        }
        private boolean closing(){
            if(!present||nonSpace>40)return false;
            // Do not mistake a truncated suffix for an entire short utterance.
            long retained=0;
            for(int i=0;i<size;i++)if(!space(at(i)))retained++;
            if(retained!=nonSpace)return false;
            int end=size;
            while(end>0&&(space(at(end-1))||punctuation(at(end-1))))end--;
            char[] normalized=new char[256];
            int length=0;
            boolean gap=false;
            try{
                for(int i=0;i<end;i++){
                    char c=at(i);
                    if(space(c)){gap=length>0;continue;}
                    if(gap){normalized[length++]=' ';gap=false;}
                    normalized[length++]=Character.toLowerCase(c);
                }
                for(String phrase:CLOSINGS){
                    int n=phrase.length();
                    if(length<n)continue;
                    boolean match=true;
                    for(int i=0;i<n;i++)if(normalized[i]!=phrase.charAt(i)){match=false;break;}
                    if(match&&(length==n||space(normalized[n])||punctuation(normalized[n])))return true;
                }
                return false;
            }finally{java.util.Arrays.fill(normalized,'\0');}
        }
        synchronized TurnSignals snapshot(boolean mutating,boolean status,boolean list,
                boolean failure,boolean empty,boolean error){
            boolean q=present&&question();
            return new TurnSignals(mutating,status,list,failure,present,q,!q&&closing(),empty,error);
        }
    }
}
