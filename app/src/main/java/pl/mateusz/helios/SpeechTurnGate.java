package pl.mateusz.helios;

import java.util.Arrays;

/** Local VAD evidence, not RMS. All durations are in 10 ms PCM frames. */
final class SpeechTurnGate {
    enum Event { WAIT, START, SPEECH, END }
    static final int START_WINDOW=12, START_VOICED=8, END_QUIET=90;
    private final boolean[] recent=new boolean[START_WINDOW];
    private int pos,voiced,quiet;
    private boolean started,ended;
    Event step(boolean voice){
        if(ended)throw new IllegalStateException("turn ended");
        if(!started){
            if(recent[pos])voiced--;
            recent[pos]=voice;if(voice)voiced++;
            pos=(pos+1)%recent.length;
            if(voiced>=START_VOICED){started=true;quiet=0;return Event.START;}
            return Event.WAIT;
        }
        quiet=voice?0:quiet+1;
        if(quiet>=END_QUIET){ended=true;return Event.END;}
        return Event.SPEECH;
    }
    boolean started(){return started;}
    void reset(){Arrays.fill(recent,false);pos=voiced=quiet=0;started=ended=false;}
}
