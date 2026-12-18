package com.mnm.app;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
/** Keeps the microphone alive while a call is running (Android stops background recording otherwise). */
public class CallService extends Service {
  @Override public IBinder onBind(Intent i){ return null; }
  @Override public int onStartCommand(Intent i,int f,int s){
    Store.init(this); NetService.channels(this);
    String peer=i==null?"":i.getStringExtra("peer");
    Intent open=new Intent(this,CallActivity.class).putExtra("peer",peer).putExtra("in",false).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
    PendingIntent pi=PendingIntent.getActivity(this,43,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    boolean video=i!=null&&i.getBooleanExtra("video",false);
    PendingIntent hang=PendingIntent.getBroadcast(this,47,new Intent(this,CallActionReceiver.class).setAction(CallActionReceiver.HANGUP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    String name=Store.display(this,peer==null?"":peer);
    Notification.Builder nb=NetService.nb(this,NetService.CO).setContentTitle(name).setContentText(getString(video?R.string.video_call:R.string.call_log))
      .setSmallIcon(android.R.drawable.sym_call_outgoing).setContentIntent(pi).setOngoing(true).setCategory(Notification.CATEGORY_CALL).setUsesChronometer(true).setVisibility(Notification.VISIBILITY_PUBLIC);
    if(Build.VERSION.SDK_INT>=31){
      android.app.Person p=new android.app.Person.Builder().setName(name).build();
      nb.setStyle(Notification.CallStyle.forOngoingCall(p,hang));          // green call chip in the status bar + "Hang up" button
    } else nb.addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this,android.R.drawable.ic_menu_close_clear_cancel),getString(R.string.call_hangup),hang).build());
    Notification n=nb.build();
    try{
      if(Build.VERSION.SDK_INT>=30){
        int type=ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
        if(video) type|=ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA;
        startForeground(2,n,type);
      } else startForeground(2,n);
    }catch(Exception e){ stopSelf(); }
    return START_NOT_STICKY; }
}
