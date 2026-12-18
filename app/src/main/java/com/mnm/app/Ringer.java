package com.mnm.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.os.Build;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** Rings the phone for an incoming call from the background service, so the call rings even when the call screen could not be opened
 *  (screen off / app in the background). One ringer for the whole app: the call screen and the notification share it, nothing rings twice. */
public class Ringer {
  private static Ringtone ring; private static Vibrator vib; private static PowerManager.WakeLock wl; private static boolean on;

  static synchronized void start(Context c){
    if(on||c==null) return; on=true;
    try{ PowerManager pm=(PowerManager)c.getSystemService(Context.POWER_SERVICE); wl=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"mnm:ring"); wl.acquire(60000); }catch(Exception e){}
    try{
      AudioManager am=(AudioManager)c.getSystemService(Context.AUDIO_SERVICE); int mode=am.getRingerMode();
      if(mode==AudioManager.RINGER_MODE_NORMAL){
        ring=RingtoneManager.getRingtone(c,RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE));
        if(ring!=null){
          ring.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
          if(Build.VERSION.SDK_INT>=28) ring.setLooping(true);
          ring.play(); } }
      if(mode!=AudioManager.RINGER_MODE_SILENT){
        vib=(Vibrator)c.getSystemService(Context.VIBRATOR_SERVICE);
        if(vib!=null){ long[] pat={0,700,900};
          if(Build.VERSION.SDK_INT>=26) vib.vibrate(VibrationEffect.createWaveform(pat,0)); else vib.vibrate(pat,0); } }
    }catch(Exception e){} }

  static synchronized void stop(){
    if(!on) return; on=false;
    try{ if(ring!=null){ ring.stop(); ring=null; } }catch(Exception e){}
    try{ if(vib!=null){ vib.cancel(); vib=null; } }catch(Exception e){}
    try{ if(wl!=null&&wl.isHeld()) wl.release(); wl=null; }catch(Exception e){} }
}
