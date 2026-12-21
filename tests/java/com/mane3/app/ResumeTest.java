package com.mane3.app;
import java.io.*; import java.util.*; import java.util.concurrent.*;
/** 14.3: HLS pullTo continues after a cut. Pass 1 dies at a broken piece; pass 2 (good list) continues; result == straight join. */
public class ResumeTest { @SuppressWarnings("unchecked") public static void main(String[] a) throws Exception {
  Map<String,String> h=new HashMap<>();
  Object[] p=HlsDownloader.plan(a[0],h); List<String> segs=(List<String>)p[1];
  File f=new File(a[1]); f.delete(); new File(a[1]+".n").delete();
  ExecutorService pool=Executors.newFixedThreadPool(8, new ThreadFactory(){public Thread newThread(Runnable r){Thread t=new Thread(r);t.setDaemon(true);return t;}});
  List<String> bad=new ArrayList<>(segs); bad.set(35, segs.get(35).replace(".ts",".missing"));
  try { HlsDownloader.pullTo(f,null,bad,h,pool,new int[1],segs.size(),new long[1],System.currentTimeMillis(),null,null,0,""); System.out.println("no failure?!"); }
  catch (Exception e) { System.out.println("cut: "+e.getMessage()+" file="+f.length()); }
  System.out.println("rec: "+new String(java.nio.file.Files.readAllBytes(new File(a[1]+".n").toPath())).replace("\n"," | "));
  int[] done={0}; HlsDownloader.pullTo(f,null,segs,h,pool,done,segs.size(),new long[1],System.currentTimeMillis(),null,null,0,"");
  System.out.println("resumed, done counter="+done[0]+" of "+segs.size());
  ByteArrayOutputStream o=new ByteArrayOutputStream(); for(String s:segs)o.write(HlsDownloader.fetch(s,h));
  byte[] want=o.toByteArray(), got=java.nio.file.Files.readAllBytes(f.toPath());
  System.out.println(Arrays.equals(want,got)?"RESUME OK "+got.length:"MISMATCH "+want.length+" vs "+got.length);
  pool.shutdownNow();
}}
