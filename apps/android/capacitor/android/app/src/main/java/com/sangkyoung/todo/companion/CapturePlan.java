package com.sangkyoung.todo.companion;

import java.time.ZonedDateTime;
import java.time.LocalTime;

final class CapturePlan {
    static final String[] KEYS={"voice","video","photo","place"};
    String manual="", scheduled="", skipped="";
    String start="", end="", weekdays="1234567";
    boolean inside;

    static String combine(String first,String second,String remove){
        String result="";
        for(String key:KEYS)if((first.contains(key)||second.contains(key))&&!remove.contains(key))result+=key+" ";
        return result;
    }
    void schedule(String keys,String from,String to){
        scheduled=keys;
        start=from;
        end=to;
        skipped="";
        inside=false;
    }
    void change(String add,String remove){
        manual=combine(manual,add,remove);
        if(inside)skipped=combine(skipped,remove,add);
    }
    String current(ZonedDateTime now){
        if(scheduled.isEmpty())return manual;
        LocalTime t=now.toLocalTime(),a=LocalTime.parse(start),b=LocalTime.parse(end);
        boolean on=a.isBefore(b)?!t.isBefore(a)&&t.isBefore(b):!t.isBefore(a)||t.isBefore(b);
        int weekday=(a.isAfter(b)&&t.isBefore(b)?now.minusDays(1):now).getDayOfWeek().getValue();
        on=on&&weekdays.contains(String.valueOf(weekday));
        if(on!=inside)skipped="";
        inside=on;
        return combine(manual,on?combine(scheduled,"",skipped):"","");
    }
    long boundary(ZonedDateTime now){
        ZonedDateTime next=now.with(LocalTime.parse(inside?end:start));
        if(!next.isAfter(now))next=next.plusDays(1);
        if(!inside)for(int i=0;i<7&&!weekdays.contains(String.valueOf(next.getDayOfWeek().getValue()));i++)next=next.plusDays(1);
        return next.toInstant().toEpochMilli();
    }
}
