package com.sangkyoung.todo.companion;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.location.*;
import android.media.*;
import androidx.lifecycle.LifecycleService;
import java.io.*;
import java.util.UUID;
import java.time.ZonedDateTime;
import kr.myday.privatejournal.JournalSession;

public class DayService extends LifecycleService implements LocationListener {
    public static boolean uses(String mode){
        return owner!=null && (modes.contains(mode)||scheduled.contains(mode));
    }
    static volatile String owner,modes="",scheduled="",from="",to="";
    private final CapturePlan plan=new CapturePlan();
    private final Handler timer=new Handler(Looper.getMainLooper());
    private final Runnable transition=()->{
        try{update();}catch(Exception e){fail("예약 기록을 시작할 수 없어요");}
    };
    static volatile boolean paused;
    static volatile String weekdays="1234567";
    private DayStore store;
    private final Handler clock=new Handler(Looper.getMainLooper());
    private MediaRecorder recorder;
    private File audio;
    private long started;
    private DayCamera camera;
    private Location last;
    private static final String CHANNEL=CaptureNotice.DAY;
    private PendingIntent command(String cmd){
        return PendingIntent.getService(this,0,new Intent(this,DayService.class).setAction(cmd),PendingIntent.FLAG_IMMUTABLE);
    }
    private Notification notice(){
        String label=(modes.contains("video")?"영상 ":"")+(modes.contains("voice")?"녹음 ":"")+(modes.contains("photo")?"사진 ":"")+
            (modes.contains("place")?"위치 ":"");
        return CaptureNotice.ongoing(this,CHANNEL)
            .setContentTitle(paused?"하루 기록 일시정지":modes.isEmpty()?"기록 예약 대기 · "+from+" ~ "+to:"하루 기록 중 · "+label)
            .setSmallIcon(android.R.drawable.ic_menu_recent_history)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE))
            .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,paused?"계속":"일시정지",command(paused?"resume":"pause")).build())
            .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,"종료",command("stop")).build()).build();
    }
    @Override public int onStartCommand(Intent intent,int flags,int id){
        super.onStartCommand(intent,flags,id);
        String cmd=intent==null?"stop":intent.getAction();
        try{
            if("stop".equals(cmd)||(owner==null&&cmd!=null)){stopSelf();return START_NOT_STICKY;}
            if(cmd==null){
                String uid=intent.getStringExtra("uid");
                if(!JournalSession.current().equals(uid)||(owner!=null&&!owner.equals(uid)))return START_NOT_STICKY;
                if(owner==null){
                    store=new DayStore(this,uid);
                    owner=uid;
                    CaptureNotice.register(this);
                }
                String keys=intent.getStringExtra("modes");
                if(intent.hasExtra("from")){
                    weekdays=plan.weekdays=intent.getStringExtra("weekdays");
                    plan.schedule(keys,intent.getStringExtra("from"),intent.getStringExtra("to"));
                }
                else plan.change(keys,"");
            }else if("remove".equals(cmd))plan.change("",intent.getStringExtra("key"));
            else if("unschedule".equals(cmd))plan.schedule("","","");
            else if("pause".equals(cmd)&&!paused){paused=true;end();}
            else if("resume".equals(cmd)&&paused){paused=false;modes="";}
            update();
        }catch(Exception e){fail("기록을 시작할 수 없어요. 권한과 알림 설정을 확인하세요");}
        return START_NOT_STICKY;
    }
    private void update(){
        if(!owner.equals(JournalSession.current())){stopSelf();return;}
        String old=modes;
        ZonedDateTime now=ZonedDateTime.now();
        modes=plan.current(now);
        scheduled=plan.scheduled;from=plan.start;to=plan.end;
        AlarmManager alarm=getSystemService(AlarmManager.class);
        PendingIntent tick=command("tick");
        timer.removeCallbacks(transition);
        alarm.cancel(tick);
        if(!scheduled.isEmpty()){
            long at=plan.boundary(now);
            timer.postDelayed(transition,Math.max(1,at-System.currentTimeMillis()));
            if(alarm.canScheduleExactAlarms())alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,tick);
            else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,tick);
        }
        if(modes.isEmpty()&&scheduled.isEmpty()){stopSelf();return;}
        int types=0;
        if(uses("voice"))types|=ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
        if(uses("photo")||uses("video"))types|=ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA;
        if(uses("place"))types|=ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
        startForeground(703,notice(),types);
        if(getSystemService(NotificationManager.class).getNotificationChannel(CHANNEL).getImportance()==0)
            throw new IllegalStateException();
        if(paused)return;
        if(old.contains("voice")&&!modes.contains("voice")){clock.removeCallbacks(rotate);finishAudio();}
        if(old.contains("place")&&!modes.contains("place")){
            getSystemService(LocationManager.class).removeUpdates(this);last=null;
        }
        boolean film=modes.contains("video"),pictures=modes.contains("photo");
        if(camera!=null&&(old.contains("video")!=film||(!film&&!pictures))){camera.close();camera=null;}
        if(camera!=null)camera.photos(pictures);
        else if(film||pictures){camera=new DayCamera(this,store);camera.start(film,pictures);}
        begin(old);
    }
    void videoError(DayStore target){
        try{target.add(System.currentTimeMillis(),"error","영상 저장 상태를 확인해 주세요","");}catch(Exception ignored){}
    }
    void fail(String why){
        if(store!=null)save("error",why,"");
        stopSelf();
    }
    private void save(String type,String label,String key){
        try{store.add(System.currentTimeMillis(),type,label,key);}catch(Exception e){stopSelf();}
    }
    private void begin(String old){
        if(modes.contains("place")&&!old.contains("place")){
            LocationManager lm=getSystemService(LocationManager.class);
            if(!lm.isLocationEnabled()){fail("휴대폰 위치를 켜 주세요");return;}
            for(String provider:new String[]{"network","gps"})
                if(lm.isProviderEnabled(provider))lm.requestLocationUpdates(provider,60000,80,this);
        }
        if(modes.contains("voice")&&!old.contains("voice"))rotate.run();
    }
    @Override public void onLocationChanged(Location loc){
        if(paused||!modes.contains("place")||owner==null||loc.getAccuracy()>150||(last!=null&&loc.distanceTo(last)<200))return;
        last=loc;
        save("place",String.format(java.util.Locale.US,"%.4f, %.4f",loc.getLatitude(),loc.getLongitude()),"");
    }
    private final Runnable rotate=new Runnable(){
        @Override public void run(){
            finishAudio();
            try{
                audio=store.media(UUID.randomUUID()+".m4a");
                recorder=new MediaRecorder(DayService.this);
                recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
                recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                recorder.setAudioEncodingBitRate(64000);
                recorder.setAudioSamplingRate(44100);
                recorder.setOutputFile(audio);
                recorder.prepare();
                recorder.start();
                started=System.currentTimeMillis();
                clock.postDelayed(this,300000);
            }catch(Exception e){fail("마이크 또는 저장 공간을 확인하세요");}
        }
    };
    private void finishAudio(){
        if(recorder==null)return;
        try{
            recorder.stop();
            long seconds=(System.currentTimeMillis()-started)/1000;
            store.add(started,"voice","녹음 · "+seconds/60+"분 "+seconds%60+"초",audio.getName());
        }catch(Exception e){audio.delete();save("error","녹음 구간 저장 실패","");}
        finally{recorder.release();recorder=null;}
    }
    private void end(){
        clock.removeCallbacksAndMessages(null);
        getSystemService(LocationManager.class).removeUpdates(this);
        if(camera!=null){camera.close();camera=null;}
        finishAudio();
        last=null;
    }
    @Override public void onDestroy(){
        timer.removeCallbacks(transition);
        getSystemService(AlarmManager.class).cancel(command("tick"));
        end();owner=null;paused=false;modes=scheduled=from=to="";
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
