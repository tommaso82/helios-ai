package pl.mateusz.helios;
final class WakeOptions {
    static final int AUTO=0, OFF=1, ON=2;
    static int effect(int value){return value>=AUTO && value<=ON?value:AUTO;}
    static int cutoff(int value){return value>=10 && value<=99?value:0;}
    static float threshold(String model,int percent){
        int value=cutoff(percent);
        return value==0?("friday".equals(model)?0.66f:0.85f):value/100f;
    }
    static int remaining(int ignoreWindows){return Math.max(0,-ignoreWindows);}
}
