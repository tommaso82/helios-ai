package pl.mateusz.helios;

import org.junit.Test;
import static org.junit.Assert.*;
import java.time.*;
import java.util.*;

public class NativeAlarmScheduleTest {
    private static byte[] id={65,66};
    private static AlarmSchedule once=AlarmSchedule.single(7,30,LocalDate.of(2027,1,2));
    private static List<TimedProtocol.Field> op(byte[] request,int number){
        return TimedProtocol.parse(TimedProtocol.bytes(TimedProtocol.parse(TimedProtocol.bytes(TimedProtocol.parse(request),23)),number));
    }
    private static TimedProtocol.Event event(AlarmSchedule a,long state){
        byte[] raw=TimedProtocol.join(TimedProtocol.msg(1,id),a.wire(),TimedProtocol.num(5,state),TimedProtocol.msg(8,new byte[]{8,1}),new byte[]{(byte)0xa5,0x01,1,2,3,4});
        return TimedProtocol.events(TimedProtocol.msg(1,raw),true).get(0);
    }
    @Test public void recurrencePackedSundayAndSaturday(){
        AlarmSchedule a=AlarmSchedule.recurring(7,30,new TreeSet<>(Arrays.asList(0,1,6)));
        List<TimedProtocol.Field> f=op(TimedProtocol.createRecurring(123,a),5);
        assertArrayEquals(new byte[]{10,3,0,1,6},TimedProtocol.bytes(f,4));
        assertNull(TimedProtocol.bytes(f,3));assertTrue(a.same(AlarmSchedule.decode(f)));
    }
    @Test public void editKeepsIdStateRingtoneAndFixedUnknown(){
        TimedProtocol.Event e=event(once,4);
        AlarmSchedule next=AlarmSchedule.single(8,15,once.date);
        List<TimedProtocol.Field> f=op(TimedProtocol.edit(44,e,next),8);
        assertArrayEquals(id,TimedProtocol.bytes(f,1));
        List<TimedProtocol.Field> updated=TimedProtocol.parse(TimedProtocol.bytes(f,2));
        assertArrayEquals(id,TimedProtocol.bytes(updated,1));assertEquals(4,TimedProtocol.scalar(updated,5,-1));
        assertArrayEquals(new byte[]{8,1},TimedProtocol.bytes(updated,8));
        assertArrayEquals(new byte[]{(byte)0xa5,1,1,2,3,4},TimedProtocol.single(updated,20,5).raw);
        assertTrue(next.same(AlarmSchedule.decode(updated)));
    }
    @Test public void editPreservesNestedUnknownAndCalendarBytes(){
        List<TimedProtocol.Field> f=TimedProtocol.parse(once.wire());
        byte[] time=TimedProtocol.join(TimedProtocol.bytes(f,2),TimedProtocol.num(10,77));
        byte[] date=TimedProtocol.join(TimedProtocol.bytes(f,3),TimedProtocol.num(10,88));
        byte[] raw=TimedProtocol.join(TimedProtocol.msg(1,id),TimedProtocol.msg(2,time),TimedProtocol.msg(3,date),TimedProtocol.num(5,1));
        TimedProtocol.Event e=TimedProtocol.events(TimedProtocol.msg(1,raw),true).get(0);
        AlarmSchedule next=AlarmSchedule.single(9,10,once.date);
        List<TimedProtocol.Field> edited=TimedProtocol.parse(TimedProtocol.bytes(op(TimedProtocol.edit(4,e,next),8),2));
        assertArrayEquals(date,TimedProtocol.bytes(edited,3));
        assertEquals(77,TimedProtocol.scalar(TimedProtocol.parse(TimedProtocol.bytes(edited,2)),10,-1));
        assertTrue(next.same(AlarmSchedule.decode(edited)));
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.edit(5,e,AlarmSchedule.single(9,10,once.date.plusDays(1))));
    }
    @Test public void toggleAndDeleteUseNativeIdAndFullEvent(){
        TimedProtocol.Event e=event(once,4);
        assertEquals(1,TimedProtocol.scalar(op(TimedProtocol.toggle(1,e,true),6),2,-1));
        byte[] list=TimedProtocol.bytes(op(TimedProtocol.delete(2,e),2),1);
        assertArrayEquals(e.raw,TimedProtocol.bytes(TimedProtocol.parse(list),1));
        assertEquals(e.ref,event(once,1).ref);assertNotEquals(e.ref,TimedProtocol.reference(false,id));
    }
    @Test public void rejectDuplicateAndWrongWire(){
        TimedProtocol.Event e=event(once,1);
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.events(TimedProtocol.join(TimedProtocol.msg(1,e.raw),TimedProtocol.msg(1,e.raw)),true));
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.events(TimedProtocol.num(1,42),true));
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.days(new byte[]{10,2,1,1}));
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.days(new byte[]{10,1,7}));
    }
    @Test public void localTimeRejectsDstGapAndOverlap(){
        ZonedDateTime now=ZonedDateTime.of(2026,1,1,12,0,0,0,ZoneId.of("Europe/Rome"));
        assertThrows(IllegalArgumentException.class,()->AlarmSchedule.next(2,30,LocalDate.of(2026,3,29),now));
        assertThrows(IllegalArgumentException.class,()->AlarmSchedule.next(2,30,LocalDate.of(2026,10,25),now));
        assertEquals(LocalDate.of(2026,1,2),AlarmSchedule.next(7,0,null,now).date);
    }
    @Test public void timerFieldsStayDistinct(){
        byte[] raw=TimedProtocol.join(TimedProtocol.msg(1,id),TimedProtocol.num(2,1),TimedProtocol.num(3,120000),TimedProtocol.num(5,1800000000000L));
        TimedProtocol.Event e=TimedProtocol.events(TimedProtocol.msg(1,raw),false).get(0);
        assertEquals(Long.valueOf(120000),e.durationMs);assertEquals(Long.valueOf(1800000000000L),e.deadlineMs);assertNull(e.alternateTimeMs);
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.events(TimedProtocol.msg(1,TimedProtocol.join(raw,TimedProtocol.num(4,20))),false));
    }
}
