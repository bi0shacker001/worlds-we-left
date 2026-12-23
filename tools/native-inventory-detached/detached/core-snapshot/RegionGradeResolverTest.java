package com.oniimediaworks.wwlboundary;
import java.util.*;
import static com.oniimediaworks.wwlboundary.RegionGradeResolver.*;
import static com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.Pos;
public final class RegionGradeResolverTest {
 static final String H="0".repeat(64),GRASS="minecraft:grass_block[snowy=false]";
 static final class Sample implements Terrain{
  final Map<Pos,String> overrides=new HashMap<>();final Set<Column> old=new HashSet<>(),unknown=new HashSet<>();final Set<Pos> carve=new HashSet<>();
  public String identityDigest(){return H;}public int minY(){return -64;}public int maxY(){return 319;}
  public int groundY(Column c){return 64;}public Owner owner(Column c){return unknown.contains(c)?Owner.UNKNOWN:old.contains(c)?Owner.OLD:Owner.FRESH;}
  public String state(Pos p){return overrides.getOrDefault(p,p.y()>64?"minecraft:air":p.y()==64?GRASS:"minecraft:dirt");}
  public boolean carved(Pos p){return carve.contains(p);}
 }
 static void check(boolean b){if(!b)throw new AssertionError();}
 static void rejects(Runnable r){try{r.run();throw new AssertionError("unexpected admission");}catch(IllegalArgumentException ok){}}
 public static void main(String[] args){
  Sample s=new Sample();Column a=new Column(15,0),b=new Column(16,0);
  List<Target> field=List.of(new Target(a,65,GRASS),new Target(b,64,GRASS));
  Edge stairs=new Edge(a,b,EdgeKind.STAIR_STRUCTURE_REQUIRED);
  Plan p=resolve(s,field,List.of(stairs),3,32,100);
  check(p.edits().size()==2&&p.slice(0,0).size()==2&&p.slice(1,0).isEmpty()&&p.requiredStructures().equals(Set.of(stairs)));
  check(p.equals(resolve(s,List.of(field.get(1),field.get(0)),List.of(stairs),3,32,100)));
  s.old.add(a);rejects(()->resolve(s,field,List.of(stairs),3,32,100));s.old.clear();
  s.unknown.add(new Column(14,0));rejects(()->resolve(s,field,List.of(stairs),3,32,100));s.unknown.clear();
  s.overrides.put(new Pos(15,65,0),"minecraft:water[level=0]");rejects(()->resolve(s,field,List.of(stairs),3,32,100));s.overrides.clear();
  s.carve.add(new Pos(15,63,0));rejects(()->resolve(s,field,List.of(stairs),3,32,100));s.carve.clear();
  List<Target> cliff=List.of(new Target(a,66,GRASS));rejects(()->resolve(s,cliff,List.of(),3,32,100));
  List<Edge> retaining=List.of(new Edge(a,new Column(14,0),EdgeKind.RETAINING_STRUCTURE_REQUIRED),new Edge(a,b,EdgeKind.BRIDGE_APPROACH_STRUCTURE_REQUIRED),new Edge(a,new Column(15,-1),EdgeKind.RETAINING_STRUCTURE_REQUIRED),new Edge(a,new Column(15,1),EdgeKind.RETAINING_STRUCTURE_REQUIRED));
  check(resolve(s,cliff,retaining,3,32,100).requiredStructures().size()==4);
  System.out.println("Shared exact grade field: stair/retaining/bridge obligations, order stable slices, unknown/old/wet/carver/cliff refused");
 }
}
