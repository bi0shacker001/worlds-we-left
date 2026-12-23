package com.oniimediaworks.firstlightworld;
import java.nio.file.*;
import java.util.*;
public final class DirectPlanTest{
 public static void main(String[] args)throws Exception{
  var p=DirectPlan.read(Path.of(args[0]),args[1],args[2]);
  var counts=new EnumMap<DirectPlan.Ownership,Integer>(DirectPlan.Ownership.class);
  long operations=0,blocks=0,beds=0,entities=0,emptyChests=0,lootChests=0,quarts=0;
  var keys=new ArrayList<>(p.chunks());keys.sort(Comparator.comparingInt(CityOperations.Chunk::x).thenComparingInt(CityOperations.Chunk::z));
  var snapshots=new HashMap<CityOperations.Chunk,Integer>();
  for(var key:keys){
   var s=p.slice(key.x(),key.z());
   if(!s.planned())throw new AssertionError("empty registered chunk");
   snapshots.put(key,s.hashCode());
   int expectedQuarts=0;
   for(var e:s.columns().entrySet()){
    var c=e.getValue();counts.merge(c.ownership(),1,Integer::sum);
    if(c.ownership()==DirectPlan.Ownership.CITY)expectedQuarts|=1<<(((e.getKey()/16)/4)*4+(e.getKey()%16)/4);
    if((c.donorGroundY()!=null)!=(c.ownership()==DirectPlan.Ownership.APRON))throw new AssertionError("donor owner");
    if((c.apronDistance()!=null)!=(c.ownership()==DirectPlan.Ownership.APRON))throw new AssertionError("distance owner");
   }
   if(expectedQuarts!=s.cityBiomeQuarts())throw new AssertionError("city-only biome mask");
   quarts+=Integer.bitCount(s.cityBiomeQuarts());
   for(var o:s.operations()){
    operations++;
    for(int z=o.z0();z<=o.z1();z++)for(int x=o.x0();x<=o.x1();x++){
     var col=s.column(x,z);if(col==null||col.ownership()==DirectPlan.Ownership.APRON)throw new AssertionError("operation ownership");
     blocks+=o.y1()-o.y0()+1;
    }
    if(o.state().startsWith("minecraft:red_bed["))beds++;
   }
   for(var be:s.blockEntities()){
    entities++;
    if(be.id().equals("minecraft:chest")){if(be.lootTable()==null){if(be.lootSeed()!=null)throw new AssertionError("empty chest seed");emptyChests++;}else{if(be.lootSeed()==null)throw new AssertionError("loot chest seed");lootChests++;}}
    if(Math.floorDiv(be.x(),16)!=key.x()||Math.floorDiv(be.z(),16)!=key.z())throw new AssertionError("BE chunk scope");
    String state=null;int x=Math.floorMod(be.x(),16),z=Math.floorMod(be.z(),16);
    for(var o:s.operations())if(x>=o.x0()&&x<=o.x1()&&z>=o.z0()&&z<=o.z1()&&be.y()>=o.y0()&&be.y()<=o.y1())state=o.state();
    if(!be.blockState().equals(state))throw new AssertionError("BE final state");
   }
  }
  Collections.reverse(keys);
  for(var key:keys)if(!Objects.equals(snapshots.get(key),p.slice(key.x(),key.z()).hashCode()))throw new AssertionError("request order");
  if(p.slice(12000,-14000).planned())throw new AssertionError("outside plan");
  System.out.printf("Direct chunk slice audit PASS chunks=%d grades=%s ordered_ops=%d block_volume=%d beds=%d BEs=%d emptyChests=%d lootChests=%d horizontal_city_quarts=%d reverse order and BE-state matches PASS%n",keys.size(),counts,operations,blocks,beds,entities,emptyChests,lootChests,quarts);
 }
}
