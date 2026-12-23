package com.oniimediaworks.wwlboundary.detached;

import java.util.*;
import java.util.function.Consumer;

/** Hosted native-only parity/measurement. Excludes native construction from
 * projection timings and verifies both cached API paths use same evidence. */
public final class GroundProjectionParity {
 private GroundProjectionParity(){}
 public static void run(VirtualTerrainSource source,List<int[]> chunks,Consumer<String> log){
  if(chunks.isEmpty()||chunks.size()>16)throw new IllegalArgumentException("bounded parity fixture");
  int checked=0,known=0;long fullNanos=0,groundNanos=0;
  for(int[] coord:chunks){
   if(coord.length!=2)throw new IllegalArgumentException("chunk pair");
   var evidence=source.chunk(coord[0],coord[1]);
   long constructions=source.constructions();
   int[] expected=new int[256],actual=new int[256];Arrays.fill(expected,Integer.MIN_VALUE);
   long t=System.nanoTime();
   for(int z=0;z<16;z++)for(int x=0;x<16;x++){
    var column=source.sample(coord[0]*16+x,coord[1]*16+z);
    if(column.isPresent()){
     var c=column.orElseThrow();
     // Ensure original complete API still includes complete contiguous RLE
     // and quart biomes; this path is retained for lateral support.
     if(c.biomeQuarts().size()!=96||c.runs().isEmpty())throw new IllegalStateException("incomplete full column");
     expected[x+16*z]=c.groundY();known++;
    }
   }
   fullNanos+=System.nanoTime()-t;t=System.nanoTime();
   for(int z=0;z<16;z++)for(int x=0;x<16;x++){
    actual[x+16*z]=VirtualTerrainSource.groundY(evidence,x,z).orElse(Integer.MIN_VALUE);
   }
   groundNanos+=System.nanoTime()-t;
   if(!Arrays.equals(expected,actual)||source.constructions()!=constructions)
    throw new IllegalStateException("ground-only projection parity/cache failure "+Arrays.toString(coord));
   checked+=256;
  }
  if(known==0)throw new IllegalStateException("fixture contains no qualified ground");
  log.accept("WWL GROUND PROJECTION PASS columns="+checked+" qualified="+known+" wholeColumnNs="+fullNanos+" groundOnlyNs="+groundNanos+" nativeConstructionsDuringProjection=0");
 }
}
