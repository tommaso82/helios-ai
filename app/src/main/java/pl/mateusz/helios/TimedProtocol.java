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
    static byte[] createRecurring(long id,AlarmSchedule schedule){
        if(!schedule.recurring())throw new IllegalArgumentException("not recurring");
        return request(id,5,schedule.wire());
    }
    static byte[] edit(long id,Event e,AlarmSchedule schedule){
        if(!e.alarm||e.schedule==null||e.schedule.recurring()!=schedule.recurring())throw new IllegalArgumentException("alarm schedule");
        // Only alter the clock time. Keep date/recurrence bytes, ringtone,
        // event metadata and unknown fields (including nested time fields).
        if(!Objects.equals(e.schedule.date,schedule.date)||!e.schedule.days.equals(schedule.days))throw new IllegalArgumentException("calendar change");
        List<Field> original=parse(e.raw);
        ByteArrayOutputStream time=new ByteArrayOutputStream();
        for(Field f:parse(bytes(original,2)))if(f.n<1||f.n>4)time.write(f.raw,0,f.raw.length);
        byte[] replacement=bytes(parse(schedule.wire()),2);time.write(replacement,0,replacement.length);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        for(Field f:original){
            byte[] raw=f.n==2?msg(2,time.toByteArray()):f.raw;
            out.write(raw,0,raw.length);
        }
        return request(id,8,join(msg(1,e.idBytes),msg(2,out.toByteArray())));
    }
    static byte[] list(long id){return request(id,1,new byte[0]);}
    static byte[] stop(long id){return request(id,3,num(1,1));}
    static byte[] snooze(long id,Event e){if(!e.alarm)throw new IllegalArgumentException();return request(id,4,msg(1,e.idBytes));}
    static byte[] toggle(long id,Event e,boolean enabled){return request(id,e.alarm?6:7,join(msg(1,e.idBytes),num(2,enabled?1:0)));}
    static byte[] delete(long id,Event e){return request(id,2,msg(e.alarm?1:2,msg(1,e.raw)));}
    static final class Field {
        final int n,w; final long value; final byte[] b,raw;
        Field(int n,int w,long value,byte[] b,byte[] raw){this.n=n;this.w=w;this.value=value;this.b=b;this.raw=raw;}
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
            int start=p[0];long tag=readVar(data,p);int w=(int)(tag&7);long fn=tag>>>3;
            if(fn==0||fn>536870911L)throw new IllegalArgumentException("tag");
            int n=(int)fn;
            if(w==0){long value=readVar(data,p);fields.add(new Field(n,w,value,null,Arrays.copyOfRange(data,start,p[0])));continue;}
            if(w==2){long len=readVar(data,p);if(len<0||len>data.length-p[0])throw new IllegalArgumentException("length");
                byte[] val=Arrays.copyOfRange(data,p[0],p[0]+(int)len);p[0]+=(int)len;fields.add(new Field(n,w,0,val,Arrays.copyOfRange(data,start,p[0])));continue;}
            int len=w==1?8:w==5?4:0;
            if(len==0||len>data.length-p[0])throw new IllegalArgumentException("wire");p[0]+=len;fields.add(new Field(n,w,0,null,Arrays.copyOfRange(data,start,p[0])));
        }return fields;
    }
    static Field single(List<Field> f,int n,int w){
        Field result=null;for(Field x:f)if(x.n==n){if(x.w!=w||result!=null)throw new IllegalArgumentException("duplicate or wire field "+n);result=x;}return result;
    }
    static byte[] bytes(List<Field> f,int n){Field x=single(f,n,2);return x==null?null:x.b;}
    static long scalar(List<Field> f,int n,long fallback){Field x=single(f,n,0);return x==null?fallback:x.value;}
    static SortedSet<Integer> days(byte[] packed){
        TreeSet<Integer> days=new TreeSet<>();
        for(Field x:parse(packed))if(x.n==1){
            if(x.w==0)addDay(days,x.value);
            else if(x.w==2){int[] p={0};while(p[0]<x.b.length)addDay(days,readVar(x.b,p));}
            else throw new IllegalArgumentException("day wire");
        }
        if(days.isEmpty())throw new IllegalArgumentException("empty recurrence");
        return days;
    }
    private static void addDay(Set<Integer> d,long n){if(n<0||n>6||!d.add((int)n))throw new IllegalArgumentException("invalid day");}
    static byte[] first(List<Field> f,int n){for(Field x:f)if(x.n==n&&x.w==2)return x.b;return null;}
    static long integer(List<Field> f,int n,long fallback){for(Field x:f)if(x.n==n&&x.w==0)return x.value;return fallback;}
    static long requestId(List<Field> result){byte[] b=bytes(result,1);if(b==null)return -1;return scalar(parse(b),1,-1);}
    // The launcher handles the timed-events response payload without gating on field 2.
    static byte[][] listResponse(List<Field> result){
        byte[] response=bytes(result,7);
        if(response==null)return null;
        byte[] lists=bytes(parse(response),1);
        if(lists==null)return null;
        List<Field> pair=parse(lists);
        return new byte[][]{bytes(pair,1),bytes(pair,2)};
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
        ArrayList<Event> out=new ArrayList<>();Set<String> ids=new HashSet<>();
        for(Field f:parse(list)){if(f.n!=1)continue;if(f.w!=2||out.size()>=100)throw new IllegalArgumentException("invalid event list");
            List<Field> event=parse(f.b);byte[] id=bytes(event,1);if(id==null||id.length==0||id.length>1024)throw new IllegalArgumentException("missing event ID");
            Event e=new Event(alarm,id,f.b,event);
            if(!ids.add(e.ref))throw new IllegalArgumentException("duplicate event ID");
            out.add(e);}
        return Collections.unmodifiableList(out);
    }
    static final class Event {
        final boolean alarm; final byte[] idBytes,raw; final String label,ref; final long state;
        final AlarmSchedule schedule;
        final Long durationMs,deadlineMs,alternateTimeMs;
        Event(boolean alarm,byte[] id,byte[] raw,List<Field> fields){
            this.alarm=alarm;this.idBytes=id.clone();this.raw=raw.clone();state=scalar(fields,alarm?5:2,-1);
            ref=reference(alarm,id);String description=alarm?"Sveglia":"Timer";
            if(alarm){
                schedule=AlarmSchedule.decode(fields);
                if(schedule!=null)description+=" "+schedule.description();
                durationMs=null;deadlineMs=null;alternateTimeMs=null;
            }else{
                schedule=null;
                durationMs=optionalLong(fields,3);deadlineMs=optionalLong(fields,5);alternateTimeMs=optionalLong(fields,4);
                if(deadlineMs!=null&&alternateTimeMs!=null)throw new IllegalArgumentException("timer oneof");
                byte[] name=bytes(fields,6);if(name!=null&&name.length<=120){String s=new String(name,StandardCharsets.UTF_8).replaceAll("[\\p{Cntrl}]"," ").trim();if(!s.isEmpty())description+=" "+s;}
            }
            label=description+" [stato "+state+"]";
        }
        private static Long optionalLong(List<Field> f,int n){
            Field x=single(f,n,0);if(x==null)return null;if(x.value<0)throw new IllegalArgumentException("negative time");return x.value;
        }
        boolean mutableState(){return alarm?(state==1||state==4):(state==1||state==2);}
    }
    static String reference(boolean alarm,byte[] id){
        try{
            java.security.MessageDigest d=java.security.MessageDigest.getInstance("SHA-256");d.update((byte)(alarm?1:2));byte[] h=d.digest(id);
            StringBuilder s=new StringBuilder();for(byte b:h)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();
        }catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
}
