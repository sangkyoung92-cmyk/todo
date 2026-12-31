package com.sangkyoung.todo.companion;

import androidx.camera.core.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import android.os.*;
import java.io.File;
import java.util.UUID;

final class DayCamera {
    private final DayService service;
    private final DayStore store;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private ProcessCameraProvider provider;
    private ImageCapture camera;
    private boolean closed;
    DayCamera(DayService service,DayStore store){this.service=service;this.store=store;}
    void start(){
        var future=ProcessCameraProvider.getInstance(service);
        future.addListener(()->{
            if(closed)return;
            try{
                provider=future.get();
                camera=new ImageCapture.Builder().setTargetResolution(new android.util.Size(1280,720))
                    .setFlashMode(ImageCapture.FLASH_MODE_OFF).build();
                provider.bindToLifecycle(service,CameraSelector.DEFAULT_BACK_CAMERA,camera);
                capture();
            }catch(Exception e){service.fail("후면 카메라를 열 수 없어요");}
        },service.getMainExecutor());
    }
    private void capture(){
        File file=store.media(UUID.randomUUID()+".jpg");
        long now=System.currentTimeMillis();
        camera.takePicture(new ImageCapture.OutputFileOptions.Builder(file).build(),service.getMainExecutor(),
            new ImageCapture.OnImageSavedCallback(){
                @Override public void onImageSaved(ImageCapture.OutputFileResults result){
                    if(closed){file.delete();return;}
                    try{
                        store.add(now,"photo","사진",file.getName());
                        timer.postDelayed(DayCamera.this::capture,600000);
                    }catch(Exception e){file.delete();service.fail("사진 저장 실패");}
                }
                @Override public void onError(ImageCaptureException e){
                    file.delete();
                    if(!closed)service.fail("촬영 실패로 기록을 종료했어요");
                }
            });
    }
    void close(){
        closed=true;
        timer.removeCallbacksAndMessages(null);
        if(provider!=null&&camera!=null)provider.unbind(camera);
    }
}
