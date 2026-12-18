package com.mnm.app;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;
import java.io.File;
import java.io.FileOutputStream;
import java.util.*;

@SuppressLint("MissingPermission")
public class PageActivity extends BaseAct {
  LinearLayout col; String page; TextView routeTv;
  final Handler h=new Handler(Looper.getMainLooper());
  final Runnable tick=new Runnable(){ public void run(){ updRoute(); h.postDelayed(this,2000); } };
  ActivityResultLauncher<String> pickWall=registerForActivityResult(new ActivityResultContracts.GetContent(),this::saveWall);
  ActivityResultLauncher<String> pickImp=registerForActivityResult(new ActivityResultContracts.GetContent(),this::impPicked);
  byte[] pendingExport; static final int REQ_EXPORT=41;

  @Override protected void onCreate(Bundle b){
    super.onCreate(b); Store.init(this); page=getIntent().getStringExtra("p");
    ScrollView sv=new ScrollView(this); sv.setBackgroundColor(UI.BG);
    col=new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); int p=UI.dp(this,16); col.setPadding(p,p,p,p);
    sv.addView(col); setContentView(sv);
  }
  @Override protected void onResume(){ super.onResume(); build(); }
  @Override protected void onPause(){ super.onPause(); h.removeCallbacks(tick); }

  TextView desc(String t){ TextView d=UI.tv(this,t,17,UI.GRAY,false); d.setPadding(UI.dp(this,4),UI.dp(this,8),UI.dp(this,4),UI.dp(this,4)); return d; }
  EditText field(String v){ EditText e=new IncogEdit(this); e.setText(v); e.setSingleLine(true); e.setTextColor(UI.WHITE); return e; }
  int titleRes(){
    switch(page){ case "connection": case "connection_adv": return R.string.connection; case "mesh": return R.string.mesh; case "route": return R.string.route;
      case "privacy": return R.string.privacy; case "sessions": return R.string.ds_sessions; case "devices": return R.string.devices; case "notifications": return R.string.notifications; case "appearance": return R.string.appearance; case "faq": return R.string.faq; default: return R.string.help; } }
  SwitchCompat sw(String t,boolean on){
    SwitchCompat s=new SwitchCompat(this); s.setText(t); s.setTextSize(18); s.setTextColor(UI.WHITE); s.setChecked(on); s.setPadding(0,UI.dp(this,14),0,UI.dp(this,14)); return s; }

  void build(){
    col.removeAllViews(); h.removeCallbacks(tick); col.addView(UI.header(this,page.equals("dev")?"Developer":getString(titleRes())));
    LinearLayout c=UI.card(this);
    switch(page){
      case "connection": {              // simple page: nothing to type. Servers, Tor fallback and the call relay are automatic.
        final SwitchCompat tor=sw(getString(R.string.tor),Store.b("tor",false)); c.addView(tor);
        final SwitchCompat atr=sw(getString(R.string.auto_tor),Store.b("autotor",true)); c.addView(atr);
        final TextView ts=UI.tv(this,"",15,UI.GRAY,false); ts.setPadding(0,UI.dp(this,6),0,UI.dp(this,6)); c.addView(ts);
        final Runnable[] chk=new Runnable[1];
        chk[0]=()->{ if(!Store.b("tor",false)){ ts.setText("🧅 "+getString(R.string.tor_off)); return; }
          new Thread(() -> { final boolean ok=Tor.up(); runOnUiThread(() -> { ts.setText(ok?"🧅 ✓ "+getString(R.string.tor_ok):Tor.failed?"🧅 ✗ "+getString(R.string.tor_fail):"🧅 … "+getString(R.string.tor_wait));
            if(!ok&&!isFinishing()&&Store.b("tor",false)&&!Tor.failed) ts.postDelayed(chk[0],2000); }); }).start(); };
        chk[0].run();
        tor.setOnCheckedChangeListener((v,x)->{ Store.pb("tor",x); Tor.ensure(this); Net.kick(); chk[0].run(); });
        atr.setOnCheckedChangeListener((v,x)->{ Store.pb("autotor",x); Net.kick(); });
        Button bb=UI.btn(this,getString(R.string.battery),true); bb.setOnClickListener(v->startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
        Button adv=UI.btn(this,"⚙ "+getString(R.string.advanced),false); adv.setOnClickListener(v->startActivity(new Intent(this,PageActivity.class).putExtra("p","connection_adv")));
        c.addView(bb); c.addView(adv); col.addView(c); break; }
      case "connection_adv": {
        col.addView(desc(getString(R.string.conn_note)));
        c.addView(UI.tv(this,getString(R.string.server),16,UI.GRAY,false));
        final EditText e=field(Store.s("server",Net.DEF)); e.setHint(getString(R.string.server_hint)); c.addView(e);
        c.addView(desc(getString(R.string.server_multi)));
        final SwitchCompat tor=sw(getString(R.string.tor),Store.b("tor",false)); c.addView(tor);
        final EditText px=field(Store.s("proxy","")); px.setHint(getString(R.string.tor_ext_hint)); c.addView(px);
        final SwitchCompat atr=sw(getString(R.string.auto_tor),Store.b("autotor",true)); c.addView(atr);
        final SwitchCompat tfb=sw(getString(R.string.tor_fallback),Store.b("tor_fallback",false)); c.addView(tfb);
        final TextView ts=UI.tv(this,"",15,UI.GRAY,false); ts.setPadding(0,UI.dp(this,6),0,UI.dp(this,6)); c.addView(ts);
        final Runnable[] chk=new Runnable[1];
        chk[0]=()->{ if(!Store.b("tor",false)){ ts.setText("🧅 "+getString(R.string.tor_off)); return; }
          new Thread(() -> { final boolean ok=Tor.up(); runOnUiThread(() -> { ts.setText(ok?"🧅 ✓ "+getString(R.string.tor_ok):Tor.failed?"🧅 ✗ "+getString(R.string.tor_fail):"🧅 … "+getString(R.string.tor_wait));
            if(!ok&&!isFinishing()&&Store.b("tor",false)&&!Tor.failed) ts.postDelayed(chk[0],2000); }); }).start(); };
        chk[0].run();
        Button s=UI.btn(this,"OK",true);
        s.setOnClickListener(v->{
          String x=e.getText().toString().trim(); if(!x.startsWith("http")) return;
          Store.ps("server",x); Store.pb("tor",tor.isChecked()); Store.pb("autotor",atr.isChecked()); Store.pb("tor_fallback",tfb.isChecked()); Store.ps("proxy",px.getText().toString().trim()); Tor.ensure(this);
         
          Net.kick(); Toast.makeText(this,"✓",Toast.LENGTH_SHORT).show(); });
        Button bb=UI.btn(this,getString(R.string.battery),false); bb.setOnClickListener(v->startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
        Button ss=UI.btn(this,"📤 "+getString(R.string.srv_share),false);
        ss.setOnClickListener(v->{ String on=null; for(String x:Net.servers()) if(Net.isOnion(x)) on=x; if(on==null){ Toast.makeText(this,"http://….onion",Toast.LENGTH_SHORT).show(); return; }
          Qr.show(this,getString(R.string.srv_share),"lockqsrv;"+on); });
        c.addView(s); c.addView(ss); c.addView(bb); col.addView(c); break; }
      case "mesh": {
        col.addView(desc(getString(R.string.mesh_desc)));
        final boolean on=Store.b("mesh",true);
        c.addView(UI.tv(this,getString(R.string.mesh)+": "+(on?"✓ ":"✗ ")+Mesh.conns.size(),22,UI.WHITE,true));
        Button t=UI.btn(this,getString(on?R.string.mesh_off:R.string.mesh_on),true);
        t.setOnClickListener(v->{ Store.pb("mesh",!on); Mesh.enabled=!on; if(!on){ LanMesh.start(getApplicationContext()); Mesh.start(getApplicationContext()); } build(); });
        Button pr=UI.btn(this,getString(R.string.mesh_partners),false); pr.setOnClickListener(v->partners());
        Button pa=UI.btn(this,getString(R.string.pair_bt),false); pa.setOnClickListener(v->startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
        c.addView(t); c.addView(pr); c.addView(pa); col.addView(c); break; }
      case "route": {
        routeTv=UI.tv(this,"",20,UI.WHITE,false); routeTv.setLineSpacing(0,1.3f); c.addView(routeTv); col.addView(c); updRoute(); h.postDelayed(tick,2000); break; }
      case "privacy": {
        modeRow(c,getString(R.string.find_title),Store.findMode(),getString(R.string.find_d_all),getString(R.string.find_d_contacts),getString(R.string.find_d_nobody),false,v->{
          String prev=Store.findMode(); if(prev.equals(v)) return; Store.ps("find",v);
          if(v.equals("all")) Net.publishMe(false); else if(prev.equals("all")){ Net.publishMe(true); Store.p.edit().putLong("pplast",0).apply(); }
          build(); });
        modeRow(c,getString(R.string.call_title),Store.callMode(),getString(R.string.call_d_all),getString(R.string.call_d_contacts),getString(R.string.call_d_nobody),true,v->{ Store.ps("callm",v); build(); });
        SwitchCompat wc=sw(getString(R.string.world_calls),Net.worldCalls()); wc.setOnCheckedChangeListener((v,x)->{ Store.pb("wcalls",x); build(); }); c.addView(wc);
        c.addView(desc(getString(R.string.world_calls_d)));
        if(Net.worldCalls()){
          SwitchCompat wr=sw(getString(R.string.world_relay),Net.relayOnly()); wr.setOnCheckedChangeListener((v,x)->Store.pb("wrelay",x)); c.addView(wr);
          Button we=UI.btn(this,getString(R.string.world_servers),false);
          we.setOnClickListener(v->{ final android.widget.EditText et=new android.widget.EditText(this); et.setText(Store.s("wice","")); et.setHint("stun:host:3478\nturn:host:3478 user pass"); et.setMinLines(4); et.setGravity(Gravity.TOP);
            new AlertDialog.Builder(this).setTitle(R.string.world_servers).setView(et)
              .setPositiveButton("OK",(d,i)->Store.ps("wice",et.getText().toString().trim())).setNegativeButton(R.string.cancel,null).show(); });
          c.addView(we); }
        View dv=new View(this); dv.setBackgroundColor(0xFF2C2C2C); c.addView(dv,new LinearLayout.LayoutParams(-1,UI.dp(this,1)));
        LinearLayout lr=new LinearLayout(this); lr.setOrientation(LinearLayout.VERTICAL); lr.setPadding(0,UI.dp(this,14),0,UI.dp(this,14));
        lr.addView(UI.tv(this,"🔒  "+getString(R.string.lock_title),18,UI.WHITE,false));
        lr.addView(UI.tv(this,Lock.enabled()?getString(R.string.lock_on)+" · "+autoLabel():getString(R.string.lock_off_state),15,UI.ACC,false));
        lr.setOnClickListener(v->pinMenu()); c.addView(lr);
        View dv2=new View(this); dv2.setBackgroundColor(0xFF2C2C2C); c.addView(dv2,new LinearLayout.LayoutParams(-1,UI.dp(this,1)));
        LinearLayout sr=new LinearLayout(this); sr.setOrientation(LinearLayout.VERTICAL); sr.setPadding(0,UI.dp(this,14),0,UI.dp(this,14));
        sr.addView(UI.tv(this,"🖥  "+getString(R.string.ds_sessions),18,UI.WHITE,false));
        int on=DevSec.others(); sr.addView(UI.tv(this,on==0?getString(R.string.ds_only_this):getString(R.string.ds_others,on),15,on==0?UI.ACC:0xFFFFB74D,false));
        sr.setOnClickListener(v->page("sessions")); c.addView(sr);
        SwitchCompat lsw=sw(getString(R.string.ls_title),Store.b("lsv",true)); lsw.setOnCheckedChangeListener((v,x)->Store.pb("lsv",x)); c.addView(lsw); c.addView(desc(getString(R.string.ls_desc)));
        SwitchCompat s=sw(getString(R.string.read_receipts),Store.b("rr",true)); s.setOnCheckedChangeListener((v,x)->Store.pb("rr",x)); c.addView(s);
        SwitchCompat ik=sw(getString(R.string.incognito),Store.b("incog",false)); ik.setOnCheckedChangeListener((v,x)->Store.pb("incog",x)); c.addView(ik);
        SwitchCompat wt=sw(getString(R.string.widget_text),Store.b("widget_text",false)); wt.setOnCheckedChangeListener((v,x)->{ Store.pb("widget_text",x); ChatsWidget.refresh(getApplicationContext()); }); c.addView(wt);
        Button w=UI.btn(this,getString(R.string.clear_data),false); w.setTextColor(0xFFFF6B6B); w.setBackground(UI.ring(this,0xFFFF6B6B,30,2));
        w.setOnClickListener(v->new AlertDialog.Builder(this).setMessage(R.string.clear_data).setPositiveButton("OK",(d,i)->{
          Store.reset(); Net.kick(); startActivity(new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK)); })
          .setNegativeButton(R.string.cancel,null).show());
        c.addView(w); col.addView(c); break; }
      case "devices": { devices(c); col.addView(c); break; }
      case "sessions": { sessions(); break; }
      case "notifications": {
        SwitchCompat s=sw(getString(R.string.notifications),Store.b("notif",true)); s.setOnCheckedChangeListener((v,x)->Store.pb("notif",x)); c.addView(s);
        SwitchCompat ka=sw(getString(R.string.keep_archived),Store.keepArchived()); ka.setOnCheckedChangeListener((v,x)->Store.pb("keep_arch",x)); c.addView(ka);
        c.addView(desc(getString(R.string.keep_archived_desc))); col.addView(c); break; }
      case "appearance": appearance(c); col.addView(c); break;
      case "faq": { faq(c); col.addView(c); break; }
      case "dev": { dev(c); col.addView(c); break; }
      default: {
        c.addView(UI.tv(this,getString(R.string.help_text),18,UI.WHITE,false));
        Button dv=UI.btn(this,"Developer / Official channel",false); dv.setOnClickListener(v->startActivity(new Intent(this,PageActivity.class).putExtra("p","dev"))); c.addView(dv);
        col.addView(c); }
    }
  }


  // ---------- privacy: three-way choice (Everybody / Paired contacts / Nobody) ----------
  interface Pick { void on(String v); }
  static final String[] MODES={"all","contacts","nobody"};
  String modeLabel(String m){ return getString(m.equals("all")?R.string.m_all:m.equals("nobody")?R.string.m_nobody:R.string.m_contacts); }
  void modeRow(LinearLayout c,final String title,String cur,String dAll,String dCon,String dNo,boolean div,final Pick pk){
    if(div){ View d=new View(this); d.setBackgroundColor(0xFF2C2C2C); c.addView(d,new LinearLayout.LayoutParams(-1,UI.dp(this,1))); }
    LinearLayout r=new LinearLayout(this); r.setOrientation(LinearLayout.VERTICAL); r.setPadding(0,UI.dp(this,14),0,UI.dp(this,14));
    r.addView(UI.tv(this,title,18,UI.WHITE,false));
    r.addView(UI.tv(this,modeLabel(cur),15,UI.ACC,false));
    TextView ds=UI.tv(this,cur.equals("all")?dAll:cur.equals("nobody")?dNo:dCon,13,UI.GRAY,false); ds.setPadding(0,UI.dp(this,4),0,0); r.addView(ds);
    r.setOnClickListener(v->{
      final String[] lab={modeLabel("all"),modeLabel("contacts"),modeLabel("nobody")}; int ci=1; for(int i=0;i<MODES.length;i++) if(MODES[i].equals(cur)) ci=i;
      new AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(lab,ci,(d,i)->{ d.dismiss(); pk.on(MODES[i]); }).setNegativeButton(R.string.cancel,null).show(); });
    c.addView(r); }

  // ---------- passcode ----------
  String autoLabel(){
    int[] a=Lock.AUTO; int[] res={R.string.lock_a0,R.string.lock_a1,R.string.lock_a2,R.string.lock_a3,R.string.lock_a4};
    for(int i=0;i<a.length;i++) if(a[i]==Lock.autoSec()) return getString(R.string.lock_auto)+": "+getString(res[i]);
    return getString(R.string.lock_auto)+": "+Lock.autoSec()+" s"; }
  EditText pinField(String hint){
    EditText e=new IncogEdit(this); e.setHint(hint); e.setSingleLine(true);
    e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
    e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(Lock.MAX)}); return e; }
  LinearLayout dlgBox(){ LinearLayout box=new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); int p=UI.dp(this,20); box.setPadding(p,p,p,p); return box; }
  void pinMenu(){
    if(!Lock.enabled()){ setPinDialog(false); return; }
    String[] o={getString(R.string.lock_change),autoLabel(),getString(R.string.lock_turn_off)};
    new AlertDialog.Builder(this).setTitle(R.string.lock_title).setItems(o,(d,i)->{
      if(i==0) askPin(()->setPinDialog(true));
      else if(i==1) autoDialog();
      else askPin(()->{ Lock.clear(); Toast.makeText(this,"✓",Toast.LENGTH_SHORT).show(); build(); });
    }).show(); }
  void askPin(final Runnable ok){
    final EditText e=pinField(getString(R.string.lock_current)); LinearLayout box=dlgBox(); box.addView(e);
    new AlertDialog.Builder(this).setTitle(R.string.lock_current).setView(box)
      .setPositiveButton("OK",(d,w)->{ if(Lock.check(e.getText().toString().trim())) ok.run(); else Toast.makeText(this,R.string.lock_wrong,Toast.LENGTH_SHORT).show(); })
      .setNegativeButton(R.string.cancel,null).show(); }
  void setPinDialog(final boolean change){
    LinearLayout box=dlgBox();
    final EditText n1=pinField(getString(R.string.lock_new)), n2=pinField(getString(R.string.lock_repeat)); box.addView(n1); box.addView(n2);
    TextView w=UI.tv(this,getString(R.string.lock_warn),14,UI.GRAY,false); w.setPadding(0,UI.dp(this,12),0,0); box.addView(w);
    final AlertDialog dlg=new AlertDialog.Builder(this).setTitle(change?R.string.lock_change:R.string.lock_title).setView(box)
      .setPositiveButton("OK",null).setNegativeButton(R.string.cancel,null).create();
    dlg.show();
    dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
      String a=n1.getText().toString().trim(), b=n2.getText().toString().trim();
      if(!Lock.validFormat(a)){ Toast.makeText(this,R.string.lock_short,Toast.LENGTH_SHORT).show(); return; }
      if(!a.equals(b)){ Toast.makeText(this,R.string.lock_mismatch,Toast.LENGTH_SHORT).show(); return; }
      try{ Lock.set(a); }catch(Exception ex){ Toast.makeText(this,"✗",Toast.LENGTH_SHORT).show(); return; }
      getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
      dlg.dismiss(); Toast.makeText(this,"✓",Toast.LENGTH_SHORT).show(); build(); }); }
  void autoDialog(){
    int[] res={R.string.lock_a0,R.string.lock_a1,R.string.lock_a2,R.string.lock_a3,R.string.lock_a4}; String[] lab=new String[res.length]; int cur=1;
    for(int i=0;i<res.length;i++){ lab[i]=getString(res[i]); if(Lock.AUTO[i]==Lock.autoSec()) cur=i; }
    new AlertDialog.Builder(this).setTitle(R.string.lock_auto).setSingleChoiceItems(lab,cur,(d,i)->{ Store.pi("pin_auto",Lock.AUTO[i]); d.dismiss(); build(); })
      .setNegativeButton(R.string.cancel,null).show(); }

  void page(String pg){ startActivity(new Intent(this,PageActivity.class).putExtra("p",pg)); }

  // ---------- devices: the account lives on ONE phone; moving it = encrypted file + erase the old phone ----------
  void devices(LinearLayout c){
    c.addView(UI.tv(this,"📱  "+android.os.Build.MANUFACTURER+" "+android.os.Build.MODEL,20,UI.WHITE,true));
    c.addView(UI.tv(this,"● "+getString(R.string.dev_this),15,UI.ACC,false));
    c.addView(desc(getString(R.string.dev_explain)));
    Button ex=UI.btn(this,"📤  "+getString(R.string.dev_move),true); ex.setOnClickListener(v->{ if(Lock.enabled()) askPin(this::exportDialog); else exportDialog(); });
    Button im=UI.btn(this,"📥  "+getString(R.string.dev_import),false); im.setOnClickListener(v->pickImp.launch("*/*"));
    Button er=UI.btn(this,getString(R.string.dev_signout),false); er.setTextColor(0xFFFF6B6B); er.setBackground(UI.ring(this,0xFFFF6B6B,30,2));
    er.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(R.string.dev_signout).setMessage(R.string.dev_signout_warn)
      .setPositiveButton(R.string.lock_erase,(d,i)->{ Store.reset(); Net.kick(); startActivity(new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK)); })
      .setNegativeButton(R.string.cancel,null).show());
    c.addView(ex); c.addView(im); c.addView(er); }
  /** Privacy -> Active sessions (Telegram style): this device, "end all other sessions", new logins waiting for a decision, approved devices. */
  void sessions(){
    final java.text.DateFormat df=java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,java.text.DateFormat.SHORT);
    // --- this device ---
    col.addView(secTitle(getString(R.string.ds_this_dev)));
    LinearLayout me=UI.card(this); me.addView(sessionRow("📱",android.os.Build.MANUFACTURER+" "+android.os.Build.MODEL,"● "+getString(R.string.ds_online),UI.ACC)); col.addView(me);
    if("new".equals(Store.s("ds_me",""))){ LinearLayout w=UI.card(this); w.addView(desc("⏳  "+getString(R.string.ds_wait))); col.addView(w); }
    // --- collect others ---
    org.json.JSONObject l=DevSec.list(); java.util.Iterator<String> it=l.keys();
    final java.util.List<String> pend=new java.util.ArrayList<>(), act=new java.util.ArrayList<>();
    while(it.hasNext()){ String d=it.next(); org.json.JSONObject o=l.optJSONObject(d); if(o==null) continue; String s=o.optString("s");
      if(s.equals("p")) pend.add(d); else if(s.equals("ok")) act.add(d); }
    java.util.Comparator<String> byTime=(x,y)->Long.compare(l.optJSONObject(y).optLong("t"),l.optJSONObject(x).optLong("t"));
    java.util.Collections.sort(pend,byTime); java.util.Collections.sort(act,byTime);
    // --- end all other sessions ---
    if(!pend.isEmpty()||!act.isEmpty()){
      Button all=UI.btn(this,"⛔  "+getString(R.string.ds_end_all),false); all.setTextColor(0xFFFF6B6B); all.setBackground(UI.ring(this,0xFFFF6B6B,30,2));
      all.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(R.string.ds_end_all).setMessage(R.string.ds_end_all_q)
        .setPositiveButton(R.string.ds_end,(d,i)->{ DevSec.endAll(); build(); }).setNegativeButton(R.string.cancel,null).show());
      LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2); lp.topMargin=UI.dp(this,12); col.addView(all,lp);
      TextView ad=desc(getString(R.string.ds_end_all_d)); col.addView(ad); }
    // --- new logins waiting for a decision ---
    if(!pend.isEmpty()){
      col.addView(secTitle(getString(R.string.ds_new_logins)));
      LinearLayout pc=UI.card(this);
      for(int i=0;i<pend.size();i++){ final String d=pend.get(i); org.json.JSONObject o=l.optJSONObject(d);
        if(i>0){ View dv=new View(this); dv.setBackgroundColor(0xFF2C2C2C); pc.addView(dv,new LinearLayout.LayoutParams(-1,UI.dp(this,1))); }
        pc.addView(sessionRow("⚠️",o.optString("n"),"⏳ "+getString(R.string.ds_st_p)+" · "+df.format(new java.util.Date(o.optLong("t"))),0xFFFFB74D));
        Button ap=UI.btn(this,getString(R.string.ds_ok),true); ap.setOnClickListener(v->{ DevSec.decide(d,true); build(); }); pc.addView(ap);
        Button no=UI.btn(this,getString(R.string.ds_no),false); no.setTextColor(0xFFFF6B6B); no.setBackground(UI.ring(this,0xFFFF6B6B,30,2));
        no.setOnClickListener(v->{ DevSec.decide(d,false); build(); }); pc.addView(no); }
      col.addView(pc); }
    // --- approved (active) devices ---
    col.addView(secTitle(getString(R.string.ds_sessions)));
    LinearLayout ac=UI.card(this);
    if(act.isEmpty()) ac.addView(desc(getString(R.string.ds_none)));
    for(int i=0;i<act.size();i++){ final String d=act.get(i); final org.json.JSONObject o=l.optJSONObject(d);
      if(i>0){ View dv=new View(this); dv.setBackgroundColor(0xFF2C2C2C); ac.addView(dv,new LinearLayout.LayoutParams(-1,UI.dp(this,1))); }
      View r=sessionRow("📱",o.optString("n"),getString(R.string.ds_login)+" "+df.format(new java.util.Date(o.optLong("t"))),UI.GRAY);
      r.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(o.optString("n"))
        .setMessage(getString(R.string.ds_login)+" "+df.format(new java.util.Date(o.optLong("t")))+"\n\n"+getString(R.string.ds_end_one_q))
        .setPositiveButton(R.string.ds_end,(x,w)->{ DevSec.decide(d,false); build(); }).setNegativeButton(R.string.cancel,null).show());
      ac.addView(r); }
    col.addView(ac);
    if(!act.isEmpty()) col.addView(desc(getString(R.string.ds_tap_hint)));
    col.addView(desc(getString(R.string.ds_limit))); }
  TextView secTitle(String t){ TextView v=UI.tv(this,t,16,UI.ACC,true); v.setPadding(UI.dp(this,4),UI.dp(this,22),0,UI.dp(this,6)); return v; }
  /** One session line: round icon, device name, grey status line. */
  LinearLayout sessionRow(String icon,String name,String status,int statusColor){
    LinearLayout r=new LinearLayout(this); r.setOrientation(LinearLayout.HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(0,UI.dp(this,12),0,UI.dp(this,12));
    TextView ic=UI.tv(this,icon,22,UI.WHITE,false); ic.setGravity(Gravity.CENTER);
    GradientDrawable g=new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(0xFF2A2A2A); ic.setBackground(g);
    LinearLayout.LayoutParams il=new LinearLayout.LayoutParams(UI.dp(this,46),UI.dp(this,46)); il.rightMargin=UI.dp(this,14); r.addView(ic,il);
    LinearLayout t=new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL);
    t.addView(UI.tv(this,name,18,UI.WHITE,true)); t.addView(UI.tv(this,status,14,statusColor,false));
    r.addView(t,new LinearLayout.LayoutParams(0,-2,1f)); return r; }
  EditText pwField(String hint){
    EditText e=new IncogEdit(this); e.setHint(hint); e.setSingleLine(true);
    e.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD); return e; }
  void exportDialog(){
    LinearLayout box=dlgBox(); box.addView(UI.tv(this,getString(R.string.dev_pw_info),14,UI.GRAY,false));
    final EditText a=pwField(getString(R.string.dev_pw)), b=pwField(getString(R.string.dev_pw2)); box.addView(a); box.addView(b);
    final AlertDialog dlg=new AlertDialog.Builder(this).setTitle(R.string.dev_move).setView(box).setPositiveButton("OK",null).setNegativeButton(R.string.cancel,null).create();
    dlg.show();
    dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
      final String p1=a.getText().toString(), p2=b.getText().toString();
      if(p1.length()<Transfer.MIN_PW){ Toast.makeText(this,R.string.dev_pw_short,Toast.LENGTH_SHORT).show(); return; }
      if(!p1.equals(p2)){ Toast.makeText(this,R.string.lock_mismatch,Toast.LENGTH_SHORT).show(); return; }
      dlg.dismiss(); Toast.makeText(this,"…",Toast.LENGTH_SHORT).show();
      new Thread(() -> { try{ final byte[] f=Transfer.export(p1);
        runOnUiThread(() -> { pendingExport=f;
          Intent it=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,"lockq-account.lqx");
          startActivityForResult(it,REQ_EXPORT); });
      }catch(Exception ex){ runOnUiThread(() -> Toast.makeText(this,"✗",Toast.LENGTH_SHORT).show()); } }).start(); }); }
  @Override protected void onActivityResult(int rq,int rs,Intent data){
    super.onActivityResult(rq,rs,data);
    if(rq!=REQ_EXPORT) return;
    byte[] f=pendingExport; pendingExport=null;
    if(rs!=RESULT_OK||data==null||data.getData()==null||f==null) return;
    try{ java.io.OutputStream o=getContentResolver().openOutputStream(data.getData()); o.write(f); o.close();
      new AlertDialog.Builder(this).setTitle("✓").setMessage(R.string.dev_saved).setPositiveButton("OK",null).show();
    }catch(Exception ex){ Toast.makeText(this,"✗",Toast.LENGTH_SHORT).show(); } }
  void impPicked(Uri u){
    if(u==null) return;
    final byte[] data;
    try{ java.io.InputStream in=getContentResolver().openInputStream(u); java.io.ByteArrayOutputStream o=new java.io.ByteArrayOutputStream(); byte[] bf=new byte[8192]; int n;
      while((n=in.read(bf))>0){ o.write(bf,0,n); if(o.size()>60000000) throw new Exception("big"); } in.close(); data=o.toByteArray();
    }catch(Exception ex){ Toast.makeText(this,"✗",Toast.LENGTH_SHORT).show(); return; }
    LinearLayout box=dlgBox(); box.addView(UI.tv(this,getString(R.string.dev_import_warn),14,UI.GRAY,false));
    final EditText e=pwField(getString(R.string.dev_pw)); box.addView(e);
    new AlertDialog.Builder(this).setTitle(R.string.dev_import).setView(box).setPositiveButton("OK",(d,w)->{
      final String pw=e.getText().toString(); Toast.makeText(this,"…",Toast.LENGTH_SHORT).show();
      new Thread(() -> { try{ Transfer.imp(data,pw);
        runOnUiThread(() -> { Net.kick(); DevSec.announceLogin(); Toast.makeText(this,"✓",Toast.LENGTH_SHORT).show();
          startActivity(new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK)); });
      }catch(SecurityException ex){ runOnUiThread(() -> Toast.makeText(this,R.string.dev_pw_wrong,Toast.LENGTH_LONG).show());
      }catch(Exception ex){ runOnUiThread(() -> Toast.makeText(this,R.string.dev_bad_file,Toast.LENGTH_LONG).show()); } }).start(); })
      .setNegativeButton(R.string.cancel,null).show(); }

  /** FAQ: tap a question to show / hide its answer. */
  void faq(LinearLayout c){
    final int[] q={R.string.faq_q1,R.string.faq_q2,R.string.faq_q3,R.string.faq_q4,R.string.faq_q5,R.string.faq_q6,R.string.faq_q7,R.string.faq_q8};
    final int[] a={R.string.faq_a1,R.string.faq_a2,R.string.faq_a3,R.string.faq_a4,R.string.faq_a5,R.string.faq_a6,R.string.faq_a7,R.string.faq_a8};
    for(int i=0;i<q.length;i++){
      if(i>0){ View d=new View(this); d.setBackgroundColor(0xFF2C2C2C); c.addView(d,new LinearLayout.LayoutParams(-1,UI.dp(this,1))); }
      final String qt=getString(q[i]);
      final TextView qv=UI.tv(this,"▸  "+qt,19,UI.WHITE,true); qv.setPadding(0,UI.dp(this,18),0,UI.dp(this,18));
      final TextView av=UI.tv(this,getString(a[i]),17,UI.GRAY,false); av.setPadding(UI.dp(this,4),0,0,UI.dp(this,18)); av.setVisibility(View.GONE);
      qv.setOnClickListener(v->{ boolean open=av.getVisibility()==View.GONE; av.setVisibility(open?View.VISIBLE:View.GONE); qv.setText((open?"▾  ":"▸  ")+qt); });
      c.addView(qv); c.addView(av); } }

  void copy(String t){ ((ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Nortix Talk",t)); Toast.makeText(this,"✓",Toast.LENGTH_SHORT).show(); }
  /** Official channel owner tools: create / back up / restore the key that signs posts in the verified "Lockq" channel. */
  void dev(LinearLayout c){
    String osp=Store.s("osp","");
    String st=(Official.enabled()?"Official channel: ON":"Official channel: OFF (no key yet)")+"\n"+(Official.isOwner()?"Owner mode: ON – open the Nortix Talk chat and post.":"Owner mode: OFF")
      +"\n"+(Official.SP.isEmpty()?"Official.SP in the code is EMPTY: only this phone sees the channel.":"Official.SP is set: every install shows the channel.");
    c.addView(UI.tv(this,st,16,UI.WHITE,false));
    if(osp.isEmpty()){
      Button g=UI.btn(this,"Generate official key",true);
      g.setOnClickListener(v->{ try{ KeyPair k=Crypto.genEc(); Store.ps("osk",Crypto.b64(Crypto.rawPriv(k.getPrivate()))); Store.ps("osp",Crypto.b64(Crypto.rawPub(k.getPublic()))); build(); }catch(Exception e){} });
      c.addView(g);
    } else {
      TextView key=UI.tv(this,"Public key:\n"+osp,13,UI.GRAY,false); key.setTextIsSelectable(true); key.setPadding(0,UI.dp(this,12),0,0); c.addView(key);
      Button cp=UI.btn(this,"Copy public key (Official.SP)",true); cp.setOnClickListener(v->copy(osp)); c.addView(cp);
      Button bk=UI.btn(this,"Copy backup (SECRET!)",false); bk.setOnClickListener(v->copy(Store.s("osk","")+":"+osp)); c.addView(bk);
    }
    Button im=UI.btn(this,"Import backup",false); im.setOnClickListener(v->importKey()); c.addView(im);
    TextView how=UI.tv(this,"1. Generate the key.\n2. Copy the public key and paste it into Official.java (SP).\n3. Rebuild and update the app (same signature, data is kept).\n4. Keep the backup safe: it is the only way to post from another phone.",14,UI.GRAY,false);
    how.setPadding(0,UI.dp(this,14),0,0); c.addView(how); }
  void importKey(){
    final EditText e=new IncogEdit(this); e.setHint("private:public");
    new AlertDialog.Builder(this).setTitle("Import backup").setView(e).setPositiveButton("OK",(d,w)->{
      try{
        String[] p=e.getText().toString().trim().split(":"); if(p.length!=2) throw new Exception();
        PrivateKey pk=Crypto.privFrom(Crypto.unb64(p[0])); PublicKey pu=Crypto.pubFrom(Crypto.unb64(p[1]));
        byte[] t=Crypto.rnd(16); if(!Crypto.verify(pu,t,Crypto.sign(pk,t))) throw new Exception();
        Store.ps("osk",p[0]); Store.ps("osp",p[1]); build();
      }catch(Exception x){ Toast.makeText(this,"✗",Toast.LENGTH_SHORT).show(); } }).setNegativeButton(R.string.cancel,null).show(); }

  void updRoute(){
    if(routeTv==null) return;
    boolean net=Net.connected; int mp=Mesh.conns.size();
    String s=getString(R.string.internet)+": "+getString(net?R.string.connected:R.string.offline)+"\n"+getString(R.string.peers)+": "+mp+"\n"+getString(R.string.pending)+": "+Store.outbox().length();
    if(!net&&mp==0) s+="\n\n"+getString(R.string.no_route);
    routeTv.setText(s); }

  void partners(){
    BluetoothAdapter a=BluetoothAdapter.getDefaultAdapter(); final List<BluetoothDevice> ds=new ArrayList<>();
    try{ if(a!=null) ds.addAll(a.getBondedDevices()); }catch(Exception e){}
    if(ds.isEmpty()){ startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); return; }
    final Set<String> cur=new HashSet<>(Store.p.getStringSet("partners",new HashSet<String>()));
    String[] names=new String[ds.size()]; final boolean[] on=new boolean[ds.size()];
    for(int i=0;i<names.length;i++){ String n; try{ n=ds.get(i).getName(); }catch(Exception e){ n=null; } names[i]=(n==null?"?":n)+"  "+ds.get(i).getAddress(); on[i]=cur.contains(ds.get(i).getAddress()); }
    new AlertDialog.Builder(this).setTitle(R.string.mesh_partners).setMultiChoiceItems(names,on,(d,i,x)->{ on[i]=x; })
      .setPositiveButton("OK",(d,w)->{ Set<String> n=new HashSet<>(); for(int i=0;i<on.length;i++) if(on[i]) n.add(ds.get(i).getAddress()); Store.p.edit().putStringSet("partners",n).apply(); })
      .setNegativeButton(R.string.cancel,null).show(); }

  void titleStyleDialog(){
    final String[] nm={getString(R.string.ts_0),getString(R.string.ts_1),getString(R.string.ts_2),getString(R.string.ts_3),getString(R.string.ts_4),getString(R.string.ts_5),getString(R.string.ts_6),getString(R.string.ts_7)};
    final String app=getString(R.string.app_name); final int[] cur={Store.i("tstyle",0)};
    ArrayAdapter<String> ad=new ArrayAdapter<String>(this,android.R.layout.simple_list_item_single_choice,nm){
      @Override public View getView(int pos,View cv,android.view.ViewGroup par){
        TextView t=(TextView)super.getView(pos,cv,par); t.setText(app); UI.titleStyle(t,pos); t.setTextSize(22); return t; } };
    new AlertDialog.Builder(this).setTitle(R.string.title_style).setSingleChoiceItems(ad,cur[0],(d,i)->{
      Store.pi("tstyle",i); UI.rev++; d.dismiss(); recreate(); }).setNegativeButton(R.string.cancel,null).show(); }

  void setAccent(int col){
    Store.pi("acc",col|0xFF000000); UI.applyTheme(); ChatsWidget.updateAll(getApplicationContext()); recreate(); }
  void accentDialog(){
    final int[] v={Color.red(UI.ACC),Color.green(UI.ACC),Color.blue(UI.ACC)};
    LinearLayout box=new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); int p=UI.dp(this,20); box.setPadding(p,p,p,p);
    final TextView prev=UI.tv(this,"●  Nortix Talk",30,UI.ACC,true); prev.setGravity(Gravity.CENTER); box.addView(prev);
    for(int k=0;k<3;k++){
      final int kk=k; SeekBar s=new SeekBar(this); s.setMax(255); s.setProgress(v[k]);
      s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
        public void onProgressChanged(SeekBar x,int pr,boolean u){ v[kk]=pr; prev.setTextColor(Color.rgb(v[0],v[1],v[2])); }
        public void onStartTrackingTouch(SeekBar x){}
        public void onStopTrackingTouch(SeekBar x){} });
      box.addView(s); }
    new AlertDialog.Builder(this).setTitle(R.string.app_color).setView(box)
      .setPositiveButton("OK",(d,w)->setAccent(Color.rgb(v[0],v[1],v[2])))
      .setNegativeButton(R.string.cancel,null).show(); }

  Runnable pvRefresh;
  /** Settings → Appearance: live preview, text size 5–35, bubble size/shape, every colour, wallpaper. */
  void appearance(final LinearLayout c){
    final int dp8=UI.dp(this,8);
    // ----- live preview -----
    final FrameLayout pvw=new FrameLayout(this); pvw.setClipChildren(true);
    LinearLayout.LayoutParams pl=new LinearLayout.LayoutParams(-1,UI.dp(this,190)); pl.topMargin=dp8; pl.bottomMargin=dp8; c.addView(pvw,pl);
    pvRefresh=()->{
      pvw.removeAllViews(); pvw.addView(Look.wall(this),new FrameLayout.LayoutParams(-1,-1));
      LinearLayout col=new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setGravity(Gravity.BOTTOM); col.setPadding(dp8,dp8,dp8,dp8);
      final int fs=Look.fs(), sm=Math.max(8,Math.round(fs*0.8f));
      for(int k=0;k<2;k++){ boolean out=k==1;
        LinearLayout row=new LinearLayout(this); row.setGravity(out?Gravity.END:Gravity.START); row.setPadding(0,UI.dp(this,2),0,UI.dp(this,2));
        LinearLayout b=new LinearLayout(this); b.setOrientation(LinearLayout.VERTICAL); b.setBackground(UI.rr(this,out?Look.out():Look.in(),Look.radius())); b.setPadding(Look.padH(this),Look.padV(this),Look.padH(this),Look.padV(this));
        int tc=out?Look.tOut():Look.tIn(); b.addView(UI.tv(this,getString(out?R.string.look_preview_out:R.string.look_preview_in),fs,tc,false));
        TextView mt=UI.tv(this,"12:05"+(out?"  ✓✓":""),Math.max(8,sm-1),tc,false); mt.setAlpha(0.7f); mt.setGravity(Gravity.END); b.addView(mt);
        LinearLayout.LayoutParams bl=new LinearLayout.LayoutParams(-2,-2); bl.setMargins(0,0,0,0); row.addView(b,bl); col.addView(row); }
      pvw.addView(col,new FrameLayout.LayoutParams(-1,-1)); };
    pvRefresh.run();
    // ----- accent colour -----
    TextView al=UI.tv(this,getString(R.string.app_color),16,UI.WHITE,true); al.setPadding(0,UI.dp(this,10),0,UI.dp(this,6)); c.addView(al);
    HorizontalScrollView hs=new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); LinearLayout sw=new LinearLayout(this);
    for(final int col:UI.PRESETS){
      TextView d=new TextView(this); GradientDrawable g=new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(col);
      if(col==UI.ACC) g.setStroke(UI.dp(this,3),UI.WHITE);
      d.setBackground(g); d.setOnClickListener(v->setAccent(col));
      LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(UI.dp(this,38),UI.dp(this,38)); lp.rightMargin=UI.dp(this,10); sw.addView(d,lp); }
    hs.addView(sw); c.addView(hs);
    Button cu=UI.btn(this,getString(R.string.custom_color),false); cu.setOnClickListener(v->accentDialog()); c.addView(cu);
    Button ts=UI.btn(this,getString(R.string.title_style),false); ts.setOnClickListener(v->titleStyleDialog()); c.addView(ts);
    // ----- text and bubbles -----
    section(c,R.string.look_text_title);
    slider(c,getString(R.string.font_size),Look.FS_MIN,Look.FS_MAX,Look.fs(),"fs2");
    slider(c,getString(R.string.look_bubble_pad)+" %",Look.PAD_MIN,Look.PAD_MAX,Look.padPct(),"b_pad");
    slider(c,getString(R.string.look_radius)+" dp",Look.RAD_MIN,Look.RAD_MAX,Look.radius(),"b_rad");
    section(c,R.string.look_buttons);
    slider(c,getString(R.string.look_btn_size)+" %",Look.BTN_MIN,Look.BTN_MAX,Look.btnPct(),"btn_sz");
    LinearLayout br=new LinearLayout(this);
    Button minus=UI.btn(this,"−  "+getString(R.string.look_btn_smaller),false); minus.setLayoutParams(new LinearLayout.LayoutParams(0,UI.dp(this,52),1));
    Button plus=UI.btn(this,"+  "+getString(R.string.look_btn_bigger),true);
    LinearLayout.LayoutParams plp=new LinearLayout.LayoutParams(0,UI.dp(this,52),1); plp.leftMargin=UI.dp(this,10); plus.setLayoutParams(plp);
    minus.setOnClickListener(v->{ Store.pi("btn_sz",Look.clamp(Look.btnPct()-10,Look.BTN_MIN,Look.BTN_MAX)); recreate(); });
    plus.setOnClickListener(v->{ Store.pi("btn_sz",Look.clamp(Look.btnPct()+10,Look.BTN_MIN,Look.BTN_MAX)); recreate(); });
    br.addView(minus); br.addView(plus); c.addView(br);
    colorRow(c,getString(R.string.look_btn_color),"c_btn",0xFF333333);
    // ----- colours -----
    section(c,R.string.look_colors);
    colorRow(c,getString(R.string.look_c_out),"c_out",UI.ACC); colorRow(c,getString(R.string.look_c_in),"c_in",UI.DIN);
    colorRow(c,getString(R.string.look_t_out),"c_tout",Look.tOut()); colorRow(c,getString(R.string.look_t_in),"c_tin",Look.tIn());
    colorRow(c,getString(R.string.look_c_bg),"c_bg",UI.DBG); colorRow(c,getString(R.string.look_c_card),"c_card",UI.DCARD); colorRow(c,getString(R.string.look_c_bar),"c_bar",0xE6000000);
    // ----- wallpaper -----
    section(c,R.string.look_wall_title);
    HorizontalScrollView wh=new HorizontalScrollView(this); wh.setHorizontalScrollBarEnabled(false); LinearLayout wl=new LinearLayout(this);
    for(int i=0;i<Look.WALLS.length;i++){ final int ix=i; int[] w=Look.WALLS[i];
      View d=new View(this); GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{w[0],w[1]}); g.setShape(GradientDrawable.OVAL); g.setStroke(UI.dp(this,1),0xFF555555); d.setBackground(g);
      d.setOnClickListener(v->{ Look.setWallPreset(ix); pvRefresh.run(); });
      LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(UI.dp(this,44),UI.dp(this,44)); lp.rightMargin=UI.dp(this,10); wl.addView(d,lp); }
    wh.addView(wl); c.addView(wh);
    colorRow(c,getString(R.string.look_wall_c1),"wc1",Look.col("wc1",UI.BG),()->{ if(Store.i("wm",0)!=2){ Store.pi("wm",2); } if(Store.i("wc2",0)==0) Store.pi("wc2",Look.col("wc1",UI.BG)); });
    colorRow(c,getString(R.string.look_wall_c2),"wc2",Look.col("wc2",UI.BG),()->{ if(Store.i("wm",0)!=2){ Store.pi("wm",2); } if(Store.i("wc1",0)==0) Store.pi("wc1",Look.col("wc2",UI.BG)); });
    Button w=UI.btn(this,getString(R.string.wallpaper),true); w.setOnClickListener(v->pickWall.launch("image/*")); c.addView(w);
    slider(c,getString(R.string.look_wall_dim)+" %",0,85,Look.clamp(Store.i("wd",0),0,85),"wd");
    Button r=UI.btn(this,getString(R.string.reset)+" — "+getString(R.string.wallpaper),false);
    r.setOnClickListener(v->{ new File(getFilesDir(),"wall.jpg").delete(); Store.pi("wm",0); Store.pi("wd",0); pvRefresh.run(); Toast.makeText(this,"✓",Toast.LENGTH_SHORT).show(); }); c.addView(r);
    Button ra=UI.btn(this,getString(R.string.look_reset_all),false);
    ra.setOnClickListener(v->{ Look.resetAll(this); setAccent(UI.PRESETS[0]); }); c.addView(ra); }

  void section(LinearLayout c,int res){ TextView t=UI.tv(this,getString(res),16,UI.ACC,true); t.setPadding(0,UI.dp(this,22),0,UI.dp(this,4)); c.addView(t); }
  /** Seek bar with a "label: value" caption; saves into `key` at once. */
  void slider(LinearLayout c,String label,final int min,final int max,int cur,final String key){
    final TextView lab=UI.tv(this,label+": "+cur,15,UI.WHITE,false); lab.setPadding(0,UI.dp(this,10),0,0); c.addView(lab);
    SeekBar sb=new SeekBar(this); sb.setMax(max-min); sb.setProgress(cur-min); c.addView(sb);
    final String base=label;
    sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
      public void onProgressChanged(SeekBar s,int p,boolean u){ int v=p+min; lab.setText(base+": "+v); if(u){ Store.pi(key,v); if(pvRefresh!=null) pvRefresh.run(); } }
      public void onStartTrackingTouch(SeekBar s){}
      public void onStopTrackingTouch(SeekBar s){} }); }
  void colorRow(LinearLayout c,String label,String key,int def){ colorRow(c,label,key,def,null); }
  void colorRow(final LinearLayout c,final String label,final String key,final int def,final Runnable before){
    LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0,UI.dp(this,8),0,UI.dp(this,8));
    TextView t=UI.tv(this,label,16,UI.WHITE,false); row.addView(t,new LinearLayout.LayoutParams(0,-2,1));
    View d=new View(this); GradientDrawable g=new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(Look.col(key,def)|0xFF000000); g.setStroke(UI.dp(this,1.5f),0xFF777777); d.setBackground(g);
    row.addView(d,new LinearLayout.LayoutParams(UI.dp(this,30),UI.dp(this,30)));
    row.setOnClickListener(v->pickColor(label,key,Look.col(key,def),def,before)); c.addView(row); }
  void pickColor(String title,final String key,int cur,final int def,final Runnable before){
    final int[] v={Color.red(cur),Color.green(cur),Color.blue(cur)};
    LinearLayout box=new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); int p=UI.dp(this,20); box.setPadding(p,p,p,p);
    final TextView prev=UI.tv(this,"Aa  Nortix Talk",28,cur|0xFF000000,true); prev.setGravity(Gravity.CENTER); box.addView(prev);
    String[] names={"R","G","B"};
    for(int k=0;k<3;k++){ final int kk=k; TextView n=UI.tv(this,names[k],13,UI.GRAY,false); box.addView(n);
      SeekBar s=new SeekBar(this); s.setMax(255); s.setProgress(v[k]);
      s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
        public void onProgressChanged(SeekBar x,int pr,boolean u){ v[kk]=pr; prev.setTextColor(Color.rgb(v[0],v[1],v[2])); }
        public void onStartTrackingTouch(SeekBar x){}
        public void onStopTrackingTouch(SeekBar x){} });
      box.addView(s); }
    new AlertDialog.Builder(this).setTitle(title).setView(box)
      .setPositiveButton("OK",(d,w)->{ if(before!=null) before.run(); Store.pi(key,Color.rgb(v[0],v[1],v[2])); applied(key); })
      .setNeutralButton(R.string.reset,(d,w)->{ Store.pi(key,0); applied(key); })
      .setNegativeButton(R.string.cancel,null).show(); }
  /** After a colour changed: refresh the preview; colours used by every screen need the page rebuilt. */
  void applied(String key){ UI.applyTheme(); ChatsWidget.updateAll(getApplicationContext()); if(key.equals("c_bg")||key.equals("c_card")||key.equals("c_in")) recreate(); else if(pvRefresh!=null) { pvRefresh.run(); recreate(); } }

  void colorDialog(final TextView pv){
    int cur=Store.i("tc",0); if(cur==0) cur=UI.WHITE;
    final int[] v={Color.red(cur),Color.green(cur),Color.blue(cur)};
    LinearLayout box=new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); int p=UI.dp(this,20); box.setPadding(p,p,p,p);
    final TextView prev=UI.tv(this,"Aa 😊 mNm",30,cur,true); prev.setGravity(Gravity.CENTER); box.addView(prev);
    for(int k=0;k<3;k++){
      final int kk=k; SeekBar s=new SeekBar(this); s.setMax(255); s.setProgress(v[k]);
      s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
        public void onProgressChanged(SeekBar x,int pr,boolean u){ v[kk]=pr; prev.setTextColor(Color.rgb(v[0],v[1],v[2])); }
        public void onStartTrackingTouch(SeekBar x){}
        public void onStopTrackingTouch(SeekBar x){} });
      box.addView(s); }
    new AlertDialog.Builder(this).setTitle(R.string.text_color).setView(box)
      .setPositiveButton("OK",(d,w)->{ int col=Color.rgb(v[0],v[1],v[2]); Store.pi("tc",col); pv.setTextColor(col); })
      .setNeutralButton(R.string.reset,(d,w)->{ Store.pi("tc",0); pv.setTextColor(UI.WHITE); })
      .setNegativeButton(R.string.cancel,null).show(); }

  void saveWall(Uri u){
    if(u==null) return;
    try{
      BitmapFactory.Options o=new BitmapFactory.Options(); o.inJustDecodeBounds=true;
      BitmapFactory.decodeStream(getContentResolver().openInputStream(u),null,o);
      int ss=1; while(o.outWidth/ss>1400) ss*=2;
      BitmapFactory.Options o2=new BitmapFactory.Options(); o2.inSampleSize=ss;
      Bitmap b=BitmapFactory.decodeStream(getContentResolver().openInputStream(u),null,o2);
      FileOutputStream f=new FileOutputStream(new File(getFilesDir(),"wall.jpg")); b.compress(Bitmap.CompressFormat.JPEG,85,f); f.close(); Store.pi("wm",1);
      if(pvRefresh!=null) pvRefresh.run(); Toast.makeText(this,"✓",Toast.LENGTH_SHORT).show();
    }catch(Exception e){} }
}
