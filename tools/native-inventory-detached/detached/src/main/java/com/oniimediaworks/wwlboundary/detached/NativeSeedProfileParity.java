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
