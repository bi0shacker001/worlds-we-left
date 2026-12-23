package com.oniimediaworks.wwlboundary;
import java.util.*;
import static com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.*;
import static com.oniimediaworks.wwlboundary.SeededVanillaFeatureCandidates.*;
public class OrganicApronShapeTest{
 record T(double distance) implements Terrain{
  public Pin pin(){return new Pin(42,"organic-shape-test","a".repeat(64),"b".repeat(64),"c".repeat(64));}
  public boolean complete(Rect r){return true;}
  public Surface surface(int x,int z){
   var l=OrganicApronPolicy.limits(42,x,z,distance,48,true);
   var s=OrganicApronPolicy.limits(42,x,z,distance,48,false);
   return new Surface(64,"minecraft:dark_forest","minecraft:grass_block",l.densityPermille(),s.densityPermille(),l.maxHeight(),l.maxRadius());
  }
  public String state(Pos p){return p.y()>64?"minecraft:air":p.y()==64?"minecraft:grass_block":"minecraft:dirt";}
  public int minY(){return -64;}public int maxY(){return 319;}
 }
 static boolean small(Candidate c){return c.key().contains("wwl-small");}
 static void check(boolean v){if(!v)throw new AssertionError();}
 public static void main(String[] args){
  Rect r=new Rect(-64,-64,63,63);var near=enumerate(new T(0),r);var far=enumerate(new T(48),r);
  long nearSmall=near.stream().filter(OrganicApronShapeTest::small).count(),farSmall=far.stream().filter(OrganicApronShapeTest::small).count();
  check(nearSmall>0&&nearSmall<farSmall&&near.size()-nearSmall>0&&near.size()-nearSmall<far.size()-farSmall);
  for(Candidate c:near)for(Pos p:c.footprint().keySet()){
   check(p.y()-c.origin().y()+1<=4);check(Math.abs(p.x()-c.origin().x())<=2&&Math.abs(p.z()-c.origin().z())<=2);
  }
  check(far.stream().anyMatch(c->c.footprint().keySet().stream().anyMatch(p->p.y()-c.origin().y()+1>4)));
  check(near.equals(enumerate(new T(0),r)));
  System.out.println("Organic apron whole shapes PASS near large="+(near.size()-nearSmall)+" small="+nearSmall+" far large="+(far.size()-farSmall)+" small="+farSmall+"; near actual height<=4 radius<=2; no clipping");
 }
}
