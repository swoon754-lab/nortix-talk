package com.mnm.app;
import android.annotation.SuppressLint;
import android.bluetooth.*;
import android.content.*;
import org.json.JSONObject;
import java.io.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/** Flood-routing mesh over Bluetooth RFCOMM + Wi-Fi Direct sockets. Packets are already end-to-end encrypted. */
@SuppressLint("MissingPermission")
public class Mesh {
  static final UUID U=UUID.fromString("6f1d2c3a-5b7e-4a90-8c11-9d2e4f6a7b80");
  static class Conn { PrintWriter w; boolean lan; }
  static final List<Conn> conns=new CopyOnWriteArrayList<>();
  static final Set<String> active=Collections.synchronizedSet(new HashSet<String>());
  static final Set<String> seen=Collections.newSetFromMap(Collections.synchronizedMap(new LinkedHashMap<String,Boolean>(){
    protected boolean removeEldestEntry(Map.Entry<String,Boolean> e){ return size()>3000; } }));
  static boolean started; static volatile boolean enabled=true;

  static synchronized void start(Context c){
    LanMesh.start(c);
    if(started) return; started=true;
    startBt(c); WifiDirect.start(c);
  }

  static void attach(String key,InputStream in,OutputStream out,Closeable cl){
    active.add(key);
    final Conn k=new Conn(); k.lan=key.startsWith("lan:");
    try{ k.w=new PrintWriter(new OutputStreamWriter(out,"UTF-8"),true); }catch(Exception e){ active.remove(key); return; }
    conns.add(k);
    new Thread(() -> {
      try{ BufferedReader r=new BufferedReader(new InputStreamReader(in,"UTF-8")); String l;
        while((l=r.readLine())!=null) onPacket(l,k); }catch(Exception e){}
      conns.remove(k); active.remove(key); try{ cl.close(); }catch(Exception e){}
    }).start();
  }

  /** Empty keep-alive line on LAN links (ignored by the receiver); a link that stays silent is dropped by LanMesh. */
  static void ping(){ for(Conn k:conns) if(k.lan) synchronized(k){ k.w.println(); } }

  static void send(String to,String cipher){
    if(!enabled) return;
    try{
      String id=UUID.randomUUID().toString(); seen.add(id);
      flood(new JSONObject().put("p",id).put("to",to).put("ttl",8).put("b",cipher).toString(),null);
    }catch(Exception e){}
  }
  static void flood(String line,Conn except){
    for(Conn k:conns) if(k!=except) synchronized(k){ k.w.println(line); }
  }
  static void onPacket(String line,Conn from){
    try{
      JSONObject j=new JSONObject(line);
      if(!seen.add(j.getString("p"))) return;
      if(j.getString("to").equals(Store.id())){ Net.handle(j.getString("b")); return; }
      int ttl=j.getInt("ttl"); if(ttl<=0) return;
      flood(j.put("ttl",ttl-1).toString(),from);
    }catch(Exception e){}
  }

  static void startBt(Context c){
    final BluetoothAdapter a=BluetoothAdapter.getDefaultAdapter(); if(a==null) return;
    new Thread(() -> { try{
      BluetoothServerSocket ss=a.listenUsingInsecureRfcommWithServiceRecord("mNm",U);
      while(true){ BluetoothSocket s=ss.accept(); attach(s.getRemoteDevice().getAddress(),s.getInputStream(),s.getOutputStream(),s); }
    }catch(Exception e){} }).start();
    c.registerReceiver(new BroadcastReceiver(){ @Override public void onReceive(Context x,Intent i){
      BluetoothDevice d=i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE); if(d!=null) dial(a,d); } },
      new IntentFilter(BluetoothDevice.ACTION_FOUND));
    new Thread(() -> { while(true){ try{
      for(BluetoothDevice d:a.getBondedDevices()) dial(a,d);
      a.startDiscovery(); Thread.sleep(60000);
    }catch(Exception e){ try{ Thread.sleep(60000);}catch(Exception x){} } } }).start();
  }
  static void dial(final BluetoothAdapter a,final BluetoothDevice d){
    java.util.Set<String> pr=Store.p.getStringSet("partners",null);
    if(!enabled||(pr!=null&&!pr.isEmpty()&&!pr.contains(d.getAddress()))) return;
    final String ad=d.getAddress(); if(!active.add(ad)) return;
    new Thread(() -> { try{
      a.cancelDiscovery();
      BluetoothSocket s=d.createInsecureRfcommSocketToServiceRecord(U); s.connect();
      active.remove(ad); attach(ad,s.getInputStream(),s.getOutputStream(),s);
    }catch(Exception e){ active.remove(ad); } }).start();
  }
}
