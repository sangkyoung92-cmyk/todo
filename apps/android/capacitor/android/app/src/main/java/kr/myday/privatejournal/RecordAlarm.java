package kr.myday.privatejournal;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;

/** Wakes the armed recorder at window edges; after a reboot or update asks the user to re-arm with one tap. */
public final class RecordAlarm extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent intent){
        if(android.os.Build.VERSION.SDK_INT<33 || com.google.firebase.FirebaseApp.getApps(c).isEmpty())return;
        if(!JournalSession.active(c)||!Recorder.scheduleOn(c))return;
        // The running foreground service keeps the app startable; otherwise only a user tap may reopen the microphone.
        if(Recorder.armed&&Recorder.TICK.equals(intent.getAction())){c.startService(new Intent(c,Recorder.class).setAction("tick"));return;}
        if(c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
        NotificationManager nm=c.getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel("rearm","예약 녹음 다시 켜기",NotificationManager.IMPORTANCE_HIGH));
        PendingIntent arm=PendingIntent.getForegroundService(c,6,new Intent(c,Recorder.class).setAction("arm"),PendingIntent.FLAG_IMMUTABLE);
        nm.notify(10,new Notification.Builder(c,"rearm").setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("예약 녹음이 멈춰 있어요")
            .setContentText("폰이 다시 켜졌거나 앱이 업데이트됐어요. 눌러서 예약 녹음("+Recorder.scheduleLabel(c)+")을 다시 켜세요.")
            .setStyle(new Notification.BigTextStyle().bigText("폰이 다시 켜졌거나 앱이 업데이트됐어요. 눌러서 예약 녹음("+Recorder.scheduleLabel(c)+")을 다시 켜세요."))
            .setContentIntent(arm).setAutoCancel(true).build());
    }
}
