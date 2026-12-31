package kr.myday.privatejournal;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;
import java.time.*;
import java.util.Locale;

public final class LocationRecorder extends Service implements LocationListener {
    public static volatile boolean active=false;
    private LocationManager manager;private Location last;
    @Override public int onStartCommand(Intent intent,int flags,int id) {
        if(!JournalSession.active(this)){stopSelf();return START_NOT_STICKY;}
        if(intent!=null&&"stop".equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
        if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED&&checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED){stopSelf();return START_NOT_STICKY;}
        NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel("location","위치 기록 중",NotificationManager.IMPORTANCE_LOW));
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,LocationRecorder.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
        Notification n=new Notification.Builder(this,"location").setSmallIcon(android.R.drawable.ic_menu_mylocation).setContentTitle("정리노트 · 위치 기록 중")
            .setContentText("위치는 폰에만 저장돼요. 눌러서 기록을 확인하세요.").setContentIntent(open).setOngoing(true).addAction(new Notification.Action.Builder(null,"기록 중지",stop).build()).build();
        startForeground(7,n);manager=getSystemService(LocationManager.class);boolean requested=false;
        // Balanced power (Wi-Fi/cell) every 5 min instead of GPS; recording sessions add precise fixes where needed.
        String provider=Daybook.lowPowerProvider(manager);
        try{if(manager.isProviderEnabled(provider)){manager.requestLocationUpdates(provider,Daybook.balanced(300000,50),getMainExecutor(),this);requested=true;}}catch(SecurityException|IllegalArgumentException ignored){}
        if(!requested){JournalSession.prefs(this,"options").edit().putString("captureError","위치 서비스가 꺼져 있어 기록을 시작하지 못했어요.").apply();stopSelf();}else active=true;
        return START_NOT_STICKY;
    }
    @Override public void onLocationChanged(Location loc) {
        if(loc.getAccuracy()>200||loc.isMock())return;
        long now=System.currentTimeMillis();if(Math.abs(loc.getTime()-now)>600000)return;
        if(last!=null&&now-last.getTime()<300000&&last.distanceTo(loc)<100)return;
        Entry e=new Entry(Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toString(),now,"위치","머문 위치",true);
        e.memo=String.format(Locale.US,"위도 %.5f · 경도 %.5f\n정확도 약 %.0fm",loc.getLatitude(),loc.getLongitude(),loc.getAccuracy());
        try(Store store=new Store(this)){store.save(e);last=new Location(loc);Daybook.name(this,e,null);}catch(Exception ignored){JournalSession.prefs(this,"options").edit().putString("captureError","위치 기록 저장에 실패했어요. 저장 공간을 확인해 주세요.").apply();}
    }
    @Override public void onProviderEnabled(String p){} @Override public void onProviderDisabled(String p){}
    @Override public void onStatusChanged(String p,int s,Bundle b){}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onDestroy(){active=false;if(manager!=null)manager.removeUpdates(this);super.onDestroy();}
}
