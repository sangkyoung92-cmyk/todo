package com.sangkyoung.todo.companion;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.media.*;
import android.util.Size;
import android.widget.*;
import android.view.*;
import com.getcapacitor.JSObject;
import java.io.*;
import org.json.*;
import kr.myday.privatejournal.VideoRecorder;

final class VaultMedia {
    final DayStore store;
    final String date;
    final File videos;
    VaultMedia(Context context,String uid,String day){
        store=new DayStore(context,uid);date=day;
        videos=VideoRecorder.directory(context.getApplicationContext());
    }
    private boolean movie(String name){
        return name.startsWith(date+" ")&&name.matches("[0-9-]{10} [0-9-]{12}[.]mp4");
    }
    JSONArray list(SharedPreferences prefs)throws Exception{
        JSONArray out=new JSONArray(),data=store.read(date);
        for(int i=0;i<data.length();i++){
            JSONObject row=data.getJSONObject(i);
            String key=row.optString("key");
            if(key.isEmpty()||!store.media(key).isFile())continue;
            if(key.endsWith(".m4a")){
                row.put("summary",prefs.getString("audio."+key,""));
                row.put("text",prefs.getString("text."+key,""));
            }
            out.put(row);
        }
        File[] files=videos.listFiles();
        if(files!=null)for(File f:files){
            String key=f.getName();
            if(movie(key))out.put(new JSONObject().put("type","video").put("key",key)
                .put("time",key.substring(11,16).replace('-',':')).put("label","영상"));
        }
        return out;
    }
    File file(String key)throws Exception{
        File file;
        if(movie(key))file=new File(videos,key);
        else{
            file=store.media(key);
            JSONArray data=store.read(date);
            boolean found=false;
            for(int i=0;i<data.length();i++)if(key.equals(data.getJSONObject(i).optString("key")))found=true;
            if(!found)throw new IOException();
        }
        if(!file.isFile())throw new IOException();
        return file;
    }
    void remove(String key,File file)throws Exception{
        if(!file.delete())throw new IOException();
    }
    JSObject preview(File file)throws Exception{
        JSObject out=new JSObject();
        Bitmap b;
        if(file.getName().endsWith(".mp4")){
            b=ThumbnailUtils.createVideoThumbnail(file,new Size(320,320),null);
            try(MediaMetadataRetriever r=new MediaMetadataRetriever()){
                r.setDataSource(file.getPath());
                out.put("seconds",Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))/1000);
            }
        }else b=ThumbnailUtils.createImageThumbnail(file,new Size(320,320),null);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG,78,bytes);
        b.recycle();
        out.put("image",android.util.Base64.encodeToString(bytes.toByteArray(),android.util.Base64.NO_WRAP));
        return out;
    }
    AlertDialog open(Activity a,File file)throws Exception{
        AlertDialog.Builder builder=new AlertDialog.Builder(a).setPositiveButton("닫기",null);
        VideoView video=new VideoView(a);
        boolean jpg=file.getName().endsWith(".jpg");
        if(jpg){
            ImageView image=new ImageView(a);
            image.setAdjustViewBounds(true);
            image.setImageURI(android.net.Uri.fromFile(file));
            builder.setView(image);
        }else{
            boolean audio=file.getName().endsWith(".m4a");
            builder.setTitle(audio?"녹음 듣기":"영상 재생");
            FrameLayout frame=new FrameLayout(a);
            frame.setMinimumHeight(audio?360:a.getResources().getDisplayMetrics().heightPixels/2);
            frame.addView(video,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
            MediaController control=new MediaController(a);
            video.setVideoPath(file.getPath());
            video.setMediaController(control);
            control.setAnchorView(frame);
            video.setOnPreparedListener(mp->{video.start();control.show(0);});
            frame.setOnClickListener(v->control.show(0));
            builder.setView(frame);
        }
        AlertDialog dialog=builder.create();
        dialog.setOnDismissListener(d->video.stopPlayback());
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
        return dialog;
    }
}