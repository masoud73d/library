package com.masoud.library;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
public class LibraryCalendarNotificationReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context context,Intent intent){
  if(!LibraryCalendarNotification.isEnabled(context))return;
  LibraryCalendarNotification.refresh(context);
  LibraryCalendarNotification.scheduleNext(context);
 }
}