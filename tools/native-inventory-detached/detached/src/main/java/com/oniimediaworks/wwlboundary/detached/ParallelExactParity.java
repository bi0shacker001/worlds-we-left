package com.oniimediaworks.wwlboundary.detached;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Actual native CARVERS states, ordered marks, carving masks and quarts;
 * forward serial versus concurrent reverse duplicate demand. */
final class ParallelExactParity {
 record P(int x,int z){}
 static void run(DetachedTerrain sampler,Consumer<String> log){
  var coordinates=List.of(new P(0,0),new P(-1,1),new P(1,-1),new P(-21,22),new P(-32,31),new P(37,-29),new P(10,-8),new P(-20,22));
  var baseline=new VirtualTerrainSource(sampler,16,-128,-128,128,128);
  var expected=new HashMap<P,VirtualTerrainSource.ChunkEvidence>();
  long start=System.nanoTime();
  for(var p:coordinates)expected.put(p,baseline.chunk(p.x,p.z));
  double serial=(System.nanoTime()-start)/1e9;
  var candidate=new VirtualTerrainSource(sampler,64,-128,-128,128,128,3);
  var workers=Executors.newFixedThreadPool(4);var tasks=new ArrayList<P>(coordinates);
  Collections.reverse(tasks);tasks.addAll(coordinates);start=System.nanoTime();
  try{
   var futures=new ArrayList<Future<VirtualTerrainSource.ChunkEvidence>>();
   for(var q:tasks)futures.add(workers.submit(()->candidate.chunk(q.x,q.z)));
   for(int i=0;i<tasks.size();i++){
    var q=tasks.get(i);var a=expected.get(q);var b=futures.get(i).get();
    var proof=DetachedTerrain.compare(a.snapshot(),b.snapshot());
    if(!proof.pass()||!a.digest().equals(b.digest()))throw new IllegalStateException("parallel exact mismatch "+q+" "+proof);
   }
   if(candidate.constructions()!=coordinates.size())throw new IllegalStateException("duplicate native witness construction");
   // An uncached full column enters chunk() and waits for a clone. Holding
   // the cache monitor across that wait deadlocks witness publication.
   int sx=18*16+8,sz=-16+8;
   var serialColumn=baseline.sample(sx,sz);
   var parallelColumn=workers.submit(()->candidate.sample(sx,sz)).get(30,TimeUnit.SECONDS);
   if(!serialColumn.equals(parallelColumn))throw new IllegalStateException("parallel full-column mismatch");
   if(candidate.constructions()!=coordinates.size()+1)throw new IllegalStateException("duplicate or absent full-column witness");
   // Compare the new bank-only support query with the previous complete
   // sample representation against native CARVERS snapshots.
   for(var q:coordinates){
    int x=q.x*16+8,z=q.z*16+8;var column=baseline.sample(x,z);
    if(column.isEmpty())continue;
    var v=column.get();int bottom=Math.max(-63,v.groundY()-4),top=v.groundY();
    boolean oldBank=false;
    if(v.groundY()>=bottom&&v.groundY()<319&&!NativeCityPlan.fluid(v.state(v.groundY()+1))){
     for(int y=Math.min(top,v.groundY());y>=bottom;y--){
      String a=v.state(y),b=v.state(y-1);
      if(!NativeCityPlan.fluid(a)&&!NativeCityPlan.fluid(b)&&NativeCityPlan.solid(a)&&NativeCityPlan.solid(b)){oldBank=true;break;}
     }
    }
    if(oldBank!=NativeCityPlan.bankSupports(candidate,new HashMap<>(),x,z,bottom,top))throw new IllegalStateException("native bank-only parity mismatch "+q);
   }
   var batch=candidate.localBatch(18,-1);
   if(batch.size()!=9||candidate.cachedChunks()>64)throw new IllegalStateException("bounded local batch unavailable");
   for(var witness:batch)if(!baseline.chunk(witness.cx(),witness.cz()).digest().equals(witness.digest()))
    throw new IllegalStateException("batch actual native parity mismatch");
   // The trial native LRU must preserve a real working set beyond the
   // previous 16-entry bound: after nine more exact witnesses, the original
   // eight must still be cache hits rather than being regenerated.
   long constructed=candidate.constructions();
   for(var q:coordinates)if(!expected.get(q).digest().equals(candidate.chunk(q.x,q.z).digest()))
    throw new IllegalStateException("cached native witness drift");
   if(candidate.constructions()!=constructed||candidate.cachedChunks()<=16||candidate.cacheHits()<coordinates.size())
    throw new IllegalStateException("native working set repeatedly reconstructed");
   log.accept("WWL PARALLEL EXACT PASS "+tasks.size()+" demands "+coordinates.size()+" unique serial seconds="+serial+" parallel seconds="+(System.nanoTime()-start)/1e9);
  }catch(Exception ex){throw new IllegalStateException("parallel exact qualification",ex);}
  finally{workers.shutdownNow();candidate.closeExactWorkers();}
 }
}
