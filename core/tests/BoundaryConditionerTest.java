package com.oniimediaworks.wwlboundary;
import java.util.*;
import static com.oniimediaworks.wwlboundary.BoundaryConditioner.*;
public class BoundaryConditionerTest {
 static final Identity ID=new Identity(UUID.fromString("dd7f82c9-fc75-40cb-9ac7-a1b5b21eae18"),8397010567049089709L,"vanilla-1.21.1");
 static final Chunk CHUNK=new Chunk(-4,-2);
 static final Settings S=new Settings(-64,319,64,12,768);
 static void check(boolean c){if(!c)throw new AssertionError();}
 static void reject(Runnable r){try{r.run();throw new AssertionError("accepted invalid evidence");}catch(IllegalArgumentException e){}}
 static Neighbor absent(Side s){return new Neighbor(ID,CHUNK.offset(s),s,Presence.ABSENT,List.of(),List.of(),null,false,null);}
 static Neighbor known(Side s,int y){List<Integer> ys=Collections.nCopies(s.samples,y);return new Neighbor(ID,CHUNK.offset(s),s,Presence.EXISTING,ys,List.of(),digestHeights(ys),true,null);}
 static List<Neighbor> all(Map<Side,Neighbor> known){var r=new ArrayList<Neighbor>();for(Side s:Side.values())r.add(known.getOrDefault(s,absent(s)));return r;}
 public static void main(String[] args){
  var original=new ArrayList<Integer>();
  for(int z=0;z<16;z++)for(int x=0;x<16;x++)original.add(64+((x*13+z*17)%5));
  Donor d=Donor.of(ID,CHUNK,original);
  check(condition(d,all(Map.of()),S).heights().equals(original));
  var ev=all(Map.of(Side.NORTH,known(Side.NORTH,72),Side.WEST,known(Side.WEST,76),Side.SOUTH,known(Side.SOUTH,70),
       Side.NORTH_WEST,known(Side.NORTH_WEST,74),Side.SOUTH_WEST,known(Side.SOUTH_WEST,73),Side.EAST,known(Side.EAST,68)));
  var p=condition(d,ev,S);
  for(int i=1;i<15;i++){check(p.height(i,0)==72);check(p.height(0,i)==76);check(p.height(i,15)==70);check(p.height(15,i)==68);}
  check(p.height(0,0)==74);check(p.height(0,15)==73);check(!p.fullEvidence3D());
  check(p.constraints().stream().filter(Constraint::compromised).count()==4);
  Collections.shuffle(ev,new Random(42));check(p.equals(condition(d,ev,S)));
  var single=condition(d,all(Map.of(Side.WEST,known(Side.WEST,74))),S);check(single.height(0,8)==74&&single.height(15,8)==d.heights().get(8*16+15));
  var diagonal=condition(d,all(Map.of(Side.NORTH_EAST,known(Side.NORTH_EAST,73))),S);check(diagonal.height(15,0)==73);
  reject(()->condition(d,all(Map.of(Side.NORTH,known(Side.NORTH,100),Side.WEST,known(Side.WEST,70))),S));
  reject(()->condition(d,all(Map.of(Side.NORTH,new Neighbor(ID,CHUNK.offset(Side.NORTH),Side.NORTH,Presence.UNKNOWN,List.of(),List.of(),null,false,null))),S));
  reject(()->condition(d,List.of(known(Side.WEST,74)),S));
  reject(()->new Donor(ID,CHUNK,original,"invalid"));
  reject(()->new Neighbor(ID,CHUNK.offset(Side.WEST),Side.WEST,Presence.EXISTING,Collections.nCopies(16,74),List.of(),"0".repeat(64),true,null));
  check(d.heights().equals(original));
  // Seed donor variation survives: same constraints, changed actual donor profile => distinct interior digest.
  var original2=new ArrayList<>(original);original2.set(8*16+8,original2.get(8*16+8)+4);
  var p2=condition(Donor.of(ID,CHUNK,original2),ev,S);
  check(!p.plannedDigest().equals(p2.plannedDigest()));check(p2.height(0,0)==74);
  System.out.println("Exact multi-edge + corner constraints, deterministic conflict reconciliation, diagonal-only, actual seed donor variation, absent/unknown and no old coordinates passed.");
 }
}
