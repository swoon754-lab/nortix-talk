package com.mnm.app;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import java.io.File;
import java.io.FileOutputStream;

public class SettingsActivity extends BaseAct {
  LinearLayout col;
  ActivityResultLauncher<String> pickAv=registerForActivityResult(new ActivityResultContracts.GetContent(),this::saveAvatar);

  @Override protected void onCreate(Bundle b){
    super.onCreate(b); Store.init(this);
    ScrollView sv=new ScrollView(this); sv.setBackgroundColor(UI.BG);
    col=new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); int p=UI.dp(this,16); col.setPadding(p,p,p,p);
    sv.addView(col); setContentView(sv);
  }
  @Override protected void onResume(){ super.onResume(); build(); }

  void row(LinearLayout card,String t,boolean div,final Runnable r){
    if(div){ View d=new View(this); d.setBackgroundColor(0xFF2C2C2C); card.addView(d,new LinearLayout.LayoutParams(-1,UI.dp(this,1))); }
    TextView v=UI.tv(this,t,20,UI.WHITE,true); v.setPadding(0,UI.dp(this,20),0,UI.dp(this,20)); v.setOnClickListener(x->r.run()); card.addView(v); }
  void page(final String pg){ startActivity(new Intent(this,PageActivity.class).putExtra("p",pg)); }

  void build(){
    col.removeAllViews(); col.addView(UI.header(this,getString(R.string.settings)));
    LinearLayout pc=UI.card(this); pc.setOrientation(LinearLayout.HORIZONTAL); pc.setGravity(Gravity.CENTER_VERTICAL); pc.setPadding(UI.dp(this,18),UI.dp(this,18),UI.dp(this,18),UI.dp(this,18));
    LinearLayout.LayoutParams al=new LinearLayout.LayoutParams(UI.dp(this,72),UI.dp(this,72)); al.rightMargin=UI.dp(this,18);
    pc.addView(UI.avatar(this,Store.name(),72,true,false),al);
    LinearLayout pt=new LinearLayout(this); pt.setOrientation(LinearLayout.VERTICAL);
    pt.addView(UI.tv(this,Store.name(),30,UI.WHITE,true));
    String about=Store.bio(); pt.addView(about.isEmpty()?UI.tv(this,getString(R.string.profile),18,UI.ACC,false):UI.tv(this,about,16,UI.GRAY,false)); pc.addView(pt,new LinearLayout.LayoutParams(0,-2,1f));
    pc.setOnClickListener(v->profile()); col.addView(pc);

    LinearLayout ic=UI.card(this); row(ic,getString(R.string.invite),false,()->Qr.show(this,Store.name(),Store.myLink("mnm2"))); col.addView(ic);

    LinearLayout c=UI.card(this);
    row(c,getString(R.string.connection),false,()->page("connection"));
    row(c,getString(R.string.mesh),true,()->page("mesh"));
    row(c,getString(R.string.route),true,()->page("route"));
    row(c,getString(R.string.privacy),true,()->page("privacy"));
    row(c,getString(R.string.notifications),true,()->page("notifications"));
    row(c,getString(R.string.appearance),true,()->page("appearance"));
    row(c,getString(R.string.language),true,()->langDialog());
    row(c,getString(R.string.devices),true,()->page("devices"));
    col.addView(c);

    LinearLayout hc=UI.card(this); row(hc,getString(R.string.help),false,()->page("help")); row(hc,getString(R.string.faq),true,()->page("faq")); col.addView(hc);
  }

  void profile(){
    LinearLayout box=new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); int p=UI.dp(this,20); box.setPadding(p,p,p,p);
    final EditText e=new IncogEdit(this); e.setText(Store.name()); e.setSingleLine(true); e.setHint(R.string.name); box.addView(e);
    final EditText bio=new IncogEdit(this); bio.setText(Store.bio()); bio.setHint(R.string.bio_hint); bio.setMaxLines(3);
    bio.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(Store.BIO_MAX)}); box.addView(bio);
    TextView bh=UI.tv(this,getString(R.string.bio_info,Store.BIO_MAX),12,UI.GRAY,false); bh.setPadding(UI.dp(this,4),UI.dp(this,2),0,UI.dp(this,10)); box.addView(bh);
    box.addView(UI.tv(this,"ID: "+Store.id(),13,UI.GRAY,false));
    Button ph=UI.btn(this,getString(R.string.change_photo),false); ph.setOnClickListener(v->pickAv.launch("image/*")); box.addView(ph);
    new AlertDialog.Builder(this).setTitle(R.string.profile).setView(box)
      .setPositiveButton("OK",(d,w)->{
        String n=e.getText().toString().trim(); String oldN=Store.name(), oldB=Store.bio(), nb=Store.cleanBio(bio.getText().toString());
        if(!n.isEmpty()) Store.setName(n); Store.setBio(nb);
        if(!Store.name().equals(oldN)||!nb.equals(oldB)){ Net.announce(); if(Store.findMode().equals("all")) Net.publishMe(false); }     // contacts get the new name / about text, the people directory too
        build(); })
      .setNegativeButton(R.string.cancel,null).show(); }

  void saveAvatar(Uri u){
    if(u==null) return;
    try{
      BitmapFactory.Options o=new BitmapFactory.Options(); o.inSampleSize=2;
      Bitmap b=BitmapFactory.decodeStream(getContentResolver().openInputStream(u),null,o);
      int m=Math.min(b.getWidth(),b.getHeight());
      Bitmap sq=Bitmap.createBitmap(b,(b.getWidth()-m)/2,(b.getHeight()-m)/2,m,m);
      Bitmap sc=Bitmap.createScaledBitmap(sq,256,256,true);
      FileOutputStream f=new FileOutputStream(new File(getFilesDir(),"avatar.png")); sc.compress(Bitmap.CompressFormat.PNG,100,f); f.close(); build();
    }catch(Exception e){} }

  void langDialog(){
    final String[] code={"","en","fr","it","zh","de","pl","uk","ar","sv","ru"};
    final String[] name={getString(R.string.system),"English","Français","Italiano","中文","Deutsch","Polski","Українська","العربية","Svenska","Русский"};
    int cur=0; String l=Store.s("lang",""); for(int i=0;i<code.length;i++) if(code[i].equals(l)) cur=i;
    new AlertDialog.Builder(this).setTitle(R.string.language).setSingleChoiceItems(name,cur,(d,i)->{
      Store.ps("lang",code[i]); d.dismiss();
      startActivity(new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
    }).setNegativeButton(R.string.cancel,null).show(); }
}
