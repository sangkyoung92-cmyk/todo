package com.sangkyoung.todo.companion;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;

public final class CaptureNotice {
    private CaptureNotice() {}

    // Android keeps the original channel sound across updates.
    public static final String AUDIO = "record_quiet";
    public static final String VIDEO = "video_quiet";
    public static final String DAY = "journal_day_quiet";

    public static void register(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        create(manager, AUDIO, "녹음 진행");
        create(manager, VIDEO, "영상 촬영 진행");
        create(manager, DAY, "하루 자동 기록");
    }

    private static void create(NotificationManager manager, String id, String name) {
        NotificationChannel channel = new NotificationChannel(id, name, NotificationManager.IMPORTANCE_LOW);
        channel.setSound(null, null);
        channel.enableVibration(false);
        channel.enableLights(false);
        manager.createNotificationChannel(channel);
    }

    public static Notification.Builder ongoing(Context context, String id) {
        return new Notification.Builder(context, id)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setOnlyAlertOnce(true)
            .setOngoing(true);
    }
}
