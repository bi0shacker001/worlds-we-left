package com.oniimediaworks.wwlboundary.detached;

import java.util.*;
import java.util.function.Consumer;

/** Hosted exact direct-vs-exhaustive row parity and stage timing diagnostic.
 * Invoke from one detached worker on a clean qualified runtime only. */
public final class NativeSeedProfileParity {
 private NativeSeedProfileParity(){}
 public record Target(int cx,int cz){}
 public static void run(VirtualTerrainSource source,List<Target> targets,Consumer<String> log){
  if(targets.isEmpty()||targets.size()>32||new HashSet<>(targets).size()!=targets.size())throw new IllegalArgumentException("bounded distinct parity targets");
  long slow=0,fast=0;int rows=0,wet=0,dry=0,snow=0,caveMarks=0;
  for(int i=0;i<targets.size();i++){
   Target t=targets.get(i);NativeSeedProfile.SurfaceChunk legacy,direct;
   long a=System.nanoTime(),b,c;
   // Alternate order to reduce first-stage JIT bias; both paths generate from
   // actual seed, direct bypasses full snapshot cache.
   if(i%2==0){legacy=NativeSeedProfile.legacy(source,t.cx(),t.cz());b=System.nanoTime();direct=source.profileChunk(t.cx(),t.cz());c=System.nanoTime();slow+=b-a;fast+=c-b;}
   else{direct=source.profileChunk(t.cx(),t.cz());b=System.nanoTime();legacy=NativeSeedProfile.legacy(source,t.cx(),t.cz());c=System.nanoTime();fast+=b-a;slow+=c-b;}
   if(!direct.equals(legacy)){
    for(int j=0;j<Math.min(legacy.columns().size(),direct.columns().size());j++)if(!direct.columns().get(j).equals(legacy.columns().get(j)))
     throw new IllegalStateException("direct profile row mismatch "+t+" row="+j+" legacy="+legacy.columns().get(j)+" direct="+direct.columns().get(j));
    throw new IllegalStateException("direct profile metadata/hash mismatch "+t);
   }
   rows+=direct.columns().size();wet+=direct.surfaceWaterColumns();dry+=256-direct.surfaceWaterColumns();caveMarks+=direct.postprocessMarks();
   snow+=(int)direct.columns().stream().filter(v->v.biome().contains("snowy")||v.biome().contains("frozen")||v.biome().contains("ice_spikes")).count();
   log.accept("WWL DIRECT PROFILE PARITY "+t.cx()+","+t.cz()+" rows=256 wet="+direct.surfaceWaterColumns()+" marks="+direct.postprocessMarks()+" digest="+direct.digest()+" legacy/direct duration ns="+(i%2==0?(b-a)+"/"+(c-b):(c-b)+"/"+(b-a)));
  }
  log.accept("WWL DIRECT PROFILE PARITY PASS chunks="+targets.size()+" rows="+rows+" wet="+wet+" dry="+dry+" snowy="+snow+" postprocessMarks="+caveMarks+" exhaustiveNs="+slow+" directNs="+fast+" (native gen included, no claimed speed target)");
 }
 /** Exact direct vs exhaustive PRE-CARVERS rows, plus honest comparison
  * with fully carver-resolved rows; the latter may differ legitimately. */
 public static void runPreCarvers(VirtualTerrainSource source,List<Target> targets,Consumer<String> log){
  if(targets.isEmpty()||targets.size()>32||new HashSet<>(targets).size()!=targets.size())throw new IllegalArgumentException("bounded distinct preliminary parity targets");
  long preliminaryNs=0,fullNs=0;int differing=0,total=0;
  for(Target t:targets){
   long a=System.nanoTime();var direct=source.preliminaryProfileChunk(t.cx(),t.cz());long b=System.nanoTime();
   var legacy=NativeSeedProfile.legacyPreliminary(source,t.cx(),t.cz());
   if(!direct.equals(legacy))throw new IllegalStateException("PRE-CARVERS direct/exhaustive parity mismatch "+t);
   long c=System.nanoTime();var complete=source.profileChunk(t.cx(),t.cz());long d=System.nanoTime();
   int diff=0;for(int i=0;i<256;i++)if(!direct.columns().get(i).equals(complete.columns().get(i)))diff++;
   differing+=diff;total+=256;preliminaryNs+=b-a;fullNs+=d-c;
   log.accept("WWL PRECARVER PROFILE PARITY "+t.cx()+","+t.cz()+" rows=256 carverChangedRows="+diff+" preStage="+direct.stage()+" fullStage="+complete.stage()+" preNs="+(b-a)+" fullNs="+(d-c));
  }
  log.accept("WWL PRECARVER PROFILE PARITY PASS rows="+total+" carverChangedRows="+differing+" preliminaryNs="+preliminaryNs+" completeNs="+fullNs+" (not final terrain)");
 }
 /** Hosted 1-vs-2-worker exact profile file parity plus reversed independent
  * cold-chunk projection order. Does not compare stock tie history semantics. */
 public static void parallelParity(VirtualTerrainSource source,java.nio.file.Path scratch,
                                   int minX,int maxX,int minZ,int maxZ,Consumer<String> log)throws java.io.IOException{
  java.nio.file.Files.createDirectories(scratch);
  var a=scratch.resolve("preliminary-serial.json");var b=scratch.resolve("preliminary-parallel.json");
  long t0=System.nanoTime();
  NativeSeedProfile.writePreliminary(source,a,minX,maxX,minZ,maxZ,1);
  long t1=System.nanoTime();
  NativeSeedProfile.writePreliminary(source,b,minX,maxX,minZ,maxZ,2);
  long t2=System.nanoTime();
  if(java.nio.file.Files.mismatch(a,b)!=-1)throw new IllegalStateException("parallel preliminary profile bytes differ");
  var forward=new ArrayList<NativeSeedProfile.SurfaceChunk>();
  try(var batch=new PreliminarySurveyBatch(source,Math.floorDiv(minX,16),Math.floorDiv(maxX,16),Math.floorDiv(minZ,16),Math.floorDiv(maxZ,16),2)){
   for(int cx=Math.floorDiv(minX,16);cx<=Math.floorDiv(maxX,16);cx++)for(int cz=Math.floorDiv(minZ,16);cz<=Math.floorDiv(maxZ,16);cz++)forward.add(batch.next(cx,cz));
  }
  for(int i=forward.size()-1;i>=0;i--){var expected=forward.get(i);if(!expected.equals(source.preliminaryProfileChunk(expected.cx(),expected.cz())))throw new IllegalStateException("cold climate reverse order mismatch");}
  log.accept("WWL PARALLEL PRECARVER PARITY PASS chunks="+forward.size()+" exactFileBytes="+java.nio.file.Files.size(a)+" oneWorkerNs="+(t1-t0)+" twoWorkerNs="+(t2-t1)+" reverseColdChunks=exact policy="+PreliminaryClimate.POLICY);
 }
 /** Public seed20261223 known dry/snow and wet samples from prior actual CI;
  * caller may supply additional independently selected cave/other seed targets. */
 public static List<Target> publicTargets(){return List.of(new Target(-21,22),new Target(-32,31),new Target(37,-29),new Target(-20,22),new Target(10,-8));}
 public static void scoutRepeat(VirtualTerrainSource s,int minX,int maxX,int minZ,int maxZ,Consumer<String> log){
  long start=System.nanoTime();
  var a=NativeSeedScout.rank(s,minX,maxX,minZ,maxZ,500,750,48,64,128,4);
  long mid=System.nanoTime();
  var b=NativeSeedScout.rank(s,minX,maxX,minZ,maxZ,500,750,48,64,128,4);
  if(!a.equals(b))throw new IllegalStateException("sparse native scout nondeterminism");
  log.accept("WWL SPARSE SCOUT PASS uniqueNoiseSamples="+a.uniqueNoiseSamples()+" windows="+a.considered()+" ranked="+a.ranked()+" firstNs="+(mid-start)+" secondNs="+(System.nanoTime()-mid));
 }
}
