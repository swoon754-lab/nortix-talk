package com.mnm.app;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Same Wi-Fi / Ethernet / own hotspot, NO internet needed: UDP beacons find other phones, TCP links are handed to Mesh
 *  (packets are already end-to-end encrypted). Only local-network addresses are ever accepted or dialled. */
public class LanMesh {
  static final int TCP=8989, UDP=8990, MAXLINE=8<<20, IDLE_MS=45000, HANDSHAKE_MS=6000, MAX_LINKS=24, MAX_HANDSHAKES=8;
  static final java.util.concurrent.atomic.AtomicInteger shaking=new java.util.concurrent.atomic.AtomicInteger();
  static final String ME=Long.toHexString(new SecureRandom().nextLong());
  static final Set<Network> nets=Collections.newSetFromMap(new ConcurrentHashMap<Network,Boolean>());
  static final Map<String,Integer> heard=new ConcurrentHashMap<>();
  static boolean started;

  static synchronized void start(Context c){
    if(started) return; started=true;
    try{
      ConnectivityManager cm=(ConnectivityManager)c.getSystemService(Context.CONNECTIVITY_SERVICE);
      int[] kinds={NetworkCapabilities.TRANSPORT_WIFI,NetworkCapabilities.TRANSPORT_ETHERNET};
      for(int t:kinds){
        NetworkRequest r=new NetworkRequest.Builder().addTransportType(t)
          .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build();       // a Wi-Fi without internet must match too
        cm.registerNetworkCallback(r,new ConnectivityManager.NetworkCallback(){
          @Override public void onAvailable(Network n){ nets.add(n); }
          @Override public void onLost(Network n){ nets.remove(n); }
        });
      }
    }catch(Exception e){}
    new Thread(LanMesh::serve,"lan-serve").start();
    new Thread(LanMesh::listen,"lan-listen").start();
    new Thread(LanMesh::beacon,"lan-beacon").start();
  }

  static void nap(long ms){ try{ Thread.sleep(ms); }catch(Exception e){} }

  /** Incoming links. The accept loop never blocks: every handshake runs on its own thread, and the number of links / half-open handshakes is capped. */
  static void serve(){
    for(;;){
      ServerSocket ss=null;
      try{
        ss=new ServerSocket(); ss.setReuseAddress(true); ss.bind(new InetSocketAddress(TCP),32);
        for(;;){
          final Socket s=ss.accept();
          String ip=s.getInetAddress().getHostAddress();
          if(!Mesh.enabled||!Net.lanHost(ip)||lanLinks()>=MAX_LINKS||shaking.get()>=MAX_HANDSHAKES||!Mesh.active.add("lan:"+ip)){ try{ s.close(); }catch(Exception e){} continue; }
          final String key="lan:"+ip;
          new Thread(() -> link(key,s,false),"lan-in").start();
        }
      }catch(Exception e){ if(ss!=null) try{ ss.close(); }catch(Exception x){} nap(5000); }
    }
  }
  static int lanLinks(){ int n=0; synchronized(Mesh.active){ for(String k:Mesh.active) if(k.startsWith("lan:")) n++; } return n; }

  /** Beacons from other phones: "mnm1 <their random id>". The phone with the smaller id dials; the other dials after 3 beacons without a link. */
  static void listen(){
    byte[] buf=new byte[128];
    for(;;){
      try{
        DatagramSocket d=new DatagramSocket(null);
        d.setReuseAddress(true); d.bind(new InetSocketAddress(UDP));
        for(;;){
          DatagramPacket p=new DatagramPacket(buf,buf.length); d.receive(p);
          String m=new String(p.getData(),0,p.getLength(),StandardCharsets.UTF_8);
          if(!Mesh.enabled||!m.startsWith("mnm1 ")) continue;
          String who=m.substring(5).trim(), ip=p.getAddress().getHostAddress();
          if(who.equals(ME)||!Net.lanHost(ip)) continue;
          if(Mesh.active.contains("lan:"+ip)){ heard.remove(ip); continue; }
          Integer n=heard.get(ip); n=n==null?1:n+1; heard.put(ip,n);
          if(ME.compareTo(who)<0||n>=3) dial(ip);
        }
      }catch(Exception e){ nap(5000); }
    }
  }

  static void dial(final String ip){
    final String key="lan:"+ip; if(!Mesh.active.add(key)) return;
    new Thread(() -> {
      Socket s=null;
      try{ s=connect(ip); heard.remove(ip); link(key,s,true); }
      catch(Exception e){ Mesh.active.remove(key); if(s!=null) try{ s.close(); }catch(Exception x){} }
    }).start();
  }

  /** Goes out through the Wi-Fi/Ethernet network itself, so it works even when mobile data is the default network. */
  static Socket connect(String ip) throws IOException {
    InetAddress a=InetAddress.getByName(ip);
    for(Network n:nets){
      Socket s=null;
      try{ s=n.getSocketFactory().createSocket(); s.setTcpNoDelay(true); s.connect(new InetSocketAddress(a,TCP),4000); return s; }
      catch(IOException e){ if(s!=null) try{ s.close(); }catch(Exception x){} }
    }
    Socket s=new Socket(); s.setTcpNoDelay(true); s.connect(new InetSocketAddress(a,TCP),4000); return s;
  }

  /** Secures the TCP connection (see SecureLink) and only then hands it to the mesh. Plain-text peers (older versions) are refused. */
  static void link(String key,Socket s,boolean initiator){
    shaking.incrementAndGet(); boolean counted=true;
    try{
      s.setTcpNoDelay(true);                                                  // small packets (call signalling, receipts) must not wait 40 ms for Nagle
      s.setKeepAlive(true);
      s.setSoTimeout(HANDSHAKE_MS);                                           // a peer that stalls during the handshake is dropped quickly
      SecureLink sl=SecureLink.open(s,initiator);
      s.setSoTimeout(IDLE_MS);                                                // a silent link (peer gone) is dropped after IDLE_MS
      shaking.decrementAndGet(); counted=false;
      Mesh.attach(key,new Capped(sl.in()),sl.out(),s);
    }catch(Exception e){ if(counted) shaking.decrementAndGet(); Mesh.active.remove(key); try{ s.close(); }catch(Exception x){} }
  }

  /** Announce myself every 5 s on every local network, and keep the links alive. */
  static void beacon(){
    byte[] msg=("mnm1 "+ME).getBytes(StandardCharsets.UTF_8);
    for(;;){
      try{
        if(Mesh.enabled){
          Mesh.ping();
          List<InetAddress> ts=targets();
          for(Network n:nets) send(msg,n,ts);
          send(msg,null,ts);                                                  // also covers the phone that hosts the hotspot
        }
      }catch(Exception e){}
      nap(5000);
    }
  }

  static List<InetAddress> targets(){
    List<InetAddress> l=new ArrayList<>();
    try{ l.add(InetAddress.getByAddress(new byte[]{-1,-1,-1,-1})); }catch(Exception e){}
    try{
      Enumeration<NetworkInterface> e=NetworkInterface.getNetworkInterfaces();
      while(e!=null&&e.hasMoreElements()){
        NetworkInterface i=e.nextElement();
        if(!i.isUp()||i.isLoopback()) continue;
        for(java.net.InterfaceAddress ia:i.getInterfaceAddresses()){
          InetAddress b=ia.getBroadcast();
          if(b!=null&&Net.lanHost(b.getHostAddress())&&!l.contains(b)) l.add(b);
        }
      }
    }catch(Exception e){}
    return l;
  }

  static void send(byte[] m,Network n,List<InetAddress> ts){
    DatagramSocket d=null;
    try{
      d=new DatagramSocket(); d.setBroadcast(true);
      if(n!=null) n.bindSocket(d);
      for(InetAddress t:ts){ try{ d.send(new DatagramPacket(m,m.length,t,UDP)); }catch(Exception e){} }
    }catch(Exception e){}
    finally{ if(d!=null) d.close(); }
  }

  /** A LAN port is reachable by anyone on the network, so one "line" may never grow without bound. */
  static class Capped extends FilterInputStream {
    int run;
    Capped(InputStream in){ super(in); }
    @Override public int read() throws IOException {
      int b=super.read();
      if(b>=0) count(b);
      return b;
    }
    @Override public int read(byte[] a,int o,int l) throws IOException {
      int n=super.read(a,o,l);
      for(int i=0;i<n;i++) count(a[o+i]);
      return n;
    }
    void count(int b) throws IOException {
      if(b=='\n') run=0; else if(++run>MAXLINE) throw new IOException("line too long");
    }
  }
}
