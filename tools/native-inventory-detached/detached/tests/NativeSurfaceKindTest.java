package com.oniimediaworks.wwlboundary.detached;
public final class NativeSurfaceKindTest{
 public static void main(String[] args){
  for(String s:java.util.List.of("packed_ice","blue_ice","snow_block","obsidian","magenta_terracotta","nether_quartz_ore"))
   if(!NativeSurfaceKind.geology(s)||NativeSurfaceKind.skip("minecraft:"+s))throw new AssertionError("stable geological surface "+s);
  for(String s:java.util.List.of("ice","frosted_ice[age=0]","water[level=0]","water[level=1]"))
   if(!NativeSurfaceKind.wet("minecraft:"+s)||!NativeSurfaceKind.skip("minecraft:"+s))throw new AssertionError("wet surface "+s);
  for(String s:java.util.List.of("fictional_ore","fictional_terracotta","oak_log","oak_leaves","oak_leaves[waterlogged=true]","oak_fence[waterlogged=true]","lava"))
   if(NativeSurfaceKind.geology(s)||NativeSurfaceKind.skip("minecraft:"+s))throw new AssertionError("unknown/hazard accepted "+s);
  if(PerimeterWetGuard.ordinaryWater("minecraft:ice")||!PerimeterWetGuard.wetSurface("minecraft:ice"))throw new AssertionError("ice pier policy");
  System.out.println("PASS exact explicit geological/frozen water classifier and pier distinction");
 }
}
