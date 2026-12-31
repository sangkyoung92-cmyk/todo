package com.sangkyoung.todo.companion;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.location.*;
import android.media.*;
import android.media.session.*;
import androidx.lifecycle.LifecycleService;
import java.io.*;
import java.util.UUID;

public class DayService extends LifecycleService implements LocationListener {
    static volatile String owner,modes="";
    static volatile boolean paused;
    private DayStore store;
    private final Handler clock=new Handler(Looper.getMainLooper());
    private MediaRecorder recorder;
    private File audio;
    private long started;
    private DayCamera camera;
    private Location last;
    private String song="";
    private static final String CHANNEL="journal_day";
    private PendingIntent command(String cmd){
        return PendingIntent.getService(this,0,new Intent(this,DayService.class).setAction(cmd),PendingIntent.FLAG_IMMUTABLE);
    }
    private Notification notice(){
        String label=(modes.contains("voice")?"녹음 ":"")+(modes.contains("photo")?"사진 ":"")+
            (modes.contains("place")?"위치 ":"")+(modes.contains("music")?"음악":"");
        return new Notification.Builder(this,CHANNEL)
            .setContentTitle(paused?"하루 기록 일시정지":"하루 기록 중 · "+label)
            .setSmallIcon(android.R.drawable.ic_menu_recent_history).setOngoing(true)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE))
            .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,paused?"계속":"일시정지",command(paused?"resume":"pause")).build())
            .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,"종료",command("stop")).build()).build();
    }
    @Override public int onStartCommand(Intent intent,int flags,int id){
        super.onStartCommand(intent,flags,id);
        String cmd=intent==null?"stop":intent.getAction();
        try{
            if(cmd==null&&owner==null){
                store=new DayStore(this,intent.getStringExtra("uid"));
                modes=intent.getStringExtra("modes");
                owner=store.owner;
                paused=false;
                NotificationManager nm=getSystemService(NotificationManager.class);
                nm.createNotificationChannel(new NotificationChannel(CHANNEL,"하루 기록 제어",NotificationManager.IMPORTANCE_LOW));
                int types=0;
                if(modes.contains("voice"))types|=ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
                if(modes.contains("photo"))types|=ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA;
                if(modes.contains("place"))types|=ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
                if(types==0&&Build.VERSION.SDK_INT>=34)types=ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE;
                startForeground(703,notice(),types);
                if(nm.getNotificationChannel(CHANNEL).getImportance()==0)throw new IllegalStateException();
                begin();
            }else if(owner==null||"stop".equals(cmd))stopSelf();
            else if(cmd!=null){
                if("pause".equals(cmd)&&!paused){paused=true;end();}
                if("resume".equals(cmd)&&paused){paused=false;begin();}
                getSystemService(NotificationManager.class).notify(703,notice());
            }
        }catch(Exception e){fail("기록을 시작할 수 없어요. 권한과 알림 설정을 확인하세요");}
        return START_NOT_STICKY;
    }
    void fail(String why){
        if(store!=null)save("error",why,"");
        stopSelf();
    }
    private void save(String type,String label,String key){
        try{store.add(System.currentTimeMillis(),type,label,key);}catch(Exception e){stopSelf();}
    }
    private void begin(){
        if(modes.contains("place")){
            LocationManager lm=getSystemService(LocationManager.class);
            if(!lm.isLocationEnabled()){fail("휴대폰 위치를 켜 주세요");return;}
            for(String provider:new String[]{"network","gps"})
                if(lm.isProviderEnabled(provider))lm.requestLocationUpdates(provider,60000,80,this);
        }
        if(modes.contains("voice"))rotate.run();
        if(modes.contains("music"))listen.run();
        if(modes.contains("photo")){camera=new DayCamera(this,store);camera.start();}
    }
    @Override public void onLocationChanged(Location loc){
        if(paused||owner==null||loc.getAccuracy()>150||(last!=null&&loc.distanceTo(last)<200))return;
        last=loc;
        save("place",String.format(java.util.Locale.US,"%.4f, %.4f",loc.getLatitude(),loc.getLongitude()),"");
    }
    private final Runnable listen=new Runnable(){
        @Override public void run(){
            try{
                String playing="";
                for(MediaController ctrl:getSystemService(MediaSessionManager.class).getActiveSessions(new ComponentName(DayService.this,ListeningAccess.class))){
                    PlaybackState state=ctrl.getPlaybackState();
                    MediaMetadata meta=ctrl.getMetadata();
                    if(state==null||state.getState()!=PlaybackState.STATE_PLAYING||meta==null)continue;
                    String title=meta.getString(MediaMetadata.METADATA_KEY_TITLE);
                    String artist=meta.getString(MediaMetadata.METADATA_KEY_ARTIST);
                    if(title==null)continue;
                    playing=title+(artist==null?"":" · "+artist);
                    break;
                }
                if(!playing.isEmpty()&&!playing.equals(song))save("music",playing,"");
                song=playing;
                clock.postDelayed(this,12000);
            }catch(Exception e){fail("음악 접근 권한을 확인하세요");}
        }
    };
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
        last=null;song="";
    }
    @Override public void onDestroy(){
        end();owner=null;paused=false;modes="";
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
