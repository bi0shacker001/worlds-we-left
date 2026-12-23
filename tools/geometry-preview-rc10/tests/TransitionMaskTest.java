package com.oniimediaworks.firstlightworld;
import java.util.*;
public final class TransitionMaskTest {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static WorldManifest m(){return new WorldManifest(1,"test",42,-16,15,-16,15,72,8,false,4,3,"preview","","",new LifecyclePolicy(false,"protective",true,true,null,1),"","fresh-test","minecraft:plains",null,"flat-grade-v1",new WorldManifest.Basements(false,-64));}
 public static void main(String[] args){
  // Check exact EDT against brute-force oracle over many deterministic irregular masks.
  Random r=new Random(42);
  for(int trial=0;trial<100;trial++){
   int w=5+r.nextInt(20),h=5+r.nextInt(20);BitSet bs=new BitSet(w*h);
   for(int i=0;i<w*h;i++)if(r.nextDouble()<.15)bs.set(i);bs.set(r.nextInt(w*h));
   int[] out=TransitionMask.distanceField(w,h,bs);
   for(int y=0;y<h;y++)for(int x=0;x<w;x++){
    int d2=Integer.MAX_VALUE;for(int j=bs.nextSetBit(0);j>=0;j=bs.nextSetBit(j+1))d2=Math.min(d2,(x-j%w)*(x-j%w)+(y-j/w)*(y-j/w));
    check(out[y*w+x]==d2);
   }
  }
  // A stepped city anchor inset; no rectangular synthetic apron.
  var chunk=new CityOperations.Chunk(-1,-1);
  var masks=List.of(new CityOperations.Mask(6,4,15,15));
  var ops=List.of(new CityOperations.Op(3,72,8,3,72,8,"minecraft:water"));
  var nativePlan=new CityOperations(Map.of(chunk,new CityOperations.ChunkPlan(masks,ops)));
  var mask=new TransitionMask(m(),nativePlan);
  check(mask.distance(-10,-8)==0);
  check(mask.distance(-11,-8)==1&&mask.eligible(-11,-8));
  check(mask.distance(-16,-8)==6&&mask.eligible(-16,-8));
  check(mask.distance(-18,-8)==8&&!mask.eligible(-18,-8)&&mask.target(-18,-8,42)==42);
  check(mask.target(-11,-8,42)>68);
  check(!mask.eligible(-13,-8)); // explicit water operation
  // Enclosed ungraded interior hole remains natural, not a target.
  var ring=new CityOperations(Map.of(chunk,new CityOperations.ChunkPlan(List.of(
    new CityOperations.Mask(2,2,13,2),new CityOperations.Mask(2,13,13,13),
    new CityOperations.Mask(2,3,2,12),new CityOperations.Mask(13,3,13,12)),List.of())));
  var closed=new TransitionMask(m(),ring);
  check(!closed.eligible(-8,-8));check(closed.eligible(-15,-8));
  System.out.println("100 exact EDT oracle comparisons, stepped negative-coordinate boundary, explicit water, exact outer and natural enclosed-pocket tests passed");
 }
}
