package com.masoud.library;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.widget.RemoteViews;
import java.util.Calendar;

public final class LibraryCalendarNotification {
 private static final String PREFS="library_calendar_notification", ENABLED="enabled", CHANNEL="library_persian_date";
 static final int NOTIFICATION_ID=43901;
 private static final int ALARM_REQUEST=43902;
 private static final String RTL_START="\u202B";
 private static final String RTL_END="\u202C";
 private static final String RLM="\u200F";
 private static final String[] MONTHS={"فروردین","اردیبهشت","خرداد","تیر","مرداد","شهریور","مهر","آبان","آذر","دی","بهمن","اسفند"};
 private static final String[] GREGORIAN_MONTHS={"ژانویه","فوریه","مارس","آوریل","مه","ژوئن","ژوئیه","اوت","سپتامبر","اکتبر","نوامبر","دسامبر"};
 private static final String[] WEEKDAYS={"یکشنبه","دوشنبه","سه‌شنبه","چهارشنبه","پنجشنبه","جمعه","شنبه"};
 private LibraryCalendarNotification(){}
 static boolean isEnabled(Context c){return c.getSharedPreferences(PREFS,0).getBoolean(ENABLED,false);}
 static void enable(Context c){c.getSharedPreferences(PREFS,0).edit().putBoolean(ENABLED,true).apply();refresh(c);scheduleNext(c);}
 static void disable(Context c){
  c.getSharedPreferences(PREFS,0).edit().putBoolean(ENABLED,false).apply();
  AlarmManager a=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);if(a!=null)a.cancel(alarmIntent(c));
  NotificationManager n=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);if(n!=null)n.cancel(NOTIFICATION_ID);
 }
 static void restore(Context c){if(isEnabled(c)){refresh(c);scheduleNext(c);}}
 static void refresh(Context c){
  if(!isEnabled(c))return;
  if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return;
  NotificationManager n=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);if(n==null)return;
  if(Build.VERSION.SDK_INT>=26){NotificationChannel ch=new NotificationChannel(CHANNEL,"تاریخ شمسی در نوار اعلان‌ها",NotificationManager.IMPORTANCE_LOW);ch.setDescription("نمایش دائمی تاریخ روز به تقویم شمسی");ch.setShowBadge(false);n.createNotificationChannel(ch);}
  Calendar now=Calendar.getInstance();int[] d=toPersian(now.get(Calendar.YEAR),now.get(Calendar.MONTH)+1,now.get(Calendar.DAY_OF_MONTH));
  String date=digits(d[2]+" "+MONTHS[d[1]-1]+" "+d[0]);
  String gregorianDate=digits(now.get(Calendar.DAY_OF_MONTH)+" "+GREGORIAN_MONTHS[now.get(Calendar.MONTH)]+" "+now.get(Calendar.YEAR));
  String weekday=WEEKDAYS[now.get(Calendar.DAY_OF_WEEK)-1];
  String title=rtl(weekday+"  ·  "+date);
  String gregorian=rtl(gregorianDate);
  Intent open=new Intent(c,MainActivity.class);open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
  PendingIntent pi=PendingIntent.getActivity(c,NOTIFICATION_ID,open,PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=23?PendingIntent.FLAG_IMMUTABLE:0));

  RemoteViews dateView=new RemoteViews(c.getPackageName(),R.layout.notification_calendar);
  dateView.setTextViewText(R.id.notification_calendar_weekday,title);
  dateView.setTextViewText(R.id.notification_calendar_gregorian,gregorian);
  // Match notification text contrast to the phone's current light/dark appearance.
  int nightMode = c.getResources().getConfiguration().uiMode
          & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
  boolean darkMode = nightMode == android.content.res.Configuration.UI_MODE_NIGHT_YES;
  int primaryText = darkMode ? android.graphics.Color.WHITE : 0xFF29211F;
  int secondaryText = darkMode ? 0xFFE6E0DE : 0xFF5C514D;
  dateView.setTextColor(R.id.notification_calendar_weekday, primaryText);
  dateView.setTextColor(R.id.notification_calendar_gregorian, secondaryText);

  Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(c,CHANNEL):new Notification.Builder(c);
  b.setSmallIcon(c.getApplicationInfo().icon)
   .setContentTitle(title)
   .setContentText(gregorian)
   .setContentIntent(pi).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
   .setCategory(Notification.CATEGORY_STATUS).setPriority(Notification.PRIORITY_LOW).setVisibility(Notification.VISIBILITY_PUBLIC)
   .setCustomContentView(dateView)
   .setCustomBigContentView(dateView);
  if(Build.VERSION.SDK_INT>=24)b.setStyle(new Notification.DecoratedCustomViewStyle());
  n.notify(NOTIFICATION_ID,b.build());
 }
 private static String rtl(String value){return RTL_START+RLM+value+RLM+RTL_END;}
 static void scheduleNext(Context c){
  if(!isEnabled(c))return;AlarmManager a=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);if(a==null)return;
  Calendar next=Calendar.getInstance();next.add(Calendar.DAY_OF_YEAR,1);next.set(Calendar.HOUR_OF_DAY,0);next.set(Calendar.MINUTE,2);next.set(Calendar.SECOND,0);next.set(Calendar.MILLISECOND,0);
  if(Build.VERSION.SDK_INT>=23)a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next.getTimeInMillis(),alarmIntent(c));else a.set(AlarmManager.RTC_WAKEUP,next.getTimeInMillis(),alarmIntent(c));
 }
 private static PendingIntent alarmIntent(Context c){
  Intent i=new Intent(c,LibraryCalendarNotificationReceiver.class);
  return PendingIntent.getBroadcast(c,ALARM_REQUEST,i,PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=23?PendingIntent.FLAG_IMMUTABLE:0));
 }
 private static int[] toPersian(int gy,int gm,int gd){
  int[] gdm={0,31,59,90,120,151,181,212,243,273,304,334};int gy2=gm>2?gy+1:gy;
  int days=355666+365*gy+(gy2+3)/4-(gy2+99)/100+(gy2+399)/400+gd+gdm[gm-1];
  int jy=-1595+33*(days/12053);days%=12053;jy+=4*(days/1461);days%=1461;
  if(days>365){jy+=(days-1)/365;days=(days-1)%365;}
  int jm,jd;if(days<186){jm=1+days/31;jd=1+days%31;}else{jm=7+(days-186)/30;jd=1+(days-186)%30;}
  return new int[]{jy,jm,jd};
 }
 private static String digits(String s){return s.replace('0','۰').replace('1','۱').replace('2','۲').replace('3','۳').replace('4','۴').replace('5','۵').replace('6','۶').replace('7','۷').replace('8','۸').replace('9','۹');}
}
