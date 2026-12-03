package com.masoud.library;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.util.Map;

public final class LibraryAlarmScheduler {
    private static final String PREFS = "library_background_alarms";
    private static final String PREFIX = "alarm_";

    private LibraryAlarmScheduler() {}

    public static void schedule(Context context, String alarmId, long triggerAtMillis, String label) {
        if (alarmId == null || alarmId.trim().isEmpty() || triggerAtMillis <= System.currentTimeMillis()) return;
        Context app = context.getApplicationContext();
        SharedPreferences prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String safeLabel = label == null || label.trim().isEmpty() ? "یادآور کتابخانه" : label.trim();
        prefs.edit().putString(PREFIX + alarmId, triggerAtMillis + "|" + safeLabel).apply();
        scheduleInternal(app, alarmId, triggerAtMillis, safeLabel);
    }

    public static void cancel(Context context, String alarmId) {
        if (alarmId == null || alarmId.trim().isEmpty()) return;
        Context app = context.getApplicationContext();
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(PREFIX + alarmId).apply();
        PendingIntent pending = pendingIntent(app, alarmId, "");
        AlarmManager manager = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        if (manager != null) manager.cancel(pending);
        pending.cancel();
    }

    public static void restoreAll(Context context) {
        Context app = context.getApplicationContext();
        SharedPreferences prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Map<String, ?> all = prefs.getAll();
        long now = System.currentTimeMillis();
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            if (!entry.getKey().startsWith(PREFIX) || !(entry.getValue() instanceof String)) continue;
            String[] parts = ((String) entry.getValue()).split("\\|", 2);
            if (parts.length != 2) continue;
            try {
                long when = Long.parseLong(parts[0]);
                String id = entry.getKey().substring(PREFIX.length());
                if (when <= now) {
                    prefs.edit().remove(entry.getKey()).apply();
                } else {
                    scheduleInternal(app, id, when, parts[1]);
                }
            } catch (NumberFormatException ignored) {
                prefs.edit().remove(entry.getKey()).apply();
            }
        }
    }

    static void markDelivered(Context context, String alarmId) {
        context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().remove(PREFIX + alarmId).apply();
    }

    private static void scheduleInternal(Context context, String alarmId, long when, String label) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) return;
        PendingIntent pending = pendingIntent(context, alarmId, label);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (manager.canScheduleExactAlarms()) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pending);
            } else {
                // Graceful fallback until the user grants exact-alarm access in Android settings.
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pending);
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pending);
        } else {
            manager.setExact(AlarmManager.RTC_WAKEUP, when, pending);
        }
    }

    private static PendingIntent pendingIntent(Context context, String alarmId, String label) {
        Intent intent = new Intent(context, LibraryAlarmReceiver.class);
        intent.setAction("com.masoud.library.ALARM." + alarmId);
        intent.putExtra("alarm_id", alarmId);
        intent.putExtra("alarm_label", label);
        return PendingIntent.getBroadcast(context, alarmId.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
    }
}
