package pl.mateusz.helios;

import java.util.ArrayList;
import java.util.Arrays;

/** Pure decision replay, one raw UINT8 score per actual inference, -1 otherwise.
 * Timestamp is end of the 10ms PCM block, not acoustic onset. */
final class WakeLabDecision {
    static int[] hits(int[] raw,int window,float threshold,int warmMs,int coolMs,int releaseCount,boolean legacy) {
        if(window<1||window>100||warmMs<0||coolMs<0||releaseCount<0||threshold<0||threshold>1)throw new IllegalArgumentException();
        int cutoff=(int)(threshold*255f),sum=0,pos=0,below=0,release=0,last=-1;
        int[] ring=new int[window];
        ArrayList<Integer> hits=new ArrayList<>();
        for(int i=0;i<raw.length;i++){
            int v=raw[i];if(v==-1)continue;if(v<0||v>255)throw new IllegalArgumentException();
            int ms=(i+1)*10;
            sum+=v-ring[pos];ring[pos]=v;pos=(pos+1)%window;
            if(v<cutoff)below=Math.min(100,below+1);
            // Once a full low-score run has occurred, latch release until the next hit.
            // Otherwise a high score erases release precisely when a new hit is possible.
            if(last>=0&&release<releaseCount)release=v<cutoff?release+1:0;
            boolean armed=legacy?below>=100:ms>=warmMs&&(last<0||(ms-last>=coolMs&&release>=releaseCount));
            if(armed&&sum>cutoff*window){
                hits.add(ms);last=ms;release=0;
                if(legacy){below=0;sum=pos=0;Arrays.fill(ring,0);}
                else {sum=pos=0;Arrays.fill(ring,0);}
            }
        }
        int[] out=new int[hits.size()];for(int i=0;i<out.length;i++)out[i]=hits.get(i);return out;
    }
    static double peak(int[] raw,int window,int fromMs,int toMs){
        int sum=0,pos=0,max=0;int[] ring=new int[window];
        for(int i=0;i<raw.length;i++){
            int v=raw[i];if(v<0)continue;
            sum+=v-ring[pos];ring[pos]=v;pos=(pos+1)%window;
            int ms=(i+1)*10;if(ms>=fromMs&&ms<=toMs)max=Math.max(max,sum);
        }return max/(255.0*window);
    }
    static int count(int[] raw){int n=0;for(int x:raw)if(x>=0)n++;return n;}
}
