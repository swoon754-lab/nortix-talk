package com.mnm.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

/** What the phone must allow so that an incoming call can wake it and appear over the lock screen: "full-screen notifications" (Android 14+) and
 *  "no battery restrictions" (otherwise Doze can cut the connection while the phone sleeps). Asked politely, at most once a day, until both are on. */
public class Reach {
  static boolean fsiOk(Context c){
    if(Build.VERSION.SDK_INT<34) return true;
    try{ return ((NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE)).canUseFullScreenIntent(); }catch(Exception e){ return true; } }
  static boolean battOk(Context c){
    if(Build.VERSION.SDK_INT<23) return true;
    try{ return ((PowerManager)c.getSystemService(Context.POWER_SERVICE)).isIgnoringBatteryOptimizations(c.getPackageName()); }catch(Exception e){ return true; } }

  static void prompt(final Activity a){
    try{
      if(a.isFinishing()||(fsiOk(a)&&battOk(a))) return;
      long now=System.currentTimeMillis();
      if(now-Store.p.getLong("reach_t",0)<24L*3600*1000) return;
      Store.p.edit().putLong("reach_t",now).apply();
      StringBuilder m=new StringBuilder(a.getString(R.string.reach_msg));
      if(!fsiOk(a)) m.append("\n\n• ").append(a.getString(R.string.reach_fsi));
      if(!battOk(a)) m.append("\n\n• ").append(a.getString(R.string.reach_batt));
      new AlertDialog.Builder(a).setTitle(R.string.reach_title).setMessage(m.toString())
        .setPositiveButton(R.string.reach_open,(d,w)->open(a)).setNegativeButton(R.string.reach_later,null).show();
    }catch(Exception e){} }

  static void open(Activity a){
    String pkg="package:"+a.getPackageName();
    try{
      if(!fsiOk(a)){ a.startActivity(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,Uri.parse(pkg))); return; }
      if(!battOk(a)){
        try{ a.startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,Uri.parse(pkg))); }
        catch(Exception e){ a.startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); } }
    }catch(Exception e){
      try{ a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse(pkg))); }catch(Exception x){} } }
}
