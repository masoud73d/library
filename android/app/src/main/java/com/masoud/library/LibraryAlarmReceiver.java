package com.masoud.library;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;

public class LibraryAlarmReceiver extends BroadcastReceiver {
    private static final String CHANNEL_ID = "library_alarms";

    @Override
    public void onReceive(Context context, Intent intent) {
        String alarmId = intent == null ? "" : intent.getStringExtra("alarm_id");
        String label = intent == null ? "یادآور کتابخانه" : intent.getStringExtra("alarm_label");
        if (alarmId == null || alarmId.isEmpty()) alarmId = "alarm";
        if (label == null || label.trim().isEmpty()) label = "زمان یادآوری فرا رسیده است";
        LibraryAlarmScheduler.markDelivered(context, alarmId);
        showNotification(context, alarmId, label);
    }

    private void showNotification(Context context, String alarmId, String label) {
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        Uri sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (sound == null) sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "زنگ‌ها و یادآورهای کتابخانه",
                    NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("اعلان زنگ‌های زمان‌بندی‌شده در کتابخانه");
            channel.enableVibration(true);
            channel.setSound(sound, new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            manager.createNotificationChannel(channel);
        }
        Intent open = new Intent(context, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(context, alarmId.hashCode(), open,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(context, CHANNEL_ID) : new Notification.Builder(context);
        builder.setSmallIcon(context.getApplicationInfo().icon)
                .setContentTitle("کتابخانه · مرکز زمان")
                .setContentText(label)
                .setStyle(new Notification.BigTextStyle().bigText(label))
                .setContentIntent(content)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_ALARM)
                .setPriority(Notification.PRIORITY_MAX)
                .setDefaults(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? 0 : Notification.DEFAULT_ALL);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) builder.setSound(sound);
        manager.notify(alarmId.hashCode(), builder.build());
    }
}
