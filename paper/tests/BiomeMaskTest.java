package com.oniimediaworks.firstlightworld;
import java.util.*;
public final class BiomeMaskTest {
 public static void main(String[] args){
  var plan=new CityOperations.ChunkPlan(
   List.of(new CityOperations.Mask(3,3,4,4),new CityOperations.Mask(15,15,15,15)),
   List.of(new CityOperations.Op(8,72,12,8,73,12,"minecraft:stone")));
  var q=PaperCityStage.biomeQuarts(plan);
  if(!q.equals(BitSet.valueOf(new long[]{(1L<<0)|(1L<<1)|(1L<<4)|(1L<<5)|(1L<<15)|(1L<<14)})))throw new AssertionError(q);
  System.out.println("Exact any-intersection city quart mask, negative-chunk-local boundaries and explicit operation cells passed");
 }
}
