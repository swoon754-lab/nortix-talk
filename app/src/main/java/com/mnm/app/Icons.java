package com.mnm.app;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

/** Hand-drawn vector icons (instead of emoji / text glyphs): always centred, any size and colour. */
public class Icons extends View {
  static final int PLUS=0, SEND=1, FIRE=2, IMAGE=3, VIDEO=4, CLIP=5, MIC=6, SMILE=7, BACK=8, PHONE=9, MORE=10, CLOSE=11, MICOFF=12, SPEAKER=13, SPKOFF=14, HANGUP=15, FLIP=16, REPLY=17, CAMOFF=18, GEAR=19, CHECK=20, PLAY=21, PAUSE=22, NEXT=23, PREV=24, HEART=25, HEARTF=26, MINI=27;
  int kind; int color; final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG); final Path path=new Path();
  Icons(Context c,int kind,int color){ super(c); this.kind=kind; this.color=color; }
  void setColor(int c){ color=c; invalidate(); }
  void setKind(int k){ kind=k; invalidate(); }
  @Override protected void onDraw(Canvas cv){
    float s=Math.min(getWidth(),getHeight()); if(s<=0) return;
    cv.save(); cv.translate((getWidth()-s)/2f,(getHeight()-s)/2f); cv.scale(s,s);
    float sw=0.075f;                                       // stroke width in unit-square coordinates
    p.setColor(color); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeWidth(sw); path.reset();
    int k=kind;
    if(k==HANGUP){ cv.rotate(135f,0.5f,0.5f); k=PHONE; }
    switch(k){
      case PLUS: p.setStyle(Paint.Style.STROKE); cv.drawLine(0.5f,0.22f,0.5f,0.78f,p); cv.drawLine(0.22f,0.5f,0.78f,0.5f,p); break;
      case SEND: p.setStyle(Paint.Style.FILL); path.moveTo(0.20f,0.22f); path.lineTo(0.82f,0.50f); path.lineTo(0.20f,0.78f); path.lineTo(0.34f,0.50f); path.close(); cv.drawPath(path,p); break;
      case BACK: p.setStyle(Paint.Style.STROKE); cv.drawLine(0.22f,0.5f,0.78f,0.5f,p); path.moveTo(0.46f,0.24f); path.lineTo(0.20f,0.5f); path.lineTo(0.46f,0.76f); cv.drawPath(path,p); break;
      case MORE: p.setStyle(Paint.Style.FILL); for(int i=0;i<3;i++) cv.drawCircle(0.5f,0.24f+i*0.26f,0.07f,p); break;
      case FIRE: p.setStyle(Paint.Style.FILL);
        path.moveTo(0.52f,0.06f); path.cubicTo(0.74f,0.28f,0.82f,0.44f,0.82f,0.62f); path.cubicTo(0.82f,0.80f,0.68f,0.94f,0.50f,0.94f); path.cubicTo(0.32f,0.94f,0.18f,0.80f,0.18f,0.62f);
        path.cubicTo(0.18f,0.48f,0.28f,0.38f,0.36f,0.28f); path.cubicTo(0.40f,0.38f,0.44f,0.42f,0.50f,0.44f); path.cubicTo(0.52f,0.30f,0.46f,0.18f,0.52f,0.06f); path.close(); cv.drawPath(path,p); break;
      case IMAGE: p.setStyle(Paint.Style.STROKE); cv.drawRoundRect(0.14f,0.20f,0.86f,0.80f,0.10f,0.10f,p);
        cv.drawCircle(0.36f,0.40f,0.06f,p); path.moveTo(0.16f,0.74f); path.lineTo(0.40f,0.54f); path.lineTo(0.56f,0.68f); path.lineTo(0.68f,0.56f); path.lineTo(0.84f,0.72f); cv.drawPath(path,p); break;
      case VIDEO: p.setStyle(Paint.Style.STROKE); cv.drawRoundRect(0.12f,0.26f,0.64f,0.74f,0.09f,0.09f,p);
        p.setStyle(Paint.Style.FILL); path.moveTo(0.70f,0.45f); path.lineTo(0.88f,0.32f); path.lineTo(0.88f,0.68f); path.lineTo(0.70f,0.55f); path.close(); cv.drawPath(path,p); break;
      case CLIP: p.setStyle(Paint.Style.STROKE); path.moveTo(0.68f,0.32f); path.lineTo(0.68f,0.66f); path.arcTo(new RectF(0.38f,0.51f,0.68f,0.81f),0,180,false); path.lineTo(0.38f,0.26f);
        path.arcTo(new RectF(0.38f,0.17f,0.56f,0.35f),180,180,false); path.lineTo(0.56f,0.60f); cv.drawPath(path,p); break;
      case MIC: p.setStyle(Paint.Style.FILL); cv.drawRoundRect(0.40f,0.12f,0.60f,0.56f,0.10f,0.10f,p);
        p.setStyle(Paint.Style.STROKE); cv.drawArc(new RectF(0.28f,0.30f,0.72f,0.72f),0,180,false,p); cv.drawLine(0.5f,0.72f,0.5f,0.88f,p); cv.drawLine(0.38f,0.88f,0.62f,0.88f,p); break;
      case CLOSE: p.setStyle(Paint.Style.STROKE); cv.drawLine(0.28f,0.28f,0.72f,0.72f,p); cv.drawLine(0.72f,0.28f,0.28f,0.72f,p); break;
      case CHECK: p.setStyle(Paint.Style.STROKE); path.moveTo(0.24f,0.52f); path.lineTo(0.43f,0.70f); path.lineTo(0.76f,0.32f); cv.drawPath(path,p); break;
      case MICOFF: p.setStyle(Paint.Style.FILL); cv.drawRoundRect(0.40f,0.12f,0.60f,0.56f,0.10f,0.10f,p);
        p.setStyle(Paint.Style.STROKE); cv.drawArc(new RectF(0.28f,0.30f,0.72f,0.72f),0,180,false,p); cv.drawLine(0.5f,0.72f,0.5f,0.88f,p); cv.drawLine(0.38f,0.88f,0.62f,0.88f,p);
        cv.drawLine(0.20f,0.18f,0.80f,0.82f,p); break;
      case SPEAKER: case SPKOFF: p.setStyle(Paint.Style.FILL);
        path.moveTo(0.16f,0.40f); path.lineTo(0.32f,0.40f); path.lineTo(0.50f,0.24f); path.lineTo(0.50f,0.76f); path.lineTo(0.32f,0.60f); path.lineTo(0.16f,0.60f); path.close(); cv.drawPath(path,p);
        p.setStyle(Paint.Style.STROKE);
        if(k==SPEAKER){ cv.drawArc(new RectF(0.38f,0.34f,0.70f,0.66f),-55,110,false,p); cv.drawArc(new RectF(0.30f,0.20f,0.86f,0.80f),-50,100,false,p); }
        else { cv.drawLine(0.64f,0.38f,0.86f,0.62f,p); cv.drawLine(0.86f,0.38f,0.64f,0.62f,p); }
        break;
      case FLIP: p.setStyle(Paint.Style.STROKE);
        cv.drawArc(new RectF(0.20f,0.20f,0.80f,0.80f),200,140,false,p); path.moveTo(0.80f,0.22f); path.lineTo(0.80f,0.40f); path.lineTo(0.62f,0.40f); cv.drawPath(path,p);
        path.reset(); cv.drawArc(new RectF(0.20f,0.20f,0.80f,0.80f),20,140,false,p); path.moveTo(0.20f,0.78f); path.lineTo(0.20f,0.60f); path.lineTo(0.38f,0.60f); cv.drawPath(path,p); break;
      case REPLY: p.setStyle(Paint.Style.STROKE);
        path.moveTo(0.42f,0.26f); path.lineTo(0.18f,0.50f); path.lineTo(0.42f,0.74f); cv.drawPath(path,p);
        path.reset(); path.moveTo(0.18f,0.50f); path.lineTo(0.56f,0.50f); path.quadTo(0.82f,0.50f,0.82f,0.78f); cv.drawPath(path,p); break;
      case CAMOFF: p.setStyle(Paint.Style.STROKE); cv.drawRoundRect(0.12f,0.26f,0.64f,0.74f,0.09f,0.09f,p);
        p.setStyle(Paint.Style.FILL); path.moveTo(0.70f,0.45f); path.lineTo(0.88f,0.32f); path.lineTo(0.88f,0.68f); path.lineTo(0.70f,0.55f); path.close(); cv.drawPath(path,p);
        p.setStyle(Paint.Style.STROKE); cv.drawLine(0.18f,0.16f,0.82f,0.84f,p); break;
      case GEAR: p.setStyle(Paint.Style.STROKE); cv.drawCircle(0.5f,0.5f,0.15f,p);
        for(int i=0;i<8;i++){ double a=Math.PI*i/4; float c=(float)Math.cos(a), s2=(float)Math.sin(a); cv.drawLine(0.5f+c*0.27f,0.5f+s2*0.27f,0.5f+c*0.38f,0.5f+s2*0.38f,p); }
        cv.drawCircle(0.5f,0.5f,0.27f,p); break;
      case PLAY: p.setStyle(Paint.Style.FILL); path.moveTo(0.32f,0.20f); path.lineTo(0.80f,0.5f); path.lineTo(0.32f,0.80f); path.close(); cv.drawPath(path,p); break;
      case PAUSE: p.setStyle(Paint.Style.FILL); cv.drawRoundRect(0.26f,0.20f,0.43f,0.80f,0.04f,0.04f,p); cv.drawRoundRect(0.57f,0.20f,0.74f,0.80f,0.04f,0.04f,p); break;
      case NEXT: p.setStyle(Paint.Style.FILL); path.moveTo(0.22f,0.24f); path.lineTo(0.62f,0.5f); path.lineTo(0.22f,0.76f); path.close(); cv.drawPath(path,p); cv.drawRoundRect(0.66f,0.24f,0.78f,0.76f,0.03f,0.03f,p); break;
      case PREV: p.setStyle(Paint.Style.FILL); path.moveTo(0.78f,0.24f); path.lineTo(0.38f,0.5f); path.lineTo(0.78f,0.76f); path.close(); cv.drawPath(path,p); cv.drawRoundRect(0.22f,0.24f,0.34f,0.76f,0.03f,0.03f,p); break;
      case HEART: case HEARTF: p.setStyle(k==HEARTF?Paint.Style.FILL_AND_STROKE:Paint.Style.STROKE);
        path.moveTo(0.5f,0.80f); path.cubicTo(0.12f,0.54f,0.18f,0.22f,0.36f,0.22f); path.cubicTo(0.44f,0.22f,0.5f,0.28f,0.5f,0.34f);
        path.cubicTo(0.5f,0.28f,0.56f,0.22f,0.64f,0.22f); path.cubicTo(0.82f,0.22f,0.88f,0.54f,0.5f,0.80f); path.close(); cv.drawPath(path,p); break;
      case SMILE: p.setStyle(Paint.Style.STROKE); cv.drawCircle(0.5f,0.5f,0.37f,p); p.setStyle(Paint.Style.FILL); cv.drawCircle(0.38f,0.42f,0.045f,p); cv.drawCircle(0.62f,0.42f,0.045f,p);
        p.setStyle(Paint.Style.STROKE); cv.drawArc(new RectF(0.32f,0.34f,0.68f,0.70f),25,130,false,p); break;
      case MINI: p.setStyle(Paint.Style.STROKE); path.moveTo(0.22f,0.36f); path.lineTo(0.50f,0.64f); path.lineTo(0.78f,0.36f); cv.drawPath(path,p); break;
      case PHONE: p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(0.13f); cv.drawArc(new RectF(0.14f,0.14f,0.90f,0.90f),95,75,false,p);
        p.setStyle(Paint.Style.FILL); cv.drawCircle(0.28f,0.80f,0.085f,p); cv.drawCircle(0.20f,0.62f,0.085f,p); break;
    }
    cv.restore(); }

  /** Round button with a centred icon. filled: accent background, otherwise a ring / grey disc. */
  static View button(Context c,int kind,int sizeDp,boolean filled,int fill,int iconColor){
    FrameLayout f=new FrameLayout(c); GradientDrawable g=new GradientDrawable(); g.setShape(GradientDrawable.OVAL);
    if(filled) g.setColor(fill); else { g.setColor(Color.TRANSPARENT); g.setStroke(UI.dp(c,1.5f),iconColor); }
    f.setBackground(g); int pad=Math.round(UI.dp(c,sizeDp)*0.26f);
    Icons ic=new Icons(c,kind,iconColor); f.addView(ic,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER)); f.setPadding(pad,pad,pad,pad);
    f.setLayoutParams(new android.widget.LinearLayout.LayoutParams(UI.dp(c,sizeDp),UI.dp(c,sizeDp))); UI.press(f); return f; }
  /** Bare icon (no background) for the header. */
  static View bare(Context c,int kind,int sizeDp,int color,int padDp){
    Icons ic=new Icons(c,kind,color); ic.setPadding(UI.dp(c,padDp),UI.dp(c,padDp),UI.dp(c,padDp),UI.dp(c,padDp));
    ic.setLayoutParams(new android.widget.LinearLayout.LayoutParams(UI.dp(c,sizeDp),UI.dp(c,sizeDp))); UI.press(ic); return ic; }
}
