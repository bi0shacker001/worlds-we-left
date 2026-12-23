package com.oniimediaworks.wwlboundary.detached;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Bounded parallel native preliminary survey only. Numeric cx-major/cz-minor
 * submit AND consume, <=2*workers in-flight, no full source cache. Each worker
 * owns its generator and private climate index (cold per chunk).
 */
final class PreliminarySurveyBatch implements AutoCloseable {
 private final VirtualTerrainSource source;
 private final ExecutorService executor;
 private final ThreadLocal<DetachedTerrain.PreliminaryWorker> worker;
 private final ArrayDeque<Future<NativeSeedProfile.SurfaceChunk>> pending=new ArrayDeque<>();
 private final int minCx,minCz,rows,total,maxInFlight;
 private int submitted,consumed;
 static final class WorkersNotQuiescent extends IOException{WorkersNotQuiescent(){super("native preliminary workers did not stop; do not retry in this JVM");}}
 PreliminarySurveyBatch(VirtualTerrainSource source,int minCx,int maxCx,int minCz,int maxCz,int workers){
  boolean hosted="true".equalsIgnoreCase(System.getenv("GITHUB_ACTIONS"))||"true".equalsIgnoreCase(System.getenv("CI"))||Boolean.getBoolean("wwl.ci.profile-parity");
  if(workers<1||workers>(hosted?2:4)||minCx>maxCx||minCz>maxCz)throw new IllegalArgumentException("bounded preliminary worker policy (hosted<=2, production<=4)");
  this.source=source;this.minCx=minCx;this.minCz=minCz;
  rows=Math.addExact(Math.subtractExact(maxCz,minCz),1);
  total=Math.multiplyExact(Math.addExact(Math.subtractExact(maxCx,minCx),1),rows);
  if(total>7812)throw new IllegalArgumentException("bounded preliminary chunk count");
  maxInFlight=Math.min(total,2*workers);
  AtomicInteger sequence=new AtomicInteger();
  executor=Executors.newFixedThreadPool(workers,r->{Thread t=new Thread(r,"wwl-preliminary-native-"+sequence.incrementAndGet());t.setDaemon(true);return t;});
  worker=ThreadLocal.withInitial(source::newPreliminaryWorker);
  // First next() fills bounded window only after this resource is registered
  // with try-with-resources, so any submission failure is closed/awaited.
 }
 private void submit(){
  int ordinal=submitted++,cx=minCx+ordinal/rows,cz=minCz+ordinal%rows;
  pending.addLast(executor.submit(()->source.preliminaryProfileOnWorker(worker.get(),cx,cz)));
 }
 NativeSeedProfile.SurfaceChunk next(int cx,int cz)throws IOException{
  if(consumed>=total||cx!=minCx+consumed/rows||cz!=minCz+consumed%rows)throw new IllegalStateException("preliminary result order");
  if(submitted==0)while(pending.size()<maxInFlight&&submitted<total)submit();
  if(pending.isEmpty())throw new IllegalStateException("missing preliminary result");
  Future<NativeSeedProfile.SurfaceChunk> future=pending.removeFirst();
  try{
   var profile=future.get();consumed++;
   if(profile.cx()!=cx||profile.cz()!=cz||!NativeSeedProfile.SURFACE_STAGE.equals(profile.stage()))throw new IllegalStateException("wrong native preliminary result");
   if(submitted<total)submit();
   return profile;
  }catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IOException("preliminary survey interrupted",ex);}
   catch(ExecutionException ex){
    Throwable cause=ex.getCause();
    if(cause instanceof RuntimeException e)throw e;if(cause instanceof Error e)throw e;
    throw new IOException("preliminary native worker failed",cause);
   }
 }
 @Override public void close()throws IOException{
  if(consumed==total)executor.shutdown();
  else{for(var f:pending)f.cancel(true);executor.shutdownNow();}
  // Do not begin a sequential fallback while failed native workers could still
  // be running. Native fill may ignore interruption; wait for actual quiescence.
  boolean interrupted=false;
  long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(120);
  try{
   while(!executor.isTerminated()){
    long left=deadline-System.nanoTime();
    if(left<=0)throw new WorkersNotQuiescent();
    try{if(executor.awaitTermination(Math.min(left,TimeUnit.SECONDS.toNanos(1)),TimeUnit.NANOSECONDS))break;}
    catch(InterruptedException ex){interrupted=true;executor.shutdownNow();}
   }
  }finally{if(interrupted)Thread.currentThread().interrupt();}
 }
}
