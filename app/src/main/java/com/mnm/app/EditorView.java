package com.mnm.app;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/** Photo editor canvas: crop rectangle (free or fixed ratio) and draggable text labels. All coordinates below are in image pixels. */
public class EditorView extends View {
  interface TextListener { void onLong(TextItem t); }
  static class TextItem { String s; float x,y,size; int color; }

  Bitmap bmp; final RectF crop=new RectF(); float aspect=0;
  final List<TextItem> texts=new ArrayList<>();
  TextListener tl;
  float scale=1, ox, oy;
  final Paint bp=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG), ov=new Paint(), ln=new Paint(Paint.ANTI_ALIAS_FLAG);
  int mode, handle; float ax, ay, dx, dy, lastX, lastY; TextItem dragT;
  final GestureDetector gd;
  final float dp;

  public EditorView(Context c){
    super(c); dp=c.getResources().getDisplayMetrics().density;
    gd=new GestureDetector(c,new GestureDetector.SimpleOnGestureListener(){
      @Override public void onLongPress(MotionEvent e){
        TextItem t=hitText(toX(e.getX()),toY(e.getY()));
        if(t!=null&&tl!=null){ mode=0; tl.onLong(t); } } }); }

  void setBitmap(Bitmap b){ bmp=b; crop.set(0,0,b.getWidth(),b.getHeight()); invalidate(); }
  float toX(float x){ return (x-ox)/scale; }
  float toY(float y){ return (y-oy)/scale; }
  RectF viewRect(RectF r){ return new RectF(ox+r.left*scale,oy+r.top*scale,ox+r.right*scale,oy+r.bottom*scale); }
  void fit(){
    float pad=16*dp; float sx=(getWidth()-2*pad)/bmp.getWidth(), sy=(getHeight()-2*pad)/bmp.getHeight();
    scale=Math.max(0.01f,Math.min(sx,sy)); ox=(getWidth()-bmp.getWidth()*scale)/2f; oy=(getHeight()-bmp.getHeight()*scale)/2f; }

  static float lineH(TextItem t){ return t.size*1.15f; }
  static void drawText(Canvas cv,TextItem t){
    Paint p=new Paint(Paint.ANTI_ALIAS_FLAG); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(t.size); p.setTypeface(Typeface.DEFAULT_BOLD);
    String[] ls=t.s.split("\n"); float lh=lineH(t); float y0=t.y-(ls.length-1)*lh/2f-(p.ascent()+p.descent())/2f;
    for(int i=0;i<ls.length;i++){
      float y=y0+i*lh;
      p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(t.size*0.14f); p.setStrokeJoin(Paint.Join.ROUND); p.setColor(0xFF000000); cv.drawText(ls[i],t.x,y,p);
      p.setStyle(Paint.Style.FILL); p.setColor(t.color); cv.drawText(ls[i],t.x,y,p); } }
  static RectF bounds(TextItem t){
    Paint p=new Paint(Paint.ANTI_ALIAS_FLAG); p.setTextSize(t.size); p.setTypeface(Typeface.DEFAULT_BOLD);
    String[] ls=t.s.split("\n"); float w=0; for(String l:ls) w=Math.max(w,p.measureText(l));
    float h=Math.max(1,ls.length)*lineH(t); return new RectF(t.x-w/2f,t.y-h/2f,t.x+w/2f,t.y+h/2f); }
  void drawTexts(Canvas c){ for(TextItem t:texts) drawText(c,t); }
  TextItem hitText(float ix,float iy){
    for(int i=texts.size()-1;i>=0;i--){ RectF r=bounds(texts.get(i)); r.inset(-12/scale,-12/scale); if(r.contains(ix,iy)) return texts.get(i); }
    return null; }

  @Override protected void onDraw(Canvas canvas){
    if(bmp==null) return; fit(); canvas.drawColor(0xFF000000);
    canvas.save(); canvas.translate(ox,oy); canvas.scale(scale,scale); canvas.drawBitmap(bmp,0,0,bp); drawTexts(canvas); canvas.restore();
    RectF c=viewRect(crop); RectF img=new RectF(ox,oy,ox+bmp.getWidth()*scale,oy+bmp.getHeight()*scale);
    ov.setColor(0xAA000000);
    canvas.drawRect(img.left,img.top,img.right,c.top,ov); canvas.drawRect(img.left,c.bottom,img.right,img.bottom,ov);
    canvas.drawRect(img.left,c.top,c.left,c.bottom,ov); canvas.drawRect(c.right,c.top,img.right,c.bottom,ov);
    ln.setStyle(Paint.Style.STROKE); ln.setColor(0xFFFFFFFF); ln.setStrokeWidth(2*dp); canvas.drawRect(c,ln);
    ln.setStrokeWidth(dp*0.7f); ln.setColor(0x88FFFFFF);
    for(int i=1;i<3;i++){ canvas.drawLine(c.left+c.width()*i/3f,c.top,c.left+c.width()*i/3f,c.bottom,ln); canvas.drawLine(c.left,c.top+c.height()*i/3f,c.right,c.top+c.height()*i/3f,ln); }
    ln.setStyle(Paint.Style.FILL); ln.setColor(0xFFFFFFFF);
    float[] cx={c.left,c.right,c.right,c.left}, cy={c.top,c.top,c.bottom,c.bottom};
    for(int i=0;i<4;i++) canvas.drawCircle(cx[i],cy[i],7*dp,ln); }

  int hitHandle(float x,float y){
    RectF c=viewRect(crop); float[] cx={c.left,c.right,c.right,c.left}, cy={c.top,c.top,c.bottom,c.bottom}; float r=30*dp;
    for(int i=0;i<4;i++) if(Math.hypot(x-cx[i],y-cy[i])<=r) return i;
    return -1; }
  static float clamp(float v,float a,float b){ return Math.max(a,Math.min(b,v)); }

  @Override public boolean onTouchEvent(MotionEvent e){
    if(bmp==null) return false;
    gd.onTouchEvent(e); float x=e.getX(), y=e.getY();
    switch(e.getActionMasked()){
      case MotionEvent.ACTION_DOWN: {
        float ix=toX(x), iy=toY(y); dragT=hitText(ix,iy);
        if(dragT!=null){ mode=3; dx=dragT.x-ix; dy=dragT.y-iy; return true; }
        handle=hitHandle(x,y);
        if(handle>=0){
          float[] cx={crop.left,crop.right,crop.right,crop.left}, cy={crop.top,crop.top,crop.bottom,crop.bottom};
          int o=(handle+2)%4; ax=cx[o]; ay=cy[o]; mode=2; return true; }
        if(viewRect(crop).contains(x,y)){ mode=1; lastX=ix; lastY=iy; return true; }
        mode=0; return true; }
      case MotionEvent.ACTION_MOVE:
        if(mode==3&&dragT!=null){ dragT.x=toX(x)+dx; dragT.y=toY(y)+dy; invalidate(); }
        else if(mode==1){ float ix=toX(x), iy=toY(y); moveCrop(ix-lastX,iy-lastY); lastX=ix; lastY=iy; invalidate(); }
        else if(mode==2){ dragCorner(toX(x),toY(y)); invalidate(); }
        return true;
      case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: mode=0; dragT=null; return true;
    }
    return true; }

  void moveCrop(float ddx,float ddy){
    float w=crop.width(), h=crop.height(); float l=clamp(crop.left+ddx,0,bmp.getWidth()-w), t=clamp(crop.top+ddy,0,bmp.getHeight()-h);
    crop.set(l,t,l+w,t+h); }
  void dragCorner(float px,float py){
    float bw=bmp.getWidth(), bh=bmp.getHeight(); px=clamp(px,0,bw); py=clamp(py,0,bh);
    float sx=px>=ax?1:-1, sy=py>=ay?1:-1; float w=Math.abs(px-ax), h=Math.abs(py-ay);
    if(aspect>0) h=w/aspect;
    float maxW=sx>0?bw-ax:ax, maxH=sy>0?bh-ay:ay;
    if(w>maxW){ w=maxW; if(aspect>0) h=w/aspect; }
    if(h>maxH){ h=maxH; if(aspect>0) w=h*aspect; }
    float min=40; if(w<min||h<min) return;
    float x2=ax+sx*w, y2=ay+sy*h; crop.set(Math.min(ax,x2),Math.min(ay,y2),Math.max(ax,x2),Math.max(ay,y2)); }

  /** a>0 fixes the ratio (and resets the crop to the largest such rectangle); a==0 = free. */
  void setAspect(float a){
    aspect=a; if(a<=0||bmp==null){ invalidate(); return; }
    float bw=bmp.getWidth(), bh=bmp.getHeight(); float w=bw, h=w/a; if(h>bh){ h=bh; w=h*a; }
    crop.set((bw-w)/2f,(bh-h)/2f,(bw+w)/2f,(bh+h)/2f); invalidate(); }

  TextItem addText(String s,int color,float size){
    TextItem t=new TextItem(); t.s=s; t.color=color; t.size=size; t.x=crop.centerX(); t.y=crop.centerY(); texts.add(t); invalidate(); return t; }
  void remove(TextItem t){ texts.remove(t); invalidate(); }

  /** Final picture: the cropped area with the text labels burned in. */
  Bitmap render(){
    int l=Math.round(clamp(crop.left,0,bmp.getWidth()-1)), t=Math.round(clamp(crop.top,0,bmp.getHeight()-1));
    int w=Math.max(1,Math.min(Math.round(crop.width()),bmp.getWidth()-l)), h=Math.max(1,Math.min(Math.round(crop.height()),bmp.getHeight()-t));
    Bitmap out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888); Canvas c=new Canvas(out);
    c.translate(-l,-t); c.drawBitmap(bmp,0,0,bp); drawTexts(c); return out; }
}
