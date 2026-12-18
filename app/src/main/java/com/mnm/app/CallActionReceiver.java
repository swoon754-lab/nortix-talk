package com.mnm.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Buttons of the call notification and of the small call window: decline an incoming call / hang up a running one. */
public class CallActionReceiver extends BroadcastReceiver {
  static final String DECLINE="com.mnm.app.CALL_DECLINE", HANGUP="com.mnm.app.CALL_HANGUP";
  @Override public void onReceive(Context c,Intent i){
    try{
      Store.init(c);
      String a=i==null?null:i.getAction();
      if(DECLINE.equals(a)) CallManager.decline();
      else if(HANGUP.equals(a)) CallManager.hangup();
    }catch(Exception e){} }
}
