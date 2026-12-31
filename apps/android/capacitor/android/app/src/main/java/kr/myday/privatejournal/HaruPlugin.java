package kr.myday.privatejournal;

import android.content.Context;
import android.content.Intent;
import androidx.activity.result.ActivityResult;
import com.getcapacitor.*;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

@CapacitorPlugin(name="Haru")
public final class HaruPlugin extends Plugin {
    private boolean authorized(PluginCall call) {
        String uid=call.getString("uid","");
        if(!uid.isEmpty() && uid.equals(JournalSession.current())) return true;
        call.reject("계정이 변경됐어요. 다시 로그인해 주세요.");
        return false;
    }

    @PluginMethod public void meeting(PluginCall call) {
        if(!authorized(call)) return;
        getActivity().runOnUiThread(()->{
            Recorder.meeting(call.getBoolean("active",false));
            call.resolve();
        });
    }

    @PluginMethod public void schedule(PluginCall call) {
        if(!authorized(call)) return;
        saveSchedule(call);
        call.resolve();
    }

    private void saveSchedule(PluginCall call) {
        String rows=call.getArray("rows").toString();
        getContext().getSharedPreferences(JournalSession.name(call.getString("uid"))+"-schedule",0)
            .edit().putString("rows",rows).apply();
    }

    @PluginMethod public void stop(PluginCall call) {
        if(!authorized(call)) return;
        JournalSession.stop(getContext());
        call.resolve();
    }

    @PluginMethod public void feed(PluginCall call) {
        if(!authorized(call))return;
        try{
            LocalDate day=LocalDate.parse(call.getString("day"));
            Context context=getContext().getApplicationContext();
            String mood=call.getString("mood");
            if(mood!=null){
                if(JournalSession.prefs(context,"options").getBoolean("lock",false)
                    || !Arrays.asList(MOODS).contains(mood)){
                    call.reject("하루 기록 잠금과 마음을 확인해 주세요.");
                    return;
                }
                try(Store store=new Store(context)){store.mood(day.toString(),mood);}
            }
            JSObject result=DayFeed.read(context,day);
            result.put("moods",new JSONArray(Arrays.asList(MOODS)));
            if(authorized(call))call.resolve(result);
        }catch(Exception e){call.reject("기기 기록을 불러오지 못했어요.",e);}
    }

    static final String[] MOODS={"평온해요","기뻐요","뿌듯해요","보통이에요","지쳤어요","속상해요","불안해요"};

    @PluginMethod public void open(PluginCall call) {
        if(!authorized(call)) return;
        try {
            LocalDate day=LocalDate.parse(call.getString("day"));
            saveSchedule(call);
            Intent intent=new Intent(getActivity(),MainActivity.class)
                .putExtra("section",call.getString("section","device"))
                .putExtra("uid",call.getString("uid")).putExtra("day",day.toString());
            startActivityForResult(call,intent,"draft");
        } catch(Exception e) {
            call.reject("하루를 열지 못했어요.",e);
        }
    }

    @ActivityCallback private void draft(PluginCall call, ActivityResult result) {
        if(call==null || !authorized(call)) return;
        JSObject out=new JSObject();
        Intent data=result.getData();
        if(result.getResultCode()==android.app.Activity.RESULT_OK && data!=null) {
            for(String key:List.of("type","day","text")) out.put(key,data.getStringExtra(key));
        }
        call.resolve(out);
    }

    static List<Entry> events(Context c,LocalDate day,long start) {
        List<Entry> events=new ArrayList<>();
        try {
            JSONArray rows=new JSONArray(JournalSession.prefs(c,"schedule").getString("rows","[]"));
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.getJSONObject(i);
                if(!day.toString().equals(row.getString("date"))) continue;
                String time=row.optString("time");
                long at=time.isEmpty()?start:day.atTime(LocalTime.parse(time))
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                String label=row.getString("label");
                Entry e=new Entry(day.toString(),at,"일정",label.substring(0,Math.min(200,label.length())),true);
                e.id=UUID.nameUUIDFromBytes(("slot:"+row.getString("id")+":"+day).getBytes(StandardCharsets.UTF_8)).toString();
                e.memo=time.isEmpty()?"시간 미지정":"";
                events.add(e);
            }
        } catch(JSONException | DateTimeException e) {
            throw new IllegalStateException("일정을 다시 불러와 주세요.",e);
        }
        return events;
    }
}
