package com.oniimediaworks.wwlboundary;
import java.util.*;
import java.nio.file.*;
import java.io.*;
import static com.oniimediaworks.wwlboundary.ChunkPublicationLedger.*;
import static com.oniimediaworks.wwlboundary.DirectGenerationScheduler.*;

public final class DirectGenerationSchedulerTest{
 static final String PLAN="a".repeat(64),EV="b".repeat(64),SD="c".repeat(64);
 static final Key A=new Key(-4,22),B=new Key(-4,23),OLD=new Key(-3,22),BAD=new Key(-2,22);
 record Snapshot(Key key,boolean mismatch) implements ChunkSemanticDigest.Snapshot{
    public String dimension(){return "minecraft:overworld";}public int chunkX(){return key.x();}public int chunkZ(){return key.z();}
    public int minY(){return -64;}public int maxY(){return 319;}
    public String block(int x,int y,int z){return mismatch&&x==0&&y==0&&z==0?"minecraft:air":"minecraft:stone";}
    public String biome(int x,int y,int z){return "minecraft:plains";}
    public Collection<ChunkSemanticDigest.Tile> tiles(){return List.of();}
 }
 static Slice slice(Key k){return new Slice(k,PLAN,EV,SD,ChunkSemanticDigest.hash(new Snapshot(k,false)));}
 static void eq(Object x,Object y){if(!Objects.equals(x,y))throw new AssertionError(x+" != "+y);}
 interface Checked{void run()throws Exception;}
 static void reject(Checked r)throws Exception{try{r.run();throw new AssertionError("must reject");}catch(IOException|IllegalArgumentException good){}}
 public static void main(String[] args)throws Exception{
    Path dir=Files.createTempDirectory("wwl-scheduler-pure-");
    try{
      Map<Key,Observation> actual=new HashMap<>();
      actual.put(A,Observation.absent());actual.put(B,Observation.absent());actual.put(OLD,Observation.full(slice(OLD).expectedFullDigest()));actual.put(BAD,Observation.absent());
      Map<Key,Slice> plans=new HashMap<>();for(Key k:actual.keySet())plans.put(k,slice(k));
      WorldPlan p=k->k.equals(A)||k.equals(B)?List.of(plans.get(A),plans.get(B)):List.of(plans.get(k));
      ExistingProbe probe=k->actual.getOrDefault(k,new Observation(ActualStatus.UNKNOWN,null));
      ChunkPublicationLedger journal=new ChunkPublicationLedger(dir,PLAN);
      DirectGenerationScheduler s=new DirectGenerationScheduler(journal,p,probe,8);
      List<String> writes=new ArrayList<>();
      eq(s.prepare(B).reserved(),Set.of(A,B));eq(writes.isEmpty(),true); // planning ahead, no pregeneration
      reject(()->s.writeTypedMetadata(A,x->writes.add("illegal")));
      reject(()->s.verifyBeforePublish(A,new Snapshot(A,false)));
      s.writeTerrainAndFeatures(B,x->writes.add("terrain-B"));
      s.writeTypedMetadata(B,x->writes.add("metadata-B"));
      actual.put(B,Observation.full(plans.get(B).expectedFullDigest()));
      eq(s.verifyBeforePublish(B,new Snapshot(B,false)).state(),State.COMMITTED);
      eq(journal.lookup(A).orElseThrow().state(),State.PREPARED); // adjacent unpublished, no write
      eq(s.prepare(A).alreadyPublished(),Set.of(B));eq(s.prepare(A).reserved(),Set.of(A));
      reject(()->s.writeTerrainAndFeatures(B,x->writes.add("rewrite")));
      s.writeTerrainAndFeatures(A,x->writes.add("terrain-A"));s.writeTypedMetadata(A,x->writes.add("metadata-A"));
      actual.put(A,Observation.full(plans.get(A).expectedFullDigest()));
      eq(s.verifyBeforePublish(A,new Snapshot(A,false)).state(),State.COMMITTED);
      eq(writes,List.of("terrain-B","metadata-B","terrain-A","metadata-A"));
      eq(s.mayReadPublished(plans.get(B)),true);
      // Prior player edit doesn't give rewrite authority or remove historical publication.
      actual.put(B,Observation.full("d".repeat(64)));eq(s.mayReadPublished(plans.get(B)),true);
      reject(()->s.prepare(OLD));eq(journal.lookup(OLD).isEmpty(),true);
      s.prepare(BAD);s.writeTerrainAndFeatures(BAD,x->{});s.writeTypedMetadata(BAD,x->{});
      reject(()->s.verifyBeforePublish(BAD,new Snapshot(BAD,true)));
      eq(journal.lookup(BAD).orElseThrow().state(),State.PREPARED);
      eq(s.mayReadPublished(plans.get(BAD)),false);
      // New scheduler process cannot reclaim unresolved partial generation.
      DirectGenerationScheduler restarted=new DirectGenerationScheduler(new ChunkPublicationLedger(dir,PLAN),p,probe,8);
      reject(()->restarted.prepare(BAD));
      System.out.println("DirectGenerationScheduler PASS: real durable reservations, plan-ahead no writes, reverse/single-chunk stages, exact commit before publication, old/refused/failed no rewrite.");
    }finally{try(var files=Files.walk(dir)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
 }
}
