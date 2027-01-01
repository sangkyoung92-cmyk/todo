package kr.myday.privatejournal;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.media.*;
import android.os.*;
import java.io.File;
import java.nio.file.Files;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Records the microphone into AAC segments split every N minutes; each segment is a "녹음" source entry.
 * With a schedule armed, the service stays in the foreground between windows and starts/stops recording on alarms,
 * because Android does not let a background app start the microphone on its own.
 */
public final class Recorder extends Service implements android.location.LocationListener {
    public static volatile long startedAt=0;
    public static volatile boolean armed=false;
    // 32 kbps mono AAC: 1 h is about 14 MB, under the per-file backup limit below.
    static final long MAX_FILE=40L*1024*1024;
    static final String TICK="kr.myday.privatejournal.TICK", CHANNEL="record";
    private static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm");
    private final Handler handler=new Handler(Looper.getMainLooper());
    private static Recorder running;
    private static boolean meeting;
    private boolean resumeManual;

    @Override public void onCreate(){
        super.onCreate();
        running=this;
    }

    // Both callbacks run on the Android main thread, alongside the recording timer.
    static void cancelMeeting(){
        meeting=false;
        if(running!=null)running.resumeManual=false;
    }

    static void meeting(boolean active){
        if(meeting==active)return;
        meeting=active;
        Recorder service=running;
        if(service==null||!JournalSession.active(service))return;
        if(active){
            service.resumeManual=service.manual && service.rec!=null;
            service.endRecording();
        }else if(service.resumeManual){
            service.resumeManual=false;
            service.manual=true;
            service.begin();
        }else if(service.armed){
            service.tick();
        }
        service.foreground();
    }
    private MediaRecorder rec;private Entry entry;private boolean manual,inForeground;private long skipUntil;
    private final Runnable rotate=()->{finish();begin();};
    private android.location.Location lastPoint,lastNamed;
    private boolean locationOk(){return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED||checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
    private long lastPin;
    /**
     * While recording, follow location on Wi-Fi/cell (balanced power) about once a minute; after a move, take one GPS-grade
     * fix a minute later, when the user has likely arrived somewhere, so short stops like a store still get a precise spot.
     */
    private void track(boolean on){
        android.location.LocationManager lm=getSystemService(android.location.LocationManager.class);lm.removeUpdates(this);handler.removeCallbacks(pin);if(!on||!locationOk())return;
        try{lm.requestLocationUpdates(Daybook.lowPowerProvider(lm),Daybook.balanced(60000,20),getMainExecutor(),this);}catch(SecurityException|IllegalArgumentException ignored){}
        handler.postDelayed(pin,5000);
    }
    // One precise fix as recording starts; then every 5 min only while Wi-Fi/cell gives nothing (e.g. no network location outdoors).
    private final Runnable pin=()->{
        if(rec==null||!locationOk())return;long now=System.currentTimeMillis();if(lastPoint==null||now-lastPoint.getTime()>240000)handler.postDelayed(this.pin,300000);
        lastPin=now;android.location.LocationManager lm=getSystemService(android.location.LocationManager.class);
        try{lm.getCurrentLocation(Daybook.lowPowerProvider(lm),new android.location.LocationRequest.Builder(0).setQuality(android.location.LocationRequest.QUALITY_HIGH_ACCURACY).setDurationMillis(30000).build(),null,getMainExecutor(),l->{if(l!=null)onLocationChanged(l);});}catch(SecurityException|IllegalArgumentException ignored){}
    };
    @Override public void onLocationChanged(android.location.Location loc){
        if(loc.getAccuracy()>100||loc.isMock()||rec==null)return;long now=System.currentTimeMillis();
        if((lastPoint==null||lastPoint.distanceTo(loc)>40)&&now-lastPin>120000){handler.removeCallbacks(pin);handler.postDelayed(pin,60000);}
        if(lastPoint!=null&&now-lastPoint.getTime()<120000&&lastPoint.distanceTo(loc)<25&&loc.getAccuracy()>=lastPoint.getAccuracy())return;
        Entry e=new Entry(Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toString(),now,"위치","머문 위치",true);
        e.memo=String.format(Locale.US,"위도 %.5f · 경도 %.5f\n정확도 약 %.0fm",loc.getLatitude(),loc.getLongitude(),loc.getAccuracy());
        try(Store store=new Store(this)){store.save(e);lastPoint=new android.location.Location(loc);lastPoint.setTime(now);
            if(lastNamed==null||lastNamed.distanceTo(loc)>=60){lastNamed=new android.location.Location(loc);Daybook.name(this,e,null);}}catch(Exception ignored){}
    }
    @Override public void onProviderEnabled(String p){} @Override public void onProviderDisabled(String p){}
    @Override public void onStatusChanged(String p,int s,Bundle b){}

    // ---------- schedule (pure, testable) ----------
    /** days: bit (1<<dayOfWeek.getValue()) per allowed start day; start>end means the window runs past midnight. */
    static boolean inWindow(int start,int end,int days,ZonedDateTime now){
        for(int back=0;back<=1;back++){LocalDate d=now.toLocalDate().minusDays(back);if((days&(1<<d.getDayOfWeek().getValue()))==0)continue;
            ZonedDateTime s=d.atStartOfDay(now.getZone()).plusMinutes(start),e=d.atStartOfDay(now.getZone()).plusMinutes(end);if(end<=start)e=e.plusDays(1);
            if(!now.isBefore(s)&&now.isBefore(e))return true;}
        return false;
    }
    /** Next window start or end strictly after now, within the coming 8 days; null if no day is allowed. */
    static ZonedDateTime nextChange(int start,int end,int days,ZonedDateTime now){
        ZonedDateTime best=null;
        for(int i=-1;i<=8;i++){LocalDate d=now.toLocalDate().plusDays(i);if((days&(1<<d.getDayOfWeek().getValue()))==0)continue;
            ZonedDateTime s=d.atStartOfDay(now.getZone()).plusMinutes(start),e=d.atStartOfDay(now.getZone()).plusMinutes(end);if(end<=start)e=e.plusDays(1);
            for(ZonedDateTime t:new ZonedDateTime[]{s,e})if(t.isAfter(now)&&(best==null||t.isBefore(best)))best=t;}
        return best;
    }
    static SharedPreferences options(Context c){return JournalSession.prefs(c,"options");}
    static boolean scheduleOn(Context c){return options(c).getBoolean("schedOn",false);}
    static int[] schedule(Context c){SharedPreferences o=options(c);return new int[]{o.getInt("schedStart",9*60),o.getInt("schedEnd",18*60),o.getInt("schedDays",0b11111110)};}
    static String scheduleLabel(Context c){int[] s=schedule(c);String days=s[2]==0b11111110?"매일":s[2]==0b00111110?"평일":s[2]==0b11000000?"주말":"선택한 요일";
        return String.format(Locale.KOREAN,"%02d:%02d ~ %02d:%02d · %s",s[0]/60,s[0]%60,s[1]/60,s[1]%60,days);}
    static ZonedDateTime next(Context c){int[] s=schedule(c);return nextChange(s[0],s[1],s[2],ZonedDateTime.now());}

    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(!JournalSession.active(this)){stopSelf();return START_NOT_STICKY;}
        String action=intent==null||intent.getAction()==null?"record":intent.getAction();
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){armed=false;stopSelf();return START_NOT_STICKY;}
        switch(action){
            case "stop" -> {if(rec!=null){if(!manual)skipUntil=windowEnd();endRecording();}if(!armed){stopSelf();return START_NOT_STICKY;}}
            case "disarm" -> {options(this).edit().putBoolean("schedOn",false).apply();armed=false;cancelAlarm();if(rec==null||!manual){endRecording();stopSelf();return START_NOT_STICKY;}}
            case "arm" -> {foreground();armed=scheduleOn(this);skipUntil=0;}
            case "tick" -> {if(!armed){if(rec==null)stopSelf();return START_NOT_STICKY;}}
            default -> {foreground();if(!meeting&&rec==null){manual=true;begin();}}
        }
        if(armed)tick();
        foreground();return START_NOT_STICKY;
    }
    private long windowEnd(){ZonedDateTime n=next(this);return n==null?0:n.toInstant().toEpochMilli();}
    /** Starts or stops the scheduled recording to match the window, then arms the alarm for the next change. */
    private void tick(){
        int[] s=schedule(this);boolean want=!meeting&&inWindow(s[0],s[1],s[2],ZonedDateTime.now())&&System.currentTimeMillis()>=skipUntil;
        if(want&&rec==null){manual=false;begin();}else if(!want&&rec!=null&&!manual)endRecording();
        ZonedDateTime n=next(this);if(n==null){cancelAlarm();return;}
        AlarmManager am=getSystemService(AlarmManager.class);PendingIntent pi=alarm(this);long at=n.toInstant().toEpochMilli();
        // Without the exact-alarm grant the system may start or stop a few minutes late in Doze.
        if(am.canScheduleExactAlarms())am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi);else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi);
    }
    static PendingIntent alarm(Context c){return PendingIntent.getBroadcast(c,5,new Intent(c,RecordAlarm.class).setAction(TICK),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
    private void cancelAlarm(){getSystemService(AlarmManager.class).cancel(alarm(this));}
    static void createChannel(Context context){
        NotificationChannel channel=new NotificationChannel(CHANNEL,"녹음",NotificationManager.IMPORTANCE_LOW);
        channel.enableLights(false);
        context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }
    private void foreground(){
        createChannel(this);
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b=new Notification.Builder(this,CHANNEL).setOnlyAlertOnce(true).setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentIntent(open).setOngoing(true);
        if(meeting)b.setContentTitle("회의 녹음 중 · 하루 녹음 일시정지");
        else if(rec!=null)b.setContentTitle(manual?"정리노트 · 녹음 중":"정리노트 · 예약 녹음 중").setContentText("녹음은 폰에만 저장돼요.").setUsesChronometer(true).setWhen(startedAt)
            .addAction(new Notification.Action.Builder(null,"녹음 중지",PendingIntent.getService(this,2,new Intent(this,Recorder.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE)).build());
        else{ZonedDateTime n=next(this);b.setContentTitle("정리노트 · 예약 녹음 대기").setContentText(scheduleLabel(this)+(n==null?"":" · 다음 "+n.format(DateTimeFormatter.ofPattern("M/d HH:mm"))));}
        if(armed)b.addAction(new Notification.Action.Builder(null,"예약 끄기",PendingIntent.getService(this,4,new Intent(this,Recorder.class).setAction("disarm"),PendingIntent.FLAG_IMMUTABLE)).build());
        // Types are fixed once, while the app is in front; later calls (alarm ticks run in the background) only refresh the notification.
        if(inForeground){getSystemService(NotificationManager.class).notify(8,b.build());return;}
        try{startForeground(8,b.build(),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE|(locationOk()?ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION:0));}
        catch(RuntimeException noLocation){startForeground(8,b.build(),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);}
        inForeground=true;
    }
    private void begin(){
        SharedPreferences o=options(this);long now=System.currentTimeMillis();if(startedAt==0)startedAt=now;
        try{
            entry=new Entry(Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toString(),now,"녹음","녹음",true);entry.photo=entry.id+".m4a";entry.memo="녹음 중";
            rec=new MediaRecorder(this);rec.setAudioSource(MediaRecorder.AudioSource.MIC);rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            rec.setAudioChannels(1);rec.setAudioSamplingRate(22050);rec.setAudioEncodingBitRate(32000);rec.setMaxFileSize(MAX_FILE-1024*1024);
            if(o.getBoolean("builtinMic",true))for(AudioDeviceInfo d:getSystemService(AudioManager.class).getDevices(AudioManager.GET_DEVICES_INPUTS))if(d.getType()==AudioDeviceInfo.TYPE_BUILTIN_MIC){rec.setPreferredDevice(d);break;}
            rec.setOnInfoListener((r,what,extra)->{if(what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED){handler.removeCallbacks(rotate);handler.post(rotate);}});
            rec.setOutputFile(Backup.photo(this,entry.photo));rec.prepare();rec.start();track(true);
            // Saved at start so a segment cut short by the system still shows up.
            try(Store store=new Store(this)){store.save(entry);}
            // shortcut: segments rotate by stop/start, leaving a gap under a second; use setNextOutputFile if gapless splits matter.
            handler.postDelayed(rotate,o.getInt("splitMinutes",60)*60000L);
        }catch(Exception e){
            if(rec!=null){rec.release();rec=null;}startedAt=0;
            o.edit().putString("captureError","녹음을 시작하지 못했어요. 통화 중이거나 다른 앱이 마이크를 쓰고 있는지 확인해 주세요.").apply();if(!armed)stopSelf();
        }
    }
    private void finish(){
        handler.removeCallbacks(rotate);if(rec==null)return;MediaRecorder r=rec;rec=null;boolean ok=true;
        try{r.stop();}catch(RuntimeException tooShort){ok=false;}finally{r.release();}
        long now=System.currentTimeMillis();
        try(Store store=new Store(this)){
            File f=Backup.photo(this,entry.photo);
            if(!ok||!f.isFile()||f.length()==0){store.remove(entry.id);Files.deleteIfExists(f.toPath());return;}
            entry.end=Math.max(entry.time,now);long sec=(entry.end-entry.time)/1000;
            entry.title=(manual?"녹음 ":"예약 녹음 ")+clock(entry.time)+" ~ "+clock(entry.end);
            entry.memo=String.format(Locale.KOREAN,"%d분 %02d초 · %.1fMB",sec/60,sec%60,f.length()/1048576.0);store.save(entry);Nightly.queueListen(this);
        }catch(Exception e){options(this).edit().putString("captureError","녹음 저장에 실패했어요. 저장 공간을 확인해 주세요.").apply();}
    }
    private void endRecording(){finish();track(false);startedAt=0;manual=false;}
    private static String clock(long t){return Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).format(CLOCK);}
    /** Removes unstarred recordings older than the auto-delete setting; 0 keeps everything. */
    static int prune(Context c,Store store) throws Exception{
        int days=options(c).getInt("keepDays",0);if(days<=0)return 0;
        long cutoff=System.currentTimeMillis()-days*86400000L;int removed=0;
        for(Entry e:store.list(null))if(e.kind.equals("녹음")&&!e.star&&e.end<cutoff&&!(startedAt>0&&e.end==e.time)){store.remove(e.id);Backup.removePhotoIfUnused(c,store,e.photo);removed++;}
        return removed;
    }
    @Override public void onDestroy(){running=null;track(false);finish();startedAt=0;armed=false;cancelAlarm();stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
    @Override public IBinder onBind(Intent i){return null;}
}
