package com.oniimediaworks.wwlboundary.detached;
import java.util.*;
public final class WetMarkIntentsTest{
 static final WetMarkIntents.Ownership NEW=WetMarkIntents.Ownership.NEW_PLAN_UNPUBLISHED;
 static final WetMarkIntents.Cell STONE=new WetMarkIntents.Cell("minecraft:stone","net.minecraft.world.level.block.Block","minecraft:empty",true,false,0,false,false,NEW);
 static final WetMarkIntents.Cell WATER=new WetMarkIntents.Cell("minecraft:water[level=0]","net.minecraft.world.level.block.LiquidBlock","minecraft:water",false,true,8,true,false,NEW);
 static WetMarkIntents.Kind one(WetMarkIntents.PackedMark m,Map<WetMarkIntents.Pos,WetMarkIntents.Cell> cells){
  var p=WetMarkIntents.classify(-1,-2,List.of(m),cells::get);
  if(p.nativeWriteAuthorized()||p.marks().get(0).nativeWriteAuthorized())throw new AssertionError("preview authorized");
  return p.marks().get(0).kind();
 }
 static void eq(Object a,Object b){if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
 public static void main(String[] args){
  var m=new WetMarkIntents.PackedMark(-4,0x3f2);var p=m.decode(-1,-2);eq(p,new WetMarkIntents.Pos(-14,-49,-29));
  var map=new HashMap<WetMarkIntents.Pos,WetMarkIntents.Cell>();
  for(int x=-2;x<=2;x++)for(int y=-2;y<=2;y++)for(int z=-2;z<=2;z++)map.put(p.add(x,y,z),STONE);
  map.put(p,WATER);eq(one(m,map),WetMarkIntents.Kind.SEALED_SOURCE_WATER_NOOP_CANDIDATE);
  map.remove(p.add(-2,0,0));eq(one(m,map),WetMarkIntents.Kind.WATER_SOURCE_OPEN_OR_UNKNOWN_REACH);
  map.put(p.add(-2,0,0),STONE);
  map.put(p.add(1,0,0),new WetMarkIntents.Cell("minecraft:air","net.minecraft.world.level.block.AirBlock","minecraft:empty",true,false,0,false,false,NEW));eq(one(m,map),WetMarkIntents.Kind.WATER_SOURCE_OPEN_OR_UNKNOWN_REACH);
  map.put(p.add(1,0,0),WATER);eq(one(m,map),WetMarkIntents.Kind.STATIONARY_SOURCE_WATER_NOOP_CANDIDATE);
  map.put(p.add(0,1,0),new WetMarkIntents.Cell("minecraft:air","net.minecraft.world.level.block.AirBlock","minecraft:empty",true,false,0,false,false,NEW));eq(one(m,map),WetMarkIntents.Kind.STATIONARY_SOURCE_WATER_NOOP_CANDIDATE);
  map.put(p.add(0,-1,0),new WetMarkIntents.Cell("minecraft:air","net.minecraft.world.level.block.AirBlock","minecraft:empty",true,false,0,false,false,NEW));eq(one(m,map),WetMarkIntents.Kind.WATER_SOURCE_OPEN_OR_UNKNOWN_REACH);
  map.put(p.add(0,-1,0),STONE);
  map.put(p,new WetMarkIntents.Cell("minecraft:water[level=1]","net.minecraft.world.level.block.LiquidBlock","minecraft:flowing_water",false,false,7,true,false,NEW));eq(one(m,map),WetMarkIntents.Kind.WATER_FLOWING);
  map.put(p,new WetMarkIntents.Cell("minecraft:lava[level=0]","net.minecraft.world.level.block.LiquidBlock","minecraft:lava",false,true,8,true,false,NEW));eq(one(m,map),WetMarkIntents.Kind.LAVA);
  map.put(p,new WetMarkIntents.Cell("minecraft:oak_fence[waterlogged=true]","net.minecraft.world.level.block.FenceBlock","minecraft:water",false,true,8,false,false,NEW));eq(one(m,map),WetMarkIntents.Kind.WATERLOGGED_OR_COMBINED_SHAPE);
  map.put(p,STONE);eq(one(m,map),WetMarkIntents.Kind.DRY_SHAPE);
  map.put(p,new WetMarkIntents.Cell(WATER.blockState(),WATER.blockClass(),WATER.fluidId(),false,true,8,true,false,WetMarkIntents.Ownership.OLD_IMMUTABLE));eq(one(m,map),WetMarkIntents.Kind.IMMUTABLE_OR_UNOWNED_MARK);
  map.put(p,WATER);var duplicate=WetMarkIntents.classify(-1,-2,List.of(m,m),map::get);eq(duplicate.marks().get(1).kind(),WetMarkIntents.Kind.DUPLICATE_NATIVE_MARK);
  try{new WetMarkIntents.PackedMark(0,4096);throw new AssertionError();}catch(IllegalArgumentException good){}
  System.out.println("Wet mark exact decode/order/ownership and no-admission classifier tests passed");
 }
}
