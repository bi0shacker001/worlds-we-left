package com.oniimediaworks.wwlboundary;
import java.util.*;
import static com.oniimediaworks.wwlboundary.StructureConfirmation.*;
import static com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.Pos;
import static com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.Rect;
public class StructureConfirmationTest{
 static final String D="a".repeat(64),STONE="minecraft:stone",AIR="minecraft:air",BRICK="minecraft:stone_bricks",WATER="minecraft:water";
 
 static Pos p(int x,int y,int z){return new Pos(x,y,z);}
 static final Pos A=p(-1,65,0),B=p(0,65,0),C=p(2,65,0),SUP=p(-1,64,0),GAP=p(0,66,0);
 static final Rect REGION=new Rect(-16,-16,15,15);
 record T(Stage stage,Map<Pos,String> overrides,Map<Pos,Owner> owners,String terrainDigest,Identity identity) implements Terrain{
  T(Stage s,Map<Pos,String> o,Map<Pos,Owner> w,String d){this(s,o,w,d,null);}
  public boolean complete(Rect r){return true;}
  public String state(Pos p){return overrides.getOrDefault(p,p.y()<=64?STONE:AIR);}
  public Owner owner(Pos p){return owners.getOrDefault(p,Owner.FRESH);}
  public boolean registeredState(String s){return Set.of(STONE,AIR,BRICK).contains(s);}
  public boolean requiresTypedMetadata(String s){return false;}
  public boolean typedMetadataQualified(Pos p,String s,String d){return false;}
 }
 static Alternative alt(String id,int preference,Map<Pos,String> writes,Map<Pos,Set<String>> support,Set<Pos> clear){
  return new Alternative(id,preference,writes,support,clear,Map.of());
 }
 static Confirmed confirm(List<Proposal> p,T terrain){Identity id=new Identity(42,"minecraft:overworld",D,D,contentDigest(REGION,p));return StructureConfirmation.confirm(new Preliminary(id,REGION,p),new T(terrain.stage,terrain.overrides,terrain.owners,terrain.terrainDigest,id),32,2048);}
 static void eq(Object a,Object b){if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
 static void fail(Runnable r){try{r.run();throw new AssertionError("must refuse");}catch(IllegalArgumentException ok){}}
 public static void main(String[] args){
  var main=new Proposal("civic",true,List.of(alt("fixed",0,Map.of(A,BRICK,B,BRICK),Map.of(SUP,Set.of(STONE)),Set.of(GAP))));
  var optional=new Proposal("house",false,List.of(alt("conflict",0,Map.of(B,BRICK),Map.of(),Set.of()),alt("alternative",1,Map.of(C,BRICK),Map.of(),Set.of())));
  var blocked=new Proposal("tree-clearance",false,List.of(alt("blocked",0,Map.of(GAP,BRICK),Map.of(),Set.of())));
  var t=new T(Stage.FINAL_TERRAIN,Map.of(),Map.of(),D);
  var q=confirm(List.of(main,optional,blocked),t);
  eq(q.selected(),Map.of("civic","fixed","house","alternative"));eq(q.omitted(),Set.of("tree-clearance"));
  eq(q.slice(-1,0).writes(),Map.of(A,BRICK));eq(q.slice(0,0).writes(),Map.of(B,BRICK,C,BRICK));
  eq(q,confirm(List.of(blocked,optional,main),t));
  fail(()->confirm(List.of(main),new T(Stage.NOISE_ONLY,Map.of(),Map.of(),D)));
  fail(()->confirm(List.of(main),new T(Stage.FINAL_TERRAIN,Map.of(SUP,WATER),Map.of(),D)));
  fail(()->confirm(List.of(main),new T(Stage.FINAL_TERRAIN,Map.of(),Map.of(B,Owner.OLD),D)));
  fail(()->confirm(List.of(main,optional),new T(Stage.FINAL_TERRAIN,Map.of(),Map.of(C,Owner.UNKNOWN),D)));
  fail(()->confirm(List.of(main,new Proposal("mandatory-conflict",true,List.of(alt("only",0,Map.of(B,BRICK),Map.of(),Set.of())))),t));
  var changed=confirm(List.of(main,optional,blocked),new T(Stage.FINAL_TERRAIN,Map.of(),Map.of(),"b".repeat(64)));
  if(q.confirmationDigest().equals(changed.confirmationDigest()))throw new AssertionError("terrain not pinned");
  System.out.println("StructureConfirmation PASS: final terrain support, whole alternatives, mandatory anchors, clearance, old/unknown refuse, order-stable cross-chunk slices");
 }
}
