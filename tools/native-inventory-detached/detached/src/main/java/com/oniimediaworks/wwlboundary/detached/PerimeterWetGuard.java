package com.oniimediaworks.wwlboundary.detached;
import java.util.*;
import java.util.function.*;

/** Exact wet column authorization, separate from generic dry operations.
 * A bank-supported wet deck cannot write fluid. A declared isolated pier
 * may replace only exact contiguous native source water above a solid bed.
 * No blanket liquid, flowing water, vegetation, cave or BE removal. */
final class PerimeterWetGuard {
 record Column(int x,int z,int bed,int water,boolean pier){}
 static void need(boolean c,String why){if(!c)throw new IllegalArgumentException(why);}
 static boolean air(String s){return Set.of("minecraft:air","minecraft:cave_air","minecraft:void_air").contains(s);}
 static boolean ordinaryWater(String s){return s.matches("minecraft:water\\[level=(?:[0-9]|1[0-5])\\]");}
 static boolean wetSurface(String s){return ordinaryWater(s)||s.startsWith("minecraft:kelp")||s.startsWith("minecraft:seagrass")||s.startsWith("minecraft:tall_seagrass")||s.contains("waterlogged=true");}
 static boolean structural(String s){return s!=null&&(s.equals("minecraft:stone_bricks")||s.equals("minecraft:chiseled_stone_bricks")||s.startsWith("minecraft:stone_brick_stairs["));}
 static boolean material(String s){return structural(s)||s.equals("minecraft:air");}
 static void validate(Column c,Map<Integer,String> writes,IntFunction<String> nativeState,Predicate<String> solid){
  need(c.bed>=-63&&c.water>c.bed&&c.water<=200&&c.water-c.bed<=64,"invalid wet column vertical bounds");
  need(!writes.isEmpty(),"empty wet wall column");
  need(wetSurface(nativeState.apply(c.water)),"native observed wet surface drift");
  // A span never touches its riverbed. Its support is the independently
  // planned dry banks and sparse actual piers, not every underwater
  // column. Only a pier requires direct solid native substrate.
  if(c.pier)need(solid.test(nativeState.apply(c.bed))&&solid.test(nativeState.apply(c.bed-1)),
       "actual pier substrate unsupported at "+c.bed+": "+nativeState.apply(c.bed)+"/"+nativeState.apply(c.bed-1));
  for(int y=c.bed+1;y<=c.water;y++){
   if(c.pier){
    need(ordinaryWater(nativeState.apply(y)),"pier native water column drift at "+y+": "+nativeState.apply(y));
    need("minecraft:stone_bricks".equals(writes.get(y)),"pier not complete solid water-column support");
   }else need(!writes.containsKey(y),"unapproved liquid write");
  }
  int lowest=writes.keySet().stream().mapToInt(Integer::intValue).min().orElseThrow();
  int highest=writes.keySet().stream().mapToInt(Integer::intValue).max().orElseThrow();
  need(lowest>=c.bed+1&&highest<=c.water+28,"wet wall beyond bounded height");
  need(c.pier||lowest>c.water,"deck replaces water without pier");
  boolean gap=false;
  for(int y=lowest;y<=highest;y++){
   String state=writes.get(y);
   if(state==null||air(state))gap=true;
   else{need(!gap&&structural(state),"wet wall support gap or nonstructural material");}
  }
  need(highest>c.water&&writes.containsKey(c.pier?c.water+1:lowest)&&structural(writes.get(c.pier?c.water+1:lowest)),"wet wall does not reach above water");
  for(var e:writes.entrySet()){
   int y=e.getKey();String next=e.getValue();
   need(material(next),"unsupported wet wall material");
   if(y>c.water)need(air(nativeState.apply(y)),"wet span native upper obstruction");
  }
 }
}
