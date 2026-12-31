package kr.myday.privatejournal;

import android.Manifest;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.content.pm.PackageManager;
import org.json.*;
import java.time.*;
import java.util.*;

/** Background work: transcribing finished recordings, and the daily auto-timeline / reminder. */
public final class Nightly extends JobService {
    static final int LISTEN=71,DAILY=72;
    private volatile boolean stopped;
    static SharedPreferences options(Context c){return JournalSession.prefs(c,"options");}

    /** Queues transcription of recordings that have no transcript yet; no-op unless the user turned it on. */
    static void queueListen(Context c){
        if(!options(c).getBoolean("listen",false))return;
        JobInfo job=new JobInfo.Builder(LISTEN,new ComponentName(c,Nightly.class)).setPersisted(true)
            .setRequiredNetworkType(options(c).getBoolean("wifiOnly",true)?JobInfo.NETWORK_TYPE_UNMETERED:JobInfo.NETWORK_TYPE_ANY)
            .setBackoffCriteria(5*60000L,JobInfo.BACKOFF_POLICY_EXPONENTIAL).build();
        // A scheduling failure must not take the app down at launch; surface it instead.
        try{c.getSystemService(JobScheduler.class).schedule(job);}catch(RuntimeException e){options(c).edit().putString("listenError","받아쓰기 예약 실패: "+e.getMessage()).apply();}
    }
    /** (Re)arms the daily job at the chosen hour, or cancels it when both auto-timeline and reminder are off. */
    static void scheduleDaily(Context c){
        JobScheduler js=c.getSystemService(JobScheduler.class);SharedPreferences o=options(c);
        if(!o.getBoolean("autoTimeline",false)&&!o.getBoolean("reminder",false)){js.cancel(DAILY);return;}
        ZonedDateTime now=ZonedDateTime.now(),at=now.toLocalDate().atTime(o.getInt("dailyHour",22),0).atZone(now.getZone());if(!at.isAfter(now))at=at.plusDays(1);
        long delay=Duration.between(now,at).toMillis();
        try{js.schedule(new JobInfo.Builder(DAILY,new ComponentName(c,Nightly.class)).setPersisted(true).setMinimumLatency(delay).setOverrideDeadline(delay+45*60000L).build());}
        catch(RuntimeException e){o.edit().putString("captureError","자동 정리 예약에 실패했어요: "+e.getMessage()).apply();}
    }

    @Override public boolean onStartJob(JobParameters params){
        if(!JournalSession.active(this))return false;
        stopped=false;
        new Thread(()->{boolean retry=false;
            try{if(params.getJobId()==LISTEN)retry=listenAll(this,()->stopped);else daily();}catch(Exception e){retry=params.getJobId()==LISTEN;}
            jobFinished(params,retry&&!stopped);
        },"oroti-"+params.getJobId()).start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters params){stopped=true;return true;}

    interface Stop{boolean now();}
    /** Transcribes pending recordings one by one. Returns true when a transient failure should retry later. */
    static boolean listenAll(Context c,Stop stop) throws Exception{
        String key=KeyVault.get(c);if(key.isBlank()||!options(c).getBoolean("listen",false))return false;
        String model=options(c).getString("listenModel",Gemini.LISTEN_MODEL);boolean retry=false;
        try(Store store=new Store(c)){
            for(Entry e:store.list(null)){
                if(stop.now())return true;
                if(!e.kind.equals("녹음")||!e.text.isEmpty()||e.end==e.time)continue;
                String fails="listenFail-"+e.id;int failed=options(c).getInt(fails,0);if(failed>=3)continue;
                try{JSONObject r=Gemini.listen(c,key,model,Backup.photo(c,e.photo),places(c,store,e),e.end-e.time);apply(e,r);store.save(e);options(c).edit().remove(fails).apply();}
                catch(Exception x){options(c).edit().putInt(fails,failed+1).putString("listenError",String.valueOf(x.getMessage())).apply();retry=true;}
            }
        }
        return retry;
    }
    static String places(Context c,Store store,Entry rec) throws Exception{
        StringBuilder names=new StringBuilder();
        for(Entry place:Daybook.stays(store.range(rec.time-5*60000,rec.end+60000))){
            if(!place.sub.isBlank()) names.append(Daybook.clock(place.time)).append(" ").append(place.sub).append("\n");
        }
        return names.toString();
    }

    /** Writes a transcription result onto the recording: summary in memo, people in sub, full transcript in text. */
    static void apply(Entry e,JSONObject r) throws JSONException{
        String meta=e.memo.split("\n")[0];StringBuilder memo=new StringBuilder(meta).append("\n요약: ").append(r.getString("summary").trim());
        e.tasks.clear();
        JSONArray tasks=r.optJSONArray("todos");
        if(tasks!=null)for(int i=0;i<Math.min(20,tasks.length());i++){
            String task=tasks.getString(i).trim();
            if(!task.isEmpty()&&task.length()<=500)e.tasks.add(task);
        }
        String[] labels={"people","함께","topics","화제","todos","할 일"};
        for(int i=0;i<labels.length;i+=2){JSONArray a=r.optJSONArray(labels[i]);if(a==null||a.length()==0)continue;List<String> items=new ArrayList<>();for(int k=0;k<a.length()&&k<20;k++)items.add(a.getString(k));memo.append('\n').append(labels[i+1]).append(": ").append(String.join(", ",items));}
        String place=r.optString("place","").trim();if(!place.isEmpty())memo.insert(meta.length(),"\n장소: "+place);
        JSONArray moments=r.optJSONArray("moments");if(moments!=null)for(int k=0;k<moments.length()&&k<30;k++){JSONObject m=moments.getJSONObject(k);
            java.util.regex.Matcher t=java.util.regex.Pattern.compile("(\\d+):(\\d{2})").matcher(m.optString("at"));long at=e.time+(t.find()?(Long.parseLong(t.group(1))*60+Long.parseLong(t.group(2)))*1000:0);
            memo.append("\n· ").append(Daybook.clock(Math.min(at,Math.max(e.end,e.time)))).append(m.optString("place").isBlank()?"":" "+m.optString("place").trim()).append(" — ").append(m.optString("what").trim());}
        e.memo=memo.length()>12000?memo.substring(0,12000):memo.toString();
        JSONArray people=r.optJSONArray("people");if(people!=null&&people.length()>0){List<String> p=new ArrayList<>();for(int k=0;k<people.length()&&k<6;k++)p.add(people.getString(k));String s=String.join(", ",p);e.sub=s.length()>200?s.substring(0,200):s;}
        String t=r.getString("transcript").trim();e.text=t.isEmpty()?"(대화 없음)":t.length()>400000?t.substring(0,400000):t;
    }

    private void daily(){
        scheduleDaily(this);SharedPreferences o=options(this);
        LocalDate day=LocalDate.now();if(LocalTime.now().getHour()<Daybook.windowHour(this))day=day.minusDays(1);
        if(o.getBoolean("autoTimeline",false)){
            try(Store store=new Store(this)){
                if(Daybook.hasAi(store,day)){if(o.getBoolean("reminder",false))notify(day,"오늘 하루를 돌아볼 시간이에요","타임라인을 열어 마음과 메모를 남겨 보세요.");return;}
                try{listenAll(this,()->stopped);}catch(Exception ignored){}
                Daybook.Sources s=Daybook.sources(this,store,day);
                List<Daybook.Photo> photos=Daybook.spread(Daybook.photos(this,Daybook.window(this,day)[0],Daybook.window(this,day)[1]),8);
                List<Entry> extra=new ArrayList<>(s.stays);extra.addAll(s.heard);extra.addAll(s.events);
                List<Entry> drafts=Daybook.build(this,store,day,photos,extra,s.events);
                if(drafts.isEmpty()){notify(day,"오늘은 정리할 기록이 적었어요","직접 순간을 남기거나 사진을 골라 타임라인을 만들어 보세요.");return;}
                Daybook.save(store,day,drafts);notify(day,"오늘의 타임라인이 완성됐어요",drafts.size()+"개의 장면으로 하루를 정리했어요. 눌러서 확인해 보세요.");
            }catch(Exception e){notify(day,"자동 정리를 하지 못했어요",String.valueOf(e.getMessage()));}
        }else if(o.getBoolean("reminder",false))notify(day,"오늘 하루를 돌아볼 시간이에요","모인 사진·일정·녹음으로 타임라인을 만들어 보세요.");
    }
    private void notify(LocalDate day,String title,String body){
        if(checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
        NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel("daily","하루 정리",NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open=PendingIntent.getActivity(this,3,new Intent(this,MainActivity.class).putExtra("openDay",day.toString()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify(9,new Notification.Builder(this,"daily").setSmallIcon(android.R.drawable.ic_menu_agenda).setContentTitle(title).setContentText(body).setStyle(new Notification.BigTextStyle().bigText(body)).setContentIntent(open).setAutoCancel(true).build());
    }
}
