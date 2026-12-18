package com.mnm.app;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import java.io.FileOutputStream;

/** Simple photo editor: crop + text. Input path in extra "in", result JPEG is written to extra "out". */
public class PhotoEditActivity extends BaseAct {
  @Override protected boolean canRecreate(){ return false; }
  EditorView ev; String outPath; Bitmap bmp; TextView[] asp=new TextView[4];
  static final int[] COLORS={0xFFFFFFFF,0xFF000000,0xFFFFD93D,0xFFFF5C5C,0xFF3DF0A6,0xFF3BBDFA,0xFFFF6FA5,0xFFFF9F43};
  static final float[] RATIOS={0f,1f,4f/3f,16f/9f};
  static final String[] RN={null,"1:1","4:3","16:9"};

  @Override protected void onCreate(Bundle b){
    super.onCreate(b);
    outPath=getIntent().getStringExtra("out"); String in=getIntent().getStringExtra("in");
    bmp=load(in); if(bmp==null||outPath==null){ finish(); return; }
    LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(UI.BG);

    LinearLayout top=new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL); top.setPadding(UI.dp(this,12),UI.dp(this,8),UI.dp(this,12),UI.dp(this,8));
    TextView x=UI.tv(this,"✕",26,UI.WHITE,true); x.setPadding(UI.dp(this,10),UI.dp(this,6),UI.dp(this,20),UI.dp(this,6)); x.setOnClickListener(v->{ setResult(RESULT_CANCELED); finish(); });
    top.addView(x); top.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
    TextView ok=UI.circle(this,"✔",true,52); ok.setOnClickListener(v->done()); top.addView(ok);
    root.addView(top);

    ev=new EditorView(this); ev.setBitmap(bmp); ev.tl=t->textActions(t);
    root.addView(ev,new LinearLayout.LayoutParams(-1,0,1));

    LinearLayout bar=new LinearLayout(this); bar.setOrientation(LinearLayout.VERTICAL); bar.setPadding(UI.dp(this,12),UI.dp(this,8),UI.dp(this,12),UI.dp(this,14));
    LinearLayout r1=new LinearLayout(this); r1.setGravity(Gravity.CENTER_VERTICAL);
    TextView cl=UI.tv(this,"✂ "+getString(R.string.crop),16,UI.GRAY,false); cl.setPadding(0,0,UI.dp(this,10),0); r1.addView(cl);
    for(int i=0;i<4;i++){
      final int k=i; TextView t=UI.tv(this,i==0?getString(R.string.crop_free):RN[i],15,UI.WHITE,true); t.setGravity(Gravity.CENTER);
      t.setPadding(UI.dp(this,12),UI.dp(this,8),UI.dp(this,12),UI.dp(this,8)); t.setOnClickListener(v->pick(k)); asp[i]=t;
      LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2); lp.rightMargin=UI.dp(this,6); r1.addView(t,lp); }
    bar.addView(r1);
    TextView at=UI.tv(this,"Aa  "+getString(R.string.add_text),18,UI.DARKTXT,true); at.setGravity(Gravity.CENTER);
    at.setBackground(UI.rr(this,UI.ACC,28)); at.setPadding(0,UI.dp(this,14),0,UI.dp(this,14)); at.setOnClickListener(v->textDialog(null));
    LinearLayout.LayoutParams al=new LinearLayout.LayoutParams(-1,-2); al.topMargin=UI.dp(this,10); bar.addView(at,al);
    root.addView(bar); setContentView(root); pick(0);
  }

  Bitmap load(String path){
    if(path==null) return null;
    BitmapFactory.Options o=new BitmapFactory.Options(); o.inJustDecodeBounds=true; BitmapFactory.decodeFile(path,o);
    int ss=1; while(Math.max(o.outWidth,o.outHeight)/ss>2000) ss*=2;
    BitmapFactory.Options o2=new BitmapFactory.Options(); o2.inSampleSize=ss; return BitmapFactory.decodeFile(path,o2); }

  void pick(int k){
    ev.setAspect(RATIOS[k]);
    for(int i=0;i<4;i++){ asp[i].setBackground(i==k?UI.rr(this,UI.ACCD,16):UI.ring(this,0xFF444444,16,1)); asp[i].setTextColor(i==k?UI.ACC:UI.WHITE); } }

  void done(){
    try{
      Bitmap r=ev.render(); FileOutputStream f=new FileOutputStream(outPath); r.compress(Bitmap.CompressFormat.JPEG,90,f); f.close();
      setResult(RESULT_OK,new Intent().putExtra("out",outPath)); finish();
    }catch(Exception e){ setResult(RESULT_CANCELED); finish(); } }

  void textActions(final EditorView.TextItem t){
    String[] o={getString(R.string.edit),getString(R.string.delete)};
    new AlertDialog.Builder(this).setItems(o,(d,i)->{ if(i==0) textDialog(t); else ev.remove(t); }).show(); }

  void textDialog(final EditorView.TextItem ex){
    LinearLayout box=new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); int p=UI.dp(this,20); box.setPadding(p,p,p,p);
    final EditText et=new IncogEdit(this); et.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
    if(ex!=null) et.setText(ex.s); box.addView(et);
    final int[] col={ex!=null?ex.color:COLORS[0]};
    final LinearLayout row=new LinearLayout(this); row.setPadding(0,UI.dp(this,12),0,UI.dp(this,4));
    final TextView[] sw=new TextView[COLORS.length];
    for(int i=0;i<COLORS.length;i++){
      final int c=COLORS[i]; TextView d=new TextView(this); sw[i]=d;
      d.setOnClickListener(v->{ col[0]=c; mark(sw,col[0]); });
      LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(UI.dp(this,32),UI.dp(this,32)); lp.rightMargin=UI.dp(this,6); row.addView(d,lp); }
    mark(sw,col[0]); box.addView(row);
    box.addView(UI.tv(this,getString(R.string.font_size),14,UI.GRAY,false));
    final SeekBar sb=new SeekBar(this); sb.setMax(22); sb.setProgress(ex!=null?Math.round(ex.size/bmp.getWidth()*100f)-3:5); box.addView(sb);
    new AlertDialog.Builder(this).setTitle(R.string.add_text).setView(box)
      .setPositiveButton("OK",(d,w)->{
        String s=et.getText().toString().trim(); if(s.isEmpty()) return;
        float size=bmp.getWidth()*(sb.getProgress()+3)/100f;
        if(ex!=null){ ex.s=s; ex.color=col[0]; ex.size=size; ev.invalidate(); } else ev.addText(s,col[0],size); })
      .setNegativeButton(R.string.cancel,null).show(); }

  void mark(TextView[] sw,int sel){
    for(int i=0;i<sw.length;i++){
      GradientDrawable g=new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(COLORS[i]);
      g.setStroke(UI.dp(this,COLORS[i]==sel?3:1),COLORS[i]==sel?UI.ACC:0xFF666666); sw[i].setBackground(g); } }
}
