package com.masoud.library;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

import java.util.Calendar;

public class LibraryCalendarWidgetProvider extends AppWidgetProvider {
    private static final String[] MONTHS = {"فروردین","اردیبهشت","خرداد","تیر","مرداد","شهریور","مهر","آبان","آذر","دی","بهمن","اسفند"};
    private static final String[] WEEKDAYS = {"یکشنبه","دوشنبه","سه‌شنبه","چهارشنبه","پنجشنبه","جمعه","شنبه"};

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) updateOne(context, manager, id);
    }

    static void updateAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, LibraryCalendarWidgetProvider.class));
        if (ids != null && ids.length > 0) {
            new LibraryCalendarWidgetProvider().onUpdate(context, manager, ids);
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        String action = intent == null ? null : intent.getAction();
        if (Intent.ACTION_DATE_CHANGED.equals(action) || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            updateAll(context);
        }
    }

    private void updateOne(Context context, AppWidgetManager manager, int id) {
        Calendar now = Calendar.getInstance();
        int[] p = toPersian(now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH));
        int weekday = now.get(Calendar.DAY_OF_WEEK) - 1;
        String month = p[1] >= 1 && p[1] <= 12 ? MONTHS[p[1] - 1] : "";
        String dayName = WEEKDAYS[Math.max(0, Math.min(6, weekday))];
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_calendar);
        views.setTextViewText(R.id.widget_weekday, dayName);
        views.setTextViewText(R.id.widget_day, toPersianDigits(String.valueOf(p[2])));
        views.setTextViewText(R.id.widget_month_year, month + " " + toPersianDigits(String.valueOf(p[0])));
        views.setTextViewText(R.id.widget_gregorian, "تقویم کتابخانه");
        Intent launch = new Intent(context, MainActivity.class);
        PendingIntent click = PendingIntent.getActivity(context, 43903, launch,
                PendingIntent.FLAG_UPDATE_CURRENT | (android.os.Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        views.setOnClickPendingIntent(R.id.widget_calendar_root, click);
        manager.updateAppWidget(id, views);
    }

    private int[] toPersian(int gy, int gm, int gd) {
        int[] gdm = {0,31,59,90,120,151,181,212,243,273,304,334};
        int gy2 = gm > 2 ? gy + 1 : gy;
        int days = 355666 + 365 * gy + (gy2 + 3) / 4 - (gy2 + 99) / 100
                + (gy2 + 399) / 400 + gd + gdm[gm - 1];
        int jy = -1595 + 33 * (days / 12053);
        days %= 12053;
        jy += 4 * (days / 1461);
        days %= 1461;
        if (days > 365) {
            jy += (days - 1) / 365;
            days = (days - 1) % 365;
        }
        int jm, jd;
        if (days < 186) { jm = 1 + days / 31; jd = 1 + days % 31; }
        else { jm = 7 + (days - 186) / 30; jd = 1 + (days - 186) % 30; }
        return new int[]{jy, jm, jd};
    }

    private String toPersianDigits(String value) {
        return value.replace('0','۰').replace('1','۱').replace('2','۲').replace('3','۳')
                .replace('4','۴').replace('5','۵').replace('6','۶').replace('7','۷')
                .replace('8','۸').replace('9','۹');
    }
}
