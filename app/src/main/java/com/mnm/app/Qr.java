package com.mnm.app;
import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.widget.*;
import androidx.appcompat.app.AlertDialog;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
public class Qr {
  static Bitmap bmp(String t,int n) throws Exception {
    BitMatrix bm=new QRCodeWriter().encode(t,BarcodeFormat.QR_CODE,n,n);
    Bitmap b=Bitmap.createBitmap(n,n,Bitmap.Config.ARGB_8888);
    for(int x=0;x<n;x++) for(int y=0;y<n;y++) b.setPixel(x,y,bm.get(x,y)?Color.BLACK:Color.WHITE);
    return b; }
  static void show(final Activity a,String title,final String text){
    try{
      LinearLayout box=new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); int p=UI.dp(a,16); box.setPadding(p,p,p,p);
      ImageView iv=new ImageView(a); iv.setImageBitmap(bmp(text,700)); iv.setBackgroundColor(Color.WHITE); iv.setPadding(p/2,p/2,p/2,p/2);
      box.addView(iv,new LinearLayout.LayoutParams(-1,UI.dp(a,300)));
      Button cp=UI.btn(a,a.getString(R.string.copy),false), sh=UI.btn(a,a.getString(R.string.share),true);
      cp.setOnClickListener(v->{ ((ClipboardManager)a.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("mNm",text)); });
      sh.setOnClickListener(v->{ a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,text),null)); });
      box.addView(cp); box.addView(sh);
      new AlertDialog.Builder(a).setTitle(title).setView(box).show();
    }catch(Exception e){}
  }
}
