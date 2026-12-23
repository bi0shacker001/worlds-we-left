package com.oniimediaworks.firstlightworld;
import java.util.*;
import static com.oniimediaworks.firstlightworld.LazyAdmission.*;
public final class LazyAdmissionTest{
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] a){
  var c=new CityOperations.Chunk(-2,3);var plan=Set.of(c);String h="a".repeat(64);
  var m=new HashMap<CityOperations.Chunk,Evidence>();
  var d=LazyAdmission.check(c,1,2,plan,h,m);
  check(!d.allowVisibility()&&d.missingNativeHalo().size()==25&&d.missingAuditedVisible().size()==1);
  for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++)m.put(new CityOperations.Chunk(c.x()+dx,c.z()+dz),new Evidence(State.NATIVE_FULL,h,false));
  check(!LazyAdmission.check(c,1,2,plan,h,m).allowVisibility());
  m.put(c,new Evidence(State.AUDITED,h,true));check(LazyAdmission.check(c,1,2,plan,h,m).allowVisibility());
  m.put(c,new Evidence(State.PLAYER_MODIFIED,h,true));check(LazyAdmission.check(c,1,2,plan,h,m).allowVisibility());
  m.put(c,new Evidence(State.PLAYER_MODIFIED,"b".repeat(64),true));check(!LazyAdmission.check(c,1,2,plan,h,m).allowVisibility());
  try{LazyAdmission.requireCurrentAdapter(Mode.ON_DEMAND);throw new AssertionError();}catch(IllegalArgumentException expected){}
  System.out.println("Lazy admission: exact plan, complete feature halo, audited visible chunks, preserved player-modified origin, current adapter fail closed");
 }
}
