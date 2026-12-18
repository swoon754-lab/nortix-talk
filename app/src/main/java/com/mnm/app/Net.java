package com.mnm.app;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.UUID;
public class Net {
  interface L { void changed(String chat); }
  static volatile L listener; static volatile String openChat;
  static volatile boolean connected; static volatile int gen; static boolean started;
  static volatile HttpURLConnection offConn;
  static final java.util.Set<HttpURLConnection> live=java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<HttpURLConnection,Boolean>());
  static final java.util.Set<String> up=java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String,Boolean>());
  static final java.util.concurrent.ConcurrentHashMap<String,Thread> rx=new java.util.concurrent.ConcurrentHashMap<>();
  static final java.util.concurrent.atomic.AtomicBoolean flushing=new java.util.concurrent.atomic.AtomicBoolean();
  static final int MAXG=7, MAXF=16*1024*1024, MAXTXT=700;

  /** Servers from Settings (comma or space separated, at most 8). The first is the primary. Messages are sent to all of them and received from all of them,
   *  so one blocked or dead server does not cut anybody off. Duplicates are dropped by message id. */
  static final int MAXS=8;
  static int tick;
  /** Smoothed round-trip time per server (ms). Fast servers are tried first for uploads and the hedged requests. */
  static final java.util.concurrent.ConcurrentHashMap<String,Long> lat=new java.util.concurrent.ConcurrentHashMap<>();
  static void seen(String u,long ms){ String h=hostKey(u); Long o=lat.get(h); lat.put(h,o==null?ms:(o*2+ms)/3); }
  static java.util.List<String> ranked(){
    java.util.List<String> l=new java.util.ArrayList<>(servers());
    java.util.Collections.sort(l,(a,b)->{ Long x=lat.get(hostKey(a)),y=lat.get(hostKey(b)); return Long.compare(x==null?5000:x,y==null?5000:y); });
    return l; }
  /** Opens TLS connections to every server in the background (DNS + handshake done before the first message, so the first send is not slow). */
  static void warm(){
    for(final String sv:servers()) new Thread(() -> { try{
      long t0=System.currentTimeMillis(); HttpURLConnection c=open(sv+"/v1/health"); c.setConnectTimeout(ct(sv,6000)); c.setReadTimeout(rt(sv,6000));
      c.getResponseCode(); try{ c.getInputStream().close(); }catch(Exception e){} seen(sv,System.currentTimeMillis()-t0);
    }catch(Exception e){} }).start(); }
  /** Public ntfy servers (official list at docs.ntfy.sh/integrations; only ntfy.sh is run by the ntfy project, the rest by the community). Messages are end-to-end
   *  encrypted, so an operator sees only the recipient topic, time and size. Two people need at least one server in common. */
  static final String DEF="https://ntfy.sh, https://ntfy.tedomum.fr, https://ntfy.jae.fi, https://ntfy.adminforge.de, https://ntfy.envs.net, https://ntfy.mzte.de, https://ntfy.hostux.net, https://ntfy.fossman.de";
  static java.util.List<String> servers(){
    if(!Store.b("srv_all",false)){ Store.pb("srv_all",true);        // one-time upgrade: whoever still has the old single default gets the full list
      if(Store.s("server","https://ntfy.sh").trim().equals("https://ntfy.sh")) Store.ps("server",DEF); }
    java.util.List<String> l=new java.util.ArrayList<>();
    for(String x:Store.s("server",DEF).split("[,\\s]+")){
      x=x.trim(); while(x.endsWith("/")) x=x.substring(0,x.length()-1);
      if(x.startsWith("http")&&!l.contains(x)&&l.size()<MAXS) l.add(x); }
    if(l.isEmpty()) l.add("https://ntfy.sh");
    return l; }
  // ---------- calls: only inside one local network (same Wi-Fi / hotspot / Ethernet). No STUN, no TURN, no public IP ever leaves the phone. ----------
  /** True for addresses of a local network only: 10/8, 172.16/12, 192.168/16, 169.254/16, fe80::/10, fc00::/7 (and mDNS ".local" names). */
  static boolean lanHost(String h){
    if(h==null) return false; h=h.trim().toLowerCase(java.util.Locale.US);
    if(h.endsWith(".local")) return true;
    if(h.indexOf(':')>=0){ int z=h.indexOf('%'); if(z>0) h=h.substring(0,z); return h.startsWith("fe8")||h.startsWith("fe9")||h.startsWith("fea")||h.startsWith("feb")||h.startsWith("fc")||h.startsWith("fd"); }
    String[] p=h.split("\\."); if(p.length!=4) return false;
    try{ int a=Integer.parseInt(p[0]), b=Integer.parseInt(p[1]);
      return a==10||(a==172&&b>=16&&b<=31)||(a==192&&b==168)||(a==169&&b==254); }catch(Exception e){ return false; } }
  /** A WebRTC candidate line is acceptable for a call only if it is a plain host candidate on a local-network address. */
  static boolean lanCandidate(String sdp){
    if(sdp==null) return false; if(worldCalls()) return sdp.startsWith("candidate:")||sdp.startsWith("a=candidate:");
    String[] p=sdp.trim().split("\\s+");
    if(p.length<8||!"typ".equals(p[6])||!"host".equals(p[7])) return false;
    return lanHost(p[4]); }
  /** True while this phone is on a local network (Wi-Fi, Ethernet, or sharing its own hotspot). Mobile data alone is not a local network. */
  static boolean onLan(){
    try{
      android.net.ConnectivityManager cm=(android.net.ConnectivityManager)Store.ctx.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
      for(android.net.Network n:cm.getAllNetworks()){
        android.net.NetworkCapabilities nc=cm.getNetworkCapabilities(n); if(nc==null) continue;
        if(!(nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)||nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET))) continue;
        android.net.LinkProperties lp=cm.getLinkProperties(n); if(lp==null) continue;
        for(android.net.LinkAddress la:lp.getLinkAddresses()) if(lanHost(la.getAddress().getHostAddress())) return true; }
      java.util.Enumeration<NetworkInterface> e=NetworkInterface.getNetworkInterfaces();           // hotspot host: its own access-point interface
      while(e!=null&&e.hasMoreElements()){ NetworkInterface i=e.nextElement(); String nm=i.getName();
        if(!i.isUp()||i.isLoopback()||!(nm.startsWith("ap")||nm.startsWith("swlan")||nm.startsWith("wlan")||nm.startsWith("eth"))) continue;
        java.util.Enumeration<InetAddress> a=i.getInetAddresses(); while(a.hasMoreElements()){ InetAddress x=a.nextElement(); if(!x.isLoopbackAddress()&&lanHost(x.getHostAddress())) return true; } }
    }catch(Exception e){}
    return false; }
  // ---------- worldwide calls (opt-in) ----------
  /** Worldwide calls switch. Off = calls stay inside one local network, no public IP is ever looked up or shared. */
  /** Built-in relay shipped with the app (like Session does): one server per line, same format as in settings. Put YOUR coturn here before building, e.g. "turn:turn.example.org:3478 user pass". */
  static String ip4(int a,int b,int c,int d){
    try{ return InetAddress.getByAddress(new byte[]{(byte)a,(byte)b,(byte)c,(byte)d}).getHostAddress(); }catch(Exception e){ return ""; } }
  static String defaultIce(){
    String h=ip4(217,196,165,51);
    return h.isEmpty()?"":"turn:"+h+":3478?transport=udp lockq a44a56c537e3bfeb3e028b76\nturn:"+h+":3478?transport=tcp lockq a44a56c537e3bfeb3e028b76"; }
  static boolean worldCalls(){ return Store.b("wcalls",true); }
  /** "Relay only": all media goes through my TURN server, the other side never sees my IP (needs a TURN server in the list). */
  static boolean relayOnly(){ return Store.b("wrelay",false); }
  /** A call may start/ring if I am in a local network, or worldwide calls are on and I have internet. */
  static boolean callsOk(){ return onLan()||(worldCalls()&&online()); }
  /** One server per line: stun:host:port | turn:host:port?transport=udp user pass  (user/pass optional, separated by spaces). Empty list = public STUN default. */
  static java.util.List<org.webrtc.PeerConnection.IceServer> iceServers(){
    java.util.List<org.webrtc.PeerConnection.IceServer> out=new java.util.ArrayList<>();
    for(String line:(defaultIce()+"\n"+Store.s("wice","")).split("\\n")){
      String[] p=line.trim().split("\\s+"); if(p.length==0||p[0].isEmpty()) continue;
      if(!(p[0].startsWith("stun:")||p[0].startsWith("stuns:")||p[0].startsWith("turn:")||p[0].startsWith("turns:"))) continue;
      org.webrtc.PeerConnection.IceServer.Builder b=org.webrtc.PeerConnection.IceServer.builder(p[0]);
      if(p.length>=3) b.setUsername(p[1]).setPassword(p[2]);
      out.add(b.createIceServer()); }
    if(!relayOnly()){   // public STUN as a fallback next to the user's own servers
      out.add(org.webrtc.PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer());
      out.add(org.webrtc.PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer());
      for(String s:new String[]{"stun:stun1.l.google.com:19302","stun:stun2.l.google.com:19302","stun:stun3.l.google.com:19302","stun:stun4.l.google.com:19302","stun:stun.nextcloud.com:443","stun:stun.sipgate.net:3478","stun:stun.stunprotocol.org:3478","stun:stun.services.mozilla.com:3478"})
        out.add(org.webrtc.PeerConnection.IceServer.builder(s).createIceServer()); }
    return out; }
  static String base(){ return servers().get(0); }
  static boolean isOnion(String u){ try{ String h=new URL(u).getHost(); return h!=null&&h.endsWith(".onion"); }catch(Exception e){ return false; } }
  static boolean hasOnion(){ for(String s:servers()) if(isOnion(s)) return true; return false; }
  /** Onion services need longer timeouts (rendezvous circuit). */
  static int ct(String u,int d){ return isOnion(u)?Math.max(d,60000):d; }
  static int rt(String u,int d){ return isOnion(u)?Math.max(d,60000):d; }
  /** True if the file URL points to one of my configured servers (protects against links to arbitrary hosts). */
  static boolean ownHost(String u){ for(String s:servers()) if(u.startsWith(s+"/file/")) return true; return false; }
  static String url(String id){ return base()+"/mnm-"+id; }
  // ---------- automatic route choice (works where ntfy.sh or Tor is blocked) ----------
  static final java.util.concurrent.ConcurrentHashMap<String,Integer> dfail=new java.util.concurrent.ConcurrentHashMap<>();
  static final java.util.concurrent.ConcurrentHashMap<String,Long> torUntil=new java.util.concurrent.ConcurrentHashMap<>();
  static String hostKey(String u){ try{ String h=new URL(u).getHost(); return h==null?u:h; }catch(Exception e){ return u; } }
  static boolean online(){
    try{ android.net.ConnectivityManager cm=(android.net.ConnectivityManager)Store.ctx.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
      android.net.Network n=cm.getActiveNetwork(); if(n==null) return false;
      android.net.NetworkCapabilities nc=cm.getNetworkCapabilities(n); return nc!=null&&nc.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }catch(Exception e){ return true; } }
  /** True while at least one server is being reached through Tor automatically (because a direct connection to it keeps failing). */
  static boolean autoTorOn(){ long n=System.currentTimeMillis(); for(Long t:torUntil.values()) if(t>n) return true; return false; }
  /** Should this URL go through Tor right now? Tor switch / .onion: yes. Tor switch off: only if direct access to this host is blocked (auto, on by default).
   *  Tor switch on but Tor cannot start (blocked): only if the user allowed "send directly if Tor is blocked" (off by default, it exposes the IP to the server). */
  static boolean viaTor(String u){
    if(isOnion(u)) return true;
    if(Store.b("tor",false)) return !(Store.b("tor_fallback",false)&&Tor.stuck());
    Long t=torUntil.get(hostKey(u)); return t!=null&&t>System.currentTimeMillis()&&Store.b("autotor",true); }
  /** A direct (non-Tor) attempt to this server failed while the phone is online. Three in a row: use Tor for this server for 15 minutes, then try direct again. */
  static void directFailed(String u){
    try{
      if(!Store.b("autotor",true)||Store.b("tor",false)||viaTor(u)||!online()) return;
      String h=hostKey(u); int n=dfail.merge(h,1,Integer::sum);
      if(n>=3){ dfail.put(h,0); torUntil.put(h,System.currentTimeMillis()+15*60*1000L); Tor.ensure(Store.ctx); }
    }catch(Exception e){} }
  static void directOk(String u){ dfail.remove(hostKey(u)); }

  /** Opens a connection, through Tor (built-in, or an external SOCKS proxy) if enabled. If Tor is on but not ready, nothing is sent (fail closed). */
  static HttpURLConnection open(String u) throws IOException {
    URL url=new URL(u);
    if(viaTor(u)){                  // a .onion address can only be reached through Tor, whatever the Tor switch says
      Tor.ensure(Store.ctx);
      InetSocketAddress sa=Tor.socks(); if(sa==null) throw new IOException("tor not ready");
      if(isOnion(u)&&"http".equalsIgnoreCase(url.getProtocol())) return new OnionConn(url,sa);
      return (HttpURLConnection)url.openConnection(new Proxy(Proxy.Type.SOCKS,sa)); }
    return (HttpURLConnection)url.openConnection(); }

  /** Drops the current streams so the receive loops reconnect right away (network changed, settings changed). */
  static void kick(){ gen++; try{ for(HttpURLConnection c:live) c.disconnect(); HttpURLConnection c=offConn; if(c!=null) c.disconnect(); }catch(Exception e){}
    if(started){ superviseRx(); warm(); } }

  static synchronized void start(){
    if(started) return; started=true;
    System.setProperty("http.keepAlive","true"); System.setProperty("http.maxConnections","24");
    superviseRx(); warm();
    new Thread(() -> { while(true){
      try{ Thread.sleep(4000);
        if(++tick%4==0){ checkRotation(); dirTick(); peopleTick(); }
        if(tick%4==0&&Store.purgeAll()) ping(openChat==null?"":openChat);
        superviseRx();
        flush();
      }catch(Exception e){}
    }}).start();
    if(Official.enabled()) startOfficial();
  }

  /** Starts one receive loop per configured server (and restarts dead ones). Loops of servers that were removed from Settings stop by themselves. */
  static synchronized void superviseRx(){
    for(final String sv:servers()){
      Thread t=rx.get(sv); if(t!=null&&t.isAlive()) continue;
      t=new Thread(() -> recv(sv)); rx.put(sv,t); t.start(); } }

  static void recv(final String sv){
    int fails=0;
    while(servers().contains(sv)){
      int my=gen; HttpURLConnection c=null;
      final String key=sv.equals(base())?"since":"since_"+Integer.toHexString(sv.hashCode());
      try{
        long since=Store.p.getLong(key,System.currentTimeMillis()/1000-172800);
        c=open(sv+"/mnm-"+Store.id()+"/json?since="+since); live.add(c);
        c.setConnectTimeout(ct(sv,20000)); c.setReadTimeout(rt(sv,90000));
        BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"));
        up.add(sv); connected=true; fails=0; directOk(sv); String line;
        while((line=r.readLine())!=null && my==gen){
          JSONObject o=new JSONObject(line);
          if("message".equals(o.optString("event"))){
            handle(o.optString("message"));
            Store.p.edit().putLong(key,o.optLong("time",since)).apply();
          }
        }
      }catch(Exception e){ if(!up.contains(sv)) directFailed(sv); }
      if(c!=null){ live.remove(c); try{ c.disconnect(); }catch(Exception e){} }
      up.remove(sv); connected=!up.isEmpty();
      fails=Math.min(fails+1,6);
      try{ Thread.sleep(Math.min(30000L,250L<<fails)); }catch(Exception x){}
    }
    rx.remove(sv,Thread.currentThread()); }

  /** Sends everything waiting in the outbox. Called every 15 s and right when a network comes back (Wi-Fi <-> mobile data switch). */
  static void flush(){
    if(!flushing.compareAndSet(false,true)) return;
    try{
      JSONArray a=Store.outbox();
      for(int i=0;i<a.length();i++){ JSONObject o=a.getJSONObject(i); if(httpPost(o.getString("p"),o.getString("c"))) Store.removeOut(o.getString("c")); }
    }catch(Exception e){} finally{ flushing.set(false); } }

  // ---------- official channel: public, signed posts ----------
  static void startOfficial(){
    new Thread(() -> { int fails=0; while(true){
      int my=gen;
      try{
        long since=Store.p.getLong("osince",System.currentTimeMillis()/1000-43200);
        HttpURLConnection c=open(Official.url()+"/json?since="+since); offConn=c;
        c.setConnectTimeout(20000); c.setReadTimeout(90000);
        BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"));
        fails=0; String line;
        while((line=r.readLine())!=null && my==gen){
          JSONObject o=new JSONObject(line);
          if("message".equals(o.optString("event"))){
            handleOfficial(o.optString("message"));
            Store.p.edit().putLong("osince",o.optLong("time",since)).apply();
          }
        }
        c.disconnect();
      }catch(Exception e){}
      offConn=null; fails=Math.min(fails+1,6);
      try{ Thread.sleep(Math.min(60000L,2000L<<fails)); }catch(Exception x){}
    }}).start(); }

  static void handleOfficial(String msg){
    try{
      JSONObject j=Official.unpack(msg); String t=j.getString("t"); boolean own=Official.isOwner();
      if(t.equals("p")){
        long ts=Math.min(j.optLong("ts",System.currentTimeMillis()),System.currentTimeMillis());
        JSONObject m=new JSONObject().put("id",j.getString("id")).put("out",own).put("text",j.optString("text")).put("reply","").put("ts",ts);
        if(own) m.put("st",1);
        if(j.has("k")) m.put("k","img").put("fn",j.optString("fn")).put("sz",j.optLong("sz")).put("u",j.optString("u")).put("h",j.optString("h"));
        if(!Store.addMsg(Official.ID,m)) return;
        if(!own){ note(Official.ID); if(m.has("k")) fetchOfficial(m); }
      } else if(t.equals("e")){
        if(!Store.editMsg(Official.ID,j.getString("ref"),j.optString("text"),Official.ID)) return;
      } else if(t.equals("x")){
        if(!Store.deleteMsg(Official.ID,j.getString("ref"),Official.ID)) return;
      } else return;
      ping(Official.ID);
    }catch(Exception e){} }

  static boolean postTo(String u,String body){
    try{
      HttpURLConnection c=open(u);
      c.setConnectTimeout(ct(u,7000)); c.setReadTimeout(rt(u,12000)); c.setRequestMethod("POST"); c.setDoOutput(true);
      long t0=System.currentTimeMillis(); byte[] bb=body.getBytes("UTF-8"); c.setFixedLengthStreamingMode(bb.length);
      OutputStream o=c.getOutputStream(); o.write(bb); o.close();
      int r=c.getResponseCode(); try{ c.getInputStream().close(); }catch(Exception e){} directOk(u); if(r>=200&&r<300) seen(u,System.currentTimeMillis()-t0); return r>=200&&r<300;
    }catch(Exception e){ directFailed(u); return false; } }
  /** Sends to all servers at the same time and returns as soon as ONE of them has accepted the message (the slow ones finish in the background),
   *  so the speed is that of the fastest server in the world, not of the slowest. */
  static boolean httpPost(String peer,final String wire){
    if(peer.equals("@official")) return postTo(Official.url(),wire);
    java.util.List<String> sv=ranked();
    if(sv.size()==1) return postTo(sv.get(0)+"/mnm-"+peer,wire);
    final java.util.concurrent.atomic.AtomicBoolean ok=new java.util.concurrent.atomic.AtomicBoolean();
    final java.util.concurrent.CountDownLatch done=new java.util.concurrent.CountDownLatch(1);
    final java.util.concurrent.atomic.AtomicInteger left=new java.util.concurrent.atomic.AtomicInteger(sv.size());
    for(String s:sv){ final String u=s+"/mnm-"+peer; new Thread(() -> {
      if(postTo(u,wire)){ ok.set(true); done.countDown(); }
      if(left.decrementAndGet()==0) done.countDown(); }).start(); }
    try{ done.await(30,java.util.concurrent.TimeUnit.SECONDS); }catch(InterruptedException e){}
    return ok.get(); }

  static void publishOfficial(JSONObject pl) throws Exception {
    String body=Official.pack(pl); if(!postTo(Official.url(),body)) Store.addOut("@official",body); }
  static void postOfficialText(String text) throws Exception {
    String id=UUID.randomUUID().toString(); long ts=System.currentTimeMillis();
    Store.addMsg(Official.ID,new JSONObject().put("id",id).put("out",true).put("text",text).put("reply","").put("ts",ts).put("st",1)); ping(Official.ID);
    publishOfficial(new JSONObject().put("t","p").put("id",id).put("text",text).put("ts",ts)); }
  static void sendOfficialText(final String text){
    new Thread(() -> { try{
      if(!Official.isOwner()) return;
      for(int i=0;i<text.length();i+=1800) postOfficialText(text.substring(i,Math.min(text.length(),i+1800)));
    }catch(Exception e){} }).start(); }
  static void sendOfficialOp(final String t,final String ref,final String text){
    new Thread(() -> { try{
      if(!Official.isOwner()) return;
      JSONObject o=new JSONObject().put("t",t).put("ref",ref); if(text!=null) o.put("text",text); publishOfficial(o);
    }catch(Exception e){} }).start(); }
  static void sendOfficialImage(final byte[] data,final String name){
    sendOfficialMedia("",data,name); }
  /** Publish a post with optional text and photo (like Telegram). Called from the chat activity. */
  static void sendOfficialMedia(final String text,final byte[] data,final String name){
    new Thread(() -> { try{
      if(!Official.isOwner()) return;
      if(data!=null&&data.length>MAXF) return;
      String id=UUID.randomUUID().toString(); long ts=System.currentTimeMillis(); String nm=trim(name,80);
      JSONObject m=new JSONObject().put("id",id).put("out",true).put("text",text).put("reply","").put("ts",ts).put("st",1);
      if(data!=null){ Store.writeMedia(id,data); m.put("k","img").put("fn",nm).put("sz",data.length).put("up",1); }
      Store.addMsg(Official.ID,m); ping(Official.ID);
      JSONObject pl=new JSONObject().put("t","p").put("id",id).put("text",text).put("ts",ts);
      if(data==null){ publishOfficial(pl); return; }
      try{
        String u=uploadTo(Official.url(),data,"p.jpg"); String h=Crypto.hex(MessageDigest.getInstance("SHA-256").digest(data),32);
        Store.mark(Official.ID,id,"up",0);
        pl.put("k","img").put("fn",nm).put("sz",data.length).put("u",u).put("h",h); publishOfficial(pl);
      }catch(Exception e){ Store.mark(Official.ID,id,"up",2); }
      ping(Official.ID);
    }catch(Exception e){} }).start(); }
  static void fetchOfficial(final JSONObject m){
    new Thread(() -> {
      try{
        String u=m.getString("u"); if(!u.startsWith(Official.SERVER+"/file/")) throw new IOException("host");
        byte[] d=download(u);
        if(!Crypto.hex(MessageDigest.getInstance("SHA-256").digest(d),32).equals(m.optString("h"))) throw new IOException("hash");
        Store.writeMedia(m.getString("id"),d);
      }catch(Exception e){ Store.mark(Official.ID,m.optString("id"),"dl",2); }
      ping(Official.ID); }).start(); }

  static void checkRotation(){ try{ if(Store.rotateIfNeeded()){ announce(); if(Store.findMode().equals("all")) publishMe(false); } }catch(Exception e){} }
  // ---------- public directory: owners of PUBLIC groups / channels announce them (signed) on a well-known topic, everybody can search it ----------
  static final String DIR_TOPIC="pubdir-v1";                 // posted to <server>/mnm-pubdir-v1 on every server (ntfy keeps messages ~12 h, so owners re-announce every 5 h)
  static final long DIR_EVERY=5*3600*1000L;
  /** Builds + signs the listing of one of MY public groups. del=true removes it from the directory. */
  static String dirWire(String gid,boolean del) throws Exception {
    JSONObject g=Store.group(gid);
    JSONObject b=new JSONObject().put("gid",gid).put("ts",System.currentTimeMillis()).put("owner",Store.id()).put("sp",Store.sp()).put("dh",Crypto.b64(Store.dhPub())).put("dt",Store.dhTs());
    if(del||g==null) b.put("del",1);
    else b.put("name",trim(g.optString("name"),40)).put("desc",trim(g.optString("desc",""),100)).put("type",g.optString("type")).put("on",trim(Store.name(),20))
      .put("mc",g.optJSONArray("members")==null?0:g.optJSONArray("members").length());
    String inner=b.toString();
    byte[] sig=Crypto.sign(Store.signPriv(),Crypto.cat(Crypto.u8("mnm2-dir|"),Crypto.u8(inner)));
    return new JSONObject().put("b",inner).put("s",Crypto.b64(sig)).toString(); }
  static void publishDir(final String gid,final boolean del){
    new Thread(() -> { try{
      JSONObject g=Store.group(gid); if(g==null&&!del) return; if(g!=null&&!g.optString("owner").equals(Store.id())) return;
      String wire=dirWire(gid,del||!Store.isPub(gid));
      if(!httpPost(DIR_TOPIC,wire)) Store.addOut(DIR_TOPIC,wire);
    }catch(Exception e){} }).start(); }
  /** Every 5 h: announce all my public groups again so that they stay in the servers' cache. */
  static void dirTick(){
    try{
      long now=System.currentTimeMillis(); if(now-Store.p.getLong("dirlast",0)<DIR_EVERY) return;
      boolean any=false; Iterator<String> it=Store.groups().keys();
      while(it.hasNext()){ String gid=it.next(); JSONObject g=Store.group(gid);
        if(g!=null&&g.optBoolean("pub")&&g.optString("owner").equals(Store.id())){ publishDir(gid,false); any=true; } }
      Store.p.edit().putLong("dirlast",any?now:now-DIR_EVERY+600000L).apply();
    }catch(Exception e){} }
  /** Verifies one directory message. Returns the listing, or null when forged / malformed. */
  static JSONObject dirParse(String msg){
    try{
      JSONObject env=new JSONObject(msg); String inner=env.getString("b"); JSONObject b=new JSONObject(inner);
      byte[] sp=Crypto.unb64(b.getString("sp")); String owner=b.getString("owner");
      if(!Crypto.idOf(sp).equals(owner)) return null;
      if(!Crypto.verify(Crypto.pubFrom(sp),Crypto.cat(Crypto.u8("mnm2-dir|"),Crypto.u8(inner)),Crypto.unb64(env.getString("s")))) return null;
      String gid=b.getString("gid"); if(!gid.matches("g[0-9a-f]{16}")) return null;
      long ts=b.optLong("ts"); if(ts>System.currentTimeMillis()+86400000L) return null;
      if(b.optInt("del")!=1){ String ty=b.optString("type"); if(!ty.equals("g")&&!ty.equals("c")) return null; if(b.optString("name").trim().isEmpty()) return null; }
      return b;
    }catch(Exception e){ return null; } }
  /** Downloads the directory from every server (in parallel), merges it into the local cache (newest entry per group wins, "del" removes) and returns the cache. */
  static JSONObject dirRefresh(){
    final java.util.List<JSONObject> got=Collections.synchronizedList(new java.util.ArrayList<JSONObject>());
    java.util.List<Thread> th=new java.util.ArrayList<>();
    for(final String sv:servers()){
      Thread t=new Thread(() -> { try{
        HttpURLConnection c=open(sv+"/mnm-"+DIR_TOPIC+"/json?poll=1&since=all"); c.setConnectTimeout(ct(sv,10000)); c.setReadTimeout(rt(sv,20000));
        BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8")); String line; int n=0;
        while((line=r.readLine())!=null&&n++<5000){
          JSONObject o=new JSONObject(line); if(!"message".equals(o.optString("event"))) continue;
          JSONObject b=dirParse(o.optString("message")); if(b!=null) got.add(b); }
        c.disconnect();
      }catch(Exception e){} }); th.add(t); t.start(); }
    for(Thread t:th) try{ t.join(25000); }catch(InterruptedException e){}
    JSONObject d=Store.dir();
    try{
      synchronized(got){ for(JSONObject b:got){
        String gid=b.getString("gid"); JSONObject old=d.optJSONObject(gid);
        if(old!=null){ if(old.optLong("ts")>=b.optLong("ts")) continue; if(!old.optString("owner").equals(b.getString("owner"))) continue; }   // only the first owner who announced a gid may change it
        if(b.optInt("del")==1) d.remove(gid); else d.put(gid,b); } }
      long now=System.currentTimeMillis(); Iterator<String> it=d.keys(); java.util.List<String> dead=new java.util.ArrayList<>();
      while(it.hasNext()){ String k=it.next(); if(now-d.getJSONObject(k).optLong("ts")>3*86400000L) dead.add(k); }     // not re-announced for 3 days: owner is gone
      for(String k:dead) d.remove(k);
      Store.putDir(d);
    }catch(Exception e){}
    return d; }
  /** Join a public group / channel found in the search: the owner adds me and sends the invite. */
  static void joinPublic(JSONObject e){
    try{
      String owner=e.getString("owner"); if(owner.equals(Store.id())) return;
      if(Store.isBanned(e.getString("gid"),Store.id())) return;
      Store.learn(owner,e.getString("sp"),e.getString("dh"),e.optLong("dt",0),e.optString("on","")); Store.pair(owner);
      post(owner,new JSONObject().put("t","g_join").put("gid",e.getString("gid")));
    }catch(Exception x){} }

  // ---------- people directory: search by ID. Only people who chose "Everybody" publish a signed card (id, keys, name, about) on a well-known topic ----------
  static final String PEOPLE_TOPIC="people-v1";
  static String peopleWire(boolean del) throws Exception {
    JSONObject b=new JSONObject().put("id",Store.id()).put("ts",System.currentTimeMillis()).put("sp",Store.sp()).put("dh",Crypto.b64(Store.dhPub())).put("dt",Store.dhTs());
    if(del) b.put("del",1); else b.put("n",trim(Store.name(),40)).put("bio",trim(Store.bio(),Store.BIO_MAX));
    String inner=b.toString();
    byte[] sig=Crypto.sign(Store.signPriv(),Crypto.cat(Crypto.u8("mnm2-ppl|"),Crypto.u8(inner)));
    return new JSONObject().put("b",inner).put("s",Crypto.b64(sig)).toString(); }
  /** Publishes (or withdraws, del=true) my card. Called when the setting, my name or my about text changes, and every 5 h. */
  static void publishMe(final boolean del){
    new Thread(() -> { try{
      String wire=peopleWire(del);
      if(!httpPost(PEOPLE_TOPIC,wire)) Store.addOut(PEOPLE_TOPIC,wire);
      if(!del) Store.p.edit().putLong("pplast",System.currentTimeMillis()).apply();
    }catch(Exception e){} }).start(); }
  static void peopleTick(){
    try{ if(!Store.findMode().equals("all")) return;
      if(System.currentTimeMillis()-Store.p.getLong("pplast",0)<DIR_EVERY) return;
      Store.p.edit().putLong("pplast",System.currentTimeMillis()).apply(); publishMe(false);
    }catch(Exception e){} }
  static JSONObject peopleParse(String msg){
    try{
      JSONObject env=new JSONObject(msg); String inner=env.getString("b"); JSONObject b=new JSONObject(inner);
      byte[] sp=Crypto.unb64(b.getString("sp")); String id=b.getString("id");
      if(!Crypto.idOf(sp).equals(id)) return null;
      if(!Crypto.verify(Crypto.pubFrom(sp),Crypto.cat(Crypto.u8("mnm2-ppl|"),Crypto.u8(inner)),Crypto.unb64(env.getString("s")))) return null;
      if(b.optLong("ts")>System.currentTimeMillis()+86400000L) return null;
      if(b.optInt("del")!=1) Crypto.pubFrom(Crypto.unb64(b.getString("dh")));
      return b;
    }catch(Exception e){ return null; } }
  /** Downloads the people directory from every server, merges it into the local cache (newest card per ID wins, "del" removes) and returns the cache. */
  static JSONObject peopleRefresh(){
    final java.util.List<JSONObject> got=Collections.synchronizedList(new java.util.ArrayList<JSONObject>());
    java.util.List<Thread> th=new java.util.ArrayList<>();
    for(final String sv:servers()){
      Thread t=new Thread(() -> { try{
        HttpURLConnection c=open(sv+"/mnm-"+PEOPLE_TOPIC+"/json?poll=1&since=all"); c.setConnectTimeout(ct(sv,10000)); c.setReadTimeout(rt(sv,20000));
        BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8")); String line; int n=0;
        while((line=r.readLine())!=null&&n++<5000){
          JSONObject o=new JSONObject(line); if(!"message".equals(o.optString("event"))) continue;
          JSONObject b=peopleParse(o.optString("message")); if(b!=null) got.add(b); }
        c.disconnect();
      }catch(Exception e){} }); th.add(t); t.start(); }
    for(Thread t:th) try{ t.join(25000); }catch(InterruptedException e){}
    JSONObject d=Store.people();
    try{
      synchronized(got){ for(JSONObject b:got){
        String id=b.getString("id"); JSONObject old=d.optJSONObject(id);
        if(old!=null&&old.optLong("ts")>=b.optLong("ts")) continue;
        if(b.optInt("del")==1) d.remove(id); else d.put(id,b); } }
      long now=System.currentTimeMillis(); Iterator<String> it=d.keys(); java.util.List<String> dead=new java.util.ArrayList<>();
      while(it.hasNext()){ String k=it.next(); if(now-d.getJSONObject(k).optLong("ts")>3*86400000L) dead.add(k); }     // not re-announced for 3 days: gone
      for(String k:dead) d.remove(k);
      Store.putPeople(d);
    }catch(Exception e){}
    return d; }

  static void announce(){
    Iterator<String> it=Store.contacts().keys();
    while(it.hasNext()){ try{ post(it.next(),new JSONObject().put("t","k")); }catch(Exception e){} } }

  // ---------- signed + encrypted envelope (Double Ratchet, see Ratchet.java) ----------
  /** Old per-message format (v2) is still READ, but only from contacts that have not yet sent me a ratchet message (migration). Set false to refuse it completely. */
  static final boolean ACCEPT_LEGACY=true;
  static final int PAD=256;

  /** Signs the payload with my identity key, then encrypts it in the Double Ratchet session with `rid`. `rdh` is only needed to open the very first session. */
  static String pack(String rid,byte[] rdh,JSONObject pl) throws Exception {
    String inner=pl.toString();
    byte[] sig=Crypto.sign(Store.signPriv(),Crypto.cat(Crypto.u8("mnm2-msg|"+rid+"|"),Crypto.u8(inner)));
    JSONObject env=new JSONObject().put("b",inner).put("s",Crypto.b64(sig));
    int len=Crypto.u8(env.toString()).length+9, fill=(PAD-len%PAD)%PAD;                  // pad every message up to a multiple of 256 bytes ("pad" is ignored by older versions): the length no longer tells "ok" from a long text
    if(len<2800){ char[] z=new char[fill]; java.util.Arrays.fill(z,'0'); env.put("pad",new String(z)); }   // big messages are left alone (signalling servers refuse ~4 KB)
    return android.util.Base64.encodeToString(Sessions.get().encrypt(rid,Crypto.u8(env.toString())),android.util.Base64.NO_WRAP); }

  /** Checks id <-> signing key, the pinned key of a known contact and the signature (made for ME as recipient). Returns the payload. */
  static JSONObject verify(byte[] plain) throws Exception {
    JSONObject env=new JSONObject(new String(plain,StandardCharsets.UTF_8)); String inner=env.getString("b");
    JSONObject pl=new JSONObject(inner);
    byte[] sp=Crypto.unb64(pl.getString("fsp"));
    if(!Crypto.idOf(sp).equals(pl.getString("fid"))) throw new SecurityException("id");
    JSONObject kc=Store.contacts().optJSONObject(pl.getString("fid")); String known=kc==null?null:kc.optString("sp",null);
    if(known!=null&&!known.equals(pl.getString("fsp"))) throw new SecurityException("sp");
    if(!Crypto.verify(Crypto.pubFrom(sp),Crypto.cat(Crypto.u8("mnm2-msg|"+Store.id()+"|"),Crypto.u8(inner)),Crypto.unb64(env.getString("s")))) throw new SecurityException("sig");
    return pl; }

  static JSONObject unpack(String wire) throws Exception {
    byte[] w=android.util.Base64.decode(wire,android.util.Base64.NO_WRAP);
    if(w.length>0&&w[0]==2){                                   // legacy v2 (one ECIES box per message, no forward secrecy)
      JSONObject pl=verify(Crypto.open(Store.id(),wire,Store.dhKeys()));
      if(!ACCEPT_LEGACY||Store.isV3(pl.getString("fid"))) throw new SecurityException("downgrade");
      return pl; }
    final JSONObject[] out=new JSONObject[1];
    Sessions.get().receive(w,(plain,o) -> { out[0]=verify(plain); return out[0].getString("fid"); });
    Store.markV3(out[0].getString("fid"));
    return out[0]; }

  /** ntfy refuses messages over ~4 KB. A voice SDP fits, a VIDEO SDP (many codecs) does not: the offer never arrived, only the tiny "bye" did.
   *  So big call SDPs are deflated and sent as several small signed+encrypted pieces (cid/ci/cn/zd); CallManager glues them back together. */
  static final int SDP_CHUNK=900;
  static void postChunked(String peer,JSONObject payload,String sdp) throws Exception {
    byte[] raw=sdp.getBytes("UTF-8");
    java.util.zip.Deflater d=new java.util.zip.Deflater(9,true); d.setInput(raw); d.finish();
    ByteArrayOutputStream bo=new ByteArrayOutputStream(); byte[] b=new byte[4096];
    while(!d.finished()){ int n=d.deflate(b); if(n<=0&&d.needsInput()) break; bo.write(b,0,n); } d.end();
    String z=android.util.Base64.encodeToString(bo.toByteArray(),android.util.Base64.URL_SAFE|android.util.Base64.NO_WRAP|android.util.Base64.NO_PADDING);
    String cid=UUID.randomUUID().toString().substring(0,8); int n=(z.length()+SDP_CHUNK-1)/SDP_CHUNK;
    for(int i=0;i<n;i++){
      JSONObject p=new JSONObject(payload.toString()); p.remove("sdp");
      p.put("cid",cid).put("ci",i).put("cn",n).put("zd",z.substring(i*SDP_CHUNK,Math.min(z.length(),(i+1)*SDP_CHUNK)));
      post(peer,p); } }
  static void post(final String peer,final JSONObject payload){
    try{ String t0=payload.optString("t"), sd=payload.optString("sdp","");
      if(t0.startsWith("c_")&&sd.length()>600&&!payload.has("cn")){ postChunked(peer,payload,sd); return; } }catch(Exception e){}
    new Thread(() -> { try{
      byte[] rdh=Store.dhOf(peer); if(rdh==null) return;
      String tt=payload.optString("t"); if(tt.equals("m")||tt.equals("c_offer")) Store.pair(peer);       // I wrote to / called him: he is now a paired contact
      payload.put("fid",Store.id()).put("fsp",Store.sp()).put("fdh",Crypto.b64(Store.dhPub())).put("fdt",Store.dhTs())
        .put("fn",Store.name()).put("fb",Store.bio()).put("fv",Store.lsShow()?1:0).put("ts",System.currentTimeMillis());
      String wire=pack(peer,rdh,payload);
      Mesh.send(peer,wire);
      boolean ok=httpPost(peer,wire);
      if(!ok&&payload.optString("t").startsWith("c_")){                   // call signalling is never queued, so retry a few times on a bad link
        for(int i=1;i<=4&&!ok;i++){ try{ Thread.sleep(600L*i); }catch(Exception x){} ok=httpPost(peer,wire); } }
      else if(!ok){                                                         // one quick retry (a flaky mobile link usually recovers in a second), then the outbox
        try{ Thread.sleep(800); }catch(Exception x){} ok=httpPost(peer,wire);
        if(!ok&&!payload.optString("t").equals("pr")) Store.addOut(peer,wire); }
    }catch(Exception e){} }).start(); }

  static boolean has(JSONArray a,String s){ if(a==null) return false; for(int i=0;i<a.length();i++) if(s.equals(a.optString(i))) return true; return false; }
  static JSONObject msg(JSONObject j) throws JSONException {
    JSONObject m=new JSONObject().put("id",j.getString("id")).put("out",false).put("text",j.optString("text")).put("reply",j.optString("reply","")).put("ts",System.currentTimeMillis());
    if(j.optString("rid","").length()>0) m.put("rid",trim(j.optString("rid"),64));
    if(j.has("k")) m.put("k",j.getString("k")).put("fn",j.optString("fn")).put("sz",j.optLong("sz")).put("d",j.optInt("d")).put("u",j.optString("u")).put("mk",j.optString("mk"));
    int tl=j.optInt("tl",0); if(tl>0&&Store.validTtl(tl)) m.put("tl",tl);      // disappearing: the timer starts when I read it
    if(j.optInt("once")==1&&(!j.has("k")||"img".equals(j.optString("k")))){      // view once: text or photo only
      m.put("once",1); if(m.has("tl")) m.put("xat",System.currentTimeMillis()+tl*1000L); }   // never opened -> vanishes after the timer
    return m; }
  static void note(String chat){
    if(chat.equals(openChat)||!Store.b("notif",true)||Store.isMuted(chat)) return;
    if(Store.keepArchived()&&Store.isArchived(chat)) return;   // archived + keep archived = silent
    NetService.notify(Store.ctx,Store.display(Store.ctx,chat),"•••",chat); }

  static void handle(String body){
    try{
      if(body.startsWith(DevSec.PFX)){ DevSec.onWire(body); return; }          // session-security events (new login / approve / end session)
      JSONObject j=unpack(body);
      String from=j.getString("fid"), t=j.getString("t");
      if(from.equals(Store.id())) return;
      if(Store.findMode().equals("nobody")&&!t.equals("g_join")&&Store.contacts().optJSONObject(from)==null) return;   // closed profile: only people already in my list can reach me
      Store.learn(from,j.getString("fsp"),j.optString("fdh",""),j.optLong("fdt",-1),j.optString("fn"));
      if(j.has("fb")) Store.setPeerBio(from,j.optString("fb"));
      String chat=from;
      if(t.equals("m")||t.equals("a")||t.equals("pr")||t.equals("tt")||t.equals("b")||t.equals("r")||t.equals("c_offer")||t.equals("c_answer"))
        Store.seen(from,Math.min(System.currentTimeMillis(),j.optLong("ts",System.currentTimeMillis())),j.optInt("fv",1)==1);
      if(t.equals("m")){
        JSONObject m=msg(j); if(!Store.addMsg(from,m)) return; note(from); fetch(from,m);
      } else if(t.equals("g")){
        chat=j.getString("gid"); JSONObject g=Store.group(chat); if(g==null) return;
        boolean ch=g.optString("type").equals("c"), owner=g.optString("owner").equals(Store.id());
        JSONObject m;
        if(ch&&owner){                                            // an admin's channel post: store it and relay it to all subscribers
          if(j.optInt("rl")!=1||!has(g.optJSONArray("admins"),from)) return;
          m=msg(j).put("au",from); if(!Store.addMsg(chat,m)) return; note(chat); fetch(chat,m);
          relayPost(chat,j);
        } else {
          boolean ok=ch? g.optString("owner").equals(from) : has(g.optJSONArray("members"),from);
          if(!ok) return;
          m=msg(j).put("au",from); if(!Store.addMsg(chat,m)) return; note(chat); fetch(chat,m);
        }
      } else if(t.equals("pr")){                                  // presence: "are you there?" -> answer only if my app is open right now
        if(j.optInt("rq")==1&&BaseAct.fg()&&System.currentTimeMillis()-j.optLong("ts")<60000&&Store.contacts().optJSONObject(from)!=null) presence(from,false);
        ping(from); return;
      } else if(t.equals("a")){
        Store.markRead(from,j.getString("ref"));
      } else if(t.equals("e")){
        chat=chatFor(j,from); if(chat==null||!Store.editMsg(chat,j.getString("ref"),j.optString("text"),from)) return;
        relayOp(chat,t,j,from);
      } else if(t.equals("x")){
        chat=chatFor(j,from); if(chat==null) return;
        JSONObject g=Store.group(chat);
        boolean auth=g!=null&&g.optString("type").equals("c")&&g.optString("owner").equals(from);     // the channel owner may delete any post
        boolean done=auth? Store.deleteMsg(chat,j.getString("ref"),null) : Store.deleteMsg(chat,j.getString("ref"),from);
        if(!done) return;
        relayOp(chat,t,j,from);
      } else if(t.equals("r")){
        chat=chatFor(j,from); String em=j.optString("e"); if(chat==null||em.length()>16) return;
        JSONObject g=Store.group(chat); String ru=from;
        if(g!=null&&g.optString("type").equals("c")&&g.optString("owner").equals(from)&&j.has("ru")) ru=j.getString("ru");
        if(!Store.setReaction(chat,j.getString("ref"),ru,em)) return;
        relayOp(chat,t,j,from);
      } else if(t.equals("v")){                                   // post views in a group / channel
        chat=chatFor(j,from); if(chat==null) return;
        JSONObject g=Store.group(chat); JSONArray rf=j.optJSONArray("refs"); if(g==null||rf==null) return;
        String ru=from;
        if(g.optString("type").equals("c")&&g.optString("owner").equals(from)&&j.has("ru")) ru=j.getString("ru");   // channel: owner relays subscribers' views
        java.util.List<String> refs=new java.util.ArrayList<>(); for(int i=0;i<rf.length()&&i<50;i++) refs.add(rf.optString(i));
        if(!Store.addViews(chat,refs,ru)) return;
        relayViews(chat,refs,ru,from);
      } else if(t.equals("rl")){                                  // old call-relay offer from a previous version: ignored (calls no longer use any relay)
        return;
      } else if(t.equals("tt")){                                  // the other side changed the disappearing-messages timer of our chat
        int sc=j.optInt("s"); if(sc!=0&&!Store.validTtl(sc)) return; if(sc==Store.ttl(from)) return;
        Store.setTtl(from,sc); Store.addSys(from,"ttl:"+sc);
      } else if(t.equals("b")){                                   // a view-once message I sent was opened
        chat=chatFor(j,from); if(chat==null||!Store.burn(chat,j.getString("ref"),true)) return;
      } else if(t.equals("s")){                                   // a contact posted a story
        storyIn(from,j); ping(from); return;
      } else if(t.equals("sx")){                                  // a contact deleted a story
        if(Store.deleteStory(j.getString("ref"),from)) ping(from); return;
      } else if(t.equals("sv")){                                  // a contact saw my story
        if(Store.storyView(j.getString("ref"),from)) ping(from); return;
      } else if(t.equals("k")){
        return;
      } else if(t.equals("g_inv")){
        JSONObject gi=j.getJSONObject("g"); chat=Store.applyInvite(gi,from); if(chat==null) return;
        JSONObject av=gi.optJSONObject("av"); if(av!=null) fetchAvatar(chat,av);
      } else if(t.equals("g_join")){
        chat=j.getString("gid"); joinReq(chat,from,j.optString("tok",""));
      } else if(t.equals("g_rm")){                                 // owner removed me / deleted the chat
        chat=j.getString("gid"); JSONObject g=Store.group(chat); if(g==null||!g.optString("owner").equals(from)) return;
        Store.deleteChat(chat);
      } else if(t.equals("g_edit")){                               // an admin renamed the group / channel: the owner validates and re-broadcasts
        chat=j.getString("gid"); JSONObject g=Store.group(chat);
        if(g==null||!g.optString("owner").equals(Store.id())||!has(g.optJSONArray("admins"),from)) return;
        String n=trim(j.optString("name").trim(),40); if(n.isEmpty()) return;
        Store.setGroupField(chat,"name",n);
        if(g.optString("type").equals("c")) Store.setGroupField(chat,"desc",trim(j.optString("desc",""),200));
        sendInvite(chat);
      } else if(t.equals("g_ban")){                                // a group admin asks the owner to ban a member: the owner validates
        chat=j.getString("gid"); JSONObject g=Store.group(chat); String who=j.optString("who");
        if(g==null||!g.optString("owner").equals(Store.id())||!has(g.optJSONArray("admins"),from)) return;
        if(who.isEmpty()||who.equals(Store.id())||has(g.optJSONArray("admins"),who)) return;
        if(!g.optString("type").equals("g")) return;
        banMember(chat,who);
      } else if(t.equals("g_leave")){                              // a member left
        chat=j.getString("gid"); JSONObject g=Store.group(chat); if(g==null||!g.optString("owner").equals(Store.id())) return;
        Store.removeMember(chat,from);
        if(g.optString("type").equals("g")) sendInvite(chat);
      } else if(t.startsWith("c_")){
        CallManager.onSignal(from,j); return;
      }
      ping(chat);
    }catch(Exception e){} }

  static void relayPost(String chat,JSONObject j) throws JSONException {
    JSONObject ex=new JSONObject(); for(String k:new String[]{"k","u","mk","fn","sz","d","tl","rid"}) if(j.has(k)) ex.put(k,j.get(k));
    fanout(chat,j.getString("id"),j.optString("text"),j.optString("reply",""),ex); }
  /** In a channel the owner forwards admins' / subscribers' edits, deletes and reactions to everybody else. */
  static void relayOp(String chat,String t,JSONObject j,String from){
    try{
      JSONObject g=Store.group(chat);
      if(g==null||!g.optString("type").equals("c")||!g.optString("owner").equals(Store.id())) return;
      JSONArray ms=g.getJSONArray("members");
      for(int i=0;i<ms.length();i++){
        String mid=ms.getString(i); if(mid.equals(Store.id())||mid.equals(from)) continue;
        JSONObject o=op(t,j.getString("ref"),t.equals("e")?j.optString("text"):null,t.equals("r")?j.optString("e"):null).put("gid",chat);
        if(t.equals("r")) o.put("ru",from);
        post(mid,o); }
    }catch(Exception e){} }

  static void joinReq(String gid,String from,String tok){
    try{
      JSONObject g=Store.group(gid); if(g==null||!g.optString("owner").equals(Store.id())) return;
      if(has(g.optJSONArray("ban"),from)) return;                                        // banned: silently ignored
      JSONArray ms=g.getJSONArray("members");
      if(!has(ms,from)){
        if(!g.optBoolean("pub")&&!g.optString("tok","").isEmpty()&&!g.optString("tok").equals(tok)) return;   // private: only with the secret link
        boolean ch=g.optString("type").equals("c");
        if(!ch&&ms.length()>=MAXG) return; ms.put(from); Store.putGroup(gid,g); }
      boolean ch=g.optString("type").equals("c");
      if(ch) sendInvite(gid,from); else sendInvite(gid);
    }catch(Exception e){} }

  /** Owner: ban a user (group or channel). He is removed, told so, and cannot come back. */
  static void banMember(String gid,String id){
    try{
      JSONObject g=Store.group(gid); if(g==null||!g.optString("owner").equals(Store.id())||id.equals(Store.id())) return;
      boolean ch=g.optString("type").equals("c");
      post(id,new JSONObject().put("t","g_rm").put("gid",gid));
      Store.ban(gid,id);
      if(!ch) sendInvite(gid);
    }catch(Exception e){} }

  static JSONObject entry(String id) throws Exception {
    if(id.equals(Store.id())) return new JSONObject().put("id",id).put("sp",Store.sp()).put("dh",Crypto.b64(Store.dhPub())).put("dt",Store.dhTs()).put("n",trim(Store.name(),20));
    JSONObject o=Store.contacts().optJSONObject(id); if(o==null||o.optString("dh","").isEmpty()) return null;
    return new JSONObject().put("id",id).put("sp",o.getString("sp")).put("dh",o.getString("dh")).put("dt",o.optLong("dt")).put("n",trim(o.optString("pn",""),20)); }
  static String trim(String s,int n){ return s.length()>n?s.substring(0,n):s; }
  static byte[] readAll(File f) throws IOException {
    FileInputStream in=new FileInputStream(f); ByteArrayOutputStream o=new ByteArrayOutputStream(); byte[] b=new byte[8192]; int n;
    while((n=in.read(b))>0) o.write(b,0,n); in.close(); return o.toByteArray(); }

  static void sendInvite(String gid){ sendInvite(gid,(Collection<String>)null); }
  static void sendInvite(String gid,String only){ sendInvite(gid,Collections.singleton(only)); }
  /** Sends the current group/channel state (name, description, photo, members, admin flag) to all members, or only to `only`. */
  static void sendInvite(final String gid,final Collection<String> only){
    new Thread(() -> { try{
      JSONObject g=Store.group(gid); if(g==null) return;
      JSONArray ids=g.getJSONArray("members"), ms=new JSONArray(); boolean ch=g.getString("type").equals("c");
      if(ch) ms.put(entry(Store.id()));
      else for(int i=0;i<ids.length();i++){ JSONObject e=entry(ids.getString(i)); if(e!=null) ms.put(e); }
      JSONObject inv=new JSONObject().put("gid",gid).put("name",trim(g.getString("name"),40)).put("type",g.getString("type")).put("owner",Store.id()).put("members",ms).put("pub",g.optBoolean("pub"));
      if(ch){
        inv.put("desc",trim(g.optString("desc",""),200));
        long avt=g.optLong("avt",0); File af=Store.avatarFile(gid);
        if(avt>0&&af.exists()){
          try{ String mk=Crypto.newKey(); String u=upload(Crypto.encB(mk,readAll(af)));
            inv.put("av",new JSONObject().put("u",u).put("k",mk).put("t",avt)); }catch(Exception e){} } }
      JSONArray adm=g.optJSONArray("admins");
      for(int i=0;i<ids.length();i++){
        String id=ids.getString(i); if(id.equals(Store.id())) continue; if(only!=null&&!only.contains(id)) continue;
        JSONObject invR=new JSONObject(inv.toString()); invR.put("adm",has(adm,id));
        post(id,new JSONObject().put("t","g_inv").put("g",invR)); }
    }catch(Exception e){} }).start(); }
  static void fetchAvatar(final String gid,final JSONObject av){
    final long t=av.optLong("t"); JSONObject cur=Store.group(gid); if(cur==null||t<=cur.optLong("avt",0)) return;
    new Thread(() -> { try{
      String u=av.getString("u"); if(!ownHost(u)) return;
      byte[] png=Crypto.decB(av.getString("k"),download(u)); if(png.length>2*1024*1024) return;
      FileOutputStream f=new FileOutputStream(Store.avatarFile(gid)); f.write(png); f.close();
      Store.setGroupField(gid,"avt",t); ping(gid);
    }catch(Exception e){} }).start(); }

  static void ackRead(String peer,String id){
    if(Store.b("rr",true)) try{ post(peer,new JSONObject().put("t","a").put("ref",id)); }catch(Exception e){} }

  static String chatFor(JSONObject j,String from){
    if(j.has("gid")){ String gid=j.optString("gid"); JSONObject g=Store.group(gid); if(g==null||!has(g.optJSONArray("members"),from)) return null; return gid; }
    return from; }
  /** Tells the other members (in a channel: the owner) which posts I have just viewed. Sent in small batches. */
  static void sendViews(String chat,java.util.List<String> ids){
    try{
      JSONObject g=Store.group(chat); if(g==null||ids.isEmpty()) return;
      if(ids.size()>100) ids=ids.subList(ids.size()-100,ids.size());
      JSONArray ms=g.getJSONArray("members");
      for(int s=0;s<ids.size();s+=25){
        JSONArray rf=new JSONArray(); for(int k=s;k<Math.min(ids.size(),s+25);k++) rf.put(ids.get(k));
        for(int i=0;i<ms.length();i++){ String mid=ms.getString(i); if(mid.equals(Store.id())) continue;
          post(mid,new JSONObject().put("t","v").put("gid",chat).put("refs",rf)); } }
    }catch(Exception e){} }
  /** In a channel the owner forwards every subscriber's views to all other subscribers, so everybody sees the same counter. */
  static void relayViews(String chat,java.util.List<String> refs,String viewer,String from){
    try{
      JSONObject g=Store.group(chat);
      if(g==null||!g.optString("type").equals("c")||!g.optString("owner").equals(Store.id())) return;
      JSONArray ms=g.getJSONArray("members"), rf=new JSONArray(); for(String r:refs) rf.put(r);
      for(int i=0;i<ms.length();i++){
        String mid=ms.getString(i); if(mid.equals(Store.id())||mid.equals(from)||mid.equals(viewer)) continue;
        post(mid,new JSONObject().put("t","v").put("gid",chat).put("refs",rf).put("ru",viewer)); }
    }catch(Exception e){} }
  /** Edit ("e"), delete ("x") and reaction ("r") operations sent to the other side of a chat. */
  static void sendOp(String chat,String t,String ref,String text,String emoji){
    try{
      if(chat.equals(Official.ID)){ if(!t.equals("r")) sendOfficialOp(t,ref,text); return; }
      if(chat.equals(Store.SAVED)) return;
      JSONObject g=Store.group(chat);
      if(g!=null){
        JSONArray ms=g.getJSONArray("members");
        for(int i=0;i<ms.length();i++){ String mid=ms.getString(i); if(mid.equals(Store.id())) continue; post(mid,op(t,ref,text,emoji).put("gid",chat)); }
      } else post(chat,op(t,ref,text,emoji));
    }catch(Exception e){} }
  static JSONObject op(String t,String ref,String text,String emoji) throws JSONException {
    JSONObject o=new JSONObject().put("t",t).put("ref",ref); if(text!=null) o.put("text",text); if(emoji!=null) o.put("e",emoji); return o; }

  static final java.util.Map<String,Long> presAt=new java.util.HashMap<>();
  /** Tiny "I am here / are you here?" packet to one contact (rate-limited, never queued). */
  static void presence(String peer,boolean rq){
    try{
      if(peer==null||Store.dhOf(peer)==null) return; long now=System.currentTimeMillis();
      synchronized(presAt){ Long l=presAt.get(peer); if(l!=null&&now-l<(rq?15000:5000)) return; presAt.put(peer,now); }
      post(peer,new JSONObject().put("t","pr").put("rq",rq?1:0));
    }catch(Exception e){} }
  static void ping(String chat){ L l=listener; if(l!=null) l.changed(chat); }
  static void merge(JSONObject a,JSONObject b) throws JSONException {
    if(b==null) return; Iterator<String> it=b.keys(); while(it.hasNext()){ String k=it.next(); a.put(k,b.get(k)); } }
  static void fanout(String chat,String id,String text,String rp,JSONObject extra) throws JSONException {
    JSONObject g=Store.group(chat);
    if(g!=null){
      boolean rl=g.optString("type").equals("c")&&!g.optString("owner").equals(Store.id());     // an admin's post goes to the owner, who relays it
      JSONArray ms=g.getJSONArray("members");
      for(int i=0;i<ms.length();i++){ String mid=ms.getString(i); if(mid.equals(Store.id())) continue;
        JSONObject pl=new JSONObject().put("t","g").put("gid",chat).put("id",id).put("text",text).put("reply",rp);
        if(rl) pl.put("rl",1);
        merge(pl,extra); post(mid,pl); }
    } else {
      JSONObject pl=new JSONObject().put("t","m").put("id",id).put("text",text).put("reply",rp); merge(pl,extra); post(chat,pl);
    } }

  static void sendChat(String chat,String text,String reply){ sendChat(chat,text,reply,-1,false); }
  /** ttl: seconds until the message disappears (-1 = the chat's timer, 0 = never). once: the receiver can open it only one time. */
  static void sendChat(String chat,String text,String reply,int ttl,boolean once){ sendChat(chat,text,reply,null,ttl,once); }
  /** rid = id of the message I am replying to (the other side can show its photo / text and jump to it). */
  static void sendChat(String chat,String text,String reply,String rid,int ttl,boolean once){
    if(chat.equals(Official.ID)){ sendOfficialText(text); return; }
    if(once){ sendOne(chat,trim(text,MAXTXT),reply,rid,ttl,true); return; }
    if(text.length()>MAXTXT){
      boolean first=true;
      for(int i=0;i<text.length();i+=MAXTXT){ sendOne(chat,text.substring(i,Math.min(text.length(),i+MAXTXT)),first?reply:null,first?rid:null,ttl,false); first=false; }
      return; }
    sendOne(chat,text,reply,rid,ttl,false); }
  static void sendOne(String chat,String text,String reply,String rid,int ttl,boolean once){
    try{
      if(ttl<0) ttl=Store.ttl(chat);
      String id=UUID.randomUUID().toString(); String rp=reply==null?"":trim(reply,100); long ts=System.currentTimeMillis();
      JSONObject ex=new JSONObject(); if(ttl>0) ex.put("tl",ttl); if(once) ex.put("once",1);
      JSONObject m=new JSONObject().put("id",id).put("out",true).put("text",once?"":text).put("reply",once?"":rp).put("ts",ts);
      if(!once&&rid!=null&&!rid.isEmpty()){ rid=trim(rid,64); ex.put("rid",rid); m.put("rid",rid); }
      if(ttl>0){ m.put("tl",ttl); m.put("xat",ts+ttl*1000L); }
      if(once) m.put("once",1);
      if(chat.equals(Store.SAVED)){ m.put("st",1); Store.addMsg(chat,m); return; }
      if(!Store.canPost(chat)) return;
      m.put("st",0); Store.addMsg(chat,m); fanout(chat,id,text,rp,ex);
    }catch(Exception e){} }

  static String uploadTo(String topicUrl,byte[] data,String filename) throws Exception {
    HttpURLConnection c=open(topicUrl);
    c.setConnectTimeout(ct(topicUrl,8000)); c.setReadTimeout(rt(topicUrl,120000)); c.setRequestMethod("PUT"); c.setDoOutput(true);
    c.setRequestProperty("Filename",filename); c.setFixedLengthStreamingMode(data.length);
    OutputStream o=new BufferedOutputStream(c.getOutputStream(),65536); o.write(data); o.flush(); o.close();
    if(c.getResponseCode()/100!=2) throw new IOException("upload");
    BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8")); StringBuilder sb=new StringBuilder(); String l; while((l=r.readLine())!=null) sb.append(l);
    return new JSONObject(sb.toString()).getJSONObject("attachment").getString("url"); }
  /** Hedged upload: the fastest known server starts at once, the next one joins after 2.5 s if nothing has finished yet (at once if the first one failed), and so on.
   *  The first finished upload wins (a slower duplicate just expires on its server). A slow or dead server on another continent no longer holds up a photo, voice message or file. */
  static String upload(final byte[] data) throws Exception {
    Exception last=null;
    for(int round=0;round<2;round++){
      final java.util.List<String> sv=ranked();
      final java.util.concurrent.LinkedBlockingQueue<Object> q=new java.util.concurrent.LinkedBlockingQueue<>();
      int started=0, finished=0;
      for(int i=0;i<sv.size();i++){
        final String s=sv.get(i); started++;
        new Thread(() -> { try{ long t0=System.currentTimeMillis(); String u=uploadTo(s+"/mnm-"+Store.id()+"-f",data,"f.bin"); seen(s,System.currentTimeMillis()-t0); q.add(u); }
          catch(Exception e){ q.add(e); } }).start();
        long until=System.currentTimeMillis()+(i<sv.size()-1?2500:150000);
        while(true){
          long w=until-System.currentTimeMillis(); if(w<=0) break;
          Object r=q.poll(w,java.util.concurrent.TimeUnit.MILLISECONDS); if(r==null) break;
          finished++; if(r instanceof String) return (String)r; last=(Exception)r;
          if(finished==started) break; } }
      while(finished<started){
        Object r=q.poll(150,java.util.concurrent.TimeUnit.SECONDS); if(r==null) break;
        finished++; if(r instanceof String) return (String)r; last=(Exception)r; }
      if(round==0) try{ Thread.sleep(1500); }catch(InterruptedException x){} }
    throw last==null?new IOException("upload"):last; }
  /** Download with up to 4 attempts (now, +4 s, +15 s, +45 s). A missing file (expired on the server) or a too-big file is not retried. */
  static byte[] downloadRetry(String u) throws Exception {
    Exception last=null; long[] wait={0,1500,4000,10000,25000};
    for(long w:wait){
      if(w>0) try{ Thread.sleep(w); }catch(InterruptedException x){}
      try{ return download(u); }catch(Exception e){ last=e; if(e instanceof FileNotFoundException||"big".equals(e.getMessage())) throw e; } }
    throw last; }
  static byte[] download(String u) throws Exception {
    HttpURLConnection c=open(u); c.setConnectTimeout(ct(u,20000)); c.setReadTimeout(rt(u,120000));
    if(c.getContentLength()>MAXF) throw new IOException("big");
    InputStream in=c.getInputStream(); ByteArrayOutputStream o=new ByteArrayOutputStream(); byte[] b=new byte[65536]; int n;
    while((n=in.read(b))>0){ o.write(b,0,n); if(o.size()>MAXF) throw new IOException("big"); }
    in.close(); return o.toByteArray(); }

  static void sendMedia(final String chat,final String kind,final byte[] data,final String name0,final int dur){
    sendMedia(chat,kind,data,name0,dur,"",-1,false); }
  /** Send media with caption text (like Telegram). Text and media are stored in one message. */
  static void sendMedia(final String chat,final String kind,final byte[] data,final String name0,final int dur,final String text){
    sendMedia(chat,kind,data,name0,dur,text,-1,false); }
  /** ttl: seconds until it disappears (-1 = the chat's timer, 0 = never). once (photos only): can be opened a single time. */
  static void sendMedia(final String chat,final String kind,final byte[] data,final String name0,final int dur,final String text,final int ttl0,final boolean once){
    sendMedia(chat,kind,data,name0,dur,text,ttl0,once,null,null); }
  /** reply / rid: quote of the message this media answers (a photo can answer a text and the other way round). */
  static void sendMedia(final String chat,final String kind,final byte[] data,final String name0,final int dur,final String text,final int ttl0,final boolean once,final String reply,final String rid){
    if(chat.equals(Official.ID)){ if(kind.equals("img")) sendOfficialMedia(text,data,name0); return; }
    new Thread(() -> { try{
      if(!Store.canPost(chat)) return;
      int ttl=ttl0<0?Store.ttl(chat):ttl0; boolean on=once&&kind.equals("img");
      String name=trim(name0,80);
      String id=UUID.randomUUID().toString(); boolean sv=chat.equals(Store.SAVED); long ts=System.currentTimeMillis();
      Store.writeMedia(id,data);
      String rp=(on||reply==null)?"":trim(reply,100);
      JSONObject m=new JSONObject().put("id",id).put("out",true).put("text",on?"":text).put("reply",rp).put("ts",ts)
        .put("k",kind).put("fn",name).put("sz",data.length).put("d",dur).put("st",sv?1:0).put("up",sv?0:1);
      if(ttl>0){ m.put("tl",ttl); m.put("xat",ts+ttl*1000L); }
      if(on) m.put("once",1);
      String rq=(on||rid==null)?"":trim(rid,64); if(!rq.isEmpty()) m.put("rid",rq);
      Store.addMsg(chat,m); ping(chat);
      if(sv) return;
      try{
        String mk=Crypto.newKey(); String u=upload(Crypto.encB(mk,data));
        JSONObject ex=new JSONObject().put("k",kind).put("u",u).put("mk",mk).put("fn",name).put("sz",data.length).put("d",dur);
        if(ttl>0) ex.put("tl",ttl); if(on) ex.put("once",1); if(!rq.isEmpty()) ex.put("rid",rq);
        Store.mark(chat,id,"up",0); fanout(chat,id,text,rp,ex);
      }catch(Exception e){ Store.mark(chat,id,"up",2); }
      if(on) Store.mediaFile(id).delete();                     // the sender keeps no copy of a view-once photo
      ping(chat);
    }catch(Exception e){} }).start(); }

  // ---------- stories ----------
  static void toast(final int res){
    new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> android.widget.Toast.makeText(Store.ctx,res,android.widget.Toast.LENGTH_LONG).show()); }
  /** Posts a story (photo and/or text card) on my account: it is sent, end-to-end encrypted, to every contact and lives 24 hours. */
  static void postStory(final String text,final int bg,final byte[] img){
    new Thread(() -> { try{
      String id=UUID.randomUUID().toString(); long ts=System.currentTimeMillis(); String tx=trim(text==null?"":text,300);
      JSONObject s=new JSONObject().put("id",id).put("au",Store.id()).put("ts",ts).put("exp",ts+Store.STORY_LIFE).put("text",tx).put("bg",bg).put("seen",1);
      String mk=null,u=null;
      if(img!=null){
        if(img.length>MAXF){ toast(R.string.too_big); return; }
        try{ Store.writeMedia(id,img); mk=Crypto.newKey(); u=upload(Crypto.encB(mk,img)); s.put("k","img"); }
        catch(Exception e){ Store.mediaFile(id).delete(); toast(R.string.story_fail); return; } }
      Store.addStory(s); ping(Store.id());
      Iterator<String> it=Store.contacts().keys();
      while(it.hasNext()){
        JSONObject pl=new JSONObject().put("t","s").put("id",id).put("text",tx).put("bg",bg);
        if(u!=null) pl.put("k","img").put("u",u).put("mk",mk);
        post(it.next(),pl); }
      toast(R.string.story_posted);
    }catch(Exception e){} }).start(); }
  static void storyIn(String from,JSONObject j) throws Exception {
    long now=System.currentTimeMillis(); long ts=Math.min(j.optLong("ts",now),now); if(now-ts>=Store.STORY_LIFE) return;
    final String id=j.getString("id");
    boolean img=j.has("k")&&j.has("u")&&j.has("mk");
    JSONObject s=new JSONObject().put("id",id).put("au",from).put("ts",ts).put("exp",ts+Store.STORY_LIFE).put("text",trim(j.optString("text"),300)).put("bg",j.optInt("bg",0xFF1B6B47)).put("seen",0);
    if(img) s.put("k","img");
    if(!Store.addStory(s)) return;
    if(img){
      final String u=j.getString("u"), mk=j.getString("mk"), au=from;
      new Thread(() -> {
        try{ if(!ownHost(u)) throw new IOException("host"); Store.writeMedia(id,Crypto.decB(mk,downloadRetry(u))); }
        catch(Exception e){ Store.deleteStory(id,au); }                 // cannot show a photo story without the photo
        ping(au); }).start(); } }
  static void deleteStory(String id){
    if(!Store.deleteStory(id,null)) return;
    Iterator<String> it=Store.contacts().keys();
    while(it.hasNext()){ try{ post(it.next(),new JSONObject().put("t","sx").put("ref",id)); }catch(Exception e){} } }
  static void storySeen(String author,String id){
    if(Store.b("rr",true)) try{ post(author,new JSONObject().put("t","sv").put("ref",id)); }catch(Exception e){} }

  static void fetch(final String chat,final JSONObject m){
    if(!m.has("u")) return;
    new Thread(() -> {
      try{
        String u=m.getString("u"); if(!ownHost(u)) throw new IOException("host");
        Store.writeMedia(m.getString("id"),Crypto.decB(m.getString("mk"),downloadRetry(u)));
      }catch(Exception e){ Store.mark(chat,m.optString("id"),"dl",2); }
      ping(chat); }).start(); }

  /** Minimal HTTP/1.1 client over Tor SOCKS5 raw Socket so .onion hidden services work without Android cleartext exemptions. */
  static final class OnionConn extends HttpURLConnection {
    final InetSocketAddress px;
    final java.util.Map<String,String> reqHdr=new java.util.LinkedHashMap<>();
    final java.util.Map<String,String> respHdr=new java.util.LinkedHashMap<>();
    long outLen=-1;
    Socket sock;
    InputStream respIn;
    ByteArrayOutputStream bufOut;
    boolean hdrSent, respParsed;

    OnionConn(URL u,InetSocketAddress px){ super(u); this.px=px; }
    @Override public void setRequestProperty(String k,String v){ if(k!=null&&v!=null) reqHdr.put(k,v); }
    @Override public void addRequestProperty(String k,String v){ setRequestProperty(k,v); }
    @Override public void setFixedLengthStreamingMode(int len){ outLen=len; }
    @Override public void setFixedLengthStreamingMode(long len){ outLen=len; }
    @Override public boolean usingProxy(){ return true; }
    @Override public void connect() throws IOException {
      if(sock!=null) return;
      Socket s=new Socket();
      try{
        int ct=getConnectTimeout(), rt=getReadTimeout();
        s.connect(px,ct>0?ct:20000);
        s.setSoTimeout(rt>0?rt:60000);
        OutputStream o=s.getOutputStream(); InputStream in=s.getInputStream();
        o.write(new byte[]{5,1,0}); o.flush();
        byte[] g=new byte[2]; readExact(in,g);
        if(g[0]!=5||g[1]!=0) throw new IOException("socks auth");
        byte[] hb=url.getHost().getBytes(StandardCharsets.UTF_8);
        int port=url.getPort()>0?url.getPort():80;
        byte[] rq=new byte[7+hb.length];
        rq[0]=5; rq[1]=1; rq[2]=0; rq[3]=3; rq[4]=(byte)hb.length;
        System.arraycopy(hb,0,rq,5,hb.length);
        rq[5+hb.length]=(byte)(port>>8); rq[6+hb.length]=(byte)port;
        o.write(rq); o.flush();
        byte[] rp=new byte[4]; readExact(in,rp);
        if(rp[1]!=0) throw new IOException("socks "+rp[1]);
        int atyp=rp[3]&0xff;
        if(atyp==1) readExact(in,new byte[6]);
        else if(atyp==4) readExact(in,new byte[18]);
        else if(atyp==3){ int al=in.read(); if(al<0) throw new EOFException(); readExact(in,new byte[al+2]); }
        sock=s; connected=true;
      }catch(IOException e){ try{ s.close(); }catch(Exception x){} throw e; }
    }
    void sendHeaders(long len) throws IOException {
      connect();
      if(hdrSent) return; hdrSent=true;
      String pq=url.getFile(); if(pq==null||pq.isEmpty()) pq="/";
      String host=url.getHost()+(url.getPort()>0?":"+url.getPort():"");
      StringBuilder sb=new StringBuilder();
      sb.append(method).append(' ').append(pq).append(" HTTP/1.1\r\n");
      sb.append("Host: ").append(host).append("\r\nConnection: close\r\n");
      for(java.util.Map.Entry<String,String> e:reqHdr.entrySet()) sb.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
      if(len>=0) sb.append("Content-Length: ").append(len).append("\r\n");
      sb.append("\r\n");
      OutputStream o=sock.getOutputStream(); o.write(sb.toString().getBytes(StandardCharsets.US_ASCII)); o.flush();
    }
    @Override public OutputStream getOutputStream() throws IOException {
      if(outLen>=0){
        sendHeaders(outLen);
        final OutputStream raw=sock.getOutputStream();
        return new FilterOutputStream(new BufferedOutputStream(raw,65536)){
          @Override public void write(byte[] b,int off,int len) throws IOException { out.write(b,off,len); }
          @Override public void close() throws IOException { out.flush(); }
        };
      }
      if(bufOut==null) bufOut=new ByteArrayOutputStream();
      return bufOut;
    }
    void ensureResp() throws IOException {
      if(respParsed) return;
      if(!hdrSent){
        byte[] b=bufOut!=null?bufOut.toByteArray():null;
        sendHeaders(b!=null?b.length:(doOutput?0:-1));
        if(b!=null&&b.length>0){ OutputStream o=sock.getOutputStream(); o.write(b); o.flush(); }
      }
      InputStream in=sock.getInputStream();
      String st=readAsciiLine(in); if(st==null) throw new EOFException("http");
      String[] sp=st.split("\\s+",3); responseCode=sp.length>=2?Integer.parseInt(sp[1]):-1;
      String ln; while((ln=readAsciiLine(in))!=null&&!ln.isEmpty()){
        int c=ln.indexOf(':'); if(c>0) respHdr.put(ln.substring(0,c).trim().toLowerCase(java.util.Locale.US),ln.substring(c+1).trim());
      }
      String te=respHdr.get("transfer-encoding");
      respIn=(te!=null&&te.toLowerCase(java.util.Locale.US).contains("chunked"))?new ChunkedIn(in):in;
      respParsed=true;
    }
    @Override public int getResponseCode() throws IOException { ensureResp(); return responseCode; }
    @Override public String getHeaderField(String n){ if(n==null) return null; try{ ensureResp(); }catch(IOException e){ return null; } return respHdr.get(n.toLowerCase(java.util.Locale.US)); }
    @Override public InputStream getInputStream() throws IOException { ensureResp(); if(responseCode>=400) throw new FileNotFoundException(url.toString()); return respIn; }
    @Override public InputStream getErrorStream(){ try{ ensureResp(); }catch(IOException e){ return null; } return responseCode>=400?respIn:null; }
    @Override public void disconnect(){ try{ if(sock!=null) sock.close(); }catch(Exception e){} }
    static void readExact(InputStream in,byte[] b) throws IOException {
      int o=0; while(o<b.length){ int n=in.read(b,o,b.length-o); if(n<0) throw new EOFException(); o+=n; } }
    static String readAsciiLine(InputStream in) throws IOException {
      ByteArrayOutputStream b=new ByteArrayOutputStream(); int prev=-1,c;
      while((c=in.read())>=0){ if(c=='\n') break; if(prev=='\r') b.write('\r'); if(c!='\r') b.write(c); prev=c; }
      if(c<0&&b.size()==0) return null;
      return b.toString("US-ASCII"); }
    static final class ChunkedIn extends InputStream {
      final InputStream in; int rem; boolean eof;
      ChunkedIn(InputStream in){ this.in=in; }
      boolean nextChunk() throws IOException {
        if(eof) return false;
        String ln; do{ ln=readAsciiLine(in); if(ln==null){ eof=true; return false; } }while(ln.isEmpty());
        int sc=ln.indexOf(';'); if(sc>=0) ln=ln.substring(0,sc);
        rem=Integer.parseInt(ln.trim(),16);
        if(rem==0){ eof=true; return false; }
        return true; }
      @Override public int read() throws IOException { byte[] b=new byte[1]; int n=read(b,0,1); return n<0?-1:(b[0]&0xff); }
      @Override public int read(byte[] b,int off,int len) throws IOException {
        if(eof) return -1;
        if(rem==0&&!nextChunk()) return -1;
        int n=in.read(b,off,Math.min(len,rem));
        if(n<0){ eof=true; return -1; }
        rem-=n;
        if(rem==0) readAsciiLine(in);
        return n; }
    }
  }
}
