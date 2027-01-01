package com.sangkyoung.todo.companion;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.os.Build;
import android.provider.Settings;
import android.widget.*;
import android.net.Uri;
import com.getcapacitor.*;
import com.getcapacitor.annotation.*;
import java.io.File;
import java.util.*;

@CapacitorPlugin(name="DayJournal",permissions={
    @Permission(alias="notice",strings={Manifest.permission.POST_NOTIFICATIONS}),
    @Permission(alias="voice",strings={Manifest.permission.RECORD_AUDIO}),
    @Permission(alias="photo",strings={Manifest.permission.CAMERA}),
    @Permission(alias="place",strings={Manifest.permission.ACCESS_COARSE_LOCATION,Manifest.permission.ACCESS_FINE_LOCATION})
})
public class DayPlugin extends Plugin {
    private DayStore store(PluginCall c){
        String uid=c.getString("uid","");
        if(uid.isEmpty() || !uid.equals(kr.myday.privatejournal.JournalSession.current()))
            throw new SecurityException();
        return new DayStore(getContext(),uid);
    }
    @PluginMethod public void status(PluginCall c){
        try {
            if(Build.VERSION.SDK_INT<33){c.reject("Android 13 이상이 필요해요");return;}
            DayStore s=store(c);
            JSObject result=new JSObject();

            result.put("active",s.owner.equals(DayService.owner));
            result.put("busy",DayService.owner!=null);
            boolean locked=kr.myday.privatejournal.JournalSession.locked(getContext());
            result.put("locked",locked);
            result.put("items",locked?new org.json.JSONArray():s.display(c.getString("day")));
            if(s.owner.equals(DayService.owner)){
                result.put("paused",DayService.paused);
                result.put("modes",DayService.modes);
                result.put("scheduled",DayService.scheduled);
                result.put("weekdays",DayService.weekdays);
                result.put("from",DayService.from);
                result.put("to",DayService.to);
            }
            c.resolve(result);
        }catch(Exception e){c.reject("기록을 불러올 수 없어요");}
    }
    @PluginMethod public void begin(PluginCall c){
        if(Build.VERSION.SDK_INT<33){c.reject("Android 13 이상이 필요해요");return;}
        List<String> p=new ArrayList<>();
        for(String a:new String[]{"notice","voice","photo","place"})
            if((a.equals("notice")||c.getBoolean(a,false)||(a.equals("photo")&&c.getBoolean("video",false))) && getPermissionState(a)!=PermissionState.GRANTED)p.add(a);
        if(p.isEmpty())ready(c);
        else requestPermissionForAliases(p.toArray(new String[0]),c,"ready");
    }
    @PermissionCallback private void ready(PluginCall c){
        try {
            if(DayService.owner!=null&&!DayService.owner.equals(store(c).owner)){c.reject("다른 계정에서 기록 중이에요");return;}
            if(!getContext().getSystemService(NotificationManager.class).areNotificationsEnabled()){
                c.reject("중지 버튼을 표시하려면 알림을 허용하세요");return;
            }
            if(kr.myday.privatejournal.JournalSession.locked(getContext())){
                c.reject("하루 잠금이 켜져 있어요. 설정에서 잠금을 해제해 주세요.");return;
            }
            if((c.getBoolean("voice",false)&&(kr.myday.privatejournal.Recorder.startedAt>0||kr.myday.privatejournal.Recorder.armed))
                ||((c.getBoolean("photo",false)||c.getBoolean("video",false))&&kr.myday.privatejournal.VideoRecorder.active)
                ||(c.getBoolean("place",false)&&kr.myday.privatejournal.LocationRecorder.active)){
                c.reject("사용 중인 녹음·영상·위치 기록을 종료한 후 다시 시도해 주세요.");return;
            }
            String modes="";
            for(String a:CapturePlan.KEYS)if(c.getBoolean(a,false)){
                if(getPermissionState(a.equals("video")?"photo":a)!=PermissionState.GRANTED){
                    c.reject("선택한 권한을 허용하거나 해당 항목을 꺼 주세요. 위치는 정확한 위치가 필요해요");return;
                }
                modes+=a+" ";
            }
            if(modes.isEmpty()){c.reject("기록할 항목을 선택하세요");return;}
            Intent intent=new Intent(getContext(),DayService.class).putExtra("uid",store(c).owner).putExtra("modes",modes);
            if(c.getBoolean("schedule",false)){
                String from=c.getString("from",""),to=c.getString("to","");
                if(java.time.LocalTime.parse(from).equals(java.time.LocalTime.parse(to))){c.reject("시작과 종료 시간을 다르게 설정하세요");return;}
                String weekdays=c.getString("weekdays","1234567");
                if(!weekdays.matches("[1-7]{1,7}")){c.reject("예약 요일을 선택하세요");return;}
                intent.putExtra("from",from).putExtra("to",to).putExtra("weekdays",weekdays);
            }
            getContext().startForegroundService(intent);
            c.resolve();
        }catch(Exception e){c.reject("앱을 열고 다시 시작해 주세요");}
    }
    @PluginMethod public void control(PluginCall c){
        if(!kr.myday.privatejournal.JournalSession.current().equals(c.getString("uid",""))){c.reject("계정을 확인하세요");return;}
        String cmd=c.getString("cmd","");
        if(store(c).owner.equals(DayService.owner)&&Arrays.asList("pause","resume","stop","unschedule","remove").contains(cmd))
            getContext().startService(new Intent(getContext(),DayService.class).setAction(cmd).putExtra("key",c.getString("key","")));
        c.resolve();
    }
    @PluginMethod public void namePlace(PluginCall c){
        if(kr.myday.privatejournal.JournalSession.locked(getContext())){c.reject("하루 기록이 잠겨 있어요");return;}
        try{
            store(c).namePlace(c.getString("coords"),c.getString("name"));c.resolve();
        }catch(Exception e){c.reject("장소 이름 저장 실패");}
    }
    @PluginMethod public void clear(PluginCall c){
        if(kr.myday.privatejournal.JournalSession.locked(getContext())){c.reject("하루 기록이 잠겨 있어요");return;}
        try {
            if(DayService.owner!=null){c.reject("기록을 먼저 종료해 주세요");return;}
            store(c).clear(c.getString("day"));c.resolve();
        }catch(Exception e){c.reject("일부 기록을 지우지 못했어요");}
    }
    @PluginMethod public void play(PluginCall c){
        if(kr.myday.privatejournal.JournalSession.locked(getContext())){c.reject("하루 기록이 잠겨 있어요");return;}
        getActivity().runOnUiThread(()->{
            try {
                String key=c.getString("key");
                File file=store(c).media(key);
                if(!file.exists())throw new IllegalArgumentException();
                Activity a=getActivity();
                AlertDialog.Builder b=new AlertDialog.Builder(a).setPositiveButton("닫기",null);
                if(key.endsWith(".jpg")){
                    ImageView image=new ImageView(a);
                    image.setAdjustViewBounds(true);
                    image.setImageURI(Uri.fromFile(file));
                    b.setView(image).show();
                }else{
                    android.media.MediaPlayer player=new android.media.MediaPlayer();
                    player.setDataSource(file.getPath());
                    player.prepare();
                    AlertDialog dlg=b.setTitle("이 기기에서 재생 중").show();
                    dlg.setOnDismissListener(d->player.release());
                    player.setOnCompletionListener(p->dlg.dismiss());
                    player.start();
                }
                c.resolve();
            }catch(Exception e){c.reject("원본을 열 수 없어요");}
        });
    }
}
