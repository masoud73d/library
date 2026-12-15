package com.masoud.library;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;
import android.widget.RemoteViews;
import java.util.Calendar;
import java.util.Locale;

public class LibraryCalendarWidgetProvider extends AppWidgetProvider {
    private static final String ACTION_MINUTE_TICK = "com.masoud.library.action.WIDGET_MINUTE_TICK";
    private static final int CLOCK_ALARM_REQUEST = 43904;
    private static final String[] MONTHS={"فروردین","اردیبهشت","خرداد","تیر","مرداد","شهریور","مهر","آبان","آذر","دی","بهمن","اسفند"};
    private static final String[] WEEKDAYS={"یکشنبه","دوشنبه","سه‌شنبه","چهارشنبه","پنجشنبه","جمعه","شنبه"};
    private static final String[] GREGORIAN_MONTHS={"ژانویه","فوریه","مارس","آوریل","مه","ژوئن","ژوئیه","اوت","سپتامبر","اکتبر","نوامبر","دسامبر"};

    @Override public void onUpdate(Context context,AppWidgetManager manager,int[] ids){
        scheduleMinuteUpdates(context);
        for(int id:ids)updateOne(context,manager,id);
    }

    @Override public void onAppWidgetOptionsChanged(Context context,AppWidgetManager manager,int appWidgetId,android.os.Bundle newOptions){
        super.onAppWidgetOptionsChanged(context,manager,appWidgetId,newOptions);
        updateOne(context,manager,appWidgetId);
    }

    @Override public void onEnabled(Context context){ scheduleMinuteUpdates(context); }

    @Override public void onDisabled(Context context){
        AlarmManager alarm=(AlarmManager)context.getSystemService(Context.ALARM_SERVICE);
        if(alarm!=null)alarm.cancel(clockAlarmIntent(context));
    }

    static void updateAll(Context context){
        AppWidgetManager manager=AppWidgetManager.getInstance(context);
        int[] ids=manager.getAppWidgetIds(new ComponentName(context,LibraryCalendarWidgetProvider.class));
        if(ids!=null&&ids.length>0){
            new LibraryCalendarWidgetProvider().onUpdate(context,manager,ids);
        }
    }

    @Override public void onReceive(Context context,Intent intent){
        super.onReceive(context,intent);
        String action=intent==null?null:intent.getAction();
        if(ACTION_MINUTE_TICK.equals(action)||Intent.ACTION_DATE_CHANGED.equals(action)
                ||Intent.ACTION_TIME_CHANGED.equals(action)||Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                ||Intent.ACTION_USER_PRESENT.equals(action)){
            updateAll(context);
        }
    }

    private static void scheduleMinuteUpdates(Context context){
        AlarmManager alarm=(AlarmManager)context.getSystemService(Context.ALARM_SERVICE);
        if(alarm==null)return;
        long now=System.currentTimeMillis();
        long next=(now/60000L+1L)*60000L;
        PendingIntent operation=clockAlarmIntent(context);
        try{
            PowerManager power=(PowerManager)context.getSystemService(Context.POWER_SERVICE);
            boolean screenInteractive=power!=null&&power.isInteractive();

            // The widget is not visible while the screen is off. Avoid waking the device
            // just to repaint it; refresh immediately on ACTION_USER_PRESENT instead.
            if(android.os.Build.VERSION.SDK_INT>=23&&!screenInteractive){
                alarm.setAndAllowWhileIdle(AlarmManager.RTC,next,operation);
                return;
            }

            if(android.os.Build.VERSION.SDK_INT>=31&&!alarm.canScheduleExactAlarms()){
                // Exact-alarm access is optional. Use the best permitted fallback;
                // unlocking the phone also forces an immediate refresh.
                alarm.setAndAllowWhileIdle(AlarmManager.RTC,next,operation);
            }else{
                alarm.setExact(AlarmManager.RTC,next,operation);
            }
        }catch(SecurityException denied){
            // Exact-alarm access can be revoked between the permission check and scheduling.
            if(android.os.Build.VERSION.SDK_INT>=23){
                alarm.setAndAllowWhileIdle(AlarmManager.RTC,next,operation);
            }else{
                alarm.set(AlarmManager.RTC,next,operation);
            }
        }
    }

    private static PendingIntent clockAlarmIntent(Context context){
        Intent tick=new Intent(context,LibraryCalendarWidgetProvider.class);
        tick.setAction(ACTION_MINUTE_TICK);
        return PendingIntent.getBroadcast(context,CLOCK_ALARM_REQUEST,tick,
                PendingIntent.FLAG_UPDATE_CURRENT|(android.os.Build.VERSION.SDK_INT>=23?PendingIntent.FLAG_IMMUTABLE:0));
    }

    private void updateOne(Context context,AppWidgetManager manager,int id){
        Calendar now=Calendar.getInstance();
        int[] p=toPersian(now.get(Calendar.YEAR),now.get(Calendar.MONTH)+1,now.get(Calendar.DAY_OF_MONTH));
        String dayName=WEEKDAYS[now.get(Calendar.DAY_OF_WEEK)-1];
        String greg=digits(now.get(Calendar.DAY_OF_MONTH)+" "+GREGORIAN_MONTHS[now.get(Calendar.MONTH)]+" "+now.get(Calendar.YEAR));
        String clock=String.format(Locale.US,"%02d:%02d",now.get(Calendar.HOUR_OF_DAY),now.get(Calendar.MINUTE));
        RemoteViews v=new RemoteViews(context.getPackageName(),R.layout.widget_calendar);
        v.setTextViewText(R.id.widget_weekday,dayName);
        v.setTextViewText(R.id.widget_day,digits(String.valueOf(p[2])));
        v.setTextViewText(R.id.widget_month_year,MONTHS[p[1]-1]+" "+digits(String.valueOf(p[0])));
        v.setTextViewText(R.id.widget_gregorian,greg);
        v.setTextViewText(R.id.widget_clock,clock);
        Intent launch=new Intent(context,MainActivity.class);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openLibrary=PendingIntent.getActivity(context,43903,launch,PendingIntent.FLAG_UPDATE_CURRENT|(android.os.Build.VERSION.SDK_INT>=23?PendingIntent.FLAG_IMMUTABLE:0));
        v.setOnClickPendingIntent(R.id.widget_calendar_root,openLibrary);
        manager.updateAppWidget(id,v);
    }

    private int[] toPersian(int gy,int gm,int gd){
        int[] gdm={0,31,59,90,120,151,181,212,243,273,304,334};int gy2=gm>2?gy+1:gy;
        int days=355666+365*gy+(gy2+3)/4-(gy2+99)/100+(gy2+399)/400+gd+gdm[gm-1];
        int jy=-1595+33*(days/12053);days%=12053;jy+=4*(days/1461);days%=1461;
        if(days>365){jy+=(days-1)/365;days=(days-1)%365;}
        int jm,jd;if(days<186){jm=1+days/31;jd=1+days%31;}else{jm=7+(days-186)/30;jd=1+(days-186)%30;}
        return new int[]{jy,jm,jd};
    }

    private String digits(String s){return s.replace('0','۰').replace('1','۱').replace('2','۲').replace('3','۳').replace('4','۴').replace('5','۵').replace('6','۶').replace('7','۷').replace('8','۸').replace('9','۹');}
}

// Publish the verified calendar widget clock synchronization fix [publish-apk]
