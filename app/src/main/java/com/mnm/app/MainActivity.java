package com.mnm.app;
import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;
import org.json.*;
import java.io.File;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends BaseAct {
  final MainActivity me=this;
  static final String ARCH="@archive";
  boolean showArch;
  ListView lv; EditText search; TextView nameTv; FrameLayout holder, stripHolder;
  final List<String> ids=new ArrayList<>(), titles=new ArrayList<>(), prevs=new ArrayList<>(), times=new ArrayList<>();
  final List<Integer> unreads=new ArrayList<>();
  ActivityResultLauncher<Intent> scan=registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),r->{ if(r.getResultCode()==RESULT_OK&&r.getData()!=null){ String q=r.getData().getStringExtra("qr"); if(q!=null) handleLink(q); } });
  ActivityResultLauncher<String> pick=registerForActivityResult(new ActivityResultContracts.GetContent(),this::decodeUri);

  // stories: pick a photo -> crop / add text in the photo editor -> post to all contacts
  ActivityResultLauncher<String> pickStory=registerForActivityResult(new ActivityResultContracts.GetContent(),this::onStoryPhoto);
  ActivityResultLauncher<Intent> storyEdit=registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),r->{
    if(r.getResultCode()!=RESULT_OK||r.getData()==null) return; final String out=r.getData().getStringExtra("out"); if(out==null) return;
    new Thread(() -> { try{ byte[] b=Net.readAll(new File(out)); new File(out).delete(); Net.postStory("",0,b); }catch(Exception e){} }).start(); });
  void onStoryPhoto(final Uri u){
    if(u==null) return;
    new Thread(() -> { final String in=UI.prepPhoto(this,u,"story_in.jpg",1600); if(in==null) return;
      runOnUiThread(() -> storyEdit.launch(new Intent(this,PhotoEditActivity.class).putExtra("in",in).putExtra("out",new File(getCacheDir(),"story_out.jpg").getPath()))); }).start(); }

  final Set<String> shown=new HashSet<>();
  BaseAdapter ad=new BaseAdapter(){
    public int getCount(){ return ids.size(); }
    public Object getItem(int i){ return null; }
    public long getItemId(int i){ return i; }
    public View getView(int i,View v,ViewGroup g){
      String id=ids.get(i); boolean sv=id.equals(Store.SAVED);
      if(id.equals(ARCH)) return archRow(i);
      LinearLayout r=new LinearLayout(me); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(UI.dp(me,6),UI.dp(me,8),UI.dp(me,6),UI.dp(me,8)); r.setBackground(UI.ripple(me,null,18));
      if(shown.add(id)) UI.enter(r,i);
      r.addView(UI.chatAvatar(me,id,titles.get(i),56),new LinearLayout.LayoutParams(UI.dp(me,56),UI.dp(me,56)));
      LinearLayout c=new LinearLayout(me); c.setOrientation(LinearLayout.VERTICAL);
      c.addView(UI.titleRow(me,titles.get(i),19,sv||id.equals(Official.ID)||Store.isVerified(id)));
      TextView pv=UI.tv(me,prevs.get(i),15,UI.GRAY,false); pv.setSingleLine(true); pv.setEllipsize(TextUtils.TruncateAt.END); c.addView(pv);
      LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1); lp.leftMargin=UI.dp(me,14); r.addView(c,lp);
      LinearLayout right=new LinearLayout(me); right.setOrientation(LinearLayout.VERTICAL); right.setGravity(Gravity.END);
      right.addView(UI.tv(me,times.get(i),13,UI.GRAY,false));
      int un=unreads.get(i);
      if(un>0){
        TextView bd=UI.tv(me,un>99?"99+":String.valueOf(un),13,UI.DARKTXT,true); bd.setGravity(Gravity.CENTER); bd.setMinWidth(UI.dp(me,22));
        bd.setBackground(UI.rr(me,UI.ACC,12)); bd.setPadding(UI.dp(me,7),UI.dp(me,1),UI.dp(me,7),UI.dp(me,1));
        LinearLayout.LayoutParams bl=new LinearLayout.LayoutParams(-2,-2); bl.topMargin=UI.dp(me,6); right.addView(bd,bl); }
      LinearLayout.LayoutParams rl=new LinearLayout.LayoutParams(-2,-2); rl.leftMargin=UI.dp(me,8); r.addView(right,rl);
      return r; }
  };

  /** "Archived chats (N)" row on top of the list; inside the archive it turns into a "back" row. */
  View archRow(int i){
    LinearLayout r=new LinearLayout(me); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(0,UI.dp(me,8),0,UI.dp(me,8));
    TextView ic=UI.tv(me,showArch?"←":"🗄",24,UI.ACC,false); ic.setGravity(Gravity.CENTER); ic.setBackground(UI.rr(me,UI.ACCD,28)); r.setBackground(UI.ripple(me,null,18));
    r.addView(ic,new LinearLayout.LayoutParams(UI.dp(me,56),UI.dp(me,56)));
    LinearLayout c=new LinearLayout(me); c.setOrientation(LinearLayout.VERTICAL);
    c.addView(UI.tv(me,getString(showArch?R.string.chats:R.string.archived_chats),19,UI.WHITE,true));
    if(!showArch) c.addView(UI.tv(me,prevs.get(i),15,UI.GRAY,false));
    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1); lp.leftMargin=UI.dp(me,14); r.addView(c,lp);
    int un=unreads.get(i);
    if(un>0&&!showArch){
      TextView bd=UI.tv(me,un>99?"99+":String.valueOf(un),13,UI.DARKTXT,true); bd.setGravity(Gravity.CENTER); bd.setMinWidth(UI.dp(me,22));
      bd.setBackground(UI.rr(me,UI.GRAY,12)); bd.setPadding(UI.dp(me,7),UI.dp(me,1),UI.dp(me,7),UI.dp(me,1)); r.addView(bd); }   // gray badge = archived (Telegram)
    return r; }

  float pullY; boolean pullArmed;
  /** Long press on the archive row: hide it from the list (open it later by pulling the list down) or show it again. */
  void archMenu(){
    final boolean hid=Store.archHidden();
    String[] o={hid?"🗄  "+getString(R.string.arch_show):"🙈  "+getString(R.string.arch_hide)};
    new AlertDialog.Builder(this).setTitle(R.string.archived_chats).setItems(o,(d,w)->{
      Store.pb("arch_hide",!hid);
      if(!hid){ showArch=false; Toast.makeText(this,R.string.arch_pull_hint,Toast.LENGTH_LONG).show(); }
      refresh(); }).show(); }

  @Override public void onBackPressed(){ if(showArch){ showArch=false; refresh(); } else super.onBackPressed(); }

  @Override protected void onCreate(Bundle b){
    super.onCreate(b); Store.init(this); Mesh.enabled=Store.b("mesh",true);
    ContextCompat.startForegroundService(this,new Intent(this,NetService.class));
    perms();
    FrameLayout root=new FrameLayout(this); root.setBackgroundColor(UI.BG);
    LinearLayout col=new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); int pd=UI.dp(this,16); col.setPadding(pd,pd,pd,0);

    FrameLayout head=new FrameLayout(this);
    holder=new FrameLayout(this);
    head.addView(holder,new FrameLayout.LayoutParams(UI.dp(this,56),UI.dp(this,56),Gravity.START|Gravity.CENTER_VERTICAL));
    LinearLayout tc=new LinearLayout(this); tc.setOrientation(LinearLayout.VERTICAL); tc.setGravity(Gravity.CENTER_HORIZONTAL);
    TextView ttl=UI.tv(this,getString(R.string.app_name),28,UI.ACC,true); UI.titleStyle(ttl); ttl.setSingleLine(true); ttl.setGravity(Gravity.CENTER); tc.addView(ttl);
    nameTv=UI.tv(this,"",15,UI.GRAY,false); nameTv.setGravity(Gravity.CENTER); nameTv.setSingleLine(true); tc.addView(nameTv);
    FrameLayout.LayoutParams tl=new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER); tl.leftMargin=UI.dp(this,72); tl.rightMargin=UI.dp(this,72); head.addView(tc,tl);   // equal margins = title exactly in the middle
    head.addView(Icons.bare(this,Icons.GEAR,44,UI.ACC,6),new FrameLayout.LayoutParams(UI.dp(this,44),UI.dp(this,44),Gravity.END|Gravity.CENTER_VERTICAL));
    head.setOnClickListener(v->startActivity(new Intent(this,SettingsActivity.class)));
    col.addView(head);
    stripHolder=new FrameLayout(this); col.addView(stripHolder,new LinearLayout.LayoutParams(-1,-2));   // stories row

    LinearLayout row=new LinearLayout(this); row.setPadding(0,UI.dp(this,12),0,0);
    Button bt=UI.btn(this,"Bluetooth",false), wf=UI.btn(this,"Wi-Fi",false);
    int bh=UI.dp(this,Math.round(56f*Look.btnPct()/100f)); int bc=Look.btnColor();
    for(Button x:new Button[]{bt,wf}){ x.setBackground(UI.rr(this,bc,30)); x.setTextColor(UI.lum(bc)>0.55?0xFF111111:UI.WHITE); x.setTextSize(15f*Look.btnPct()/100f);
      LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,bh,1); lp.leftMargin=UI.dp(this,4); lp.rightMargin=UI.dp(this,4); x.setLayoutParams(lp); row.addView(x); }
    bt.setOnClickListener(v->startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION,120)));
    wf.setOnClickListener(v->startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS)));
    col.addView(row);
    LinearLayout row2=new LinearLayout(this); row2.setPadding(0,UI.dp(this,8),0,0);
    Button ct=UI.btn(this,Tx.s(this,"Контакти","Contacts"),false);
    for(Button x:new Button[]{ct}){ x.setBackground(UI.rr(this,bc,30)); x.setTextColor(UI.lum(bc)>0.55?0xFF111111:UI.WHITE); x.setTextSize(15f*Look.btnPct()/100f);
      LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,bh,1); lp.leftMargin=UI.dp(this,4); lp.rightMargin=UI.dp(this,4); x.setLayoutParams(lp); row2.addView(x); }
    ct.setOnClickListener(v->startActivity(new Intent(this,ContactsActivity.class)));
    col.addView(row2);

    search=new IncogEdit(this); search.setHint(R.string.search); search.setSingleLine(true); search.setTextSize(18); search.setTextColor(UI.WHITE);
    search.setBackground(UI.rr(this,0xFF111111,28)); search.setPadding(UI.dp(this,20),UI.dp(this,14),UI.dp(this,20),UI.dp(this,14));
    LinearLayout.LayoutParams sl=new LinearLayout.LayoutParams(-1,-2); sl.topMargin=UI.dp(this,12); sl.bottomMargin=UI.dp(this,6); col.addView(search,sl);
    search.addTextChangedListener(new TextWatcher(){
      public void beforeTextChanged(CharSequence s,int a,int b,int c){}
      public void onTextChanged(CharSequence s,int a,int b,int c){ refresh(); }
      public void afterTextChanged(Editable s){} });

    lv=new ListView(this); lv.setDivider(null); lv.setDividerHeight(0); lv.setAdapter(ad);
    lv.setOnItemClickListener((a,v,i,l)->{ String id=ids.get(i); if(id.equals(ARCH)){ showArch=!showArch; refresh(); } else openChat(id); });
    lv.setOnItemLongClickListener((a,v,i,l)->{ if(ids.get(i).equals(ARCH)){ archMenu(); return true; } chatMenu(i); return true; });
    // hidden archive: drag the list down (while already at the top) to open it
    lv.setOnTouchListener((v,e)->{
      switch(e.getActionMasked()){
        case MotionEvent.ACTION_DOWN: pullY=e.getY(); pullArmed=!lv.canScrollVertically(-1); break;
        case MotionEvent.ACTION_MOVE:
          if(pullArmed&&!showArch&&Store.archHidden()&&Store.archivedCount()>0&&search.getText().length()==0&&e.getY()-pullY>UI.dp(me,90)){
            pullArmed=false; showArch=true; lv.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); refresh(); lv.setSelection(0); }
          break;
        case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: pullArmed=false; break;
      }
      return false; });
    col.addView(lv,new LinearLayout.LayoutParams(-1,0,1));
    root.addView(col,new FrameLayout.LayoutParams(-1,-1));

    int fs=Math.round(64f*Look.btnPct()/100f);
    View fab=Icons.button(this,Icons.PLUS,fs,true,Look.btnColor(),UI.lum(Look.btnColor())>0.55?0xFF111111:UI.WHITE); fab.setElevation(UI.dp(this,8));
    FrameLayout.LayoutParams fl=new FrameLayout.LayoutParams(UI.dp(this,fs),UI.dp(this,fs),Gravity.BOTTOM|Gravity.END); fl.rightMargin=UI.dp(this,24); fl.bottomMargin=UI.dp(this,28);
    fab.setOnClickListener(v->menu()); root.addView(fab,fl);
    setContentView(root);
  }

  boolean permWait;
  boolean has(String p){ return checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED; }
  void perms(){
    List<String> l=new ArrayList<>();
    if(!has(Manifest.permission.ACCESS_FINE_LOCATION)) l.add(Manifest.permission.ACCESS_FINE_LOCATION);
    if(Build.VERSION.SDK_INT>=31) for(String p:new String[]{"android.permission.BLUETOOTH_CONNECT","android.permission.BLUETOOTH_SCAN","android.permission.BLUETOOTH_ADVERTISE"}) if(!has(p)) l.add(p);
    if(Build.VERSION.SDK_INT>=33) for(String p:new String[]{"android.permission.NEARBY_WIFI_DEVICES","android.permission.POST_NOTIFICATIONS"}) if(!has(p)) l.add(p);
    if(l.isEmpty()||Store.b("asked",false)) return;          // ask once, never nag
    Store.pb("asked",true); permWait=true; requestPermissions(l.toArray(new String[0]),1); }
  void meshGo(){
    if(Mesh.enabled) LanMesh.start(getApplicationContext());                    // same-Wi-Fi link needs no permission
    if(!Mesh.enabled||!has(Manifest.permission.ACCESS_FINE_LOCATION)) return;
    if(Build.VERSION.SDK_INT>=31&&!has("android.permission.BLUETOOTH_CONNECT")) return;
    Mesh.start(getApplicationContext()); }
  @Override public void onRequestPermissionsResult(int rc,String[] p,int[] r){ super.onRequestPermissionsResult(rc,p,r); meshGo(); permWait=false; Reach.prompt(this); }

  @Override protected void onResume(){
    super.onResume(); new Thread(Net::checkRotation).start(); meshGo(); if(!permWait&&Store.b("asked",false)) Reach.prompt(this);
    Net.listener=c->runOnUiThread(this::refresh); refresh(); }
  @Override protected void onPause(){ super.onPause(); Net.listener=null; }

  void refresh(){
    Store.purgeAll();                                        // expired disappearing messages and stories
    if(showArch&&Store.archivedCount()==0) showArch=false;   // last chat left the archive
    nameTv.setText(Store.name()); holder.removeAllViews();
    holder.addView(UI.avatar(this,Store.name(),56,true,false),new FrameLayout.LayoutParams(-1,-1));
    String q=search.getText().toString().toLowerCase().trim();
    stripHolder.removeAllViews();
    if(q.isEmpty()&&!showArch){ stripHolder.setVisibility(View.VISIBLE); stripHolder.addView(Stories.strip(this)); } else stripHolder.setVisibility(View.GONE);
    final List<long[]> keys=new ArrayList<>(); final List<String> cid=new ArrayList<>(), ct=new ArrayList<>(), cp=new ArrayList<>(), cm=new ArrayList<>(); final List<Integer> cu=new ArrayList<>();
    SimpleDateFormat tf=new SimpleDateFormat("HH:mm",Locale.getDefault()), df=new SimpleDateFormat("dd.MM",Locale.getDefault());
    long now=System.currentTimeMillis();
    java.util.Set<String> arch=Store.archived();
    for(String id:Store.allChats()){
      if(Store.isHidden(id)) continue;   // chat was deleted, the contact itself stays in "Contacts"
      String t=Store.display(this,id);
      if(!q.isEmpty()){ if(!t.toLowerCase().contains(q)&&!id.contains(q)) continue; }   // search covers archived chats too
      else if(arch.contains(id)!=showArch) continue;
      JSONArray a=Store.msgs(id); long ts=0; String pv="";
      if(a.length()>0){ JSONObject m=a.optJSONObject(a.length()-1); if(m!=null){ ts=m.optLong("ts"); pv=Store.label(m); } }
      JSONObject g=Store.group(id); String pre=id.equals(Official.ID)?"📢 ":g==null?"":(g.optString("type").equals("c")?"📢 ":"👥 ");
      cid.add(id); ct.add(t); cp.add((Store.isPinned(id)?"📌 ":"")+(Store.isMuted(id)?"🔕 ":"")+pre+pv); cu.add(Store.unread(id));
      cm.add(ts==0?"":(ChatActivity.sameDay(ts,now)?tf.format(new Date(ts)):df.format(new Date(ts))));
      keys.add(new long[]{id.equals(Store.SAVED)?Long.MAX_VALUE:id.equals(Official.ID)?Long.MAX_VALUE-1:Store.isPinned(id)?(1L<<60)+ts:ts,cid.size()-1});
    }
    Collections.sort(keys,(x,y)->Long.compare(y[0],x[0]));
    ids.clear(); titles.clear(); prevs.clear(); times.clear(); unreads.clear();
    for(long[] k:keys){ int i=(int)k[1]; ids.add(cid.get(i)); titles.add(ct.get(i)); prevs.add(cp.get(i)); times.add(cm.get(i)); unreads.add(cu.get(i)); }
    if(q.isEmpty()&&(showArch||(Store.archivedCount()>0&&!Store.archHidden()))){
      int n=Store.archivedCount();
      ids.add(0,ARCH); titles.add(0,""); prevs.add(0,String.valueOf(n)); times.add(0,""); unreads.add(0,Store.archivedUnread()); }
    ad.notifyDataSetChanged();
  }

  void openChat(String id){ startActivity(new Intent(this,ChatActivity.class).putExtra("id",id)); }

  void chatMenu(final int i){
    final String id=ids.get(i); final boolean ar=Store.isArchived(id), pn=Store.isPinned(id), mu=Store.isMuted(id);
    String[] o={(pn?"📌  "+getString(R.string.unpin):"📌  "+getString(R.string.pin)),(mu?"🔔  "+getString(R.string.unmute):"🔕  "+getString(R.string.mute)),
      (ar?"📤  "+getString(R.string.unarchive):"🗄  "+getString(R.string.archive)),"🗑  "+getString(R.string.delete)};
    new AlertDialog.Builder(this).setTitle(titles.get(i)).setItems(o,(d,w)->{
      if(w==0){ Store.toggleSet("pin",id); refresh(); }
      else if(w==1){ Store.toggleSet("mute",id); refresh(); }
      else if(w==2){ Store.setArchived(id,!ar); Toast.makeText(this,ar?R.string.unarchived_toast:R.string.archived_toast,Toast.LENGTH_SHORT).show(); refresh(); }
      else confirmDelete(i); }).show(); }

  void confirmDelete(int i){
    final String id=ids.get(i);
    new AlertDialog.Builder(this).setTitle(titles.get(i)).setMessage("🗑  "+getString(R.string.delete)+"\n\n"+Tx.s(this,"Листування буде очищено. Контакт залишиться в «Контакти», і ви зможете писати знову.","The history will be cleared. The contact stays in Contacts so you can write again."))
      .setPositiveButton("OK",(d,w)->{ Store.deleteChat(id); refresh(); }).setNegativeButton(R.string.cancel,null).show(); }

  void menu(){
    String[] o={getString(R.string.my_qr),getString(R.string.scan),getString(R.string.gallery),getString(R.string.new_chat),getString(R.string.add_link),"🔎  "+getString(R.string.public_search),"🆔  "+getString(R.string.find_by_id)};
    new AlertDialog.Builder(this).setItems(o,(d,i)->{
      switch(i){
        case 0: Qr.show(this,Store.name(),Store.myLink("mnm2")); break;
        case 1: scan.launch(new Intent(this,QrScanActivity.class)); break;
        case 2: pick.launch("image/*"); break;
        case 3: newChat(); break;
        case 4: addLink(); break;
        case 5: startActivity(new Intent(this,PublicActivity.class)); break;
        case 6: startActivity(new Intent(this,FindActivity.class)); break;
      }
    }).show();
  }

  void addLink(){
    final EditText e=new IncogEdit(this); e.setHint("mnm2:… / mnmg2:…"); e.setInputType(InputType.TYPE_CLASS_TEXT);
    new AlertDialog.Builder(this).setTitle(R.string.add_link).setView(e)
      .setPositiveButton("OK",(d,w)->handleLink(e.getText().toString())).setNegativeButton(R.string.cancel,null).show();
  }

  void decodeUri(Uri u){
    if(u==null) return;
    try{
      Bitmap bmp=BitmapFactory.decodeStream(getContentResolver().openInputStream(u));
      int[] px=new int[bmp.getWidth()*bmp.getHeight()]; bmp.getPixels(px,0,bmp.getWidth(),0,0,bmp.getWidth(),bmp.getHeight());
      Result r=new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(bmp.getWidth(),bmp.getHeight(),px))));
      handleLink(r.getText());
    }catch(Exception e){ Toast.makeText(this,"QR?",Toast.LENGTH_SHORT).show(); }
  }

  void handleLink(String t){
    if(t.trim().startsWith("lockqsrv;")){                   // private message server shared by a friend / my own laptop: lockqsrv;http://xxxx.onion
      final String su=t.trim().substring(9).trim();
      if(!su.startsWith("http")||su.length()>200||su.contains(",")||su.contains(" ")){ Toast.makeText(this,"QR?",Toast.LENGTH_SHORT).show(); return; }
      new AlertDialog.Builder(this).setTitle(R.string.srv_import).setMessage(su+"\n\n"+getString(R.string.srv_import_warn))
        .setPositiveButton("OK",(d,w)->{ java.util.List<String> l=Net.servers(); if(!l.contains(su)){ if(l.size()>=Net.MAXS) l.remove(l.size()-1); l.add(su); }
          Store.ps("server",android.text.TextUtils.join(", ",l)); Tor.ensure(this); Net.kick(); Toast.makeText(this,"✓",Toast.LENGTH_SHORT).show(); })
        .setNegativeButton(R.string.cancel,null).show(); return; }
    String[] p=t.trim().split(":");
    try{
      if(p.length>=4&&(p[0].equals("mnm2")||p[0].equals("mnmg2"))){
        String id=Crypto.idOf(Crypto.unb64(p[1]));
        if(id.equals(Store.id())) return;
        Store.learn(id,p[1],p[2],Long.parseLong(p[3]),null);
        Store.pair(id);
        if(p[0].equals("mnm2")){ refresh(); openChat(id); }
        else if(p.length==5||p.length==6){ JSONObject jr=new JSONObject().put("t","g_join").put("gid",p[4]); if(p.length==6) jr.put("tok",p[5]); Net.post(id,jr); Toast.makeText(this,"…",Toast.LENGTH_SHORT).show(); }
      } else Toast.makeText(this,"QR?",Toast.LENGTH_SHORT).show();
    }catch(Exception e){ Toast.makeText(this,"QR?",Toast.LENGTH_SHORT).show(); }
  }

  /** One screen for both: name, a "Channel" checkbox, and tick-boxes for the members. */
  void newChat(){
    final List<String> cs=new ArrayList<>(); Iterator<String> it=Store.contacts().keys(); while(it.hasNext()) cs.add(it.next());
    ScrollView sv=new ScrollView(this);
    LinearLayout box=new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); int pd=UI.dp(this,20); box.setPadding(pd,pd,pd,pd); sv.addView(box);
    final EditText e=new IncogEdit(this); e.setHint(R.string.group_name); e.setSingleLine(true); box.addView(e);
    final CheckBox chb=new CheckBox(this); chb.setText("📢  "+getString(R.string.as_channel)); chb.setTextColor(UI.WHITE); chb.setTextSize(17); chb.setPadding(0,UI.dp(this,12),0,UI.dp(this,12));
    chb.setOnCheckedChangeListener((v,on)->e.setHint(on?R.string.channel_name:R.string.group_name)); box.addView(chb);
    final CheckBox pubb=new CheckBox(this); pubb.setText("🌐  "+getString(R.string.as_public)); pubb.setTextColor(UI.WHITE); pubb.setTextSize(17); pubb.setPadding(0,UI.dp(this,4),0,UI.dp(this,12)); box.addView(pubb);
    box.addView(UI.tv(this,getString(R.string.members),15,UI.GRAY,true));
    final List<CheckBox> boxes=new ArrayList<>();
    for(String id:cs){ CheckBox cb=new CheckBox(this); cb.setText(Store.display(this,id)); cb.setTextColor(UI.WHITE); cb.setTextSize(17); box.addView(cb); boxes.add(cb); }
    final AlertDialog dlg=new AlertDialog.Builder(this).setTitle(R.string.new_chat).setView(sv)
      .setPositiveButton(R.string.create,null).setNegativeButton(R.string.cancel,null).create();
    dlg.show();
    dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
      String n=e.getText().toString().trim(); if(n.isEmpty()){ e.requestFocus(); return; }
      boolean ch=chb.isChecked(); List<String> sel=new ArrayList<>();
      for(int i=0;i<boxes.size();i++) if(boxes.get(i).isChecked()) sel.add(cs.get(i));
      if(!ch&&sel.size()>Net.MAXG-1){ Toast.makeText(this,R.string.group_limit,Toast.LENGTH_SHORT).show(); return; }
      dlg.dismiss(); create(n,ch?"c":"g",sel,pubb.isChecked()); });
  }
  void create(String n,String type,List<String> mem,boolean pub){
    try{
      byte[] b=new byte[8]; new SecureRandom().nextBytes(b); StringBuilder s=new StringBuilder("g"); for(byte x:b) s.append(String.format("%02x",x));
      String gid=s.toString(); JSONArray ms=new JSONArray(); ms.put(Store.id()); for(String m:mem) ms.put(m);
      Store.putGroup(gid,new JSONObject().put("name",n).put("type",type).put("owner",Store.id()).put("members",ms).put("pub",pub));
      if(!pub) Store.tok(gid);                                  // private: only the secret link (or an invite from me) gets people in
      Net.sendInvite(gid); if(pub) Net.publishDir(gid,false); openChat(gid);
    }catch(Exception e){}
  }
}
