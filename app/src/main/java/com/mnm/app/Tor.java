package com.mnm.app;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import java.io.File;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
/**
 * Tor built into the app (Guardian Project tor-android, no Orbot needed). It runs in a SEPARATE process (TorHost, process ":tor"):
 * Tor is native code and if it ever crashes, only that process dies, the messenger keeps working and Tor is restarted by the system.
 * While "Route through Tor" is on, nothing is sent until Tor is ready (fail closed); messages wait in the outbox.
 * If the Tor process keeps dying (5 times in 10 minutes) it is given up on and Tor shows as "could not start".
 */
public class Tor {
  static volatile int port=0;               // local SOCKS port of the embedded Tor, 0 = not ready
  static volatile boolean bound, failed; static volatile long since=0;   // since = when the embedded Tor was last asked to start
  static Thread poller; static ServiceConnection conn;
  static int deaths; static long deathWin;

  static boolean isEmulator(){ String f=android.os.Build.FINGERPRINT==null?"":android.os.Build.FINGERPRINT; return f.startsWith("generic")||f.contains("emulator")||android.os.Build.PRODUCT.contains("sdk_gphone")||android.os.Build.MODEL.contains("Emulator"); }

  /** Starts the embedded Tor if the Tor switch is on. Safe to call many times, never throws. */
  static synchronized void ensure(Context c){
    try{
      if(c==null||Store.p==null) return;
      if(!(Store.b("tor",false)||Net.hasOnion()||Net.autoTorOn())) return;
      if(bound){ watch(); return; }
      if(failed&&deaths>=5) return;                       // gave up: the Tor process keeps dying on this phone
      if(isEmulator()){ failed=true; return; }
      final Context a=c.getApplicationContext(); failed=false;
      try{ new File(a.getFilesDir(),TorHost.FILE).delete(); }catch(Throwable e){}
      final Context ctx=a;
      conn=new ServiceConnection(){
        @Override public void onServiceConnected(ComponentName n,IBinder s){ watch(); }
        @Override public void onServiceDisconnected(ComponentName n){      // the :tor process died; the system restarts it
          port=0; since=System.currentTimeMillis(); long now=since;
          synchronized(Tor.class){ if(now-deathWin>600000){ deathWin=now; deaths=0; } deaths++;
            if(deaths>=5){ failed=true; bound=false; try{ ctx.unbindService(this); }catch(Throwable e){} } } }
        @Override public void onBindingDied(ComponentName n){ port=0; bound=false; failed=true; }
        @Override public void onNullBinding(ComponentName n){ failed=true; }
      };
      bound=a.bindService(new Intent(a,TorHost.class),conn,Context.BIND_AUTO_CREATE);
      if(!bound){ failed=true; try{ a.unbindService(conn); }catch(Throwable e){} } else { since=System.currentTimeMillis(); watch(); }
    }catch(Throwable e){ failed=true; bound=false; } }

  /** Reads the SOCKS port the Tor process publishes; keeps watching so a Tor restart (new port) is picked up. */
  static synchronized void watch(){
    if(poller!=null&&poller.isAlive()) return;
    poller=new Thread(() -> {
      while(bound){
        try{
          File f=new File(Store.ctx.getFilesDir(),TorHost.FILE); int p=0;
          if(f.exists()){ java.io.BufferedReader r=new java.io.BufferedReader(new java.io.FileReader(f)); try{ p=Integer.parseInt(r.readLine().trim()); } finally{ r.close(); } }
          if(p>0&&reach(InetAddress.getLoopbackAddress().getHostAddress(),p)){ if(port!=p){ port=p; Net.kick(); } } else if(port!=0) port=0;
        }catch(Throwable e){ port=0; }
        try{ Thread.sleep(1000); }catch(Throwable e){} }
    }); poller.setDaemon(true); poller.start(); }

  static boolean reach(String h,int p){
    Socket s=null; try{ s=new Socket(); s.connect(new InetSocketAddress(h,p),1200); return true; }catch(Exception e){ return false; } finally{ try{ if(s!=null) s.close(); }catch(Exception e){} } }

  /** Optional external SOCKS proxy typed in Settings (e.g. local Orbot port). Empty = use the built-in Tor. */
  static String external(){ return Store.s("proxy","").trim(); }
  /** Where connections must go while Tor is on, or null if Tor is not ready yet (then nothing may be sent). */
  static InetSocketAddress socks(){
    String ex=external();
    if(!ex.isEmpty()){ try{ String[] hp=ex.split(":"); return new InetSocketAddress(hp[0].trim(),Integer.parseInt(hp[1].trim())); }catch(Exception e){ return null; } }
    return port>0?new InetSocketAddress(InetAddress.getLoopbackAddress(),port):null; }
  /** Tor could not become ready within 90 s of starting (blocked network) or could not start at all. Only meaningful with the built-in Tor. */
  static boolean stuck(){ if(!external().isEmpty()) return false; return port==0&&(failed||(since>0&&System.currentTimeMillis()-since>90000)); }
  /** For the settings screen. Call off the UI thread. */
  static boolean up(){ try{ InetSocketAddress a=socks(); return a!=null&&reach(a.getHostString(),a.getPort()); }catch(Throwable e){ return false; } }
}
