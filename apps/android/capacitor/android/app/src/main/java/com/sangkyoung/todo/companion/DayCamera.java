package com.sangkyoung.todo.companion;

import androidx.camera.core.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import android.os.*;
import androidx.camera.video.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import kr.myday.privatejournal.VideoRecorder;
import java.io.File;
import java.util.UUID;

final class DayCamera {
    private final DayService service;
    private final DayStore store;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private ProcessCameraProvider provider;
    private ImageCapture camera;
    private boolean closed,photos;
    private VideoCapture<Recorder> video;
    private Recording recording;
    private final Runnable nextPhoto=this::capture;
    void photos(boolean enabled){
        if(photos==enabled)return;
        photos=enabled;
        timer.removeCallbacks(nextPhoto);
        if(enabled&&camera!=null)capture();
    }
    DayCamera(DayService service,DayStore store){this.service=service;this.store=store;}
    void start(boolean film,boolean pictures){
        photos=pictures;
        var future=ProcessCameraProvider.getInstance(service);
        future.addListener(()->{
            if(closed)return;
            try{
                provider=future.get();
                camera=new ImageCapture.Builder().setTargetResolution(new android.util.Size(1280,720))
                    .setFlashMode(ImageCapture.FLASH_MODE_OFF).build();
                if(film){
                    Recorder encoder=new Recorder.Builder().setQualitySelector(QualitySelector.from(
                        Quality.HD,FallbackStrategy.lowerQualityOrHigherThan(Quality.HD))).build();
                    video=VideoCapture.withOutput(encoder);
                    provider.bindToLifecycle(service,CameraSelector.DEFAULT_BACK_CAMERA,camera,video);
                    File dir=VideoRecorder.directory(service);
                    if(!dir.isDirectory()&&!dir.mkdirs())throw new java.io.IOException();
                    String name=LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss-SSS"));
                    File temp=new File(dir,name+".part");
                    recording=encoder.prepareRecording(service,new FileOutputOptions.Builder(temp).build())
                        .start(service.getMainExecutor(),event->{
                            if(!(event instanceof VideoRecordEvent.Finalize result))return;
                            boolean saved=temp.length()>0&&temp.renameTo(new File(dir,name+".mp4"));
                            if(temp.length()==0&&temp.exists())temp.delete();
                            if(!closed)service.fail("영상 촬영이 중단됐어요. 저장 공간과 카메라를 확인하세요.");
                            else if(!saved||result.hasError())service.videoError(store);
                        });
                }else provider.bindToLifecycle(service,CameraSelector.DEFAULT_BACK_CAMERA,camera);
                if(photos)capture();
            }catch(Exception e){service.fail("후면 카메라를 열 수 없어요");}
        },service.getMainExecutor());
    }
    private void capture(){
        File file=store.media(UUID.randomUUID()+".jpg");
        long now=System.currentTimeMillis();
        camera.takePicture(new ImageCapture.OutputFileOptions.Builder(file).build(),service.getMainExecutor(),
            new ImageCapture.OnImageSavedCallback(){
                @Override public void onImageSaved(ImageCapture.OutputFileResults result){
                    if(closed||!photos){file.delete();return;}
                    try{
                        store.add(now,"photo","사진",file.getName());
                        timer.postDelayed(nextPhoto,600000);
                    }catch(Exception e){file.delete();service.fail("사진 저장 실패");}
                }
                @Override public void onError(ImageCaptureException e){
                    file.delete();
                    if(!closed&&photos)service.fail("촬영 실패로 기록을 종료했어요");
                }
            });
    }
    void close(){
        closed=true;
        timer.removeCallbacksAndMessages(null);
        if(recording!=null)recording.stop();
        if(provider!=null&&video!=null)provider.unbind(video);
        if(provider!=null&&camera!=null)provider.unbind(camera);
    }
}
