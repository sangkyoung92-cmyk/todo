package com.sangkyoung.todo.companion;

import java.time.ZonedDateTime;
import org.junit.Test;
import static org.junit.Assert.*;

public class CapturePlanTest {
    private final ZonedDateTime start=ZonedDateTime.parse("2027-01-01T23:00:00+09:00");

    @Test public void overnightAndIndependentStop(){
        CapturePlan p=new CapturePlan();
        p.schedule("voice video photo ","23:00","06:30");
        assertEquals("",p.current(start.minusMinutes(1)));
        assertEquals(start.toInstant().toEpochMilli(),p.boundary(start.minusMinutes(1)));
        assertEquals("voice video photo ",p.current(start));
        assertEquals(start.plusMinutes(450).toInstant().toEpochMilli(),p.boundary(start));
        p.change("place","video");
        assertEquals("voice photo place ",p.current(start.plusHours(2)));
        assertEquals("place ",p.current(start.plusMinutes(450)));
        assertEquals("voice video photo place ",p.current(start.plusDays(1)));
    }
    @Test public void manualChangesAndCancellation(){
        CapturePlan p=new CapturePlan();
        p.change("video voice photo place ","");
        p.change("","voice");
        assertEquals("video photo place ",p.current(start));
        p.schedule("voice ","08:00","23:30");
        assertEquals("voice video photo place ",p.current(start));
        p.schedule("","","");
        assertEquals("video photo place ",p.current(start));
        p.change("","video photo place ");
        assertEquals("",p.current(start));
    }
    @Test public void fridayNightRunsIntoSaturday(){
        CapturePlan p=new CapturePlan();
        p.weekdays="5";
        p.schedule("voice ","23:00","07:00");
        assertEquals("voice ",p.current(start.plusHours(3)));
        assertEquals("",p.current(start.plusHours(8)));
        assertEquals("",p.current(start.plusDays(1)));
        assertEquals(start.plusWeeks(1).toInstant().toEpochMilli(),p.boundary(start.plusDays(1)));
    }
}
