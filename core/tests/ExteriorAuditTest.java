package com.oniimediaworks.wwlboundary;
import java.util.*;
import static com.oniimediaworks.wwlboundary.ExteriorAudit.*;
public final class ExteriorAuditTest {
 static final Pin PIN=new Pin(new UUID(0,1),42,"native-exact","0".repeat(64));
 static final Cell STONE=new Cell("minecraft:stone",Kind.GEOLOGY,"plains",false),AIR=new Cell("minecraft:air",Kind.AIR,"plains",false),WATER=new Cell("minecraft:water[level=0]",Kind.WATER,"river",false);
 static void expect(boolean b){if(!b)throw new AssertionError();}
 static Volume volume(int cx,int cz,boolean altered){
  Cell[] arr=new Cell[16*16*16];for(int y=0;y<16;y++)for(int x=0;x<16;x++)for(int z=0;z<16;z++)arr[(y*16+z)*16+x]=y<8?STONE:AIR;
  if(altered){arr[(4*16+2)*16]=AIR;arr[(8*16+2)*16]=WATER;arr[(12*16+5)*16+5]=STONE;}
  return new Volume(PIN,new Coordinates(cx,cz),0,16,Evidence.UNKNOWN,arr);
 }
 static List<Neighbor> context(boolean altered){
  var l=new ArrayList<Neighbor>();
  for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)if(dx!=0||dz!=0){var v=dx==1&&dz==0?volume(dx,dz,altered):null;l.add(new Neighbor(dx,dz,v!=null?Availability.CAPTURED:dx==0&&dz==-1?Availability.CONFIRMED_ABSENT:Availability.UNAVAILABLE,v));}return l;
 }
 public static void main(String[] args){
  Volume t=volume(0,0,false);var pure=audit(t,context(false),4);expect(pure.capturedNeighbors()==1&&pure.absentNeighbors()==1&&pure.unavailableNeighbors()==6);expect(pure.isolatedGeologyCandidateCells()==0);
  Face p=pure.faces().stream().filter(f->f.dx()==1&&f.dz()==0).findFirst().orElseThrow();expect(p.samples()==256&&p.deepAirFaceDisagreements()==0&&p.waterFaceDisagreements()==0);
  var change=audit(t,context(true),4).faces().stream().filter(f->f.dx()==1&&f.dz()==0).findFirst().orElseThrow();expect(change.deepAirFaceDisagreements()==1&&change.waterFaceDisagreements()==1&&change.biomeFaceDisagreements()==1&&!change.digest().equals(p.digest()));expect(change.provenance()==Evidence.UNKNOWN);
  var altered=audit(volume(0,0,true),context(false),4);expect(altered.isolatedGeologyCandidateCells()==1);
  var caves=altered.connectivity().stream().filter(c->c.kind()==Kind.AIR).findFirst().orElseThrow();
  expect(caves.components()==1&&caves.cells()==1&&caves.componentsWithUnknownFace()==1);
  var waters=altered.connectivity().stream().filter(c->c.kind()==Kind.WATER).findFirst().orElseThrow();
  expect(waters.components()==1&&waters.componentsWithUnknownFace()==1);
  var intentional=new StructureRegion("example:sky_island",5,5,12,12,5,5,"a".repeat(64),true);
  var allowed=audit(volume(0,0,true),context(false),4,new StructurePolicy(Set.of("example:sky_island"),List.of(intentional)));
  expect(allowed.intentionalFloatingStructureCandidates()==1&&allowed.isolatedGeologyCandidateCells()==0);
  var unproven=new StructureRegion("example:sky_island",5,5,12,12,5,5,"a".repeat(64),false);
  expect(audit(volume(0,0,true),context(false),4,new StructurePolicy(Set.of("example:sky_island"),List.of(unproven))).isolatedGeologyCandidateCells()==1);
  expect(audit(volume(0,0,true),context(false),4,new StructurePolicy(Set.of("other:thing"),List.of(intentional))).isolatedGeologyCandidateCells()==1);
  expect(volume(0,0,false).digest().equals(t.digest()));
  try{audit(t,context(false).subList(0,7),4);throw new AssertionError();}catch(IllegalArgumentException expected){}
  var bad=context(false);bad.set(0,bad.get(1));try{audit(t,bad,4);throw new AssertionError();}catch(IllegalArgumentException expected){}
  System.out.println("Exterior 3-D audit: immutable exact pin/digests, absent vs unavailable context, cave/fluid/biome face changes, unsupported isolated natural candidate, no repair authority passed");
 }
}
