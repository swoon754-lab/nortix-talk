package com.mnm.app;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import org.torproject.jni.TorService;
import java.io.File;
import java.io.FileOutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
/**
 * Runs in its own process (":tor", see AndroidManifest). The embedded Tor is native code; if it crashes, only this process dies and the messenger keeps running.
 * It binds the library's TorService (same process, so the local binder works), waits for the SOCKS port and writes it to files/tor.port.
 * The main process (Tor.java) reads that file. Do not touch Store or any other app class here: this process has no app state.
 */
public class TorHost extends Service {
  static final String FILE="tor.port";
  private volatile TorService svc; private volatile boolean run; private boolean bnd; private Thread poller;
  private final ServiceConnection conn=new ServiceConnection(){
    @Override public void onServiceConnected(ComponentName n,IBinder s){ try{ svc=((TorService.LocalBinder)s).getService(); }catch(Throwable e){ svc=null; } }
    @Override public void onServiceDisconnected(ComponentName n){ svc=null; }
  };
  @Override public IBinder onBind(Intent i){ return new android.os.Binder(); }
  @Override public void onCreate(){
    super.onCreate(); run=true;
    try{ new File(getFilesDir(),FILE).delete(); }catch(Throwable e){}
    try{ bnd=bindService(new Intent(this,TorService.class),conn,Context.BIND_AUTO_CREATE); }catch(Throwable e){ bnd=false; }
    poller=new Thread(() -> {
      int last=-1;
      while(run){
        int p=0;
        try{ TorService t=svc; if(t!=null){ p=t.getSocksPort(); if(p>0&&!open(p)) p=0; } }catch(Throwable e){ p=0; }
        if(p!=last){ last=p; write(p); }
        try{ Thread.sleep(1000); }catch(Throwable e){} }
    }); poller.setDaemon(true); poller.start();
  }
  @Override public int onStartCommand(Intent i,int f,int s){ return START_NOT_STICKY; }
  @Override public void onDestroy(){
    run=false;
    try{ if(bnd) unbindService(conn); }catch(Throwable e){}
    try{ new File(getFilesDir(),FILE).delete(); }catch(Throwable e){}
    super.onDestroy(); }
  static boolean open(int p){ Socket s=null; try{ s=new Socket(); s.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(),p),1200); return true; }catch(Throwable e){ return false; } finally{ try{ if(s!=null) s.close(); }catch(Throwable e){} } }
  private void write(int p){
    try{ File f=new File(getFilesDir(),FILE);
      if(p<=0){ f.delete(); return; }
      File t=new File(getFilesDir(),FILE+".tmp"); FileOutputStream o=new FileOutputStream(t); o.write(String.valueOf(p).getBytes("UTF-8")); o.close(); t.renameTo(f);
    }catch(Throwable e){} }
}
