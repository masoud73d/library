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
    private static final String[] MONTHS={"فروردین","اردیبهشت","خرداد","تیر","مرداد","شهریور","مهر","آبان","آذر","دی","بهمن","اسفند"};
    private static final String[] WEEKDAYS={"یکشنبه","دوشنبه","سه‌شنبه","چهارشنبه","پنجشنبه","جمعه","شنبه"};
    private static final String[] GREGORIAN_MONTHS={"ژانویه","فوریه","مارس","آوریل","مه","ژوئن","ژوئیه","اوت","سپتامبر","اکتبر","نوامبر","دسامبر"};

    @Override public void onUpdate(Context context,AppWidgetManager manager,int[] ids){for(int id:ids)updateOne(context,manager,id);}
    static void updateAll(Context context){
        AppWidgetManager manager=AppWidgetManager.getInstance(context);
        int[] ids=manager.getAppWidgetIds(new ComponentName(context,LibraryCalendarWidgetProvider.class));
        if(ids!=null&&ids.length>0)new LibraryCalendarWidgetProvider().onUpdate(context,manager,ids);
    }
    @Override public void onReceive(Context context,Intent intent){
        super.onReceive(context,intent);String action=intent==null?null:intent.getAction();
        if(Intent.ACTION_DATE_CHANGED.equals(action)||Intent.ACTION_TIME_CHANGED.equals(action)||Intent.ACTION_TIMEZONE_CHANGED.equals(action))updateAll(context);
    }
    private void updateOne(Context context,AppWidgetManager manager,int id){
        Calendar now=Calendar.getInstance();
        int[] p=toPersian(now.get(Calendar.YEAR),now.get(Calendar.MONTH)+1,now.get(Calendar.DAY_OF_MONTH));
        String dayName=WEEKDAYS[now.get(Calendar.DAY_OF_WEEK)-1];
        String greg=digits(now.get(Calendar.DAY_OF_MONTH)+" "+GREGORIAN_MONTHS[now.get(Calendar.MONTH)]+" "+now.get(Calendar.YEAR));
        RemoteViews v=new RemoteViews(context.getPackageName(),R.layout.widget_calendar);
        v.setTextViewText(R.id.widget_weekday,dayName);
        v.setTextViewText(R.id.widget_day,digits(String.valueOf(p[2])));
        v.setTextViewText(R.id.widget_month_year,MONTHS[p[1]-1]+" "+digits(String.valueOf(p[0])));
        v.setTextViewText(R.id.widget_gregorian,greg);
        android.content.SharedPreferences w=context.getSharedPreferences("library_widget_weather",Context.MODE_PRIVATE);
        String city=w.getString("city",""),temp=w.getString("temperature",""),condition=w.getString("condition",""),icon=w.getString("icon","🌤️");
        String minmax=w.getString("minmax",""),humidity=w.getString("humidity",""),rain=w.getString("rain",""),wind=w.getString("wind","");
        long updated=w.getLong("updated",0);
        if(!temp.isEmpty()){
            v.setTextViewText(R.id.widget_weather_city,city.isEmpty()?"آب‌وهوا":city);
            v.setTextViewText(R.id.widget_weather_main,icon+"  "+temp+"°  "+condition);
            String details=minmax;
            if(!humidity.isEmpty())details+="  •  رطوبت "+humidity;
            if(!rain.isEmpty())details+="  •  بارش "+rain;
            if(!wind.isEmpty())details+="  •  باد "+wind;
            v.setTextViewText(R.id.widget_weather_details,details);
            if(updated>0&&System.currentTimeMillis()-updated>6*60*60*1000L)v.setTextViewText(R.id.widget_weather_city,city+" · اطلاعات قدیمی");
        }else{
            v.setTextViewText(R.id.widget_weather_city,"آب‌وهوا");
            v.setTextViewText(R.id.widget_weather_main,"برای نمایش هوا، بخش آب‌وهوا را باز کن");
            v.setTextViewText(R.id.widget_weather_details,"و یک‌بار «مکان من» را انتخاب کن");
        }
        Intent launch=new Intent(context,MainActivity.class);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openLibrary=PendingIntent.getActivity(context,43903,launch,PendingIntent.FLAG_UPDATE_CURRENT|(android.os.Build.VERSION.SDK_INT>=23?PendingIntent.FLAG_IMMUTABLE:0));
        Intent refreshWeather=new Intent(context,MainActivity.class);
        refreshWeather.setAction("com.masoud.library.action.OPEN_WEATHER_FROM_WIDGET");
        refreshWeather.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent refresh=PendingIntent.getActivity(context,43904,refreshWeather,PendingIntent.FLAG_UPDATE_CURRENT|(android.os.Build.VERSION.SDK_INT>=23?PendingIntent.FLAG_IMMUTABLE:0));
        v.setOnClickPendingIntent(R.id.widget_calendar_root,openLibrary);
        v.setOnClickPendingIntent(R.id.widget_weather_refresh,refresh);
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