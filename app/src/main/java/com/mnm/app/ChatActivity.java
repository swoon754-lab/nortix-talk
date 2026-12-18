package com.mnm.app;
import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import org.json.*;
import java.io.*;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.*;

public class ChatActivity extends BaseAct {
  final ChatActivity me=this;
  static final int MAX=10*1024*1024;
  static final String[] QUICK={"❤️","👍","👎","😂","🔥","😢"};          // quick reactions in the long-press menu ("+" opens the full list)
  static final String[] EMO={"👍","❤️","😂","😮","😢","🙏","😀","😍","🔥","🎉","😎","😡","🤝","😉","🥳","😴","🤔","😱","👏","💪","🙈","🌍","✅","⭐"};
  String chat, replyTo, replyId, playing, saveId, editingId, flashId; boolean saved,isG,isCh,off, onceArmed, hasTimers; AlertDialog onceDlg;
  byte[] draftMedia; String draftMediaName;  // temporary media being composed for official channel posts
  ListView lv; EditText et; TextView bar, sub; LinearLayout titleBox; FrameLayout avHolder;
  MediaPlayer mp; MediaRecorder rec; File recFile; long recStart;
  final List<JSONObject> list=new ArrayList<>();
  final LruCache<String,Bitmap> cache=new LruCache<>(12);
  final Handler h=new Handler(Looper.getMainLooper());
  final Runnable tick=new Runnable(){ public void run(){ refreshSub(); if(++tk%14==0) pres(); h.postDelayed(this,3000); } };
  final Runnable exTick=new Runnable(){ public void run(){
    if(hasTimers){ if(Store.purgeChat(chat)) load(); else tickViews(lv); }
    h.postDelayed(this,1000); } };
  void tickViews(View v){
    if(v instanceof ViewGroup){ ViewGroup g=(ViewGroup)v; for(int i=0;i<g.getChildCount();i++) tickViews(g.getChildAt(i)); }
    else if(v instanceof TextView&&v.getTag() instanceof JSONObject){ String t=meta((JSONObject)v.getTag()); if(!t.contentEquals(((TextView)v).getText())) ((TextView)v).setText(t); } }
  final SimpleDateFormat tf=new SimpleDateFormat("HH:mm",Locale.getDefault());
  final DateFormat df=DateFormat.getDateInstance(DateFormat.MEDIUM);

  ActivityResultLauncher<String> pickPhotos=registerForActivityResult(new ActivityResultContracts.GetMultipleContents(),this::onPhotos);
  ActivityResultLauncher<String> pickVideo=registerForActivityResult(new ActivityResultContracts.GetContent(),this::onVideoPicked);
  ActivityResultLauncher<Intent> sentLauncher=registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),r->{ if(r.getResultCode()==RESULT_OK){ clearReply(); load(); } });
  ActivityResultLauncher<String> pickFile=registerForActivityResult(new ActivityResultContracts.GetContent(),u->sendUri(u,"file"));
  ActivityResultLauncher<String> saveDoc=registerForActivityResult(new ActivityResultContracts.CreateDocument(),this::saveTo);
  ActivityResultLauncher<android.content.Intent> editLauncher=registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),r->{
    final String id=editingId; editingId=null;
    if(r.getResultCode()!=RESULT_OK||r.getData()==null) return;
    final String out=r.getData().getStringExtra("out"); if(out==null) return;
    new Thread(() -> { try{
      byte[] b=Net.readAll(new File(out));
      if(id==null) Net.sendMedia(chat,"img",b,"photo.jpg",0);
      else { Store.writeMedia(id,b); cache.remove(id); runOnUiThread(this::load); }
    }catch(Exception e){} }).start(); });
  ActivityResultLauncher<String> pickAv=registerForActivityResult(new ActivityResultContracts.GetContent(),this::saveAvatar);

  static boolean sameDay(long a,long b){ Calendar x=Calendar.getInstance(), y=Calendar.getInstance(); x.setTimeInMillis(a); y.setTimeInMillis(b);
    return x.get(Calendar.YEAR)==y.get(Calendar.YEAR)&&x.get(Calendar.DAY_OF_YEAR)==y.get(Calendar.DAY_OF_YEAR); }

  BaseAdapter ad=new BaseAdapter(){
    public int getCount(){ return list.size(); }
    public Object getItem(int i){ return list.get(i); }
    public long getItemId(int i){ return i; }
    public View getView(int i,View v,ViewGroup g){
      try{ return build(i); }catch(Exception e){ return new View(me); } }
  };

  View build(int i){
    JSONObject m=list.get(i);
    LinearLayout wrap=new LinearLayout(me); wrap.setOrientation(LinearLayout.VERTICAL);
    long ts=m.optLong("ts");
    if(i==0||!sameDay(ts,list.get(i-1).optLong("ts"))){
      TextView d=UI.tv(me,df.format(new Date(ts)),Math.max(10,Math.min(13,Look.fs()-1)),UI.WHITE,false); d.setGravity(Gravity.CENTER); d.setBackground(UI.rr(me,0x66000000,12)); d.setPadding(UI.dp(me,12),UI.dp(me,3),UI.dp(me,12),UI.dp(me,3));
      LinearLayout.LayoutParams dl=new LinearLayout.LayoutParams(-2,-2); dl.gravity=Gravity.CENTER_HORIZONTAL; dl.topMargin=UI.dp(me,8); dl.bottomMargin=UI.dp(me,4); wrap.addView(d,dl); }
    if(m.optBoolean("sys")){
      TextView t=UI.tv(me,sysText(m.optString("text")),Math.max(9,Math.min(14,Look.fs())),Look.grayOn(UI.BG),false); t.setGravity(Gravity.CENTER); t.setPadding(0,UI.dp(me,4),0,UI.dp(me,4));
      wrap.addView(t,new LinearLayout.LayoutParams(-1,-2)); return wrap; }
    boolean out=m.optBoolean("out");
    final int fs=Look.fs(), sm=Math.max(8,Math.round(fs*0.8f)); int col=out?Look.tOut():Look.tIn();
    boolean grpStart=i>0&&(list.get(i-1).optBoolean("sys")||list.get(i-1).optBoolean("out")!=out);
    boolean tail=i==list.size()-1||list.get(i+1).optBoolean("sys")||list.get(i+1).optBoolean("out")!=out;
    LinearLayout row=new LinearLayout(me); row.setPadding(UI.dp(me,8),UI.dp(me,grpStart?6:1),UI.dp(me,8),UI.dp(me,1)); row.setGravity(out?Gravity.END:Gravity.START);
    LinearLayout b=new LinearLayout(me); b.setOrientation(LinearLayout.VERTICAL); b.setBackground(UI.bubble(me,out?Look.out():Look.in(),Look.radius(),out,tail)); b.setElevation(UI.dp(me,1));
    b.setPadding(Look.padH(me),Look.padV(me),Look.padH(me),Math.max(2,Look.padV(me)-UI.dp(me,1)));
    if(isG&&!isCh&&!out&&!m.optString("au").isEmpty()) b.addView(UI.tv(me,Store.display(me,m.optString("au")),sm,UI.ACC,true));
    if(!m.optString("reply").isEmpty()||!m.optString("rid").isEmpty()) b.addView(quote(m,sm,col,out));
    View bv=body(m,fs,col);
    if(bv instanceof TextView && m.optString("k","").isEmpty() && m.optInt("once")!=1){       // keep the bubble as wide as its text, so the reaction chip cannot squeeze it
      TextView tb=(TextView)bv;
      int avail=getResources().getDisplayMetrics().widthPixels-UI.dp(me,16)-2*Look.padH(me);
      int w=(int)Math.ceil(tb.getPaint().measureText(tb.getText().toString()));
      tb.setMinWidth(Math.min(w,avail)); }
    b.addView(bv);
    TextView reactChip=null; LinearLayout.LayoutParams reactLp=null;
    JSONObject rx=m.optJSONObject("rx");
    if(rx!=null&&rx.length()>0){
      Map<String,Integer> cnt=new LinkedHashMap<>(); Iterator<String> it=rx.keys();
      while(it.hasNext()){ String e=rx.optString(it.next()); Integer c=cnt.get(e); cnt.put(e,c==null?1:c+1); }
      StringBuilder sb=new StringBuilder(); for(Map.Entry<String,Integer> en:cnt.entrySet()){ if(sb.length()>0) sb.append("  "); sb.append(en.getKey()); if(en.getValue()>1) sb.append(" ").append(en.getValue()); }
      TextView rt=UI.tv(me,sb.toString(),Math.max(11,fs),UI.WHITE,false); rt.setBackground(UI.rr(me,0xFF2E2E2E,14)); rt.setPadding(UI.dp(me,10),UI.dp(me,3),UI.dp(me,10),UI.dp(me,3));
      LinearLayout.LayoutParams rl=new LinearLayout.LayoutParams(-2,-2); rl.topMargin=UI.dp(me,4); reactChip=rt; reactLp=rl; }
    TextView mt=UI.tv(me,meta(m),Math.max(8,sm-1),col,false); mt.setAlpha(0.7f); mt.setGravity(Gravity.END); mt.setTag(m); b.addView(mt);
    LinearLayout colm=new LinearLayout(me); colm.setOrientation(LinearLayout.VERTICAL); colm.setGravity(out?Gravity.END:Gravity.START);
    colm.addView(b,new LinearLayout.LayoutParams(-2,-2));
    if(reactChip!=null) colm.addView(reactChip,reactLp);
    row.addView(colm,new LinearLayout.LayoutParams(-2,-2)); wrap.addView(row);
    String mid=m.optString("id");
    if(mid.equals(flashId)){ row.setBackgroundColor(0x33FFFFFF); }
    if(i>=animFrom&&animated.add(mid)){ row.setAlpha(0f); row.setTranslationY(UI.dp(me,18)); row.setScaleX(0.96f); row.setScaleY(0.96f); row.setPivotX(out?UI.dp(me,300):0f);
      row.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(new android.view.animation.DecelerateInterpolator()).start(); }
    return wrap; }

  int animFrom=Integer.MAX_VALUE; boolean loadedOnce; final Set<String> animated=new HashSet<>();
  JSONObject findMsg(String id){ if(id==null||id.isEmpty()) return null; for(JSONObject o:list) if(id.equals(o.optString("id"))) return o; return null; }
  Bitmap thumb(JSONObject o){
    if(o==null||!"img".equals(o.optString("k"))||o.optInt("once")==1) return null; File f=Store.mediaFile(o.optString("id")); if(!f.exists()) return null;
    String key="t_"+o.optString("id"); Bitmap b=cache.get(key);
    if(b==null){ BitmapFactory.Options op=new BitmapFactory.Options(); op.inSampleSize=8; b=BitmapFactory.decodeFile(f.getPath(),op); if(b!=null) cache.put(key,b); }
    return b; }
  String authorOf(JSONObject o){
    if(o.optBoolean("out")) return getString(R.string.you);
    String au=o.optString("au",""); return Store.display(me,au.isEmpty()?chat:au); }
  /** Quote block inside a bubble: accent bar, small photo (if the original is a photo), author and text. Tap = jump to the original. */
  View quote(final JSONObject m,int sm,int col,boolean out){
    final String rid=m.optString("rid"); JSONObject o=findMsg(rid);
    LinearLayout q=new LinearLayout(me); q.setGravity(Gravity.CENTER_VERTICAL);
    q.setBackground(UI.rr(me,Look.light(out?Look.out():Look.in())?0x14000000:0x22FFFFFF,8)); q.setPadding(0,0,UI.dp(me,8),0);
    View bar=new View(me); bar.setBackgroundColor(out?col:UI.ACC);
    q.addView(bar,new LinearLayout.LayoutParams(UI.dp(me,3),UI.dp(me,34)));
    Bitmap tb=thumb(o);
    if(tb!=null){ ImageView iv=new ImageView(me); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); iv.setImageBitmap(tb);
      LinearLayout.LayoutParams il=new LinearLayout.LayoutParams(UI.dp(me,34),UI.dp(me,34)); il.leftMargin=UI.dp(me,6); q.addView(iv,il); }
    LinearLayout t=new LinearLayout(me); t.setOrientation(LinearLayout.VERTICAL); t.setPadding(UI.dp(me,8),UI.dp(me,3),0,UI.dp(me,3));
    if(o!=null){ TextView a=UI.tv(me,authorOf(o),sm,out?col:UI.ACC,true); a.setSingleLine(true); t.addView(a); }
    TextView x=UI.tv(me,o!=null?Store.label(o):m.optString("reply"),sm,col,false); x.setAlpha(0.85f); x.setMaxLines(2); x.setEllipsize(android.text.TextUtils.TruncateAt.END); t.addView(x);
    q.addView(t,new LinearLayout.LayoutParams(-2,-2));
    LinearLayout.LayoutParams ql=new LinearLayout.LayoutParams(-1,-2); ql.bottomMargin=UI.dp(me,4); q.setLayoutParams(ql);
    if(o!=null) q.setOnClickListener(v->jumpTo(rid));
    return q; }
  void jumpTo(String id){
    for(int i=0;i<list.size();i++) if(id.equals(list.get(i).optString("id"))){
      lv.smoothScrollToPosition(i); flashId=id; ad.notifyDataSetChanged();
      h.postDelayed(()->{ flashId=null; ad.notifyDataSetChanged(); },1100); return; } }

  String meta(JSONObject m){
    boolean out=m.optBoolean("out"); String meta=tf.format(new Date(m.optLong("ts")));
    if(m.optInt("ed")==1) meta=getString(R.string.edited)+"  "+meta;
    if(isG){ int vc=Store.viewCount(m); if(vc>0||isCh) meta="👁 "+vc+"  "+meta; }   // post views (groups and channels)
    long xa=m.optLong("xat",0);
    if(xa>0) meta="⏱ "+Store.remFmt(Math.max(0,xa-System.currentTimeMillis()))+"  "+meta;   // disappearing message: countdown
    else if(m.optInt("tl")>0) meta="⏱  "+meta;                                                // not read yet: the timer has not started
    if(out) meta+=(saved||isG||off)?"  ✓":(m.optInt("st")==1?"  ✓✓":"  ✓");
    return meta; }

  String sysText(String code){
    if(code.startsWith("ttl:")){ try{ return "⏱ "+getString(R.string.t_title)+": "+Store.ttlLabel(me,Integer.parseInt(code.substring(4))); }catch(Exception e){} }
    if(code.equals("missed")) return "📞 "+getString(R.string.missed);
    if(code.equals("noans")) return "📞 "+getString(R.string.no_answer);
    if(code.startsWith("call:")||code.startsWith("vcall:")){ try{ boolean vid=code.startsWith("vcall:"); return (vid?"📹 ":"📞 ")+getString(vid?R.string.video_call:R.string.call_log)+" · "+fmt((int)Long.parseLong(code.substring(vid?6:5))); }catch(Exception e){} }
    return "📞"; }

  // ---------- message body (text or media) ----------
  // ---- links in messages: tap opens the video/post in the app of that social network ----
  float tapX,tapY;
  static final java.util.regex.Pattern URL_RE=java.util.regex.Pattern.compile("(?i)(https?://[^\\s<>\"]+|www\\.[^\\s<>\"]+|\\b(?:[a-z0-9-]+\\.)*(?:facebook\\.com|fb\\.watch|fb\\.com|instagram\\.com|instagr\\.am|tiktok\\.com|youtu\\.be|youtube\\.com|x\\.com|twitter\\.com|t\\.me|vk\\.com|reddit\\.com|pinterest\\.com|snapchat\\.com)/[^\\s<>\"]*)");
  static class LinkSpan extends android.text.style.ClickableSpan{ final String url; LinkSpan(String u){ url=u; }
    public void onClick(View v){}                                    // taps are handled in tapLink() so that long press keeps working
    public void updateDrawState(android.text.TextPaint p){ p.setUnderlineText(true); } }
  void linkify(TextView t,String text){
    java.util.regex.Matcher mt=URL_RE.matcher(text); android.text.SpannableString ss=null;
    while(mt.find()){
      int st=mt.start(), en=mt.end();
      while(en>st&&".,;:!?)]}\u00bb\"'".indexOf(text.charAt(en-1))>=0) en--;
      if(en<=st) continue;
      if(ss==null) ss=new android.text.SpannableString(text);
      ss.setSpan(new LinkSpan(text.substring(st,en)),st,en,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); }
    if(ss!=null) t.setText(ss); }
  boolean tapLink(View v){
    if(v instanceof TextView){
      TextView t=(TextView)v; CharSequence cs=t.getText(); android.text.Layout lay=t.getLayout();
      if(!(cs instanceof android.text.Spanned)||lay==null) return false;
      int[] loc=new int[2]; t.getLocationOnScreen(loc);
      float x=tapX-loc[0]-t.getTotalPaddingLeft()+t.getScrollX(), y=tapY-loc[1]-t.getTotalPaddingTop()+t.getScrollY();
      if(x<0||y<0||y>lay.getHeight()) return false;
      int line=lay.getLineForVertical((int)y); if(x>lay.getLineRight(line)) return false;
      int off=lay.getOffsetForHorizontal(line,x);
      LinkSpan[] sp=((android.text.Spanned)cs).getSpans(off,off,LinkSpan.class);
      if(sp.length>0){ openLink(sp[0].url); return true; } return false; }
    if(v instanceof ViewGroup){ ViewGroup g=(ViewGroup)v; for(int c=0;c<g.getChildCount();c++) if(tapLink(g.getChildAt(c))) return true; }
    return false; }
  static String[] appsFor(String h){
    if(h.endsWith("facebook.com")||h.endsWith("fb.watch")||h.endsWith("fb.com")) return new String[]{"com.facebook.katana","com.facebook.lite"};
    if(h.endsWith("instagram.com")||h.endsWith("instagr.am")) return new String[]{"com.instagram.android"};
    if(h.endsWith("tiktok.com")) return new String[]{"com.zhiliaoapp.musically","com.ss.android.ugc.trill","com.zhiliaoapp.musically.go"};
    if(h.endsWith("youtube.com")||h.equals("youtu.be")) return new String[]{"com.google.android.youtube"};
    if(h.equals("x.com")||h.endsWith("twitter.com")) return new String[]{"com.twitter.android"};
    if(h.equals("t.me")) return new String[]{"org.telegram.messenger"};
    if(h.endsWith("vk.com")) return new String[]{"com.vkontakte.android"};
    if(h.endsWith("reddit.com")) return new String[]{"com.reddit.frontpage"};
    if(h.endsWith("pinterest.com")) return new String[]{"com.pinterest"};
    if(h.endsWith("snapchat.com")) return new String[]{"com.snapchat.android"};
    return new String[0]; }
  void openLink(String u){
    if(!u.matches("(?i)^[a-z][a-z0-9+.-]*://.*")) u="https://"+u;
    if(!u.toLowerCase().startsWith("http")) return;                  // only web links
    Uri uri=Uri.parse(u); String host=uri.getHost()==null?"":uri.getHost().toLowerCase();
    for(String p:appsFor(host)){                                     // the social network's own app first
      try{ startActivity(new Intent(Intent.ACTION_VIEW,uri).setPackage(p)); return; }catch(Exception e){} }
    try{ startActivity(new Intent(Intent.ACTION_VIEW,uri)); }catch(Exception e){ Toast.makeText(this,u,Toast.LENGTH_SHORT).show(); } }

  View body(final JSONObject m,int fs,int col){
    final String k=m.optString("k","");
    if(m.optInt("once")==1){
      boolean o=m.optBoolean("out"), burned=m.optInt("burned")==1, ready=!m.has("k")||Store.mediaFile(m.optString("id")).exists();
      String txt=burned?getString(R.string.once_opened):o?getString(R.string.once_sent):getString(R.string.once_tap);
      TextView t=UI.tv(me,(!burned&&!o&&!ready?"⬇ ":"")+"🔥 "+txt,Math.min(fs,22),col,false); t.setPadding(0,UI.dp(me,6),0,UI.dp(me,6));
      if(!o&&!burned&&ready) t.setOnClickListener(v->openOnce(m));
      return t; }
    if(k.isEmpty()){ TextView tt=UI.tv(me,m.optString("text"),fs,col,false); linkify(tt,m.optString("text")); return tt; }
    final String id=m.optString("id"); final File f=Store.mediaFile(id); final boolean ok=f.exists(); boolean out=m.optBoolean("out");
    String st="";
    if(out&&m.optInt("up")==1) st="⏳ "; else if(out&&m.optInt("up")==2) st="✗ "; else if(!ok) st=m.optInt("dl")==2?"✗ ":"⬇ ";
    if(k.equals("img")&&ok){
      ImageView iv=new ImageView(me); iv.setAdjustViewBounds(true); iv.setMaxWidth(UI.dp(me,240)); iv.setMaxHeight(UI.dp(me,320));
      Bitmap bm=cache.get(id);
      if(bm==null){ BitmapFactory.Options o=new BitmapFactory.Options(); o.inSampleSize=4; bm=BitmapFactory.decodeFile(f.getPath(),o); if(bm!=null) cache.put(id,bm); }
      iv.setImageBitmap(bm); iv.setOnClickListener(v->showImage(f,id,m.optString("fn","photo.jpg"))); return withCap(iv,m,fs,col); }
    String label;
    if(k.equals("aud")) label=(id.equals(playing)?"⏹":"▶")+"  🎤 "+fmt(m.optInt("d"));
    else if(k.equals("img")) label="🖼";
    else if(k.equals("vid")) label="🎬 "+m.optString("fn")+" · "+size(m.optLong("sz"));
    else label="📎 "+m.optString("fn")+" · "+size(m.optLong("sz"));
    TextView t=UI.tv(me,st+label,Math.min(fs,22),col,false); t.setPadding(0,UI.dp(me,6),0,UI.dp(me,6));
    if(ok) t.setOnClickListener(v->{
      if(k.equals("aud")) play(id); else if(k.equals("vid")) showVideo(f,id,m.optString("fn","video.mp4"));
      else if(k.equals("file")) saveMedia(m); });
    return withCap(t,m,fs,col); }
  /** Caption under a photo, video or file, like Telegram. */
  View withCap(View media,JSONObject m,int fs,int col){
    String cap=m.optString("text",""); if(cap.isEmpty()) return media;
    LinearLayout box=new LinearLayout(me); box.setOrientation(LinearLayout.VERTICAL); box.addView(media);
    TextView ct=UI.tv(me,cap,Math.max(13,fs-1),col,false); ct.setPadding(0,UI.dp(me,4),0,0); linkify(ct,cap); box.addView(ct); return box; }
  static String fmt(int s){ return (s/60)+":"+String.format("%02d",s%60); }
  static String size(long b){ return b<1024*1024? (b/1024+1)+" KB" : String.format(Locale.US,"%.1f MB",b/1048576.0); }

  void showImage(File f,final String id,final String name){
    ImageView iv=new ImageView(this); iv.setAdjustViewBounds(true); iv.setImageBitmap(BitmapFactory.decodeFile(f.getPath()));
    new AlertDialog.Builder(this).setView(iv).setPositiveButton(R.string.save_media,(d,w)->saveMediaId(id,name.endsWith(".jpg")||name.endsWith(".png")?name:"photo.jpg")).setNegativeButton(R.string.cancel,null).show(); }
  void showVideo(File f,final String id,final String name){
    final VideoView vv=new VideoView(this); vv.setVideoPath(f.getPath());
    MediaController mc=new MediaController(this); mc.setAnchorView(vv); vv.setMediaController(mc); vv.setOnPreparedListener(x->vv.start());
    FrameLayout box=new FrameLayout(this); box.addView(vv,new FrameLayout.LayoutParams(-1,UI.dp(this,320),Gravity.CENTER));
    new AlertDialog.Builder(this).setView(box).setPositiveButton(R.string.save_media,(d,w)->saveMediaId(id,name.contains(".")?name:"video.mp4")).setNegativeButton(R.string.cancel,null).setOnDismissListener(d->vv.stopPlayback()).show(); }
  void play(String id){
    try{
      if(mp!=null){ mp.release(); mp=null; boolean same=id.equals(playing); playing=null; ad.notifyDataSetChanged(); if(same) return; }
      mp=new MediaPlayer(); mp.setDataSource(Store.mediaFile(id).getPath()); mp.prepare();
      mp.setOnCompletionListener(x->{ x.release(); if(mp==x) mp=null; playing=null; ad.notifyDataSetChanged(); });
      mp.start(); playing=id; ad.notifyDataSetChanged();
    }catch(Exception e){ mp=null; playing=null; } }
  void saveTo(Uri u){
    if(u==null||saveId==null) return;
    try{
      InputStream in=new FileInputStream(Store.mediaFile(saveId)); OutputStream o=getContentResolver().openOutputStream(u);
      byte[] b=new byte[8192]; int n; while((n=in.read(b))>0) o.write(b,0,n); in.close(); o.close();
      Toast.makeText(this,"✓",Toast.LENGTH_SHORT).show();
    }catch(Exception e){} }
  void saveMedia(JSONObject m){
    String fn=m.optString("fn","file"); String k=m.optString("k");
    if(k.equals("img")&&!fn.contains(".")) fn="photo.jpg";
    else if(k.equals("vid")&&!fn.contains(".")) fn="video.mp4";
    else if(k.equals("aud")&&!fn.contains(".")) fn="voice.m4a";
    saveMediaId(m.optString("id"),fn); }
  void saveMediaId(String id,String name){ saveId=id; saveDoc.launch(name==null||name.isEmpty()?"file":name); }

  // ---------- sending media ----------
  byte[] readLimited(Uri u) throws Exception {
    InputStream in=getContentResolver().openInputStream(u); ByteArrayOutputStream o=new ByteArrayOutputStream(); byte[] b=new byte[8192]; int n;
    while((n=in.read(b))>0){ o.write(b,0,n); if(o.size()>MAX){ in.close(); return null; } }
    in.close(); return o.toByteArray(); }
  String nameOf(Uri u){
    try(Cursor c=getContentResolver().query(u,null,null,null,null)){
      if(c!=null&&c.moveToFirst()){ int i=c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if(i>=0) return c.getString(i); }
    }catch(Exception e){}
    return "file"; }
  void sendUri(final Uri u,final String kind){
    if(u==null) return;
    final String rp=replyTo, rd=replyId; clearReply();
    new Thread(() -> { try{
      byte[] d=readLimited(u);
      if(d==null){ runOnUiThread(() -> Toast.makeText(me,R.string.too_big,Toast.LENGTH_LONG).show()); return; }
      Net.sendMedia(chat,kind,d,nameOf(u),0,"",-1,false,rp,rd);
    }catch(Exception e){} }).start(); }
  Bitmap square(Uri u,int size) throws Exception {
    BitmapFactory.Options o=new BitmapFactory.Options(); o.inSampleSize=2;
    Bitmap b=BitmapFactory.decodeStream(getContentResolver().openInputStream(u),null,o);
    int m=Math.min(b.getWidth(),b.getHeight());
    return Bitmap.createScaledBitmap(Bitmap.createBitmap(b,(b.getWidth()-m)/2,(b.getHeight()-m)/2,m,m),size,size,true); }
  void saveAvatar(Uri u){
    if(u==null) return;
    try{
      FileOutputStream f=new FileOutputStream(Store.avatarFile(chat)); square(u,256).compress(Bitmap.CompressFormat.PNG,100,f); f.close();
      setAvatar(); ad.notifyDataSetChanged();
    }catch(Exception e){} }
  void onPhotos(final java.util.List<Uri> uris){
    if(uris==null||uris.isEmpty()) return;
    final java.util.List<Uri> src=uris.size()>MediaSendActivity.MAX_PHOTOS?uris.subList(0,MediaSendActivity.MAX_PHOTOS):uris;
    if(uris.size()>MediaSendActivity.MAX_PHOTOS) Toast.makeText(this,R.string.photos_max,Toast.LENGTH_LONG).show();
    new Thread(() -> {
      ArrayList<String> paths=new ArrayList<>();
      for(Uri u:src){ String p=savePhoto(u); if(p!=null) paths.add(p); }
      runOnUiThread(() -> openComposer("img",paths));
    }).start(); }
  void onVideoPicked(final Uri u){
    if(u==null) return;
    new Thread(() -> {
      String p=saveVideo(u);
      runOnUiThread(() -> { if(p==null) Toast.makeText(me,R.string.too_big,Toast.LENGTH_LONG).show(); else openComposer("vid",new ArrayList<>(java.util.Collections.singletonList(p))); });
    }).start(); }
  void openComposer(String kind,ArrayList<String> paths){
    if(paths==null||paths.isEmpty()) return;
    sentLauncher.launch(new Intent(this,MediaSendActivity.class).putExtra("chat",chat).putExtra("kind",kind).putExtra("reply",replyTo).putExtra("rid",replyId).putStringArrayListExtra("paths",paths)); }
  String savePhoto(Uri u){
    try{
      BitmapFactory.Options o=new BitmapFactory.Options(); o.inJustDecodeBounds=true;
      BitmapFactory.decodeStream(getContentResolver().openInputStream(u),null,o);
      int ss=1; while(Math.max(o.outWidth,o.outHeight)/ss>1600) ss*=2;
      BitmapFactory.Options o2=new BitmapFactory.Options(); o2.inSampleSize=ss;
      Bitmap b=BitmapFactory.decodeStream(getContentResolver().openInputStream(u),null,o2); if(b==null) return null;
      int ori=ExifInterface.ORIENTATION_NORMAL;
      try{ ori=new ExifInterface(getContentResolver().openInputStream(u)).getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL); }catch(Exception e){}
      Matrix mx=new Matrix();
      if(ori==ExifInterface.ORIENTATION_ROTATE_90) mx.postRotate(90); else if(ori==ExifInterface.ORIENTATION_ROTATE_180) mx.postRotate(180); else if(ori==ExifInterface.ORIENTATION_ROTATE_270) mx.postRotate(270);
      if(!mx.isIdentity()) b=Bitmap.createBitmap(b,0,0,b.getWidth(),b.getHeight(),mx,true);
      File f=new File(getCacheDir(),"send_"+System.currentTimeMillis()+"_"+pathsSeq()+".jpg");
      FileOutputStream fo=new FileOutputStream(f); b.compress(Bitmap.CompressFormat.JPEG,85,fo); fo.close(); return f.getPath();
    }catch(Exception e){ return null; } }
  int seq; int pathsSeq(){ return seq++; }
  String saveVideo(Uri u){
    try{
      File f=new File(getCacheDir(),"send_"+System.currentTimeMillis()+".mp4");
      InputStream in=getContentResolver().openInputStream(u); FileOutputStream o=new FileOutputStream(f);
      byte[] b=new byte[65536]; int n; long tot=0; long cap=80L*1024*1024;
      while((n=in.read(b))>0){ tot+=n; if(tot>cap){ in.close(); o.close(); f.delete(); return null; } o.write(b,0,n); }
      in.close(); o.close(); return f.getPath();
    }catch(Exception e){ return null; } }
  void onPhoto(final Uri u){
    if(u==null) return;
    new Thread(() -> { try{
      BitmapFactory.Options o=new BitmapFactory.Options(); o.inJustDecodeBounds=true;
      BitmapFactory.decodeStream(getContentResolver().openInputStream(u),null,o);
      int ss=1; while(Math.max(o.outWidth,o.outHeight)/ss>1600) ss*=2;
      BitmapFactory.Options o2=new BitmapFactory.Options(); o2.inSampleSize=ss;
      Bitmap b=BitmapFactory.decodeStream(getContentResolver().openInputStream(u),null,o2);
      int ori=ExifInterface.ORIENTATION_NORMAL;
      try{ ori=new ExifInterface(getContentResolver().openInputStream(u)).getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL); }catch(Exception e){}
      Matrix mx=new Matrix();
      if(ori==ExifInterface.ORIENTATION_ROTATE_90) mx.postRotate(90); else if(ori==ExifInterface.ORIENTATION_ROTATE_180) mx.postRotate(180); else if(ori==ExifInterface.ORIENTATION_ROTATE_270) mx.postRotate(270);
      if(!mx.isIdentity()) b=Bitmap.createBitmap(b,0,0,b.getWidth(),b.getHeight(),mx,true);
      File in=new File(getCacheDir(),"edit_in.jpg"); FileOutputStream fo=new FileOutputStream(in); b.compress(Bitmap.CompressFormat.JPEG,88,fo); fo.close();
      final String path=in.getPath(); runOnUiThread(() -> launchEditor(path,null));
    }catch(Exception e){} }).start(); }
  /** Opens the photo editor (crop + text). editId != null = re-editing a photo that is already in this chat (Saved messages). */
  void launchEditor(String path,String editId){
    editingId=editId;
    editLauncher.launch(new Intent(this,PhotoEditActivity.class).putExtra("in",path).putExtra("out",new File(getCacheDir(),"edit_out.jpg").getPath())); }

  boolean recPaused; long recPauseAt, recPausedSum; AlertDialog recDlg;
  final Runnable recTick=new Runnable(){ public void run(){
    if(rec==null||recDlg==null) return;
    recDlg.setMessage(fmt((int)(recElapsed()/1000))); h.postDelayed(this,300); } };
  /** Recording time without the paused parts. */
  long recElapsed(){ long now=SystemClock.elapsedRealtime(); return now-recStart-recPausedSum-(recPaused?now-recPauseAt:0); }
  void recordDialog(){
    if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){ requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},3); return; }
    try{
      recFile=new File(getCacheDir(),"rec.m4a"); rec=new MediaRecorder();
      rec.setAudioSource(MediaRecorder.AudioSource.MIC); rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
      rec.setAudioEncodingBitRate(32000); rec.setAudioSamplingRate(16000); rec.setOutputFile(recFile.getPath()); rec.prepare(); rec.start(); recStart=SystemClock.elapsedRealtime();
      recPaused=false; recPausedSum=0;
    }catch(Exception e){ rec=null; return; }
    final AlertDialog dlg=new AlertDialog.Builder(this).setTitle("🎤 "+getString(R.string.recording)).setMessage("0:00").setCancelable(false)
      .setPositiveButton(R.string.send,(d,w)->stopRec(true)).setNegativeButton(R.string.cancel,(d,w)->stopRec(false))
      .setNeutralButton("⏸  "+getString(R.string.rec_pause),null).create();     // listener is set below, so the button does not close the dialog
    dlg.setOnDismissListener(d->{ h.removeCallbacks(recTick); recDlg=null; });
    dlg.show(); recDlg=dlg;
    final Button pb=dlg.getButton(AlertDialog.BUTTON_NEUTRAL);
    pb.setOnClickListener(v->{
      if(rec==null) return;
      try{
        if(!recPaused){ rec.pause(); recPaused=true; recPauseAt=SystemClock.elapsedRealtime();
          dlg.setTitle("⏸ "+getString(R.string.rec_pause)); pb.setText("▶  "+getString(R.string.rec_resume)); }
        else { rec.resume(); recPausedSum+=SystemClock.elapsedRealtime()-recPauseAt; recPaused=false;
          dlg.setTitle("🎤 "+getString(R.string.recording)); pb.setText("⏸  "+getString(R.string.rec_pause)); }
      }catch(Exception e){} });
    h.post(recTick); }
  void stopRec(boolean send){
    if(rec==null) return;
    int d=(int)(recElapsed()/1000);                         // paused parts are not counted
    try{ rec.stop(); }catch(Exception e){ send=false; }
    rec.release(); rec=null; recPaused=false;
    if(!send) return;
    try{
      FileInputStream in=new FileInputStream(recFile); ByteArrayOutputStream o=new ByteArrayOutputStream(); byte[] b=new byte[8192]; int n; while((n=in.read(b))>0) o.write(b,0,n); in.close();
      Net.sendMedia(chat,"aud",o.toByteArray(),"voice.m4a",d,"",-1,false,replyTo,replyId); clearReply();
    }catch(Exception e){} }
  @Override public void onRequestPermissionsResult(int rc,String[] p,int[] r){
    super.onRequestPermissionsResult(rc,p,r); if(rc==3&&r.length>0&&r[0]==PackageManager.PERMISSION_GRANTED) recordDialog(); }

  // ---------- UI ----------
  @Override protected void onCreate(Bundle bd){
    super.onCreate(bd); Store.init(this); chat=getIntent().getStringExtra("id");
    if(chat==null){ finish(); return; }
    saved=chat.equals(Store.SAVED); off=chat.equals(Official.ID); JSONObject g=Store.group(chat); isG=g!=null; isCh=isG&&g.optString("type").equals("c");
    FrameLayout root=new FrameLayout(this); rootV=root; root.setBackgroundColor(UI.BG);
    root.addView(Look.wall(this),new FrameLayout.LayoutParams(-1,-1));
    LinearLayout col=new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); root.addView(col,new FrameLayout.LayoutParams(-1,-1));

    LinearLayout head=new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL); head.setBackgroundColor(Look.bar()); final int hc=Look.barText();
    head.setPadding(UI.dp(this,4),UI.dp(this,6),UI.dp(this,4),UI.dp(this,6));
    View back=Icons.bare(this,Icons.BACK,40,hc,9); back.setOnClickListener(v->finish()); head.addView(back);
    avHolder=new FrameLayout(this); head.addView(avHolder,new LinearLayout.LayoutParams(UI.dp(this,38),UI.dp(this,38))); setAvatar();
    titleBox=new LinearLayout(this); titleBox.setOrientation(LinearLayout.VERTICAL);
    LinearLayout.LayoutParams tl=new LinearLayout.LayoutParams(0,-2,1); tl.leftMargin=UI.dp(this,10); head.addView(titleBox,tl);
    if(isG) titleBox.setOnClickListener(v->startActivity(new Intent(this,ManageActivity.class).putExtra("id",chat)));
    sub=UI.tv(this,getString(R.string.no_route),12,Look.grayOn(Look.bar()),false); setTitleRow();
    if(!saved&&!isG&&!off){
      View vcall=Icons.bare(this,Icons.VIDEO,40,hc,6);
      vcall.setOnClickListener(v->{
        if(!Net.callsOk()){ Toast.makeText(this,R.string.calls_lan_only,Toast.LENGTH_LONG).show(); return; }
        startActivity(new Intent(this,CallActivity.class).putExtra("peer",chat).putExtra("in",false).putExtra("video",true)); });
      LinearLayout.LayoutParams vp=new LinearLayout.LayoutParams(UI.dp(this,44),UI.dp(this,40)); vp.rightMargin=UI.dp(this,14); head.addView(vcall,vp);
      View call=Icons.bare(this,Icons.PHONE,40,hc,6);
      call.setOnClickListener(v->{
        if(!Net.callsOk()){ Toast.makeText(this,R.string.calls_lan_only,Toast.LENGTH_LONG).show(); return; }
        startActivity(new Intent(this,CallActivity.class).putExtra("peer",chat).putExtra("in",false)); });
      LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(UI.dp(this,44),UI.dp(this,40)); cp.rightMargin=UI.dp(this,8); head.addView(call,cp); }
    View mn=Icons.bare(this,Icons.MORE,40,hc,10); mn.setOnClickListener(v->menu()); head.addView(mn);
    col.addView(head);

    lv=new ListView(this); lv.setDivider(null); lv.setDividerHeight(0); lv.setAdapter(ad); lv.setTranscriptMode(ListView.TRANSCRIPT_MODE_ALWAYS_SCROLL);
    lv.setOnItemLongClickListener((a,v,i,l)->{ actions(list.get(i)); return true; });
    lv.setOnTouchListener((v,e)->swipeReply(e));
    lv.setOnItemClickListener((a,v,i,l)->tapLink(v));      // tap on a link inside a message (long press still opens the reactions menu)
    col.addView(lv,new LinearLayout.LayoutParams(-1,0,1));

    replyBox=new LinearLayout(this); replyBox.setGravity(Gravity.CENTER_VERTICAL); replyBox.setBackgroundColor(Look.bar()); replyBox.setPadding(UI.dp(this,12),UI.dp(this,6),UI.dp(this,4),UI.dp(this,6)); replyBox.setVisibility(View.GONE);
    View rst=new View(this); rst.setBackground(UI.rr(this,UI.ACC,2)); replyBox.addView(rst,new LinearLayout.LayoutParams(UI.dp(this,3),UI.dp(this,38)));
    replyThumb=new ImageView(this); replyThumb.setScaleType(ImageView.ScaleType.CENTER_CROP); replyThumb.setVisibility(View.GONE);
    LinearLayout.LayoutParams rtl=new LinearLayout.LayoutParams(UI.dp(this,38),UI.dp(this,38)); rtl.leftMargin=UI.dp(this,8); replyBox.addView(replyThumb,rtl);
    LinearLayout rcol=new LinearLayout(this); rcol.setOrientation(LinearLayout.VERTICAL); rcol.setPadding(UI.dp(this,8),0,UI.dp(this,8),0);
    replyTitle=UI.tv(this,"",13,UI.ACC,true); replyTitle.setSingleLine(true); rcol.addView(replyTitle);
    bar=UI.tv(this,"",13,Look.barText(),false); bar.setSingleLine(true); bar.setEllipsize(android.text.TextUtils.TruncateAt.END); rcol.addView(bar);
    replyBox.addView(rcol,new LinearLayout.LayoutParams(0,-2,1));
    View rx=Icons.bare(this,Icons.CLOSE,40,Look.barText(),11); rx.setOnClickListener(v->clearReply()); replyBox.addView(rx);
    col.addView(replyBox);

    if(Store.canPost(chat)){
      LinearLayout in=new LinearLayout(this); in.setGravity(Gravity.CENTER_VERTICAL); in.setBackgroundColor(Look.bar()); in.setPadding(UI.dp(this,6),UI.dp(this,5),UI.dp(this,6),UI.dp(this,6));
      View plus=Icons.button(this,Icons.PLUS,36,false,0,UI.ACC); in.addView(plus);
      et=new IncogEdit(this); et.setHint(R.string.message); et.setTextSize(Math.max(13,Look.fs())); et.setTextColor(Look.barText()); et.setHintTextColor(Look.grayOn(Look.bar())); et.setMaxLines(5);
      et.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
      et.setBackground(UI.rr(this,UI.mix(Look.bar()|0xFF000000,Look.light(Look.bar())?0xFF000000:0xFFFFFFFF,0.08f),18)); et.setPadding(UI.dp(this,14),UI.dp(this,7),UI.dp(this,14),UI.dp(this,7));
      LinearLayout.LayoutParams el=new LinearLayout.LayoutParams(0,-2,1); el.leftMargin=UI.dp(this,6); el.rightMargin=UI.dp(this,6); in.addView(et,el);
      View sd=Icons.button(this,off?Icons.SEND:Icons.MIC,38,true,UI.ACC,UI.DARKTXT); in.addView(sd); col.addView(in); inBar=in;
      sdIc=(Icons)((FrameLayout)sd).getChildAt(0); sdBtn=sd;
      if(!off) et.addTextChangedListener(new android.text.TextWatcher(){
        public void beforeTextChanged(CharSequence s,int a,int b,int c){}
        public void onTextChanged(CharSequence s,int a,int b,int c){ morphSend(s.length()>0||draftMedia!=null); }
        public void afterTextChanged(android.text.Editable s){} });
      plus.setOnClickListener(v->attach());
      sd.setOnClickListener(v->{ String t=et.getText().toString().trim(); if(t.isEmpty()&&draftMedia==null){ if(!off) recordDialog(); return; }
        if(onceArmed&&!off&&!isCh&&!saved){ askOnce(t); return; }
        doSend(t,-1,false); });
      sd.setOnLongClickListener(v->{                           // long press on ➤ = send as view-once
        String t=et.getText().toString().trim(); if(t.isEmpty()&&draftMedia==null) return true;
        if(off||isCh||saved) return true; askOnce(t); return true; });
    }
    setContentView(root);
  }

  /** ttl<0: use the chat's timer. */
  void doSend(String t,int ttl,boolean once){
    if(t.isEmpty()&&draftMedia==null) return;
    if(draftMedia!=null){                                  // media with caption
      Net.sendMedia(chat,"img",draftMedia,draftMediaName,0,t,ttl,once,replyTo,replyId); draftMedia=null; draftMediaName=null; }
    else if(!t.isEmpty()){                                 // text only
      if(off) Net.sendOfficialText(t); else Net.sendChat(chat,t,replyTo,replyId,ttl,once); }
    onceArmed=false; et.setHint(R.string.message);
    et.setText(""); clearReply(); load(); }
  Icons sdIc; View sdBtn; LinearLayout replyBox; ImageView replyThumb; TextView replyTitle;
  /** The round button is a microphone while the field is empty and an arrow when there is text (animated swap). */
  void morphSend(boolean hasText){
    if(sdIc==null||sdBtn==null) return; final int want=hasText?Icons.SEND:Icons.MIC; if(sdIc.kind==want) return;
    sdBtn.animate().cancel();
    sdBtn.animate().scaleX(0.55f).scaleY(0.55f).setDuration(80).withEndAction(() -> { sdIc.setKind(want);
      sdBtn.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(new android.view.animation.OvershootInterpolator(3f)).start(); }).start(); }

  // ---- swipe a message to the left = reply (like Telegram) ----
  float swX0,swY0; int swPos=-1; View swView; boolean swiping,swDone;
  View swipeTarget(View c,int pos){
    if(!(c instanceof ViewGroup)||pos<0||pos>=list.size()||et==null) return null; JSONObject m=list.get(pos);
    if(m.optBoolean("sys")||m.optInt("once")==1) return null; ViewGroup g=(ViewGroup)c; return g.getChildCount()==0?null:g.getChildAt(g.getChildCount()-1); }
  boolean swipeReply(android.view.MotionEvent e){
    switch(e.getActionMasked()){
      case android.view.MotionEvent.ACTION_DOWN:
        tapX=e.getRawX(); tapY=e.getRawY(); swX0=e.getX(); swY0=e.getY(); swiping=false; swDone=false; swView=null;
        swPos=lv.pointToPosition((int)e.getX(),(int)e.getY());
        if(swPos>=0) swView=swipeTarget(lv.getChildAt(swPos-lv.getFirstVisiblePosition()),swPos);
        return false;
      case android.view.MotionEvent.ACTION_MOVE: {
        if(swView==null) return false;
        float dx=e.getX()-swX0, dy=e.getY()-swY0;
        if(!swiping){
          if(dx<-UI.dp(me,14)&&Math.abs(dx)>Math.abs(dy)*1.8f){ swiping=true; lv.requestDisallowInterceptTouchEvent(true);
            android.view.MotionEvent cn=android.view.MotionEvent.obtain(e); cn.setAction(android.view.MotionEvent.ACTION_CANCEL); lv.onTouchEvent(cn); cn.recycle(); }
          else return false; }
        float max=UI.dp(me,90); float off2=Math.max(dx,-max); if(dx<-max) off2=-max-(float)Math.sqrt(-dx-max);
        swView.setTranslationX(off2);
        if(!swDone&&dx<-UI.dp(me,60)){ swDone=true; lv.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); }
        return true; }
      case android.view.MotionEvent.ACTION_UP: case android.view.MotionEvent.ACTION_CANCEL:
        if(swiping&&swView!=null){
          swView.animate().translationX(0f).setDuration(260).setInterpolator(new android.view.animation.OvershootInterpolator(2.2f)).start();
          boolean go=swDone&&e.getActionMasked()==android.view.MotionEvent.ACTION_UP; swiping=false; swDone=false;
          if(go&&swPos>=0&&swPos<list.size()) startReply(list.get(swPos));
          return true; }
        return false;
    }
    return false; }
  void startReply(JSONObject m){
    if(et==null||m.optBoolean("sys")||m.optInt("once")==1) return;
    replyTo=Store.label(m); replyId=m.optString("id");
    replyTitle.setText(authorOf(m)); bar.setText(replyTo);
    Bitmap tb=thumb(m); if(tb!=null){ replyThumb.setImageBitmap(tb); replyThumb.setVisibility(View.VISIBLE); } else replyThumb.setVisibility(View.GONE);
    replyBox.setVisibility(View.VISIBLE); replyBox.setAlpha(0f); replyBox.setTranslationY(UI.dp(me,16)); replyBox.animate().alpha(1f).translationY(0f).setDuration(180).start();
    et.requestFocus(); }
  void askOnce(final String t){
    pickTtl("🔥 "+getString(R.string.once_title),60,false,s->doSend(t,s,true)); }

  interface SecCb { void pick(int secs); }
  void pickTtl(String title,int cur,boolean withOff,final SecCb cb){
    final List<Integer> v=new ArrayList<>(); List<String> n=new ArrayList<>();
    if(withOff){ v.add(0); n.add(getString(R.string.t_off)); }
    for(int sc:Store.TTL){ v.add(sc); n.add(Store.ttlLabel(this,sc)); }
    new AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(n.toArray(new String[0]),v.indexOf(cur),(d,i)->{ d.dismiss(); cb.pick(v.get(i)); })
      .setNegativeButton(R.string.cancel,null).show(); }
  void chooseTtl(){
    pickTtl(getString(R.string.t_title),Store.ttl(chat),true,sc->{
      Store.setTtl(chat,sc); Store.addSys(chat,"ttl:"+sc);
      if(!saved&&!isG&&!off) try{ Net.post(chat,new JSONObject().put("t","tt").put("s",sc)); }catch(Exception e){}
      load(); }); }

  /** Opens a view-once message: shown in a window that blocks screenshots; when it is closed (or its timer runs out) the content is destroyed. */
  void openOnce(final JSONObject m){
    final String id=m.optString("id"); final boolean media=m.has("k"); final File f=Store.mediaFile(id);
    if(media&&!f.exists()) return;
    View content;
    if(media){ ImageView iv=new ImageView(this); iv.setAdjustViewBounds(true); iv.setImageBitmap(BitmapFactory.decodeFile(f.getPath())); content=iv; }
    else { TextView t=UI.tv(this,m.optString("text"),22,UI.WHITE,false); t.setPadding(UI.dp(this,20),UI.dp(this,16),UI.dp(this,20),UI.dp(this,16)); content=t; }
    ScrollView sv=new ScrollView(this); sv.addView(content);
    final int ttl=m.optInt("tl"); final long end=ttl>0?SystemClock.elapsedRealtime()+ttl*1000L:0;
    final AlertDialog dlg=new AlertDialog.Builder(this).setTitle("🔥").setView(sv).setPositiveButton("OK",null).create();
    dlg.getWindow().setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE,android.view.WindowManager.LayoutParams.FLAG_SECURE);
    final Runnable[] r=new Runnable[1];
    r[0]=()->{
      if(end>0){ long left=end-SystemClock.elapsedRealtime(); if(left<=0){ dlg.dismiss(); return; } dlg.setTitle("🔥 "+Store.remFmt(left)); }
      h.postDelayed(r[0],500); };
    dlg.setOnDismissListener(d->{
      h.removeCallbacks(r[0]); onceDlg=null;
      if(Store.burn(chat,id,false)) Net.sendOp(chat,"b",id,null,null);
      cache.remove(id); load(); });
    onceDlg=dlg; dlg.show(); h.post(r[0]); }

  void setAvatar(){ avHolder.removeAllViews(); avHolder.addView(UI.chatAvatar(this,chat,Store.display(this,chat),44),new FrameLayout.LayoutParams(-1,-1)); }
  void setTitleRow(){
    titleBox.removeAllViews(); titleBox.addView(UI.titleRow(this,Store.display(this,chat),16,saved||off||Store.isVerified(chat))); titleBox.addView(sub); refreshSub(); }
  void refreshSub(){
    boolean route=Net.connected||!Mesh.conns.isEmpty();
    JSONObject g=isG?Store.group(chat):null;
    if(isG&&g!=null&&route){ JSONArray ms=g.optJSONArray("members"); sub.setText((isCh?"📢 ":"👥 ")+(ms==null?0:ms.length())); sub.setVisibility(View.VISIBLE); }
    else if(off){ sub.setText("📢 "+getString(R.string.official_sub)); sub.setVisibility(View.VISIBLE); }
    else {
      String ls=(!saved&&!isG&&!off)?Store.lastSeenText(me,chat):"";
      if(!ls.isEmpty()){ sub.setText(ls); sub.setTextColor(ls.equals(getString(R.string.ls_online))?UI.ACC:Look.grayOn(Look.bar())); sub.setVisibility(View.VISIBLE); }
      else { sub.setTextColor(Look.grayOn(Look.bar())); sub.setText(getString(R.string.no_route)); sub.setVisibility(!saved&&!route?View.VISIBLE:View.GONE); } } }
  int tk; void pres(){ if(!saved&&!isG&&!off) Net.presence(chat,true); }

  FrameLayout rootV; View inBar, attachOv; boolean firstLoad=true;

  void closeAttach(){ if(attachOv!=null){ rootV.removeView(attachOv); attachOv=null; } }

  /** "+" opens a column of round buttons above the input bar (tap outside or "+" again to close). */
  void attach(){
    if(attachOv!=null){ closeAttach(); return; }
    final List<Integer> ic=new ArrayList<>(); final List<String> lb=new ArrayList<>(); final List<Integer> k=new ArrayList<>();
    if(!off&&!isCh&&!saved){ ic.add(Icons.FIRE); lb.add(getString(R.string.once_title)); k.add(5); }
    ic.add(Icons.IMAGE); lb.add(getString(R.string.photo)); k.add(0);
    if(!off){
      ic.add(Icons.VIDEO); lb.add(getString(R.string.video)); k.add(1);
      ic.add(Icons.CLIP); lb.add(getString(R.string.file)); k.add(2);
      ic.add(Icons.MIC); lb.add(getString(R.string.voice)); k.add(3); }
    ic.add(Icons.SMILE); lb.add(getString(R.string.emoji)); k.add(4);
    FrameLayout ov=new FrameLayout(this); ov.setOnClickListener(v->closeAttach());
    LinearLayout cm=new LinearLayout(this); cm.setOrientation(LinearLayout.VERTICAL);
    for(int i=0;i<ic.size();i++){
      final int kind=k.get(i);
      View b=Icons.button(this,ic.get(i),40,true,0xFF2B2B2B,kind==5?UI.ACC:UI.WHITE); b.setContentDescription(lb.get(i));
      if(kind==5&&onceArmed){ android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable(); g.setShape(android.graphics.drawable.GradientDrawable.OVAL); g.setColor(0xFF2B2B2B); g.setStroke(UI.dp(this,2),UI.ACC); b.setBackground(g); }
      LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(UI.dp(this,40),UI.dp(this,40)); lp.topMargin=UI.dp(this,8);
      b.setOnClickListener(v->{ closeAttach(); runAttach(kind); });
      cm.addView(b,lp); }
    FrameLayout.LayoutParams fp=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.START);
    fp.leftMargin=UI.dp(this,8); fp.bottomMargin=(inBar!=null?inBar.getHeight():UI.dp(this,48))+UI.dp(this,4);
    ov.addView(cm,fp); rootV.addView(ov,new FrameLayout.LayoutParams(-1,-1)); attachOv=ov; }

  void runAttach(int kind){
    switch(kind){
      case 0: pickPhotos.launch("image/*"); break;
      case 1: pickVideo.launch("video/*"); break;
      case 2: pickFile.launch("*/*"); break;
      case 3: recordDialog(); break;
      case 4: emojiPicker(new EmojiCb(){ public void pick(String e){ et.append(e); } }); break;
      case 5: onceArmed=true;                                  // stays on until the message is sent (doSend turns it off)
        et.setHint("🔥 "+getString(R.string.once_title)); Toast.makeText(this,R.string.once_hint,Toast.LENGTH_LONG).show();
        break;
    } }

  @Override public void onBackPressed(){ if(attachOv!=null){ closeAttach(); return; } super.onBackPressed(); }

  interface EmojiCb { void pick(String e); }
  void emojiPicker(final EmojiCb cb){
    GridView gv=new GridView(this); gv.setNumColumns(6); gv.setPadding(UI.dp(this,8),UI.dp(this,8),UI.dp(this,8),UI.dp(this,8));
    gv.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,EMO){
      @Override public View getView(int p,View v,ViewGroup g){ TextView t=(TextView)super.getView(p,v,g); t.setTextSize(26); t.setGravity(Gravity.CENTER); return t; } });
    final AlertDialog dlg=new AlertDialog.Builder(this).setView(gv).create();
    gv.setOnItemClickListener((a,v,i,l)->{ cb.pick(EMO[i]); dlg.dismiss(); });
    dlg.show(); }

  void clearReply(){ replyTo=null; replyId=null; if(replyBox!=null) replyBox.setVisibility(View.GONE); }

  void menu(){
    final List<String> o=new ArrayList<>(); final List<Integer> k=new ArrayList<>();
    if(isG){ o.add("⚙  "+getString(R.string.manage)); k.add(4); }
    if(!saved&&!off){ o.add(getString(R.string.rename)); k.add(0); o.add(getString(R.string.change_photo)); k.add(3); }
    if(!saved&&!isG&&!off){ o.add("👤  "+getString(R.string.about_user)); k.add(10); }
    if(!saved&&!isG&&!off){ o.add("🔑 ID"); k.add(2); }
    if(!off){ o.add("⏱  "+getString(R.string.t_title)+": "+Store.ttlLabel(this,Store.ttl(chat))); k.add(9); }
    o.add(Store.isPinned(chat)?"📌  "+getString(R.string.unpin):"📌  "+getString(R.string.pin)); k.add(7);
    if(!saved){ o.add(Store.isMuted(chat)?"🔔  "+getString(R.string.unmute):"🔕  "+getString(R.string.mute)); k.add(8); }
    o.add(Store.isArchived(chat)?"📤  "+getString(R.string.unarchive):"🗄  "+getString(R.string.archive)); k.add(6);
    new AlertDialog.Builder(this).setItems(o.toArray(new String[0]),(d,i)->{
      int a=k.get(i);
      if(a==10){
        String bi=Store.peerBio(chat);
        new AlertDialog.Builder(this).setTitle(Store.display(this,chat)).setMessage((bi.isEmpty()?getString(R.string.bio_none):bi)+"\n\nID: "+fmt4(chat)).setPositiveButton("OK",null).show();
      } else if(a==9){ chooseTtl();
      } else if(a==7){ Store.toggleSet("pin",chat);
      } else if(a==8){ Store.toggleSet("mute",chat);
      } else if(a==6){ boolean ar=Store.isArchived(chat); Store.setArchived(chat,!ar); Toast.makeText(this,ar?R.string.unarchived_toast:R.string.archived_toast,Toast.LENGTH_SHORT).show(); if(!ar) finish();
      } else if(a==4){ startActivity(new Intent(this,ManageActivity.class).putExtra("id",chat));
      } else if(a==0){
        final EditText e=new IncogEdit(this); e.setText(Store.display(this,chat));
        new AlertDialog.Builder(this).setTitle(R.string.rename).setView(e)
          .setPositiveButton("OK",(x,w)->{ String n=e.getText().toString().trim(); if(!n.isEmpty()){ Store.renameChat(chat,n); setTitleRow(); setAvatar(); } }).setNegativeButton(R.string.cancel,null).show();
      } else if(a==3){ pickAv.launch("image/*");
      } else if(a==2){
        String sn; try{ sn=Crypto.safety(Crypto.unb64(Store.sp()),Crypto.unb64(Store.contacts().getJSONObject(chat).getString("sp"))); }catch(Exception ex){ sn="?"; }
        new AlertDialog.Builder(this).setTitle("🔑 "+getString(R.string.safety_title)).setMessage(sn+"\n\n"+getString(R.string.safety_hint)+"\n\n"+Store.display(this,chat)+": "+fmt4(chat)+"\n"+Store.name()+": "+fmt4(Store.id())).show();
      } }).show(); }
  static String fmt4(String s){ StringBuilder b=new StringBuilder(); for(int i=0;i<s.length();i++){ if(i>0&&i%4==0) b.append(' '); b.append(s.charAt(i)); } return b.toString(); }

  // ---------- message actions ----------
  void actions(final JSONObject m){
    if(m.optBoolean("sys")) return;
    final boolean media=m.has("k"), mine=m.optBoolean("out"), once=m.optInt("once")==1;
    final JSONObject grp=Store.group(chat); final boolean chOwner=grp!=null&&isCh&&grp.optString("owner").equals(Store.id());
    final List<String> o=new ArrayList<>(); final List<Integer> k=new ArrayList<>();
    if(et!=null&&!once){ o.add("↩  "+getString(R.string.reply)); k.add(1); }
    if(!once){ o.add("↪  "+getString(R.string.forward)); k.add(2); }
    if(!media&&!once){ o.add("⧉  "+getString(R.string.copy)); k.add(3); }
    if(mine&&!media&&!once&&Store.canPost(chat)){ o.add("✏️  "+getString(R.string.edit)); k.add(4); }
    if(saved&&media&&!once&&m.optString("k").equals("img")&&Store.mediaFile(m.optString("id")).exists()){ o.add("🖼  "+getString(R.string.edit)+" / "+getString(R.string.add_text)); k.add(6); }
    if(media&&!once&&Store.mediaFile(m.optString("id")).exists()){ o.add("⬇  "+getString(R.string.save_media)); k.add(7); }
    if(!off||Official.isOwner()){ o.add("🗑  "+getString(R.string.delete)); k.add(5); }
    MsgMenu.show(this,mine,!off&&!once,QUICK,o,k,new MsgMenu.Cb(){
      public void react(String e){ doReact(m,e); }
      public void act(int key){
        switch(key){
          case 1: startReply(m); break;
          case 2: forward(m); break;
          case 3: ((ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Nortix Talk",m.optString("text"))); break;
          case 4: edit(m); break;
          case 5: delete(m,chOwner); break;
          case 6: launchEditor(Store.mediaFile(m.optString("id")).getPath(),m.optString("id")); break;
          case 7: saveMedia(m); break;
        } } }); }

  void react(final JSONObject m){ emojiPicker(new EmojiCb(){ public void pick(String e){ doReact(m,e); } }); }
  void doReact(final JSONObject m,String e){
    { JSONObject rx=m.optJSONObject("rx"); String cur=rx==null?"":rx.optString(Store.id(),"");
      String now=cur.equals(e)?"":e;                                   // same emoji again removes it
      Store.setReaction(chat,m.optString("id"),Store.id(),now);
      Net.sendOp(chat,"r",m.optString("id"),null,now); load(); } }

  void edit(final JSONObject m){
    final EditText e=new IncogEdit(this); e.setText(m.optString("text")); e.setSelection(e.getText().length());
    new AlertDialog.Builder(this).setTitle(R.string.edit).setView(e)
      .setPositiveButton("OK",(d,w)->{
        String t=e.getText().toString().trim(); if(t.isEmpty()||t.length()>Net.MAXTXT||t.equals(m.optString("text"))) return;
        if(Store.editMsg(chat,m.optString("id"),t,null)){ Net.sendOp(chat,"e",m.optString("id"),t,null); load(); } })
      .setNegativeButton(R.string.cancel,null).show(); }

  void delete(final JSONObject m,final boolean chOwner){
    final boolean everyone=m.optBoolean("out")||chOwner;          // only the author (or channel owner) can remove it for others
    final String id=m.optString("id");
    final List<String> o=new ArrayList<>(); o.add(getString(R.string.delete_me));
    if(everyone) o.add(getString(R.string.delete_all));
    new AlertDialog.Builder(this).setItems(o.toArray(new String[0]),(d,i)->{
      if(Store.deleteMsg(chat,id,null)){
        if(i==1) Net.sendOp(chat,"x",id,null,null);               // 0 = only on this phone, 1 = also for everyone
        load(); } })
      .setNegativeButton(R.string.cancel,null).show(); }

  void forward(final JSONObject m){
    final List<String> ids=new ArrayList<>(); List<String> names=new ArrayList<>();
    for(String id:Store.allChats()) if(Store.canPost(id)){ ids.add(id); names.add(Store.display(this,id)); }
    new AlertDialog.Builder(this).setItems(names.toArray(new String[0]),(d,i)->{
      final String to=ids.get(i);
      if(m.has("k")){
        final File f=Store.mediaFile(m.optString("id"));
        if(f.exists()) new Thread(() -> { try{
          FileInputStream in=new FileInputStream(f); ByteArrayOutputStream o=new ByteArrayOutputStream(); byte[] b=new byte[8192]; int n; while((n=in.read(b))>0) o.write(b,0,n); in.close();
          Net.sendMedia(to,m.optString("k"),o.toByteArray(),m.optString("fn"),m.optInt("d"),m.optString("text"));
        }catch(Exception e){} }).start();
      } else { Net.sendChat(to,"↪ "+m.optString("text"),null); if(to.equals(chat)) load(); }
    }).show(); }

  void load(){
    if(isG&&Store.group(chat)==null){ finish(); return; }
    List<String> ids=Store.markAllRd(chat);
    if(isG&&!ids.isEmpty()){                                   // I have just seen these posts: count my view, tell the others (unless read receipts are off)
      Store.addViews(chat,ids,Store.id());
      if(Store.b("rr",true)) Net.sendViews(chat,ids); }
    int oldN=list.size();
    list.clear(); JSONArray a=Store.msgs(chat);
    hasTimers=false;
    for(int i=0;i<a.length();i++){ JSONObject o=a.optJSONObject(i); if(o!=null){ list.add(o); if(o.optLong("xat",0)>0) hasTimers=true; } }
    if(loadedOnce&&list.size()>oldN) animFrom=Math.min(animFrom,oldN); else if(list.size()<oldN) animFrom=Integer.MAX_VALUE;
    loadedOnce=true;
    ad.notifyDataSetChanged();
    if(firstLoad&&lv!=null&&!list.isEmpty()){ firstLoad=false; lv.post(()->lv.setSelection(list.size()-1)); }   // the dialog opens at the newest message
    if(!saved&&!isG&&!off) for(String id:ids) Net.ackRead(chat,id); }

  @Override protected void onResume(){
    super.onResume(); Net.openChat=chat; Net.listener=c->{ if(c.equals(chat)) runOnUiThread(this::load); }; load(); pres(); h.post(tick); h.post(exTick); }
  @Override protected void onPause(){
    super.onPause(); closeAttach(); Net.openChat=null; Net.listener=null; h.removeCallbacks(tick); h.removeCallbacks(exTick);
    if(onceDlg!=null) onceDlg.dismiss();                       // leaving the chat burns an opened view-once message
    if(mp!=null){ mp.release(); mp=null; playing=null; } }
}
