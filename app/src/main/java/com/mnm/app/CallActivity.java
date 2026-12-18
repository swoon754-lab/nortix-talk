package com.mnm.app;
import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.media.ToneGenerator;
import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.content.res.Configuration;
import android.graphics.drawable.Icon;
import android.util.Rational;
import android.view.ViewGroup;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import org.json.JSONObject;
import org.webrtc.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Audio or video call (WebRTC). Signaling = signed, end-to-end encrypted messages. Video uses the same worldwide path as voice. */
public class CallActivity extends BaseAct {
  @Override protected boolean canRecreate(){ return false; }
  /** The call screen must open over the lock screen / app passcode (like any phone call): it shows only the caller's name. */
  @Override protected boolean needsLock(){ return false; }
  // ---- small call window (Picture-in-Picture) ----
  boolean inPip; View pipAvatar, minBtn; TextView pipName;
  String peer, offer; boolean incoming, remoteSet, accepted, connectedOnce, ended, declined, muted, speaker, video, camOn=true, frontCam=true;
  long connT; int restarts; boolean recovering;
  // ---- video quality (v1.21) ----
  static final int V_MIN=350000, V_MAX_720=2500000, V_MAX_1080=4500000;   // bit/s: floor, 720p30 ceiling, 1080p30 ceiling
  static final int V_START=1500000;                                       // start high: no blurry first seconds while the estimator ramps up
  static final boolean ALLOW_1080=true;                                   // step up to 1080p only on a fat, clean link
  static volatile boolean PREF_H264=false;                                // phone has a hardware H.264 encoder -> prefer it (cool, fast, sharp)
  int capW=1280, vMax=V_MAX_720, qHi, qLo;
  PeerConnectionFactory f; PeerConnection pc; org.webrtc.AudioTrack track;
  VideoTrack rvt; EglBase egl; SurfaceViewRenderer remoteV, localV; VideoTrack vtrack; VideoCapturer capturer; SurfaceTextureHelper sth; VideoSource vsrc;
  TextView st, dbg; LinearLayout ctl; Runnable after; String connState="", iceState="";
  static long num(Object o){ return o instanceof Number?((Number)o).longValue():-1; }
  /** Diagnostics line under the timer: is sound arriving from the other side (bytes in) and is it audible (level)? */
  final Runnable statsTick=new Runnable(){ public void run(){
    if(ended||pc==null) return;
    try{ pc.getStats(rep->{
      long inB=-1,inP=-1,outB=-1,lost=-1; double lvl=-1, rtt=-1; String lid=null,rid=null; int lh=0,ls=0,lr=0,rc=0;
      java.util.Map<String,String> ctype=new java.util.HashMap<>();
      for(RTCStats x:rep.getStatsMap().values()){ java.util.Map<String,Object> m=x.getMembers(); String ty=x.getType();
        if(ty.equals("inbound-rtp")&&"audio".equals(m.get("kind"))){ inB=num(m.get("bytesReceived")); inP=num(m.get("packetsReceived")); lost=num(m.get("packetsLost")); Object l=m.get("audioLevel"); if(l instanceof Number) lvl=((Number)l).doubleValue(); }
        else if(ty.equals("outbound-rtp")&&"audio".equals(m.get("kind"))) outB=num(m.get("bytesSent"));
        else if(ty.equals("candidate-pair")&&Boolean.TRUE.equals(m.get("nominated"))&&"succeeded".equals(m.get("state"))){ lid=String.valueOf(m.get("localCandidateId")); rid=String.valueOf(m.get("remoteCandidateId")); Object rt=m.get("currentRoundTripTime"); if(rt instanceof Number) rtt=((Number)rt).doubleValue()*1000; }
        else if(ty.equals("local-candidate")||ty.equals("remote-candidate")){ String ct=String.valueOf(m.get("candidateType")); ctype.put(x.getId(),ct);
          if(ty.equals("remote-candidate")) rc++; else if(ct.equals("host")) lh++; else if(ct.equals("srflx")) ls++; else if(ct.equals("relay")) lr++; } }
      final String path=lid==null?"no path yet":ctype.get(lid)+" \u2194 "+ctype.get(rid);
      final String t="ice: "+iceState+" | pc: "+connState+"\n"+path+"\nmy cand: host "+lh+" srflx "+ls+" relay "+lr+" | their: "+rc+"\n\u2193 "+(inB<0?"-":inB/1024+" KB")+" ("+inP+" pkt)  lvl "+(lvl<0?"-":String.format(Locale.US,"%.2f",lvl))+"   \u2191 "+(outB<0?"-":outB/1024+" KB");
      double lp=(lost>=0&&inP>=0&&inP+lost>0)?100.0*lost/(inP+lost):0;
      final String qs; final int qc;
      if(inP<0||rtt<0&&inP==0){ qs=""; qc=UI.GRAY; }
      else if(rtt<250&&lp<3){ qs="●  "+getString(R.string.q_good); qc=0xFF2ECC71; }
      else if(rtt<500&&lp<9){ qs="●  "+getString(R.string.q_ok); qc=0xFFFFC107; }
      else { qs="●  "+getString(R.string.q_bad); qc=0xFFE53935; }
      runOnUiThread(() -> { if(dbg!=null&&!ended){ dbg.setText(showTech?t:qs); dbg.setTextColor(showTech?UI.GRAY:qc); } }); }); }catch(Exception e){}
    h.postDelayed(this,1500); } };
  boolean showTech;
  Ringtone ring; Vibrator vib; ToneGenerator tone; PowerManager.WakeLock prox; AudioManager am;
  final List<IceCandidate> buf=new ArrayList<>();
  final Handler h=new Handler(Looper.getMainLooper());
  final Runnable timer=new Runnable(){ public void run(){
    if(ended) return; long s=(SystemClock.elapsedRealtime()-connT)/1000;
    st.setText(String.format(Locale.US,"\uD83D\uDD12 %d:%02d",s/60,s%60)); h.postDelayed(this,1000); } };
  final Runnable timeout=new Runnable(){ public void run(){ if(!connectedOnce&&!ended) end(true); } };
  final Runnable discCheck=new Runnable(){ public void run(){ if(!ended&&pc!=null&&pc.iceConnectionState()!=PeerConnection.IceConnectionState.CONNECTED
      &&pc.iceConnectionState()!=PeerConnection.IceConnectionState.COMPLETED) end(true); } };
  final Runnable recover=new Runnable(){ public void run(){ recovering=false; recoverNow(); } };

  static JSONObject J(Object... kv){ JSONObject o=new JSONObject(); try{ for(int i=0;i<kv.length;i+=2) o.put((String)kv[i],kv[i+1]); }catch(Exception e){} return o; }
  /** Calls are DTLS-SRTP only: refuse any SDP without a fingerprint or with plain SDES keys (they would travel through the signalling in the clear). */
  static boolean secureSdp(String sdp){ return sdp!=null&&sdp.contains("a=fingerprint:sha-256")&&!sdp.contains("a=crypto:"); }
  static IceCandidate ice(JSONObject j){ return new IceCandidate(j.optString("mid"),j.optInt("idx"),j.optString("sdp")); }
  /** Candidates the other side sends are used only if they are local-network host addresses (nothing else can be a same-network path). */
  static boolean lanIce(JSONObject j){ return Net.lanCandidate(j.optString("sdp")); }

  TextView cbtn(String t,int bg,int fg){
    int n=video?5:(incoming&&!accepted?2:4);
    int screen=getResources().getDisplayMetrics().widthPixels;
    int gap=UI.dp(this,8);
    int want=UI.dp(this,Math.round(62f*Look.btnPct()/100f));
    int fit=(screen-UI.dp(this,24)-gap*n)/Math.max(1,n);
    int px=Math.max(UI.dp(this,42),Math.min(want,fit));
    TextView v=UI.tv(this,t,px/getResources().getDisplayMetrics().density*0.36f,fg,true); v.setGravity(Gravity.CENTER);
    GradientDrawable g=new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(bg); v.setBackground(g);
    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(px,px); lp.setMargins(gap/2,0,gap/2,0); v.setLayoutParams(lp); return v; }
  /** Round call button with a smooth vector icon. */
  View cbtn(int icon,int bg,int fg){
    int n=video?5:(incoming&&!accepted?2:4);
    int screen=getResources().getDisplayMetrics().widthPixels; int gap=UI.dp(this,8);
    int want=UI.dp(this,Math.round(62f*Look.btnPct()/100f)); int fit=(screen-UI.dp(this,24)-gap*n)/Math.max(1,n);
    int px=Math.max(UI.dp(this,42),Math.min(want,fit));
    View v=Icons.button(this,icon,Math.round(px/getResources().getDisplayMetrics().density),true,bg,fg); v.setElevation(UI.dp(this,4));
    LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)v.getLayoutParams(); lp.setMargins(gap/2,0,gap/2,0); return v; }
  int btnFill(){ return Look.btnColor(); }

  @Override protected void onCreate(Bundle b){
    super.onCreate(b); Store.init(this);
    peer=getIntent().getStringExtra("peer"); incoming=getIntent().getBooleanExtra("in",false); video=getIntent().getBooleanExtra("video",false);
    CallActivity other=CallManager.cur;
    if(peer==null||(other!=null&&other!=this&&!other.ended)){ ended=true; finish(); return; }
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON|WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED|WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
    am=(AudioManager)getSystemService(AUDIO_SERVICE); setVolumeControlStream(AudioManager.STREAM_VOICE_CALL);
    if(incoming){
      long ts=0;
      synchronized(CallManager.class){
        for(JSONObject j:CallManager.pending){ if(j.optString("t").equals("c_offer")){ offer=j.optString("sdp"); ts=j.optLong("ts"); if(j.optInt("vid")==1) video=true; } else if(lanIce(j)) buf.add(ice(j)); }
        CallManager.pending.clear(); }
      if(offer==null||System.currentTimeMillis()-ts>60000){ ended=true; NetService.callCancel(this); finish(); return; } }
    if(video) speaker=true;
    buildCallUi();
    CallManager.cur=this;
    if(incoming){ st.setText(video?R.string.incoming_video:R.string.incoming); startRing(); h.postDelayed(timeout,45000); }
    else { st.setText(video?R.string.video_calling:R.string.calling); h.postDelayed(timeout,45000); needMedia(this::startCall); }
    buildControls();
    if(incoming&&getIntent().getBooleanExtra("answer",false)) h.post(() -> { if(!ended&&!accepted) accept(); });   // "Answer" button of the notification
    updatePip();
  }
  @Override protected void onNewIntent(android.content.Intent i){
    super.onNewIntent(i); setIntent(i);
    if(incoming&&!accepted&&!ended&&i!=null&&i.getBooleanExtra("answer",false)) accept(); }

  void buildCallUi(){
    String title=Store.display(this,peer);
    if(!video){
      LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(UI.BG);
      LinearLayout mid=new LinearLayout(this); mid.setOrientation(LinearLayout.VERTICAL); mid.setGravity(Gravity.CENTER);
      LinearLayout.LayoutParams al=new LinearLayout.LayoutParams(UI.dp(this,140),UI.dp(this,140)); al.bottomMargin=UI.dp(this,24);
      View av=UI.chatAvatar(this,peer,title,140); pipAvatar=av; mid.addView(av,al);
      TextView nm=UI.tv(this,title,30,UI.WHITE,true); nm.setGravity(Gravity.CENTER); mid.addView(nm); pipName=nm;
      st=UI.tv(this,"",18,UI.GRAY,false); st.setGravity(Gravity.CENTER); st.setPadding(0,UI.dp(this,8),0,0); mid.addView(st);
      dbg=UI.tv(this,"",12,UI.GRAY,false); dbg.setGravity(Gravity.CENTER); dbg.setPadding(0,UI.dp(this,10),0,0); mid.addView(dbg); dbg.setOnClickListener(v->showTech=!showTech);
      root.addView(mid,new LinearLayout.LayoutParams(-1,0,1));
      ctl=new LinearLayout(this); ctl.setGravity(Gravity.CENTER); ctl.setPadding(UI.dp(this,8),UI.dp(this,16),UI.dp(this,8),UI.dp(this,36)); root.addView(ctl);
      if(pipOk()){ minBtn=Icons.bare(this,Icons.MINI,44,UI.WHITE,10); LinearLayout.LayoutParams ml=new LinearLayout.LayoutParams(UI.dp(this,44),UI.dp(this,44)); ml.leftMargin=UI.dp(this,12); ml.topMargin=UI.dp(this,36); root.addView(minBtn,0,ml); minBtn.setOnClickListener(v->enterPip()); }
      setContentView(root); applyPip(); return; }
    FrameLayout root=new FrameLayout(this); root.setBackgroundColor(0xFF000000);
    try{ if(remoteV!=null){ remoteV.release(); remoteV=null; } if(localV!=null){ localV.release(); localV=null; } }catch(Exception e){}
    if(egl==null) egl=EglBase.create();     // ONE EGL context for encoder, decoder and both renderers (a second one = black video)
    remoteV=new SurfaceViewRenderer(this); remoteV.init(egl.getEglBaseContext(),null); remoteV.setEnableHardwareScaler(true); remoteV.setMirror(false);
    remoteV.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL,RendererCommon.ScalingType.SCALE_ASPECT_FIT);   // fill the screen when orientations match, never stretch
    localV=new SurfaceViewRenderer(this); localV.init(egl.getEglBaseContext(),null); localV.setMirror(true); localV.setZOrderMediaOverlay(true); localV.setEnableHardwareScaler(true);
    localV.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL);
    root.addView(remoteV,new FrameLayout.LayoutParams(-1,-1));
    FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(UI.dp(this,112),UI.dp(this,160),Gravity.TOP|Gravity.END);
    lp.topMargin=UI.dp(this,36); lp.rightMargin=UI.dp(this,12); root.addView(localV,lp);
    final float[] dr=new float[2];                                       // my preview can be dragged anywhere (like Viber)
    localV.setOnTouchListener((v,e)->{
      View par=(View)v.getParent(); if(par==null) return false;
      switch(e.getActionMasked()){
        case MotionEvent.ACTION_DOWN: dr[0]=e.getRawX()-v.getTranslationX(); dr[1]=e.getRawY()-v.getTranslationY(); return true;
        case MotionEvent.ACTION_MOVE: {
          float tx=e.getRawX()-dr[0], ty=e.getRawY()-dr[1];
          tx=Math.max(-v.getLeft(),Math.min(par.getWidth()-v.getRight(),tx)); ty=Math.max(-v.getTop(),Math.min(par.getHeight()-v.getBottom(),ty));
          v.setTranslationX(tx); v.setTranslationY(ty); return true; } }
      return false; });
    LinearLayout mid=new LinearLayout(this); mid.setOrientation(LinearLayout.VERTICAL); mid.setGravity(Gravity.CENTER_HORIZONTAL);
    mid.setPadding(UI.dp(this,16),UI.dp(this,28),UI.dp(this,16),0);
    TextView nm=UI.tv(this,title,22,UI.WHITE,true); nm.setGravity(Gravity.CENTER); mid.addView(nm); pipName=nm; pipAvatar=null;
    st=UI.tv(this,"",16,UI.WHITE,false); st.setGravity(Gravity.CENTER); mid.addView(st);
    dbg=UI.tv(this,"",11,0xFFCCCCCC,false); dbg.setGravity(Gravity.CENTER); mid.addView(dbg); dbg.setOnClickListener(v->showTech=!showTech);
    root.addView(mid,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));
    ctl=new LinearLayout(this); ctl.setGravity(Gravity.CENTER); ctl.setPadding(UI.dp(this,8),UI.dp(this,12),UI.dp(this,8),UI.dp(this,28));
    root.addView(ctl,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
    if(pipOk()){ minBtn=Icons.bare(this,Icons.MINI,44,UI.WHITE,10); FrameLayout.LayoutParams ml=new FrameLayout.LayoutParams(UI.dp(this,44),UI.dp(this,44),Gravity.TOP|Gravity.START); ml.leftMargin=UI.dp(this,8); ml.topMargin=UI.dp(this,30); root.addView(minBtn,ml); minBtn.setOnClickListener(v->enterPip()); }
    setContentView(root);
    try{ if(rvt!=null) rvt.addSink(remoteV); if(vtrack!=null) vtrack.addSink(localV); }catch(Exception e){}
    applyPip(); }

  // ---- small call window: the call keeps running in a floating window (bottom right) over the chat, the home screen and other apps ----
  boolean pipOk(){ return Build.VERSION.SDK_INT>=26&&getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE); }
  PictureInPictureParams pipParams(){
    PictureInPictureParams.Builder b=new PictureInPictureParams.Builder().setAspectRatio(new Rational(9,16));
    try{
      java.util.ArrayList<RemoteAction> a=new java.util.ArrayList<>();
      PendingIntent pi=PendingIntent.getBroadcast(this,46,new android.content.Intent(this,CallActionReceiver.class).setAction(CallActionReceiver.HANGUP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
      String t=getString(R.string.call_hangup);
      a.add(new RemoteAction(Icon.createWithResource(this,android.R.drawable.ic_menu_close_clear_cancel),t,t,pi));
      b.setActions(a);
    }catch(Exception e){}
    if(Build.VERSION.SDK_INT>=31){ b.setAutoEnterEnabled(connectedOnce&&!ended); b.setSeamlessResizeEnabled(false); }
    return b.build(); }
  void updatePip(){ if(!pipOk()||ended) return; try{ setPictureInPictureParams(pipParams()); }catch(Exception e){} }
  void enterPip(){
    if(!pipOk()||ended||inPip||(incoming&&!accepted)) return;                 // an unanswered incoming call keeps the full screen with Answer / Decline
    try{ enterPictureInPictureMode(pipParams()); }catch(Exception e){ moveTaskToBack(true); } }
  @Override protected void onUserLeaveHint(){ super.onUserLeaveHint(); enterPip(); }
  @Override public void onPictureInPictureModeChanged(boolean in,Configuration c){ super.onPictureInPictureModeChanged(in,c); inPip=in; applyPip(); }
  /** In the small window only the picture / avatar, the name and the timer are shown; no buttons. */
  void applyPip(){
    try{
      int vis=inPip?View.GONE:View.VISIBLE;
      if(ctl!=null) ctl.setVisibility(vis); if(dbg!=null) dbg.setVisibility(vis); if(minBtn!=null) minBtn.setVisibility(vis);
      if(localV!=null) localV.setVisibility(inPip?View.GONE:(camOn?View.VISIBLE:View.INVISIBLE));
      if(pipAvatar!=null){ ViewGroup.LayoutParams lp=pipAvatar.getLayoutParams(); int sz=UI.dp(this,inPip?52:140); lp.width=sz; lp.height=sz; pipAvatar.setLayoutParams(lp); }
      if(pipName!=null) pipName.setTextSize(inPip?13:(video?22:30));
      if(st!=null) st.setTextSize(inPip?11:(video?16:18));
      if(inPip&&!video) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
      updProx();
    }catch(Exception e){} }

  void buildControls(){
    ctl.removeAllViews();
    if(incoming&&!accepted){
      View dc=cbtn(Icons.HANGUP,0xFFE53935,UI.WHITE), ac=cbtn(video?Icons.VIDEO:Icons.PHONE,0xFF2ECC71,0xFF111111);
      dc.setOnClickListener(v->{ declined=true; end(true); });
      ac.setOnClickListener(v->accept());
      ctl.addView(dc); ctl.addView(ac); return; }
    View mu=cbtn(muted?Icons.MICOFF:Icons.MIC,muted?UI.WHITE:btnFill(),muted?0xFF111111:UI.WHITE);
    View sp=cbtn(speaker?Icons.SPEAKER:Icons.SPKOFF,speaker?UI.WHITE:btnFill(),speaker?0xFF111111:UI.WHITE);
    View hg=cbtn(Icons.HANGUP,0xFFE53935,UI.WHITE);
    mu.setOnClickListener(v->{ muted=!muted; if(track!=null) track.setEnabled(!muted); buildControls(); });
    sp.setOnClickListener(v->{ speaker=!speaker; route(speaker); updProx(); buildControls(); });
    hg.setOnClickListener(v->end(true));
    ctl.addView(mu);
    if(!video){
      View vid=cbtn(Icons.VIDEO,btnFill(),UI.WHITE);
      vid.setOnClickListener(v->upgradeVideo()); ctl.addView(vid); }
    if(video){
      View cam=cbtn(camOn?Icons.VIDEO:Icons.CAMOFF,camOn?btnFill():UI.WHITE,camOn?UI.WHITE:0xFF111111);
      View flip=cbtn(Icons.FLIP,btnFill(),UI.WHITE);
      cam.setOnClickListener(v->{ camOn=!camOn; if(vtrack!=null) vtrack.setEnabled(camOn); if(localV!=null) localV.setVisibility(camOn?View.VISIBLE:View.INVISIBLE); buildControls(); });
      flip.setOnClickListener(v->{ if(capturer instanceof CameraVideoCapturer) ((CameraVideoCapturer)capturer).switchCamera(null); frontCam=!frontCam; if(localV!=null) localV.setMirror(frontCam); });
      ctl.addView(cam); ctl.addView(flip); }
    ctl.addView(sp); ctl.addView(hg); }

  /** Voice call screen: switch this dial into a video call without hanging up. */
  void upgradeVideo(){
    if(video||ended) return;
    video=true; speaker=true;
    needMedia(() -> {
      buildCallUi(); buildControls(); st.setText(connectedOnce?"":getString(R.string.video_calling));
      if(pc==null){ startCall(); return; }
      addCamera(); route(true);
      MediaConstraints mc=new MediaConstraints();
      pc.createOffer(new SdpA(){ @Override public void onCreateSuccess(SessionDescription d){
        d=tuned(d); pc.setLocalDescription(new SdpA(),d); Net.post(peer,J("t",remoteSet?"c_re":"c_offer","sdp",d.description,"vid",1)); } },mc);
    }); }

  // ---- ringing ----
  void startRing(){ Ringer.start(getApplicationContext()); }
  void stopRing(){ Ringer.stop(); }
  void startTone(){ try{ tone=new ToneGenerator(AudioManager.STREAM_VOICE_CALL,70); tone.startTone(ToneGenerator.TONE_SUP_RINGTONE); }catch(Exception e){ tone=null; } }
  void stopTone(){ try{ if(tone!=null){ tone.stopTone(); tone.release(); tone=null; } }catch(Exception e){} }

  void accept(){
    accepted=true; stopRing(); NetService.callCancel(this); buildControls(); st.setText("…");
    h.removeCallbacks(timeout); h.postDelayed(timeout,30000); needMedia(this::answer); }

  void needMedia(Runnable r){
    java.util.ArrayList<String> need=new java.util.ArrayList<>();
    if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.RECORD_AUDIO);
    if(video&&checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.CAMERA);
    if(need.isEmpty()) r.run(); else { after=r; requestPermissions(need.toArray(new String[0]),7); } }
  @Override public void onRequestPermissionsResult(int rc,String[] p,int[] res){
    super.onRequestPermissionsResult(rc,p,res);
    boolean ok=res.length>0; for(int x:res) if(x!=PackageManager.PERMISSION_GRANTED) ok=false;
    if(ok&&after!=null) after.run(); else { declined=true; end(true); } }

  // ---- audio routing (earpiece / speaker / headset) ----
  AudioManager.OnAudioFocusChangeListener afl=c->{}; Object focusReq;
  void audioOn(){
    try{
      am.setMode(AudioManager.MODE_IN_COMMUNICATION);
      if(Build.VERSION.SDK_INT>=26){
        AudioFocusRequest r=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
          .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
          .setOnAudioFocusChangeListener(afl).build();
        focusReq=r; am.requestAudioFocus(r);
      } else am.requestAudioFocus(afl,AudioManager.STREAM_VOICE_CALL,AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
      am.setMicrophoneMute(false);
      int max=am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL), cur=am.getStreamVolume(AudioManager.STREAM_VOICE_CALL);
      if(cur<=max/3) am.setStreamVolume(AudioManager.STREAM_VOICE_CALL,Math.max(1,(max*2)/3),0);   // a nearly muted call volume = "I hear nothing"
    }catch(Exception e){}
    route(speaker); }
  void route(boolean spk){
    try{
      if(Build.VERSION.SDK_INT>=31){
        AudioDeviceInfo pick=null, ear=null, head=null;
        for(AudioDeviceInfo d:am.getAvailableCommunicationDevices()){ int t=d.getType();
          if(t==AudioDeviceInfo.TYPE_BUILTIN_SPEAKER&&spk) pick=d;
          if(t==AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) ear=d;
          if(t==AudioDeviceInfo.TYPE_BLUETOOTH_SCO||t==AudioDeviceInfo.TYPE_BLE_HEADSET||t==AudioDeviceInfo.TYPE_WIRED_HEADSET||t==AudioDeviceInfo.TYPE_WIRED_HEADPHONES||t==AudioDeviceInfo.TYPE_USB_HEADSET) head=d; }
        if(!spk) pick=head!=null?head:ear;
        if(pick!=null&&am.setCommunicationDevice(pick)) return;
      }
      am.setSpeakerphoneOn(spk);
    }catch(Exception e){ try{ am.setSpeakerphoneOn(spk); }catch(Exception x){} } }
  org.webrtc.audio.JavaAudioDeviceModule adm;
  void audioErr(final String m){ runOnUiThread(() -> android.widget.Toast.makeText(this,"audio: "+m,android.widget.Toast.LENGTH_LONG).show()); }
  void audioOff(){
    try{
      if(Build.VERSION.SDK_INT>=31) am.clearCommunicationDevice();
      if(Build.VERSION.SDK_INT>=26&&focusReq instanceof AudioFocusRequest) am.abandonAudioFocusRequest((AudioFocusRequest)focusReq); else am.abandonAudioFocus(afl);
      am.setMode(AudioManager.MODE_NORMAL); am.setSpeakerphoneOn(false);
    }catch(Exception e){} }

  // ---- WebRTC ----
  void init(){
    audioOn();
    ContextCompat.startForegroundService(this,new Intent(this,CallService.class).putExtra("peer",peer).putExtra("video",video));
    PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(getApplicationContext()).createInitializationOptions());
    // explicit audio device module: the default one can leave remote sound unplayed. Software echo/noise cancelling (hardware ones are silent on some phones).
    adm=org.webrtc.audio.JavaAudioDeviceModule.builder(getApplicationContext())
      .setUseHardwareAcousticEchoCanceler(false).setUseHardwareNoiseSuppressor(false)
      .setAudioTrackErrorCallback(new org.webrtc.audio.JavaAudioDeviceModule.AudioTrackErrorCallback(){
        public void onWebRtcAudioTrackInitError(String m){ audioErr("init: "+m); }
        public void onWebRtcAudioTrackStartError(org.webrtc.audio.JavaAudioDeviceModule.AudioTrackStartErrorCode c,String m){ audioErr("start: "+m); }
        public void onWebRtcAudioTrackError(String m){ audioErr(m); } })
      .createAudioDeviceModule();
    adm.setSpeakerMute(false); adm.setMicrophoneMute(false);
    PeerConnectionFactory.Builder bld=PeerConnectionFactory.builder().setAudioDeviceModule(adm);
    if(video){
      if(egl==null) egl=EglBase.create();
      bld.setVideoEncoderFactory(new DefaultVideoEncoderFactory(egl.getEglBaseContext(),true,true));
      bld.setVideoDecoderFactory(new DefaultVideoDecoderFactory(egl.getEglBaseContext())); }
    else {
      if(egl==null) egl=EglBase.create();
      bld.setVideoEncoderFactory(new DefaultVideoEncoderFactory(egl.getEglBaseContext(),true,true));
      bld.setVideoDecoderFactory(new DefaultVideoDecoderFactory(egl.getEglBaseContext())); }
    f=bld.createPeerConnectionFactory();
    try{ for(VideoCodecInfo ci:new HardwareVideoEncoderFactory(egl.getEglBaseContext(),true,true).getSupportedCodecs()) if("H264".equalsIgnoreCase(ci.name)) PREF_H264=true; }catch(Throwable t){}
    List<PeerConnection.IceServer> ice=Net.worldCalls()?Net.iceServers():new ArrayList<PeerConnection.IceServer>();   // EMPTY unless worldwide calls are on: then STUN/TURN from settings (default: public STUN)
    PeerConnection.RTCConfiguration cfg=new PeerConnection.RTCConfiguration(ice);
    cfg.sdpSemantics=PeerConnection.SdpSemantics.UNIFIED_PLAN;
    if(Net.worldCalls()&&Net.relayOnly()) cfg.iceTransportsType=PeerConnection.IceTransportsType.RELAY;   // hide my IP from the other side
    cfg.continualGatheringPolicy=PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY;   // survives Wi-Fi <-> Wi-Fi switches inside the network
    cfg.tcpCandidatePolicy=PeerConnection.TcpCandidatePolicy.ENABLED;
    cfg.bundlePolicy=PeerConnection.BundlePolicy.MAXBUNDLE; cfg.rtcpMuxPolicy=PeerConnection.RtcpMuxPolicy.REQUIRE;
    cfg.keyType=PeerConnection.KeyType.ECDSA;               // DTLS-SRTP: media keys are negotiated per call and authenticated by the signed SDP fingerprint
    cfg.iceCandidatePoolSize=0;
    cfg.enableDscp=true;                                     // mark voice/video packets as high priority for routers that honour it
    cfg.audioJitterBufferFastAccelerate=true;                // catch up quickly after a burst of late packets (less delay on a bad link)
    pc=f.createPeerConnection(cfg,new PeerConnection.Observer(){
      public void onSignalingChange(PeerConnection.SignalingState s){}
      public void onIceConnectionChange(final PeerConnection.IceConnectionState s){
        iceState=s.name();
        runOnUiThread(() -> {
          if(s==PeerConnection.IceConnectionState.CONNECTED||s==PeerConnection.IceConnectionState.COMPLETED){ h.removeCallbacks(discCheck); restarts=0; onConnected(); }
          else if(s==PeerConnection.IceConnectionState.DISCONNECTED){ h.removeCallbacks(discCheck); h.postDelayed(discCheck,35000); scheduleRecover(3000); }
          else if(s==PeerConnection.IceConnectionState.FAILED){
            if(connectedOnce&&restarts<6){ h.removeCallbacks(discCheck); h.postDelayed(discCheck,35000); scheduleRecover(500); }
            else end(true); } }); }
      public void onIceConnectionReceivingChange(boolean b){}
      public void onConnectionChange(PeerConnection.PeerConnectionState s){ connState=s.name(); }
      public void onIceGatheringChange(PeerConnection.IceGatheringState s){}
      public void onIceCandidate(IceCandidate c){ if(!Net.lanCandidate(c.sdp)) return; Net.post(peer,J("t","c_ice","mid",c.sdpMid,"idx",c.sdpMLineIndex,"sdp",c.sdp)); }
      public void onIceCandidatesRemoved(IceCandidate[] c){}
      public void onAddStream(MediaStream m){}
      public void onRemoveStream(MediaStream m){}
      public void onDataChannel(DataChannel d){}
      public void onRenegotiationNeeded(){}
      public void onTrack(RtpTransceiver t){ try{ MediaStreamTrack mt=t.getReceiver().track(); if(mt instanceof org.webrtc.AudioTrack) mt.setEnabled(true); else if(mt instanceof VideoTrack){ VideoTrack vt=(VideoTrack)mt; rvt=vt; runOnUiThread(() -> { try{ if(remoteV!=null) vt.addSink(remoteV); }catch(Exception e){} }); } }catch(Exception e){} }
    });
    h.removeCallbacks(statsTick); h.post(statsTick);   // call diagnostics from the first second
    MediaConstraints ac=new MediaConstraints();
    for(String k:new String[]{"googEchoCancellation","googEchoCancellation2","googAutoGainControl","googNoiseSuppression","googHighpassFilter","googTypingNoiseDetection"}) ac.optional.add(new MediaConstraints.KeyValuePair(k,"true"));
    AudioSource src=f.createAudioSource(ac);
    track=f.createAudioTrack("a0",src);
    pc.addTrack(track,java.util.Collections.singletonList("s0"));
    if(video) addCamera();
    if(speaker) route(true);
  }

  void addCamera(){
    try{ ContextCompat.startForegroundService(this,new Intent(this,CallService.class).putExtra("peer",peer).putExtra("video",true)); }catch(Exception e){}   // camera type for the foreground service (voice -> video upgrade)
    try{
      Camera2Enumerator en=new Camera2Enumerator(this); String front=null, back=null;
      for(String n:en.getDeviceNames()){ if(en.isFrontFacing(n)) front=n; else back=n; }
      String use=front!=null?front:back; if(use==null) return;
      capturer=en.createCapturer(use,null); if(capturer==null||egl==null) return;
      sth=SurfaceTextureHelper.create("cap",egl.getEglBaseContext());
      vsrc=f.createVideoSource(capturer.isScreencast());
      capturer.initialize(sth,this,vsrc.getCapturerObserver());
      capturer.startCapture(1280,720,30); capW=1280; vMax=V_MAX_720;
      vtrack=f.createVideoTrack("v0",vsrc); vtrack.setEnabled(camOn);
      pc.addTrack(vtrack,java.util.Collections.singletonList("s0"));
      if(localV!=null) vtrack.addSink(localV);
    }catch(Exception e){} }

  void startCall(){
    init(); startTone();
    pc.createOffer(new SdpA(){ @Override public void onCreateSuccess(SessionDescription d){
      d=tuned(d); pc.setLocalDescription(new SdpA(),d); Net.post(peer,J("t","c_offer","sdp",d.description,"vid",video?1:0)); } },new MediaConstraints()); }

  void answer(){
    if(offer==null||!secureSdp(offer)){ end(true); return; }
    init();
    pc.setRemoteDescription(new SdpA(){ @Override public void onSetSuccess(){
      remoteSet=true; runOnUiThread(() -> drain());
      pc.createAnswer(new SdpA(){ @Override public void onCreateSuccess(SessionDescription d){
        d=tuned(d); pc.setLocalDescription(new SdpA(),d); Net.post(peer,J("t","c_answer","sdp",d.description)); } },new MediaConstraints());
    } },new SessionDescription(SessionDescription.Type.OFFER,offer)); }

  /** Opus tuned for speech over bad links: in-band FEC (survives packet loss), 10 ms frames (low delay), wideband VBR up to 48 kbit/s. */
  static String tune(String sdp){
    try{
      String opus=null;
      for(String l:sdp.split("\r\n")) if(l.startsWith("a=rtpmap:")&&l.toLowerCase(Locale.ROOT).contains("opus/48000")){ opus=l.substring(9,l.indexOf(' ')); break; }
      if(opus==null) return sdp;
      final String fp="a=fmtp:"+opus+" ", par=fp+"minptime=10;useinbandfec=1;usedtx=0;stereo=0;sprop-stereo=0;maxaveragebitrate=48000;maxplaybackrate=48000;cbr=0";
      boolean has=sdp.contains(fp); StringBuilder o=new StringBuilder();
      for(String l:sdp.split("\r\n")){
        if(l.startsWith(fp)){ o.append(par).append("\r\n"); continue; }
        o.append(l).append("\r\n");
        if(!has&&l.startsWith("a=rtpmap:"+opus+" ")) o.append(par).append("\r\n"); }
      return o.toString();
    }catch(Exception e){ return sdp; } }
  /** Video codec order: hardware H.264 (High profile first) before VP8/VP9 when this phone can encode it in hardware. Same quality at lower bitrate, no overheating. */
  static String preferVideo(String sdp){
    if(!PREF_H264) return sdp;
    try{
      String[] ls=sdp.split("\r\n"); java.util.Map<String,String> nm=new java.util.HashMap<>(), fm=new java.util.HashMap<>(); boolean inV=false;
      for(String l:ls){ if(l.startsWith("m=")) inV=l.startsWith("m=video"); if(!inV) continue;
        if(l.startsWith("a=rtpmap:")){ int sp=l.indexOf(' '); if(sp>9) nm.put(l.substring(9,sp),l.substring(sp+1).split("/")[0].toUpperCase(Locale.ROOT)); }
        else if(l.startsWith("a=fmtp:")){ int sp=l.indexOf(' '); if(sp>7) fm.put(l.substring(7,sp),l.substring(sp+1).toLowerCase(Locale.ROOT)); } }
      StringBuilder o=new StringBuilder();
      for(String l:ls){
        if(l.startsWith("m=video ")){
          String[] t=l.split(" ");
          if(t.length>4){
            ArrayList<String> hi=new ArrayList<>(), mid=new ArrayList<>(), rest=new ArrayList<>();
            for(int i=3;i<t.length;i++){ String pt=t[i], fp=fm.get(pt)==null?"":fm.get(pt);
              if("H264".equals(nm.get(pt))&&fp.contains("packetization-mode=1")){ if(fp.contains("profile-level-id=64")) hi.add(pt); else mid.add(pt); } else rest.add(pt); }
            if(!hi.isEmpty()||!mid.isEmpty()){
              hi.addAll(mid); hi.addAll(rest);
              o.append(t[0]).append(' ').append(t[1]).append(' ').append(t[2]); for(String pt:hi) o.append(' ').append(pt); o.append("\r\n"); continue; } } }
        o.append(l).append("\r\n"); }
      return o.toString();
    }catch(Exception e){ return sdp; } }
  static SessionDescription tuned(SessionDescription d){ try{ return new SessionDescription(d.type,preferVideo(tune(d.description))); }catch(Exception e){ return d; } }
  /** Sender caps: voice 64 kbit/s; video 0.35 .. 2.5 Mbit/s (4.5 at 1080p), 30 fps, never downscaled unless the link really needs it. Balanced adaptation = sharp AND smooth. */
  void tuneSenders(){
    try{
      for(RtpSender sn:pc.getSenders()){
        RtpParameters rp=sn.getParameters(); if(rp.encodings==null||rp.encodings.isEmpty()) continue;
        boolean aud=sn.track()!=null&&"audio".equals(sn.track().kind());
        if(!aud&&(sn.track()==null||!"video".equals(sn.track().kind()))) continue;
        for(RtpParameters.Encoding en:rp.encodings){
          en.maxBitrateBps=aud?64000:vMax;
          if(!aud){ en.minBitrateBps=V_MIN; en.maxFramerate=30; en.scaleResolutionDownBy=1.0; } }
        if(!aud){ try{ Class<?> c=Class.forName("org.webrtc.RtpParameters$DegradationPreference"); Object v=Enum.valueOf((Class)c,"BALANCED"); rp.getClass().getField("degradationPreference").set(rp,v); }catch(Throwable t){} }
        sn.setParameters(rp); }
      if(video) pc.setBitrate(V_MIN,V_START,vMax);                        // starting estimate: begin sharp instead of at 300 kbit/s
    }catch(Exception e){} }

  /** Every 3 s: if the link is fat and clean -> 1080p; if it is thin or the phone is hot -> back to 720p. WebRTC itself still lowers resolution/fps below that. */
  final Runnable qosTick=new Runnable(){ public void run(){
    if(ended||pc==null) return;
    try{ if(video&&vtrack!=null&&capturer!=null&&camOn) pc.getStats(rep->{
      double avail=-1; String why="none"; boolean haveV=false;
      for(RTCStats x:rep.getStatsMap().values()){ java.util.Map<String,Object> m=x.getMembers(); String ty=x.getType();
        if(ty.equals("outbound-rtp")&&"video".equals(m.get("kind"))){ haveV=true; Object r=m.get("qualityLimitationReason"); if(r!=null) why=String.valueOf(r); }
        else if(ty.equals("candidate-pair")&&Boolean.TRUE.equals(m.get("nominated"))){ Object a=m.get("availableOutgoingBitrate"); if(a instanceof Number) avail=((Number)a).doubleValue(); } }
      if(!haveV||avail<0) return;
      boolean good=avail>3800000&&why.equals("none"), bad=avail<2300000||why.equals("bandwidth")||why.equals("cpu");
      qHi=good?qHi+1:0; qLo=bad?qLo+1:0;
      if(ALLOW_1080&&capW<1920&&qHi>=4) setCap(1920,1080,V_MAX_1080);
      else if(capW>1280&&qLo>=2) setCap(1280,720,V_MAX_720);
    }); }catch(Exception e){}
    h.postDelayed(this,3000); } };
  void setCap(int w,int hh,int bps){
    try{ if(capturer==null) return; capturer.changeCaptureFormat(w,hh,30); capW=w; vMax=bps; qHi=0; qLo=0; tuneSenders(); }catch(Exception e){} }

  void drain(){ if(pc==null) return; for(IceCandidate c:buf) pc.addIceCandidate(c); buf.clear(); }

  void onConnected(){
    if(connectedOnce||ended) return;
    connectedOnce=true; connT=SystemClock.elapsedRealtime(); tuneSenders(); h.postDelayed(qosTick,5000); stopTone(); h.removeCallbacks(timeout); h.post(timer); updProx(); buildControls(); updatePip(); }

  void updProx(){
    try{
      if(connectedOnce&&!speaker&&!ended&&!inPip){
        if(prox==null){ PowerManager pm=(PowerManager)getSystemService(POWER_SERVICE);
          if(pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) prox=pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,"lockq:call"); }
        if(prox!=null&&!prox.isHeld()) prox.acquire(4*60*60*1000L);
      } else if(prox!=null&&prox.isHeld()) prox.release();
    }catch(Exception e){} }

  void signal(JSONObject j){
    if(ended) return;
    String t=j.optString("t");
    if((t.equals("c_answer")||t.equals("c_re")||t.equals("c_reans"))&&!secureSdp(j.optString("sdp"))){ end(true); return; }
    if(t.equals("c_offer")&&incoming&&!accepted){
      if(!secureSdp(j.optString("sdp"))) return;
      offer=j.optString("sdp");
      if(j.optInt("vid")==1&&!video){ video=true; speaker=true; buildCallUi(); buildControls(); st.setText(R.string.incoming_video); }
      return; }
    if(t.equals("c_answer")&&!remoteSet&&pc!=null){
      stopTone(); st.setText("…");
      pc.setRemoteDescription(new SdpA(){ @Override public void onSetSuccess(){ remoteSet=true; runOnUiThread(() -> drain()); } },
        new SessionDescription(SessionDescription.Type.ANSWER,j.optString("sdp")));
    } else if(t.equals("c_ice")){
      if(!lanIce(j)) return; IceCandidate c=ice(j); if(remoteSet&&pc!=null) pc.addIceCandidate(c); else buf.add(c);
    } else if(t.equals("c_re")&&pc!=null){                              // ICE restart (network changed) OR the other side switched on his camera: answer it
      final String sdp=j.optString("sdp");
      if(j.optInt("vid")==1&&!video){                                  // voice call -> video call started by the other side (like Viber)
        video=true; speaker=true;
        needMedia(() -> { buildCallUi(); buildControls(); reAnswer(sdp,true); });
      } else reAnswer(sdp,false);
    } else if(t.equals("c_reans")&&pc!=null){
      pc.setRemoteDescription(new SdpA(){ @Override public void onSetSuccess(){ h.postDelayed(() -> tuneSenders(),800); } },new SessionDescription(SessionDescription.Type.ANSWER,j.optString("sdp")));
    } else if(t.equals("c_rq")&&pc!=null&&!incoming){ restartIce();       // callee asks the caller to restart ICE
    } else if(t.equals("c_bye")){ end(false); } }

  /** Applies the other side's re-offer and answers it. cam=true: first attach my camera to the new video line. */
  void reAnswer(final String sdp,final boolean cam){
    if(pc==null||ended) return;
    pc.setRemoteDescription(new SdpA(){ @Override public void onSetSuccess(){
      runOnUiThread(() -> {
        if(pc==null||ended) return;
        if(cam){ addCamera(); route(true); }
        pc.createAnswer(new SdpA(){ @Override public void onCreateSuccess(SessionDescription d){
          d=tuned(d); pc.setLocalDescription(new SdpA(),d); Net.post(peer,J("t","c_reans","sdp",d.description)); h.postDelayed(() -> tuneSenders(),800); } },new MediaConstraints()); }); } },
      new SessionDescription(SessionDescription.Type.OFFER,sdp)); }

  /** Both people pressed "call" at the same moment. The one with the lower ID stays the caller; this phone (higher ID) drops its own offer and answers his, no ringing. */
  void yieldTo(JSONObject j){
    if(ended||incoming||remoteSet||connectedOnce) return;
    String sdp=j.optString("sdp"); if(!secureSdp(sdp)) return;
    boolean vid=j.optInt("vid")==1, was=video;
    stopTone(); h.removeCallbacks(timeout);
    teardownPc();
    incoming=true; accepted=true; offer=sdp; remoteSet=false; video=vid; speaker=vid;
    if(was!=video||(video&&remoteV==null)) buildCallUi();
    buildControls(); st.setText("…");
    h.postDelayed(timeout,30000);
    needMedia(this::answer); }
  /** Closes the current PeerConnection + camera but keeps the screen (used when a glare is resolved). */
  void teardownPc(){
    h.removeCallbacks(statsTick); h.removeCallbacks(qosTick);
    try{ if(pc!=null){ pc.close(); pc.dispose(); pc=null; } }catch(Exception e){}
    try{ if(capturer!=null){ capturer.stopCapture(); capturer.dispose(); capturer=null; } }catch(Exception e){}
    try{ if(vtrack!=null){ if(localV!=null) vtrack.removeSink(localV); vtrack.dispose(); vtrack=null; } if(vsrc!=null){ vsrc.dispose(); vsrc=null; } if(sth!=null){ sth.dispose(); sth=null; } }catch(Exception e){}
    try{ if(f!=null){ f.dispose(); f=null; } if(adm!=null){ adm.release(); adm=null; } }catch(Exception e){}
    rvt=null; track=null; remoteSet=false; iceState=""; connState=""; }

  // ---- network changes (Wi-Fi <-> mobile data, mobile <-> mobile, Wi-Fi <-> Wi-Fi) ----
  /** Called by NetService when the default network changes. */
  void netChanged(){ runOnUiThread(() -> { if(connectedOnce&&!ended){ netJustChanged=true; scheduleRecover(1500); } }); }
  void scheduleRecover(long ms){ if(recovering||ended) return; recovering=true; h.postDelayed(recover,ms); }
  /** The caller owns the offer, so it restarts ICE; the callee asks it to. Candidates found on the new network are sent as usual (continual gathering). */
  void recoverNow(){
    if(ended||pc==null||!connectedOnce) return;
    PeerConnection.IceConnectionState s=pc.iceConnectionState();
    if(s==PeerConnection.IceConnectionState.CONNECTED||s==PeerConnection.IceConnectionState.COMPLETED){
      if(!netJustChanged) return; }
    netJustChanged=false;
    if(incoming) Net.post(peer,J("t","c_rq")); else restartIce(); }
  boolean netJustChanged;
  void restartIce(){
    if(ended||pc==null||incoming||!remoteSet||restarts>=6) return;
    restarts++;
    MediaConstraints mc=new MediaConstraints(); mc.mandatory.add(new MediaConstraints.KeyValuePair("IceRestart","true"));
    pc.createOffer(new SdpA(){ @Override public void onCreateSuccess(SessionDescription d){
      d=tuned(d); pc.setLocalDescription(new SdpA(),d); Net.post(peer,J("t","c_re","sdp",d.description)); } },mc); }

  /** Ends the call once: stops sound, tells the other side (if asked), writes the call log, closes the screen. */
  void end(boolean notify){
    if(ended) return; ended=true;
    stopRing(); stopTone(); h.removeCallbacksAndMessages(null); NetService.callCancel(this);
    if(notify) Net.post(peer,J("t","c_bye"));
    if(!(incoming&&!accepted&&declined)){
      String code=connectedOnce? ((video?"vcall:":"call:")+((SystemClock.elapsedRealtime()-connT)/1000)) : (incoming&&!accepted? "missed":"noans");
      Store.addSys(peer,code); Net.ping(peer); }
    finish(); }

  @Override public void onBackPressed(){
    if(connectedOnce&&!ended){ if(pipOk()) enterPip(); else moveTaskToBack(true); } else end(true); }

  @Override protected void onDestroy(){
    super.onDestroy();
    boolean mine=CallManager.cur==this;
    if(!ended) end(true);
    if(!mine) return;
    CallManager.cur=null;
    try{ if(prox!=null&&prox.isHeld()) prox.release(); }catch(Exception e){}
    try{ if(capturer!=null){ capturer.stopCapture(); capturer.dispose(); } }catch(Exception e){}
    try{ if(vtrack!=null) vtrack.dispose(); if(vsrc!=null) vsrc.dispose(); if(sth!=null) sth.dispose(); }catch(Exception e){}
    try{ if(remoteV!=null) remoteV.release(); if(localV!=null) localV.release(); }catch(Exception e){}
    try{ if(egl!=null) egl.release(); }catch(Exception e){}
    try{ if(pc!=null){ pc.close(); pc.dispose(); } if(f!=null) f.dispose(); if(adm!=null){ adm.release(); adm=null; } }catch(Exception e){}
    try{ stopService(new Intent(this,CallService.class)); }catch(Exception e){}
    if(am!=null) audioOff();
  }
}
