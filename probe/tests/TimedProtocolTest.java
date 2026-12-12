package pl.mateusz.helios.probe;
import java.util.*;
public final class TimedProtocolTest {
    private static void require(boolean v){if(!v)throw new AssertionError();}
    public static void main(String[] args){
        long id=1797035075121L;
        byte[] list=TimedProtocol.list(id);
        require(TimedProtocol.requestId(TimedProtocol.parse(list))==id);
        require(TimedProtocol.first(TimedProtocol.parse(TimedProtocol.first(TimedProtocol.parse(list),23)),1).length==0);
        byte[] stop=TimedProtocol.stop(id);
        byte[] op=TimedProtocol.first(TimedProtocol.parse(TimedProtocol.first(TimedProtocol.parse(stop),23)),3);
        require(TimedProtocol.integer(TimedProtocol.parse(op),1,-1)==1);
        byte[] alarm=TimedProtocol.join(TimedProtocol.msg(1,new byte[]{65,66}),TimedProtocol.msg(2,TimedProtocol.join(TimedProtocol.num(1,7),TimedProtocol.num(2,30))));
        List<TimedProtocol.Event> e=TimedProtocol.events(TimedProtocol.msg(1,alarm),true);
        require(e.size()==1&&e.get(0).label.contains("07:30"));
        byte[] del=TimedProtocol.delete(id,e.get(0));
        List<TimedProtocol.Field> inner=TimedProtocol.parse(TimedProtocol.first(TimedProtocol.parse(del),23));
        byte[] wrapped=TimedProtocol.first(TimedProtocol.parse(TimedProtocol.first(inner,2)),1);
        require(Arrays.equals(TimedProtocol.first(TimedProtocol.parse(wrapped),1),alarm));
        // Field 2 = 1 must not hide a structurally valid list response.
        byte[] result=TimedProtocol.join(TimedProtocol.msg(1,TimedProtocol.num(1,id)),TimedProtocol.num(2,1),
          TimedProtocol.msg(7,TimedProtocol.msg(1,TimedProtocol.join(TimedProtocol.msg(1,TimedProtocol.msg(1,alarm)),TimedProtocol.msg(2,new byte[0])))));
        byte[][] lists=TimedProtocol.listResponse(TimedProtocol.parse(result));
        require(lists!=null&&TimedProtocol.events(lists[0],true).size()==1&&lists[1].length==0);
        require(TimedProtocol.listResponse(TimedProtocol.parse(TimedProtocol.num(2,1)))==null);
        boolean rejected=false;try{TimedProtocol.parse(new byte[]{10,127});}catch(IllegalArgumentException ex){rejected=true;}require(rejected);
        System.out.println("TimedProtocol tests passed");
    }
}
