package pl.mateusz.helios;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class TimedProtocol {
    static final int MAX_BYTES=262144;
    static byte[] num(int field,long value){ByteArrayOutputStream out=new ByteArrayOutputStream(); varint(out,field*8L);varint(out,value);return out.toByteArray();}
    static byte[] msg(int field,byte[] value){ByteArrayOutputStream out=new ByteArrayOutputStream();varint(out,field*8L+2);varint(out,value.length);out.write(value,0,value.length);return out.toByteArray();}
    static byte[] join(byte[]... parts){ByteArrayOutputStream out=new ByteArrayOutputStream();for(byte[] p:parts)out.write(p,0,p.length);return out.toByteArray();}
    static void varint(ByteArrayOutputStream out,long n){while((n&~127L)!=0){out.write((int)(n&127)|128);n>>>=7;}out.write((int)n);}
    static byte[] request(long id,int op,byte[] payload){return join(msg(1,num(1,id)),msg(23,msg(op,payload)));}
    static byte[] create(long id,java.time.ZonedDateTime t){
        byte[] date=join(num(1,t.getYear()),num(2,t.getMonthValue()),num(3,t.getDayOfMonth()));
        byte[] time=join(num(1,t.getHour()),num(2,t.getMinute()));
        return request(id,5,join(msg(2,time),msg(3,date)));
    }
    static byte[] list(long id){return request(id,1,new byte[0]);}
    static byte[] stop(long id){return request(id,3,num(1,1));}
    static byte[] snooze(long id,Event e){if(!e.alarm)throw new IllegalArgumentException();return request(id,4,msg(1,e.idBytes));}
    static byte[] toggle(long id,Event e,boolean enabled){return request(id,e.alarm?6:7,join(msg(1,e.idBytes),num(2,enabled?1:0)));}
    static byte[] delete(long id,Event e){return request(id,2,msg(e.alarm?1:2,msg(1,e.raw)));}
    static final class Field {
        final int n,w; final long value; final byte[] b;
        Field(int n,int w,long value,byte[] b){this.n=n;this.w=w;this.value=value;this.b=b;}
    }
    private static long readVar(byte[] data,int[] pos){
        long v=0;
        for(int i=0;i<10;i++){if(pos[0]>=data.length)throw new IllegalArgumentException("truncated");int x=data[pos[0]++]&255;if(i==9&&(x&254)!=0)throw new IllegalArgumentException("overflow");v|=(long)(x&127)<<(7*i);if((x&128)==0)return v;}
        throw new IllegalArgumentException("varint");
    }
    static List<Field> parse(byte[] data){
        if(data==null||data.length>MAX_BYTES)throw new IllegalArgumentException("size");
        ArrayList<Field> fields=new ArrayList<>();int[] p={0};
        while(p[0]<data.length){
            if(fields.size()>=4096)throw new IllegalArgumentException("too many fields");
            long tag=readVar(data,p);int w=(int)(tag&7);long fn=tag>>>3;
            if(fn==0||fn>536870911L)throw new IllegalArgumentException("tag");
            int n=(int)fn;
            if(w==0){fields.add(new Field(n,w,readVar(data,p),null));continue;}
            if(w==2){long len=readVar(data,p);if(len<0||len>data.length-p[0])throw new IllegalArgumentException("length");
                byte[] val=Arrays.copyOfRange(data,p[0],p[0]+(int)len);p[0]+=(int)len;fields.add(new Field(n,w,0,val));continue;}
            int len=w==1?8:w==5?4:0;
            if(len==0||len>data.length-p[0])throw new IllegalArgumentException("wire");p[0]+=len;
        }return fields;
    }
    static byte[] first(List<Field> f,int n){for(Field x:f)if(x.n==n&&x.w==2)return x.b;return null;}
    static long integer(List<Field> f,int n,long fallback){for(Field x:f)if(x.n==n&&x.w==0)return x.value;return fallback;}
    static long requestId(List<Field> result){byte[] b=first(result,1);if(b==null)return -1;return integer(parse(b),1,-1);}
    // The launcher handles the timed-events response payload without gating on field 2.
    static byte[][] listResponse(List<Field> result){
        byte[] response=first(result,7);
        if(response==null)return null;
        byte[] lists=first(parse(response),1);
        if(lists==null)return null;
        List<Field> pair=parse(lists);
        return new byte[][]{first(pair,1),first(pair,2)};
    }
    static String shape(List<Field> fields){
        StringBuilder out=new StringBuilder();
        for(int i=0;i<Math.min(32,fields.size());i++){
            Field f=fields.get(i);if(i>0)out.append(',');
            out.append(f.n).append('/').append(f.w);
            if(f.w==2)out.append(':').append(f.b.length);
        }
        return out.toString();
    }
    static List<Event> events(byte[] list,boolean alarm){
        ArrayList<Event> out=new ArrayList<>();
        for(Field f:parse(list)){if(f.n!=1||f.w!=2)continue;if(out.size()>=100)throw new IllegalArgumentException("too many events");
            List<Field> event=parse(f.b);byte[] id=first(event,1);if(id==null||id.length==0||id.length>1024)throw new IllegalArgumentException("missing event ID");
            out.add(new Event(alarm,id,f.b,event));}
        return Collections.unmodifiableList(out);
    }
    static final class Event {
        final boolean alarm; final byte[] idBytes,raw; final String label; final long state;
        Event(boolean alarm,byte[] id,byte[] raw,List<Field> fields){
            this.alarm=alarm;this.idBytes=id.clone();this.raw=raw.clone();state=integer(fields,alarm?5:2,-1);
            String suffix=Integer.toHexString(Arrays.hashCode(id));String description=alarm?"Sveglia":"Timer";
            if(alarm){byte[] time=first(fields,2);if(time!=null){List<Field> t=parse(time);long h=integer(t,1,0),m=integer(t,2,0);
                if(h>=0&&h<=23&&m>=0&&m<=59)description+=" "+String.format(Locale.ROOT,"%02d:%02d",h,m);}
                byte[] date=first(fields,3);if(date!=null){List<Field> d=parse(date);long y=integer(d,1,0),mo=integer(d,2,0),day=integer(d,3,0);if(y>=2000&&y<2200&&mo>=1&&mo<=12&&day>=1&&day<=31)description+=" "+day+"/"+mo+"/"+y;}
            }else{byte[] name=first(fields,6);if(name!=null&&name.length<=120){String s=new String(name,StandardCharsets.UTF_8).replaceAll("[\\p{Cntrl}]"," ").trim();if(!s.isEmpty())description+=" "+s;}}
            label=description+" [stato "+state+", rif "+suffix+"]";
        }
    }
}
