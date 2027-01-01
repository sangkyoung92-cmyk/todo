package kr.myday.privatejournal;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.hardware.camera2.*;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.media.*;
import android.os.IBinder;
import android.view.Surface;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

public final class VideoRecorder extends Service {
    static final String STOP="stop";
    private static final String CHANNEL="video";
    private static final int NOTIFICATION=9;
    public static volatile boolean active;
    static long startedAt;
    private MediaRecorder recorder;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private Surface input;
    private File pending;
    private boolean closing;

    static File directory(Context context){return new File(JournalSession.directory(context),"videos");}

    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(!JournalSession.active(this)){stopSelf();return START_NOT_STICKY;}
        if(intent==null||STOP.equals(intent.getAction())){
            finish(null);
            return START_NOT_STICKY;
        }
        if(active||closing)return START_NOT_STICKY;
        try{
            getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL,"영상 촬영",NotificationManager.IMPORTANCE_LOW));
            startForeground(NOTIFICATION,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);
            active=true;
            openCamera(intent.getIntExtra("rotation",Surface.ROTATION_0)*90);
        }catch(CameraAccessException|IOException|RuntimeException e){
            finish("영상 촬영을 시작하지 못했어요. 카메라를 사용할 수 있는지 확인해 주세요.");
        }
        return START_NOT_STICKY;
    }

    private Notification notification(){
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getService(this,0,new Intent(this,VideoRecorder.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder=new Notification.Builder(this,CHANNEL).setOnlyAlertOnce(true)
            .setSmallIcon(android.R.drawable.ic_menu_camera).setContentIntent(open).setOngoing(true)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentTitle(startedAt==0?"정리노트 · 촬영 준비 중":"정리노트 · 영상 촬영 중")
            .addAction(new Notification.Action.Builder(null,"촬영 중지",stop).build());
        if(startedAt!=0)builder.setUsesChronometer(true).setWhen(startedAt);
        return builder.build();
    }

    private void openCamera(int rotation) throws CameraAccessException,IOException {
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)throw new SecurityException();
        CameraManager manager=getSystemService(CameraManager.class);
        for(String id:manager.getCameraIdList()){
            CameraCharacteristics info=manager.getCameraCharacteristics(id);
            if(!Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(info.get(CameraCharacteristics.LENS_FACING)))continue;
            EncoderProfiles profile=CamcorderProfile.getAll(id,CamcorderProfile.QUALITY_720P);
            if(profile==null)profile=CamcorderProfile.getAll(id,CamcorderProfile.QUALITY_LOW);
            if(profile==null||profile.getVideoProfiles().isEmpty())continue;
            Integer sensor=info.get(CameraCharacteristics.SENSOR_ORIENTATION);
            prepare(profile,((sensor==null?0:sensor)-rotation+360)%360);
            manager.openCamera(id,getMainExecutor(),cameraState);
            return;
        }
        throw new IOException("No rear camera recording profile");
    }

    private void prepare(EncoderProfiles profile,int orientation) throws IOException {
        Files.createDirectories(directory(this).toPath());
        pending=new File(directory(this),"recording.part");
        Files.deleteIfExists(pending.toPath());
        recorder=new MediaRecorder(this);
        recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
        recorder.setVideoProfile(profile.getVideoProfiles().get(0));
        recorder.setOrientationHint(orientation);
        recorder.setOutputFile(pending);
        recorder.setOnErrorListener((source,what,extra)->finish("영상 촬영이 중단됐어요."));
        recorder.prepare();
        input=recorder.getSurface();
    }

    private final CameraDevice.StateCallback cameraState=new CameraDevice.StateCallback(){
        @Override public void onOpened(CameraDevice device){
            if(closing){device.close();return;}
            camera=device;
            try{
                camera.createCaptureSession(new SessionConfiguration(SessionConfiguration.SESSION_REGULAR,
                    List.of(new OutputConfiguration(input)),getMainExecutor(),sessionState));
            }catch(CameraAccessException|RuntimeException e){finish("카메라를 열지 못했어요.");}
        }

        @Override public void onDisconnected(CameraDevice device){finish("카메라 연결이 끊겼어요.");device.close();}
        @Override public void onError(CameraDevice device,int error){finish("카메라를 사용할 수 없어요.");device.close();}
    };

    private final CameraCaptureSession.StateCallback sessionState=new CameraCaptureSession.StateCallback(){
        @Override public void onConfigured(CameraCaptureSession configured){
            if(closing){configured.close();return;}
            session=configured;
            try{
                CaptureRequest.Builder request=camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
                request.addTarget(input);
                session.setRepeatingRequest(request.build(),null,null);
                recorder.start();
                startedAt=System.currentTimeMillis();
                getSystemService(NotificationManager.class).notify(NOTIFICATION,notification());
            }catch(CameraAccessException|RuntimeException e){finish("영상 촬영을 시작하지 못했어요.");}
        }

        @Override public void onConfigureFailed(CameraCaptureSession configured){
            configured.close();
            finish("카메라가 영상 촬영을 준비하지 못했어요.");
        }
    };

    private void finish(String message){
        if(closing)return;
        saveAndClose(message);
        stopSelf();
    }

    private void saveAndClose(String message){
        if(closing)return;
        closing=true;
        boolean captured=false;
        if(startedAt!=0){
            try{recorder.stop();captured=true;}
            catch(RuntimeException e){message="영상이 너무 짧거나 녹화가 중단돼 저장하지 못했어요.";}
        }
        if(session!=null)session.close();
        if(camera!=null)camera.close();
        if(input!=null)input.release();
        if(recorder!=null)recorder.release();
        try{
            if(captured){
                if(pending.length()==0)throw new IOException("Empty recording");
                String name=LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss-SSS"));
                Files.move(pending.toPath(),new File(directory(this),name+".mp4").toPath());
            }else if(pending!=null){
                Files.deleteIfExists(pending.toPath());
            }
        }catch(IOException e){message="영상을 저장하지 못했어요. 저장 공간을 확인해 주세요.";}
        if(message!=null)Recorder.options(this).edit().putString("captureError",message).apply();
        startedAt=0;
        active=false;
    }

    @Override public void onDestroy(){saveAndClose(null);stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}
