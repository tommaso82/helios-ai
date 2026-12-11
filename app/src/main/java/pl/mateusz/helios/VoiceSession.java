package pl.mateusz.helios;

/** Common lifecycle of the original HA pipeline and an optional direct voice backend. */
interface VoiceSession {
    void run();
    void cancel();
    void cancelFollowUp();
    void finishSpeech();
}
