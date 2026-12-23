package com.oniimediaworks.wwlboundary;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.*;

/** Pure pre-generation height-field milestone: no Minecraft API, no stored-world writes.
 *  Actual seed donor is a required dependency, not arbitrary supplemental random noise.
 */
public final class BoundaryConditioner {
 public static final int SCHEMA=1, SIZE=16;
 public record Identity(UUID world,long seed,String generatorFingerprint) {
  public Identity {Objects.requireNonNull(world);if(generatorFingerprint==null||generatorFingerprint.isBlank())throw new IllegalArgumentException("generator identity missing");}
 }
 public record Chunk(int x,int z) {
  public Chunk offset(Side s){return new Chunk(Math.addExact(x,s.dx),Math.addExact(z,s.dz));}
 }
 public enum Presence { ABSENT, EXISTING, UNKNOWN }
 public enum Side {
  NORTH(0,-1,16),EAST(1,0,16),SOUTH(0,1,16),WEST(-1,0,16),
  NORTH_WEST(-1,-1,1),NORTH_EAST(1,-1,1),SOUTH_EAST(1,1,1),SOUTH_WEST(-1,1,1);
  public final int dx,dz,samples;
  Side(int dx,int dz,int samples){this.dx=dx;this.dz=dz;this.samples=samples;}
 }
 /** Versioned future 3D provenance. Null fields are explicitly incomplete, not silently trusted. */
 public record Evidence3D(String blockDigest,String densityDigest,String caveDigest,String fluidDigest,
                          String biomeQuartDigest,String structureDigest,String playerBuildDigest,String protectionDigest) {
  public boolean complete(){return List.of(blockDigest==null?"":blockDigest,densityDigest==null?"":densityDigest,
      caveDigest==null?"":caveDigest,fluidDigest==null?"":fluidDigest,biomeQuartDigest==null?"":biomeQuartDigest,
      structureDigest==null?"":structureDigest,playerBuildDigest==null?"":playerBuildDigest,
      protectionDigest==null?"":protectionDigest).stream().allMatch(v->v.matches("[a-f0-9]{64}"));}
 }
 /** Existing surface evidence must be captured before generating target, as a complete immutable side or corner.
  *  Edge arrays north/south indexed x ascending, east/west indexed z ascending.
  *  Corner arrays contain exactly the touching neighbor's corner. Slope sample optional (e.g. neighbor inward derivative).
  */
 public record Neighbor(Identity identity,Chunk coord,Side side,Presence presence,List<Integer> heights,
                        List<Integer> inwardSlope,String surfaceEvidenceDigest,boolean trustedSurface,Evidence3D evidence3D) {
  public Neighbor {
   Objects.requireNonNull(identity);Objects.requireNonNull(coord);Objects.requireNonNull(side);Objects.requireNonNull(presence);
   heights=List.copyOf(heights);inwardSlope=List.copyOf(inwardSlope);
   if(presence==Presence.EXISTING){
    if(heights.size()!=side.samples||!inwardSlope.isEmpty()&&inwardSlope.size()!=side.samples)
       throw new IllegalArgumentException("incomplete existing edge/corner sample");
    if(!digestProfile(heights,inwardSlope).equals(surfaceEvidenceDigest))throw new IllegalArgumentException("surface evidence digest mismatch");
   }else if(!heights.isEmpty()||!inwardSlope.isEmpty())throw new IllegalArgumentException("non-existing neighbor has samples");
  }
 }
 public record Donor(Identity identity,Chunk coord,List<Integer> heights,String digest) {
  public Donor {
   Objects.requireNonNull(identity);Objects.requireNonNull(coord);heights=List.copyOf(heights);
   if(heights.size()!=256||!digestHeights(heights).equals(digest))throw new IllegalArgumentException("donor height digest mismatch");
  }
  public static Donor of(Identity id,Chunk c,List<Integer> heights){return new Donor(id,c,heights,digestHeights(heights));}
 }
 public record Settings(int minY,int maxY,int maxBoundaryCorrection,int maxCornerSpread,int iterations) {
  public Settings{
   if(minY>=maxY||minY< -4096||maxY>4096||maxBoundaryCorrection<1||maxBoundaryCorrection>256||
       maxCornerSpread<0||maxCornerSpread>64||iterations<64||iterations>4096)
      throw new IllegalArgumentException("invalid conditioner limits");
  }
 }
 public record Constraint(int localX,int localZ,int height,List<Side> sources,List<Integer> offeredHeights) {
  public Constraint {sources=List.copyOf(sources);offeredHeights=List.copyOf(offeredHeights);}
  public boolean compromised(){return offeredHeights.stream().anyMatch(y->y!=height);}
 }
 public record Plan(int schema,Identity identity,Chunk target,String donorDigest,
                    List<Neighbor> neighborEvidence,List<Constraint> constraints,List<Integer> heights,
                    String plannedDigest,boolean fullEvidence3D,String qualification) {
  public Plan {neighborEvidence=List.copyOf(neighborEvidence);constraints=List.copyOf(constraints);heights=List.copyOf(heights);}
  public int height(int x,int z){if(x<0||x>=16||z<0||z>=16)throw new IllegalArgumentException("only new central chunk");return heights.get(z*16+x);}
 }
 private record Offer(Side source,int height){}
 private BoundaryConditioner(){}
 public static Plan condition(Donor donor,Collection<Neighbor> evidence,Settings s){
  Objects.requireNonNull(donor);Objects.requireNonNull(s);
  Map<Side,Neighbor> neighbors=new EnumMap<>(Side.class);
  for(var n:evidence){
   if(!n.identity().equals(donor.identity())||!n.coord().equals(donor.coord().offset(n.side()))||neighbors.put(n.side(),n)!=null)
      throw new IllegalArgumentException("wrong world/seed/generator or duplicate/mislocated neighbor");
   if(n.presence()==Presence.UNKNOWN)throw new IllegalArgumentException("neighbor existence unknown: "+n.side());
   if(n.presence()==Presence.EXISTING&&!n.trustedSurface())throw new IllegalArgumentException("surface provenance not qualified: "+n.side());
  }
  if(neighbors.size()!=Side.values().length)throw new IllegalArgumentException("eight explicit presence decisions required");
  for(int y:donor.heights())bounds(y,s);
  boolean any=neighbors.values().stream().anyMatch(n->n.presence()==Presence.EXISTING);
  boolean full3d=neighbors.values().stream().filter(n->n.presence()==Presence.EXISTING).allMatch(n->n.evidence3D()!=null&&n.evidence3D().complete());
  List<Neighbor> sorted=Arrays.stream(Side.values()).map(neighbors::get).toList();
  if(!any)return new Plan(SCHEMA,donor.identity(),donor.coord(),donor.digest(),sorted,List.of(),donor.heights(),donor.digest(),true,"no existing neighbors; actual seed donor unchanged");
  Map<Integer,List<Offer>> offered=new TreeMap<>();
  for(var n:sorted)if(n.presence()==Presence.EXISTING)for(int i=0;i<n.side().samples;i++){
    int index=switch(n.side()){
     case NORTH -> i;case SOUTH -> 240+i;case WEST -> 16*i;case EAST -> 16*i+15;
     case NORTH_WEST -> 0;case NORTH_EAST -> 15;case SOUTH_WEST -> 240;case SOUTH_EAST -> 255;
    };
    int y=n.heights().get(i);bounds(y,s);offered.computeIfAbsent(index,k->new ArrayList<>()).add(new Offer(n.side(),y));
  }
  boolean[] fixed=new boolean[256];double[] c=new double[256];
  List<Constraint> constraints=new ArrayList<>();
  for(var e:offered.entrySet()){
   int i=e.getKey();
   var os=e.getValue();int low=os.stream().mapToInt(Offer::height).min().orElseThrow(),high=os.stream().mapToInt(Offer::height).max().orElseThrow();
   if(high-low>s.maxCornerSpread())throw new IllegalArgumentException("corner conflict beyond bound at "+(i%16)+","+(i/16));
   // Deterministic nearest integer average, ties toward positive Y; record every compromise.
   int chosen=(int)Math.floorDiv(os.stream().mapToLong(Offer::height).sum()+os.size()/2,os.size());
   int delta=chosen-donor.heights().get(i);
   if(Math.abs(delta)>s.maxBoundaryCorrection())throw new IllegalArgumentException("boundary correction exceeds bound");
   c[i]=delta;fixed[i]=true;constraints.add(new Constraint(i%16,i/16,chosen,os.stream().map(Offer::source).toList(),os.stream().map(Offer::height).toList()));
  }
  // Confirmed-absent edge points are native-donor boundary conditions, unless touching known corner.
  for(int z=0;z<16;z++)for(int x=0;x<16;x++)if(x==0||x==15||z==0||z==15){int i=z*16+x;if(!fixed[i])fixed[i]=true;}
  // Dirichlet harmonic extension of the correction over the seed-derived donor field.
  // Jacobi fixed iteration count; all edges are solved simultaneously, no arrival-order precedence.
  double[] next=c.clone();
  for(int step=0;step<s.iterations();step++){
   for(int z=1;z<15;z++)for(int x=1;x<15;x++){int i=z*16+x;next[i]=(c[i-1]+c[i+1]+c[i-16]+c[i+16])*0.25;}
   double[] tmp=c;c=next;next=tmp;
  }
  List<Integer> finalH=new ArrayList<>(256);
  for(int i=0;i<256;i++){
   int target=Math.toIntExact((long)donor.heights().get(i)+StrictMath.round(c[i]));bounds(target,s);
   if(Math.abs(target-donor.heights().get(i))>s.maxBoundaryCorrection())throw new IllegalArgumentException("interior correction exceeds bound");
   finalH.add(target);
  }
  for(var a:constraints)if(finalH.get(a.localZ()*16+a.localX())!=a.height())throw new AssertionError("conditioned edge lost");
  return new Plan(SCHEMA,donor.identity(),donor.coord(),donor.digest(),sorted,constraints,finalH,digestHeights(finalH),full3d,
    "surface plan only; no 3D/native generation writer authorized");
 }
 private static void bounds(int y,Settings s){if(y<s.minY()||y>s.maxY())throw new IllegalArgumentException("height outside world");}
 public static String digestProfile(List<Integer> heights,List<Integer> slope){
  if(slope.isEmpty())return digestHeights(heights);
  var joined=new ArrayList<Integer>(heights.size()+slope.size()+2);
  joined.add(heights.size());joined.addAll(heights);joined.add(slope.size());joined.addAll(slope);
  return digestHeights(joined);
 }
 public static String digestHeights(List<Integer> values){
  try{var sha=MessageDigest.getInstance("SHA-256");ByteBuffer b=ByteBuffer.allocate(4);for(int v:values){b.clear();b.putInt(v);sha.update(b.array());}return HexFormat.of().formatHex(sha.digest());}
  catch(java.security.NoSuchAlgorithmException e){throw new AssertionError(e);}
 }
}
