package com.mnm.app;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.security.KeyPair;
import java.security.MessageDigest;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Encrypted, authenticated TCP link (used by LanMesh on the local network).
 *
 * Handshake (one round trip, both sides send at the same time):
 *   NXS1 | ephemeral P-256 public key (65) | random nonce (16)
 * Keys: HKDF-SHA256( ECDH(eph_me, eph_peer), salt = SHA-256(transcript), info = "nortix-lan-v2" ) -> two 256-bit keys, one per direction.
 * Key confirmation: the first frame each side sends holds the transcript hash, so both sides prove they derived the same keys
 * (a man in the middle that swapped keys is detected here, and a half-open or foreign connection is dropped within seconds).
 *
 * Frames: length (4 bytes) | AES-256-GCM( plaintext ) with a 96-bit counter nonce per direction (never random, never reused),
 * the length header is authenticated as associated data. Replayed, reordered, dropped or modified frames fail the tag check and close the link.
 * New ephemeral keys on every link = forward secrecy for the link layer. Messages inside are STILL end-to-end encrypted (Double Ratchet);
 * this layer additionally hides recipient ids / TTL / traffic from everybody else on the Wi-Fi.
 */
public final class SecureLink {
  static final byte[] MAGIC={'N','X','S','1'};
  static final int MAX_FRAME=(8<<20)+64, CHUNK=1<<18, HELLO=4+65+16;
  static final long MAX_FRAMES=1L<<40;

  private final DataInputStream din; private final OutputStream raw;
  private byte[] kSend, kRecv; private long cSend, cRecv;

  private SecureLink(InputStream in,OutputStream out){ din=new DataInputStream(in); raw=out; }

  /** Runs the handshake on a connected socket. initiator = the side that dialled. Throws on any problem; the caller closes the socket. */
  public static SecureLink open(Socket s,boolean initiator) throws Exception {
    InputStream in=s.getInputStream(); OutputStream out=s.getOutputStream();
    SecureLink l=new SecureLink(in,out);
    KeyPair eph=Crypto.genEc(); byte[] myPub=Crypto.rawPub(eph.getPublic()), myNonce=Crypto.rnd(16);
    byte[] hello=Crypto.cat(MAGIC,myPub,myNonce);
    out.write(hello); out.flush();
    byte[] peer=new byte[HELLO]; l.din.readFully(peer);
    if(!Arrays.equals(Arrays.copyOf(peer,4),MAGIC)) throw new IOException("not a Nortix link");
    byte[] peerPub=Arrays.copyOfRange(peer,4,69);
    byte[] shared=Crypto.ecdh(eph.getPrivate(),Crypto.pubFrom(peerPub));               // pubFrom() rejects points that are not on the curve
    byte[] th=initiator? Crypto.sha256(Crypto.cat(hello,peer)) : Crypto.sha256(Crypto.cat(peer,hello));
    byte[] okm=Crypto.hkdf(shared,th,Crypto.u8("nortix-lan-v2"),64);
    byte[] a=Arrays.copyOfRange(okm,0,32), b=Arrays.copyOfRange(okm,32,64);
    l.kSend=initiator?a:b; l.kRecv=initiator?b:a;
    Arrays.fill(okm,(byte)0); Arrays.fill(shared,(byte)0);
    l.sendFrame(th,0,th.length);                                                       // key confirmation
    byte[] got=l.readFrame();
    if(got==null||!MessageDigest.isEqual(got,th)) throw new IOException("handshake failed");
    return l; }

  /** Decrypted bytes, as a normal stream. */
  public InputStream in(){ return new InputStream(){
    byte[] buf=new byte[0]; int pos;
    boolean fill() throws IOException {
      while(pos>=buf.length){ byte[] f=readFrame(); if(f==null) return false; buf=f; pos=0; }
      return true; }
    @Override public int read() throws IOException { if(!fill()) return -1; return buf[pos++]&255; }
    @Override public int read(byte[] d,int o,int l) throws IOException {
      if(l==0) return 0; if(!fill()) return -1;
      int n=Math.min(l,buf.length-pos); System.arraycopy(buf,pos,d,o,n); pos+=n; return n; }
  }; }

  /** Bytes written here are sent as one encrypted frame (or several for big writes) on flush(). */
  public OutputStream out(){ return new OutputStream(){
    final ByteArrayOutputStream bo=new ByteArrayOutputStream();
    @Override public synchronized void write(int c){ bo.write(c); }
    @Override public synchronized void write(byte[] d,int o,int l){ bo.write(d,o,l); }
    @Override public synchronized void flush() throws IOException {
      if(bo.size()==0) return;
      byte[] all=bo.toByteArray(); bo.reset();
      for(int o=0;o<all.length;o+=CHUNK) sendFrame(all,o,Math.min(CHUNK,all.length-o));
      raw.flush(); }
    @Override public void close() throws IOException { raw.close(); }
  }; }

  private static byte[] nonce(long c){
    byte[] n=new byte[12]; for(int i=0;i<8;i++) n[11-i]=(byte)(c>>>(8*i)); return n; }
  private static byte[] hdr(int len){ return new byte[]{(byte)(len>>>24),(byte)(len>>>16),(byte)(len>>>8),(byte)len}; }

  private synchronized void sendFrame(byte[] d,int o,int l) throws IOException {
    try{
      if(cSend>=MAX_FRAMES) throw new IOException("rekey needed");
      int len=l+16; byte[] h=hdr(len);
      Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
      c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(kSend,"AES"),new GCMParameterSpec(128,nonce(cSend++)));
      c.updateAAD(h);
      byte[] ct=c.doFinal(d,o,l);
      raw.write(h); raw.write(ct);
    }catch(IOException e){ throw e; }catch(Exception e){ throw new IOException("encrypt"); } }

  private byte[] readFrame() throws IOException {
    int b0=din.read(); if(b0<0) return null;                                           // clean end of stream
    byte[] h=new byte[4]; h[0]=(byte)b0;
    try{ din.readFully(h,1,3); }catch(EOFException e){ throw new IOException("short header"); }
    int len=((h[0]&255)<<24)|((h[1]&255)<<16)|((h[2]&255)<<8)|(h[3]&255);
    if(len<16||len>MAX_FRAME) throw new IOException("bad frame");
    byte[] ct=new byte[len]; din.readFully(ct);
    try{
      Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
      c.init(Cipher.DECRYPT_MODE,new SecretKeySpec(kRecv,"AES"),new GCMParameterSpec(128,nonce(cRecv++)));
      c.updateAAD(h);
      return c.doFinal(ct);
    }catch(Exception e){ throw new IOException("auth"); } }
}
