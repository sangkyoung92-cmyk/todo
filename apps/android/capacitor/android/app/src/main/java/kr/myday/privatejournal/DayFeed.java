package kr.myday.privatejournal;

import android.content.Context;
import com.getcapacitor.JSObject;
import java.io.File;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.json.*;

final class DayFeed {
    static List<Entry> local(Context context, LocalDate day, long[] window, List<Entry> collected, List<Entry> timeline){
        List<Entry> events=new ArrayList<>();
        events.addAll(timeline);
        for(Entry place:Daybook.stays(collected)){
            String name=place.sub.isBlank()?"위치 기록":place.sub;
            events.add(new Entry(day.toString(),place.time,"위치",name,true));
        }
        for(Entry e:collected) if(e.kind.equals("녹음")) events.add(e);
        Map<Long,Integer> photosByMinute=new TreeMap<>();
        for(Daybook.Photo photo:Daybook.photos(context,window[0],window[1])) photosByMinute.merge(photo.time()/60000,1,Integer::sum);
        photosByMinute.forEach((minute,count)->events.add(
            new Entry(day.toString(),minute*60000,"사진","사진 "+count+"장",true)));
        File[] videos=VideoRecorder.directory(context).listFiles(file->file.getName().endsWith(".mp4"));
        if(videos!=null) for(File file:videos){
            long at;
            try {
                at=LocalDateTime.parse(file.getName().substring(0,23),DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss-SSS"))
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            } catch(RuntimeException invalidName){at=file.lastModified();}
            if(at>=window[0] && at<window[1])events.add(new Entry(day.toString(),at,"영상","영상 저장",true));
        }
        events.sort(Comparator.comparingLong(e->e.time));
        return events;
    }

    static JSObject read(Context context, LocalDate day) throws Exception {
        JSObject result=new JSObject();
        if(JournalSession.prefs(context,"options").getBoolean("lock",false)){
            result.put("locked",true);
            return result;
        }
        long[] window=Daybook.window(context,day);
        try(Store store=new Store(context)){
            List<Entry> collected=store.range(window[0],window[1]);
            JSONArray events=new JSONArray();
            for(Entry e:local(context,day,window,collected,Daybook.timeline(store,day))){
                JSONObject item=new JSONObject().put("kind",e.kind).put("at",e.time)
                    .put("time",Daybook.clock(e.time)).put("title",e.title);
                if(!e.memo.isBlank())item.put("memo",e.memo);
                events.put(item);
            }
            String mood=store.mood(day.toString());
            result.put("mood",mood.equals("아직 고르지 않았어요")?"":mood);
            result.put("events",events);
            result.put("tasks",new JSONArray(JournalLinks.suggestions(collected)));
            result.put("recording",Recorder.startedAt>0);
            result.put("video",VideoRecorder.active);
            result.put("location",LocationRecorder.active);
            result.put("photos",Daybook.photosAllowed(context));
            result.put("day",day.toString());
        }
        return result;
    }
}
