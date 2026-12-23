package com.oniimediaworks.wwlboundary;
import java.util.*;
import java.nio.file.*;
import java.io.*;
import static com.oniimediaworks.wwlboundary.ChunkPublicationLedger.*;
public final class ChunkPublicationLedgerTest{
 static final String PLAN="a".repeat(64),EVIDENCE="b".repeat(64),SLICE="c".repeat(64),FULL="d".repeat(64),BAD="e".repeat(64);
 static Slice s(int x,int z){return new Slice(new Key(x,z),PLAN,EVIDENCE,SLICE,FULL);}
 static void eq(Object x,Object y){if(!Objects.equals(x,y))throw new AssertionError(x+" != "+y);}
 interface Checked{void run()throws IOException;}
 static void reject(Checked r)throws IOException{try{r.run();throw new AssertionError("must reject");}catch(IOException|IllegalArgumentException good){}}
 public static void main(String[] args)throws IOException{
    Path dir=Files.createTempDirectory("wwl-ledger-pure-");
    try{
      var one=new ChunkPublicationLedger(dir,PLAN);
      var foreign=s(-1,2);
      eq(one.begin(foreign,Observation.full(FULL)).decision(),Decision.FOREIGN_OR_UNKNOWN);
      eq(one.lookup(foreign.key()).isEmpty(),true);
      var a=s(-4,22);var first=one.begin(a,Observation.absent());
      eq(first.decision(),Decision.WRITE_RESERVED);
      eq(one.begin(a,Observation.absent()).decision(),Decision.UNRESOLVED_PREPARED);
      reject(()->one.commit(first.record(),Observation.full(BAD)));eq(one.lookup(a.key()).orElseThrow().state(),State.PREPARED);
      reject(()->one.commit(new ChunkPublicationLedger.Record(a,State.PREPARED,UUID.randomUUID()),Observation.full(FULL)));
      var two=new ChunkPublicationLedger(dir,PLAN);
      // Restart after a crash: verify exact persisted FULL, no write claim.
      eq(two.reconcileCompleted(a,Observation.full(FULL)).state(),State.COMMITTED);
      eq(two.begin(a,Observation.full(BAD)).decision(),Decision.ALREADY_COMMITTED); // player's later edit never rewrites
      reject(()->two.begin(new Slice(a.key(),PLAN,EVIDENCE,BAD,FULL),Observation.full(FULL)));
      var b=s(-4,23);var second=two.begin(b,Observation.absent());eq(second.decision(),Decision.WRITE_RESERVED);
      reject(()->two.reconcileCompleted(b,Observation.absent()));
      eq(two.commit(second.record(),Observation.full(FULL)).state(),State.COMMITTED);
      eq(two.lookup(a.key()).orElseThrow().slice(),a);
      reject(()->new ChunkPublicationLedger(dir,BAD));
      // Concurrent worker admission: only one winner for one absent coordinate.
      var shared=s(-9,15);var pool=java.util.concurrent.Executors.newFixedThreadPool(4);
      try{
        java.util.List<java.util.concurrent.Future<Decision>> jobs=new ArrayList<>();
        for(int i=0;i<8;i++)jobs.add(pool.submit(()->new ChunkPublicationLedger(dir,PLAN).begin(shared,Observation.absent()).decision()));
        int winners=0;for(var job:jobs){Decision d=job.get();if(d==Decision.WRITE_RESERVED)winners++;else eq(d,Decision.UNRESOLVED_PREPARED);}
        eq(winners,1);
      }catch(java.util.concurrent.ExecutionException|InterruptedException ex){throw new IOException(ex);}finally{pool.shutdownNow();}

      // Corrupt journal cannot become absence or permit another write.
      Files.write(dir.resolve("c.-4.23.wwlj"),new byte[]{1,2,3});
      reject(()->two.begin(b,Observation.absent()));
      System.out.println("ChunkPublicationLedger PASS: exact absent-only fresh claim, no duplicate/old write, verification before publication, crash recovery without rewrite, identity drift/corruption fail-closed.");
    }finally{try(var stream=Files.walk(dir)){for(Path p:stream.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
 }
}
