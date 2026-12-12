package pl.mateusz.helios;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.SystemClock;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLSocketFactory;

/** One socket per conversation. Strictly half duplex: release capture before writing PCM. */
final class GeminiLiveClient implements VoiceSession {
    private static final int RATE=16000, OUTPUT_RATE=24000;
    private static final long SESSION_MS=8*60_000L;
    private final Context context;
    private final String key,model,voiceName;
    private final int captureSource;
    private final AssistClient.Listener listener;
    private volatile boolean cancelled,finish,stopFollowUp;
    private long sessionDeadline;
    private String phase="connect";
    private final DeviceTools tools;
    private final boolean timed;
    private final java.util.LinkedHashMap<String,JSONObject> completedTools=new java.util.LinkedHashMap<>();

    GeminiLiveClient(Context context,String key,String model,AssistClient.Listener listener){
        this(context,key,model,listener,false);
    }
    GeminiLiveClient(Context context,String key,String model,AssistClient.Listener listener,boolean timed){
        this.context=context.getApplicationContext();this.key=key;this.model=model;this.listener=listener;this.timed=timed;this.tools=new DeviceTools(this.context,timed);this.voiceName=AlphaPrefs.voice(this.context);this.captureSource=AlphaPrefs.liveSource(this.context);
    }
    public void cancel(){cancelled=true;finish=true;}
    public void finishSpeech(){finish=true;}
    public void cancelFollowUp(){stopFollowUp=true;}
    private void state(String value){listener.onState(value);}
    private void event(String name,String detail){listener.onEvent(name,detail);}
    private final class Socket extends WebSocketClient {
        final ArrayBlockingQueue<JSONObject> messages=new ArrayBlockingQueue<>(128);
        volatile String failure;
        Socket(URI uri){super(uri);}
        @Override public void onOpen(ServerHandshake handshake){}
        @Override public void onMessage(String text){
            try{if(text.length()>1_000_000||!messages.offer(new JSONObject(text)))failure="Server message overflow";}
            catch(Exception e){failure="Invalid server message";}
        }
        @Override public void onMessage(ByteBuffer data){onMessage(StandardCharsets.UTF_8.decode(data).toString());}
        @Override public void onClose(int code,String reason,boolean remote){failure="WebSocket closed ("+code+")";}
        @Override public void onError(Exception e){failure="WebSocket transport error ("+e.getClass().getSimpleName()+")";}
        void check() throws IOException{
            if(cancelled)throw new IOException("Cancelled");
            if(failure!=null)throw new IOException(failure);
            if(!isOpen())throw new IOException("WebSocket not open");
            if(SystemClock.elapsedRealtime()>=sessionDeadline)throw new IOException("Session limit");
        }
        void json(JSONObject object) throws Exception{check();send(object.toString());}
        JSONObject next(long deadline) throws Exception{
            while(SystemClock.elapsedRealtime()<deadline){
                check();JSONObject m=messages.poll(50,TimeUnit.MILLISECONDS);if(m!=null)return m;
            }throw new IOException("Gemini timeout · "+phase);
        }
    }
    @Override public void run(){
        if(cancelled)return;
        Socket socket=null;
        AudioManager manager=(AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
        AudioManager.OnAudioFocusChangeListener focus=change->{if(change<0)cancel();};
        sessionDeadline=SystemClock.elapsedRealtime()+SESSION_MS;
        try{
            state("Connessione a Gemini Live…");
            URI uri=URI.create("wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key="+URLEncoder.encode(key,"UTF-8"));
            socket=new Socket(uri);
            socket.setSocketFactory(SSLSocketFactory.getDefault());
            if(!socket.connectBlocking(12,TimeUnit.SECONDS))throw new IOException(socket.failure==null?"Connection timeout":socket.failure);
            phase="setup";
            socket.json(GeminiProtocol.setup(model,timed,voiceName));
            long setupDeadline=SystemClock.elapsedRealtime()+15000;
            while(!socket.next(setupDeadline).has("setupComplete")){}
            event("gemini_connected","model="+model+" voice="+voiceName);
            manager.requestAudioFocus(focus,AudioManager.STREAM_MUSIC,AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
            for(int turn=0;turn<20&&!cancelled&&SystemClock.elapsedRealtime()<sessionDeadline;turn++){
                if(turn>0&&stopFollowUp)break;
                phase="capture";
                JSONObject first=capture(socket,turn>0);
                if(first==null)break;
                phase="playback";
                play(socket,first);
                if(!cancelled)SystemClock.sleep(250);
            }
            if(!cancelled)state("Pronto");
        }catch(Exception e){
            // Do not log URI, API key, server payload or conversation contents.
            if(!cancelled){
                String detail=e instanceof IOException?e.getMessage():e.getClass().getSimpleName();
                event("test_error","phase="+phase+" error="+detail);state("Gemini: "+detail);
            }
        }finally{
            if(socket!=null)socket.close();
            if(manager!=null)manager.abandonAudioFocus(focus);
            event("ready","microphone_off");
        }
    }
    private static boolean response(JSONObject m){
        if(m.has("toolCall"))return true;
        JSONObject c=m.optJSONObject("serverContent");
        return c!=null&&(c.has("modelTurn")||c.optBoolean("turnComplete")||c.optBoolean("generationComplete"));
    }
    private JSONObject capture(Socket socket,boolean followUp) throws Exception{
        finish=false;
        int min=AudioRecord.getMinBufferSize(RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
        if(min<=0)throw new IOException("Microphone buffer unavailable");
        AudioRecord record=null;
        long start=SystemClock.elapsedRealtime(),lastVoice=start;
        boolean speech=false,started=false;
        String endReason="finish";
        int consecutive=0;double floor=12;
        AdaptiveDecimator decimator=new AdaptiveDecimator(RATE,800);
        short[] raw=new short[2048],pcm=new short[320];
        byte[] packet=new byte[3200];int used=0;long samples=0;
        JSONObject pending=null;
        AudioManager microphone=(AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
        long muteCheck=0,silencedSince=-1;
        try{
            if(microphone.isMicrophoneMute())return null;
            record=new AudioRecord(captureSource,RATE,AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,Math.max(16384,min*4));
            if(record.getState()!=AudioRecord.STATE_INITIALIZED)throw new IOException("Microphone unavailable");
            // The socket setup and recorder initialization are complete. Play a short
            // cue before starting capture, so the cue cannot enter our own PCM.
            if(AlphaPrefs.listenCue(context)){
                playListenCue();
                if(cancelled||microphone.isMicrophoneMute())return null;
            }
            record.startRecording();
            if(record.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("Microphone not recording");
            started=true;start=lastVoice=SystemClock.elapsedRealtime();
            event("microphone_started","requested_source="+captureSource+" source="+record.getAudioSource()+" rate=16000 session="+record.getAudioSessionId()+" routed="+WakeWordListener.routed(record));state(followUp?"Ti ascolto ancora…":"Ti ascolto…");
            while(!finish&&!cancelled){
                socket.check();
                JSONObject msg;
                while((msg=socket.messages.poll())!=null){
                    if(msg.has("goAway"))throw new IOException("Server session ending");
                    if(response(msg)){pending=msg;break;}
                    JSONObject activity=msg.optJSONObject("voiceActivity");
                    if(activity!=null&&"ACTIVITY_START".equals(activity.optString("type"))){speech=true;lastVoice=SystemClock.elapsedRealtime();}
                }
                if(pending!=null)break;
                long now=SystemClock.elapsedRealtime();
                if(now>=muteCheck){
                    muteCheck=now+300;
                    if(microphone.isMicrophoneMute()){cancel();break;}
                    String silenced=WakeWordListener.clientSilenced(record);
                    if("true".equals(silenced)){
                        if(silencedSince<0){silencedSince=now;event("capture_policy","source="+record.getAudioSource()+" silenced=true session="+record.getAudioSessionId());}
                        else if(now-silencedSince>=1200)throw new IOException("Microfono silenziato da Android");
                    }else if("false".equals(silenced)){
                        if(silencedSince>=0)event("capture_policy","source="+record.getAudioSource()+" silenced=false session="+record.getAudioSessionId());
                        silencedSince=-1;
                    }
                }
                if(now-start>=30000){endReason="capture_limit";break;}
                if(!speech&&now-start>=(followUp?7000:12000)){endReason="no_speech";break;}
                if(speech&&now-lastVoice>=1600){endReason="local_silence";break;}
                int count=record.read(raw,0,raw.length,AudioRecord.READ_NON_BLOCKING);
                if(count<0)throw new IOException("Microphone read failed: "+count);
                if(count>0)decimator.push(raw,count,now);
                int out;
                while((out=decimator.poll(pcm,0,pcm.length))>0){
                    double energy=0;
                    for(int i=0;i<out;i++){
                        int value=pcm[i];energy+=(double)value*value;
                        packet[used++]=(byte)value;packet[used++]=(byte)(value>>8);
                        if(used==packet.length){
                            socket.json(GeminiProtocol.audio(Base64.encodeToString(packet,Base64.NO_WRAP)));used=0;
                        }
                    }
                    samples+=out;double rms=Math.sqrt(energy/out);
                    if(rms>Math.max(30,floor*2.5)){
                        if(++consecutive>=3){speech=true;lastVoice=now;}
                    }else{consecutive=0;if(!speech)floor=.98*floor+.02*rms;}
                }
                if(count==0)SystemClock.sleep(5);
            }
        }finally{
            if(record!=null){try{record.stop();}catch(Exception ignored){}record.release();}
            if(started)event("microphone_released","source="+captureSource+" samples="+samples+" decim="+decimator.factor()+" measured_rate="+Math.round(decimator.measuredRate()));
        }
        if(cancelled)return null;
        event("capture_end","reason="+(pending!=null?"server_response":endReason)+" speech="+speech+" samples="+samples+" followup="+followUp);
        if(pending!=null){socket.json(GeminiProtocol.endAudio());return pending;}
        if(!speech&&!finish)return null;
        if(used>0)socket.json(GeminiProtocol.audio(Base64.encodeToString(packet,0,used,Base64.NO_WRAP)));
        socket.json(GeminiProtocol.endAudio());phase="response";event("audio_end","samples="+samples);state("Elaborazione…");
        long deadline=SystemClock.elapsedRealtime()+45000;
        while(true){JSONObject msg=socket.next(deadline);if(msg.has("goAway"))throw new IOException("Server session ending");if(response(msg)){event("response_started","tool="+msg.has("toolCall"));return msg;}}
    }
    private void playListenCue(){
        AudioTrack tone=null;
        try{
            int rate=24000,n=1920;
            short[] pcm=new short[n];
            for(int i=0;i<n;i++){
                double env=Math.min(1.0,Math.min(i,n-1-i)/240.0);
                pcm[i]=(short)(2400*env*Math.sin(2*Math.PI*880*i/rate));
            }
            tone=new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(n*2).setTransferMode(AudioTrack.MODE_STATIC).build();
            if(tone.getState()!=AudioTrack.STATE_INITIALIZED||tone.write(pcm,0,n)!=n)throw new IOException("cue unavailable");
            tone.play();
            long until=SystemClock.elapsedRealtime()+500;
            while(!cancelled&&(tone.getPlaybackHeadPosition()&0xffffffffL)<n&&SystemClock.elapsedRealtime()<until)SystemClock.sleep(5);
            event("listen_cue","drained="+((tone.getPlaybackHeadPosition()&0xffffffffL)>=n));
        }catch(Exception e){event("listen_cue","unavailable");}
        finally{if(tone!=null){try{tone.stop();}catch(RuntimeException ignored){}tone.release();}}
    }
    private void handleTools(Socket socket,JSONObject call) throws Exception{
        if(call==null)return;
        JSONArray calls=call.optJSONArray("functionCalls");if(calls==null||calls.length()>8)throw new IOException("Invalid tool calls");
        JSONArray responses=new JSONArray();
        for(int i=0;i<calls.length();i++){
            socket.check();JSONObject f=calls.getJSONObject(i);
            String id=f.optString("id"),name=f.optString("name");
            if(id.isEmpty()||id.length()>256||name.length()>80)throw new IOException("Invalid tool identifier");
            JSONObject cached=completedTools.get(id);
            if(cached==null){
                if(completedTools.size()>=64)throw new IOException("Tool limit");
                state("Esecuzione comando…");
                long toolStart=SystemClock.elapsedRealtime();
                String safeName=java.util.Arrays.asList("get_device_status","set_volume","list_events","create_alarm","disable_alarm","pause_timer","resume_timer","delete_timer").contains(name)?name:"unknown";
                event("native_tool_start",safeName);
                JSONObject result=tools.execute(name,f.optJSONObject("args"));
                cached=new JSONObject().put("id",id).put("name",name).put("response",result);completedTools.put(id,cached);
                String resultStatus=result.optString("status","unknown");
                if(!java.util.Arrays.asList("verified","rejected","unknown").contains(resultStatus))resultStatus="unknown";
                event("native_tool",safeName+" status="+resultStatus+" elapsed_ms="+(SystemClock.elapsedRealtime()-toolStart));
            }
            responses.put(cached);
        }
        socket.json(new JSONObject().put("toolResponse",new JSONObject().put("functionResponses",responses)));
    }
    private void play(Socket socket,JSONObject first) throws Exception{
        AudioTrack track=null;long frames=0;boolean complete=false;
        long deadline=SystemClock.elapsedRealtime()+90000;
        try{
            JSONObject msg=first;
            while(!cancelled){
                if(msg.has("toolCall")){handleTools(socket,msg.optJSONObject("toolCall"));deadline=Math.min(sessionDeadline,SystemClock.elapsedRealtime()+90000);}
                JSONObject c=msg.optJSONObject("serverContent");
                if(c!=null){
                    JSONObject turn=c.optJSONObject("modelTurn");
                    JSONArray parts=turn==null?null:turn.optJSONArray("parts");
                    if(parts!=null)for(int i=0;i<parts.length();i++){
                        JSONObject part=parts.optJSONObject(i),blob=part==null?null:part.optJSONObject("inlineData");
                        if(blob==null||!blob.optString("mimeType").startsWith("audio/pcm"))continue;
                        String mime=blob.optString("mimeType");
                        if(mime.contains("rate=")&&!mime.contains("rate=24000"))throw new IOException("Unsupported PCM rate");
                        byte[] audio=Base64.decode(blob.getString("data"),Base64.DEFAULT);
                        if(audio.length%2!=0||audio.length>512000)throw new IOException("Invalid PCM chunk");
                        if(track==null){
                            int min=AudioTrack.getMinBufferSize(OUTPUT_RATE,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT);
                            if(min<=0)throw new IOException("Speaker buffer unavailable");
                            track=new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(OUTPUT_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                                    .setBufferSizeInBytes(Math.max(min,12000)).setTransferMode(AudioTrack.MODE_STREAM).build();
                            if(track.getState()!=AudioTrack.STATE_INITIALIZED)throw new IOException("Speaker unavailable");
                            track.play();event("playback_started","PCM 24000");state("Sto rispondendo…");
                        }
                        for(int offset=0;offset<audio.length&&!cancelled;){
                            if(SystemClock.elapsedRealtime()>deadline)throw new IOException("Playback timeout");
                            int written=track.write(audio,offset,Math.min(1920,audio.length-offset),AudioTrack.WRITE_BLOCKING);
                            if(written<=0||written%2!=0)throw new IOException("Speaker write failed: "+written);
                            offset+=written;frames+=written/2;
                        }
                    }
                    if(c.optBoolean("interrupted"))throw new IOException("Gemini interrupted");
                    if(c.optBoolean("turnComplete")){complete=true;break;}
                }
                if(msg.has("goAway"))throw new IOException("Server session ending");
                msg=socket.next(deadline);
            }
            if(track!=null&&!cancelled&&complete){
                long drain=SystemClock.elapsedRealtime()+5000;
                while(!cancelled&&(track.getPlaybackHeadPosition()&0xffffffffL)<frames){
                    if(SystemClock.elapsedRealtime()>drain)throw new IOException("Speaker drain timeout");
                    SystemClock.sleep(20);
                }
                if(!cancelled)event("playback_completed","frames="+frames);
            }
        }finally{
            if(track!=null){try{track.pause();track.flush();track.stop();}catch(Exception ignored){}track.release();}
        }
    }
}
