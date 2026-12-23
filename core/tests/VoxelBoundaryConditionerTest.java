package com.oniimediaworks.wwlboundary;
import java.util.*;
import static com.oniimediaworks.wwlboundary.ExteriorAudit.*;
import static com.oniimediaworks.wwlboundary.VoxelBoundaryConditioner.*;
public final class VoxelBoundaryConditionerTest{
 static final Pin PIN=new Pin(new UUID(0,1),42,"native-exact","0".repeat(64));
 static final Cell S=new Cell("minecraft:stone",Kind.GEOLOGY,"plains",false),A=new Cell("minecraft:cave_air",Kind.AIR,"plains",false),W=new Cell("minecraft:water[level=0]",Kind.WATER,"plains",false),O=new Cell("minecraft:diamond_ore",Kind.GEOLOGY,"plains",false);
 static void check(boolean b){if(!b)throw new AssertionError();}
 static Volume v(int x,int z,boolean cave){
  Cell[] a=new Cell[32*256];Arrays.fill(a,S);
  if(cave)for(int y=9;y<=13;y++)for(int zz=4;zz<=12;zz++)for(int xx=12;xx<=15;xx++)a[(y*16+zz)*16+xx]=A;
  if(x==0&&z==0){a[(10*16+5)*16]=O;a[(11*16+11)*16+3]=W;}
  return new Volume(PIN,new Coordinates(x,z),0,32,Evidence.KNOWN_NATIVE,a);
 }
 static List<Neighbor> ns(){
  var n=new ArrayList<Neighbor>();for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)if(x!=0||z!=0)n.add(new Neighbor(x,z,Availability.CAPTURED,v(x,z,x==-1&&z==0)));return n;
 }
 public static void main(String[] args){
  Volume t=v(0,0,false);String old=t.digest();List<Neighbor> n=ns();Settings s=new Settings(6,18,3,4096);Plan p=condition(t,n,s);
  check(p.eligibleBoundaryCells()>0&&p.qualifiedBoundaryMismatches()==0&&p.interiorEdits()>0&&p.edits().stream().anyMatch(e->e.boundaryConstraint()&&e.position().x()==0&&e.exactAfter().equals("minecraft:cave_air")));
  check(p.edits().stream().noneMatch(e->e.exactBefore().contains("ore")||e.exactBefore().contains("water")));
  var reverse=new ArrayList<>(n);Collections.reverse(reverse);check(condition(t,reverse,s).edits().equals(p.edits())&&t.digest().equals(old));
  reverse.set(0,new Neighbor(reverse.get(0).dx(),reverse.get(0).dz(),Availability.UNAVAILABLE,null));
  try{condition(t,reverse,s);throw new AssertionError();}catch(IllegalArgumentException expected){}
  System.out.println("3-D pre-noise cave-band occupancy: simultaneous faces, donor interior correction, exact qualified constraints, protected fluid/ore, order-independent delta, no old writes passed ("+p.edits().size()+" cells)");
 }
}
