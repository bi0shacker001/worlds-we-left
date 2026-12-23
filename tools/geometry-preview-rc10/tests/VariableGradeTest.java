package com.oniimediaworks.firstlightworld;
import java.util.*;
public final class VariableGradeTest {
 static void check(boolean v){if(!v)throw new AssertionError();}
 public static void main(String[] args){
  var m=new WorldManifest(1,"test",42,-16,15,-16,15,72,8,false,4,3,"preview","","",new LifecyclePolicy(false,"protective",true,true,null,1),"","fresh-test","minecraft:plains",null,"shared-graded-field-v1",new WorldManifest.Basements(true,60));
  var c=new CityOperations.Chunk(-1,-1);
  var plan=new CityOperations.ChunkPlan(List.of(new CityOperations.Mask(6,4,15,15)),List.of(),Map.of(8*16+6,80,9*16+6,76),List.of());
  var mask=new TransitionMask(m,new CityOperations(Map.of(c,plan)));
  check(mask.target(-11,-8,42)>75);
  check(mask.target(-11,-7,42)>72);
  check(mask.target(-18,-8,42)==42);
  check(plan.groundY(6,8,72)==80&&plan.groundY(6,7,72)==72);
  System.out.println("Variable dry boundary elevations, same shared per-column grades, exact outer donor and deterministic nearest-anchor tests passed");
 }
}
