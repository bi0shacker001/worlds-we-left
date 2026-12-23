package com.oniimediaworks.wwlboundary;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
/**
 * Pure read-only observation of the actual 3-D exterior target and captured neighbors.
 * Does not infer intent from a material name, require matching native biome/cave faces,
 * or authorize a repair. Provenance is a separately attested input, never guessed.
 */
public final class ExteriorAudit {
 public enum Kind { AIR, GEOLOGY, WATER, LAVA, OTHER }
 public enum Evidence { KNOWN_NATIVE, KNOWN_EXISTING_PLAYER_OR_PROTECTED, UNKNOWN }
 public enum Availability { CAPTURED, CONFIRMED_ABSENT, UNAVAILABLE }
 public record Coordinates(int x,int z){}
 public record Pin(UUID world,long seed,String generator,String rulesDigest) {
  public Pin{Objects.requireNonNull(world);Objects.requireNonNull(generator);if(generator.isBlank()||rulesDigest==null||!rulesDigest.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("unpinned audit rules");}
 }
 public record Cell(String canonicalState,Kind kind,String biome,boolean structureEvidence) {
  public Cell{Objects.requireNonNull(canonicalState);Objects.requireNonNull(kind);Objects.requireNonNull(biome);if(canonicalState.isBlank()||biome.isBlank())throw new IllegalArgumentException("incomplete cell evidence");}
 }
 public static final class Volume {
  private final Pin pin; private final Coordinates coord; private final int minY,height; private final Evidence provenance; private final Cell[] cells;private final String digest;
  public Volume(Pin pin,Coordinates coord,int minY,int height,Evidence provenance,Cell[] cells){
   this.pin=Objects.requireNonNull(pin);this.coord=Objects.requireNonNull(coord);this.provenance=Objects.requireNonNull(provenance);
   if(height<1||height>1024||cells.length!=height*256)throw new IllegalArgumentException("invalid exact 3-D volume");
   this.minY=minY;this.height=height;this.cells=cells.clone();for(Cell c:this.cells)Objects.requireNonNull(c);
   this.digest=hash();
  }
  public Pin pin(){return pin;}public Coordinates coordinate(){return coord;}public int minY(){return minY;}public int maxY(){return minY+height-1;}public Evidence provenance(){return provenance;}public String digest(){return digest;}
  public Cell at(int x,int y,int z){if(x<0||x>15||z<0||z>15||y<minY||y>maxY())throw new IllegalArgumentException("cell outside capture");return cells[((y-minY)*16+z)*16+x];}
  private String hash(){
   try {MessageDigest md=MessageDigest.getInstance("SHA-256");
    add(md,pin.toString());add(md,coord.toString());add(md,Integer.toString(minY));add(md,Integer.toString(height));add(md,provenance.name());
    for(Cell c:cells){add(md,c.canonicalState());add(md,c.kind().name());add(md,c.biome());add(md,Boolean.toString(c.structureEvidence()));}
    return HexFormat.of().formatHex(md.digest());
   }catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
  }
 }
 private static void add(MessageDigest d,String s){byte[] b=s.getBytes(StandardCharsets.UTF_8);d.update((byte)(b.length>>>24));d.update((byte)(b.length>>>16));d.update((byte)(b.length>>>8));d.update((byte)b.length);d.update(b);}
 public record Neighbor(int dx,int dz,Availability availability,Volume volume) {
  public Neighbor{if(Math.abs(dx)>1||Math.abs(dz)>1||(dx==0&&dz==0)||availability==null||(availability==Availability.CAPTURED)!=(volume!=null))throw new IllegalArgumentException("invalid neighbor evidence");}
 }
 public record Point(int worldX,int y,int worldZ,String observation,String targetState,String neighborState){}
 public record Face(int dx,int dz,Availability availability,Evidence provenance,String digest,int samples,
                    int surfacePairs,int missingSurfacePairs,int maxSurfaceDelta,int steepSurfacePairs,
                    int deepAirFaceDisagreements,int waterFaceDisagreements,int lavaFaceDisagreements,
                    int biomeFaceDisagreements,int structureEvidencePairs,List<Point> examples) {
  public Face{examples=List.copyOf(examples);}
 }
 /** Registered structure and spatial evidence are independently supplied by the native registry adapter.
  * A configured name alone is not proof that a given floating block is intentional. */
 public record StructureRegion(String registryId,int minX,int maxX,int minY,int maxY,int minZ,int maxZ,String evidenceDigest,boolean verified){
  public StructureRegion{if(registryId==null||!registryId.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||minX>maxX||minY>maxY||minZ>maxZ||evidenceDigest==null||!evidenceDigest.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("invalid structure evidence");}
  boolean contains(int x,int y,int z){return x>=minX&&x<=maxX&&y>=minY&&y<=maxY&&z>=minZ&&z<=maxZ;}
 }
 public record StructurePolicy(Set<String> intentionalFloatingTypes,List<StructureRegion> regions){
  public StructurePolicy{intentionalFloatingTypes=Set.copyOf(intentionalFloatingTypes);regions=List.copyOf(regions);for(String id:intentionalFloatingTypes)if(!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))throw new IllegalArgumentException("invalid registry allowlist");}
  static StructurePolicy none(){return new StructurePolicy(Set.of(),List.of());}
  boolean intentional(int x,int y,int z){return regions.stream().anyMatch(r->r.verified&&intentionalFloatingTypes.contains(r.registryId)&&r.contains(x,y,z));}
 }
 /** Face-connected components, not a claim that separate caves or liquids are incorrect. */
 public record Connectivity(Kind kind,int cells,int components,int componentsReachingKnownMatchingNeighbor,
                            int componentsWithUnknownFace,int componentsWithConfirmedAbsentFace,int componentsWithKnownNonmatchingFace,
                            int entirelyInternalComponents){}
 public record Result(Pin pin,Coordinates target,String targetDigest,Evidence targetProvenance,int capturedNeighbors,int absentNeighbors,int unavailableNeighbors,
                      int isolatedGeologyCandidateCells,int intentionalFloatingStructureCandidates,int otherwiseStructureEvidenceCandidates,List<Point> supportExamples,List<Face> faces,List<Connectivity> connectivity,String interpretation) {
  public Result{supportExamples=List.copyOf(supportExamples);faces=List.copyOf(faces);connectivity=List.copyOf(connectivity);}
 }
 /** All 8 decisions mandatory; unavailable differs from verified absence. No writes or chunk loads. */
 public static Result audit(Volume target,List<Neighbor> neighbors,int slopeThreshold) {return audit(target,neighbors,slopeThreshold,StructurePolicy.none());}
 public static Result audit(Volume target,List<Neighbor> neighbors,int slopeThreshold,StructurePolicy policy) {
  Objects.requireNonNull(policy);
  if(slopeThreshold<1||slopeThreshold>64||neighbors.size()!=8)throw new IllegalArgumentException("explicit 8-neighbor context and slope threshold required");
  Set<Coordinates> seen=new HashSet<>();var faces=new ArrayList<Face>();int cap=0,abs=0,unk=0;
  for(Neighbor n:neighbors){
   if(!seen.add(new Coordinates(n.dx,n.dz)))throw new IllegalArgumentException("duplicate neighbor decision");
   if(n.availability!=Availability.CAPTURED){
    if(n.availability==Availability.CONFIRMED_ABSENT)abs++;else unk++;
    faces.add(new Face(n.dx,n.dz,n.availability,Evidence.UNKNOWN,"",0,0,0,0,0,0,0,0,0,0,List.of()));continue;
   }
   cap++;Volume other=n.volume;
   if(!target.pin.equals(other.pin)||target.minY!=other.minY||target.height!=other.height||other.coord.x!=target.coord.x+n.dx||other.coord.z!=target.coord.z+n.dz)throw new IllegalArgumentException("neighbor capture identity/height mismatch");
   faces.add(compare(target,other,n.dx,n.dz,slopeThreshold));
  }
  var support=new ArrayList<Point>();int isolated=0,intentional=0,otherStructure=0;
  // Only interior, strictly air-enclosed geological cells. Border/unknown support never guessed;
  // a natural floating block, overhang or feature remains an observation, not a defect.
  for(int y=target.minY+1;y<target.maxY();y++)for(int x=1;x<15;x++)for(int z=1;z<15;z++){
   Cell c=target.at(x,y,z);if(c.kind!=Kind.GEOLOGY)continue;
   if(target.at(x,y-1,z).kind==Kind.AIR&&target.at(x,y+1,z).kind==Kind.AIR&&target.at(x-1,y,z).kind==Kind.AIR&&target.at(x+1,y,z).kind==Kind.AIR&&target.at(x,y,z-1).kind==Kind.AIR&&target.at(x,y,z+1).kind==Kind.AIR){
    int wx=target.coord.x*16+x,wz=target.coord.z*16+z;
    if(policy.intentional(wx,y,wz)){intentional++;continue;}
    if(c.structureEvidence){otherStructure++;continue;}
    isolated++;if(support.size()<12)support.add(point(target,x,y,z,"isolated-geology-candidate",c,null));
   }
  }
  faces.sort(Comparator.comparingInt(Face::dx).thenComparingInt(Face::dz));
  return new Result(target.pin,target.coord,target.digest,target.provenance,cap,abs,unk,isolated,intentional,otherStructure,support,faces,
    connectivity(target,neighbors),"Natural slopes, caves, fluid boundaries and biome changes are allowed. Observations require historical/native donor context; unknown provenance cannot authorize repair. No automatic edits.");
 }
 private static List<Connectivity> connectivity(Volume v,List<Neighbor> neighbors){
  Map<Coordinates,Neighbor> cardinal=new HashMap<>();
  for(Neighbor n:neighbors)if(n.dx==0||n.dz==0)cardinal.put(new Coordinates(n.dx,n.dz),n);
  int[][] tg=grounds(v);Map<Coordinates,int[][]> ng=new HashMap<>();
  for(var e:cardinal.entrySet())if(e.getValue().volume!=null)ng.put(e.getKey(),grounds(e.getValue().volume));
  var out=new ArrayList<Connectivity>();
  for(Kind type:List.of(Kind.AIR,Kind.WATER,Kind.LAVA)){
   int nCells=0,comp=0,match=0,unknown=0,absent=0,nonmatch=0,internal=0;
   java.util.BitSet visited=new java.util.BitSet(v.cells.length);
   int[] queue=new int[v.cells.length];
   for(int start=0;start<v.cells.length;start++){
    if(visited.get(start))continue;
    int sx=start%16,sz=(start/16)%16,sy=start/256+v.minY;
    if(!member(v,tg,sx,sy,sz,type))continue;
    comp++;int read=0,end=1;queue[0]=start;visited.set(start);
    boolean hitMatch=false,hitUnknown=false,hitAbsent=false,hitNonmatch=false,touch=false;
    while(read<end){
     int idx=queue[read++],x=idx%16,z=idx/16%16,y=idx/256+v.minY;nCells++;
     for(int[] d:DIRS){
      int xx=x+d[0],yy=y+d[1],zz=z+d[2];
      if(yy<v.minY||yy>v.maxY())continue;
      if(xx<0||xx>15||zz<0||zz>15){
       touch=true;Coordinates direction=new Coordinates(d[0],d[2]);Neighbor neighbor=cardinal.get(direction);
       if(neighbor.availability==Availability.UNAVAILABLE)hitUnknown=true;
       else if(neighbor.availability==Availability.CONFIRMED_ABSENT)hitAbsent=true;
       else if(member(neighbor.volume,ng.get(direction),Math.floorMod(xx,16),yy,Math.floorMod(zz,16),type))hitMatch=true;
       else hitNonmatch=true;
       continue;
      }
      int next=((yy-v.minY)*16+zz)*16+xx;
      if(!visited.get(next)&&member(v,tg,xx,yy,zz,type)){visited.set(next);queue[end++]=next;}
     }
    }
    if(hitMatch)match++;if(hitUnknown)unknown++;if(hitAbsent)absent++;if(hitNonmatch)nonmatch++;if(!touch)internal++;
   }
   out.add(new Connectivity(type,nCells,comp,match,unknown,absent,nonmatch,internal));
  }
  return out;
 }
 private static final int[][] DIRS={{-1,0,0},{1,0,0},{0,-1,0},{0,1,0},{0,0,-1},{0,0,1}};
 private static int[][] grounds(Volume v){int[][] out=new int[16][16];for(int x=0;x<16;x++)for(int z=0;z<16;z++){Integer g=ground(v,x,z);out[x][z]=g==null?Integer.MIN_VALUE:g;}return out;}
 private static boolean member(Volume v,int[][] ground,int x,int y,int z,Kind kind){
  return v.at(x,y,z).kind==kind&&(kind!=Kind.AIR||ground[x][z]!=Integer.MIN_VALUE&&y<=ground[x][z]-3);
 }
 private static Face compare(Volume a,Volume b,int dx,int dz,int threshold){
  int count=0,pairs=0,missing=0,max=0,steep=0,deep=0,water=0,lava=0,biome=0,structure=0;var examples=new ArrayList<Point>();
  int width=dx!=0&&dz!=0?1:16;
  for(int i=0;i<width;i++){
   int ax=dx<0?0:dx>0?15:i,az=dz<0?0:dz>0?15:i,bx=dx<0?15:dx>0?0:i,bz=dz<0?15:dz>0?0:i;
   Integer ga=ground(a,ax,az),gb=ground(b,bx,bz);
   if(ga==null||gb==null)missing++;
   else {pairs++;int delta=Math.abs(ga-gb);max=Math.max(max,delta);if(delta>=threshold){steep++;note(examples,point(a,ax,ga,az,"steep-natural-face-candidate",a.at(ax,ga,az),b.at(bx,gb,bz)));}}
   for(int y=a.minY;y<=a.maxY();y++){
    Cell ac=a.at(ax,y,az),bc=b.at(bx,y,bz);count++;
    if(ac.structureEvidence||bc.structureEvidence)structure++;
    if(ga!=null&&gb!=null&&y<=Math.min(ga,gb)-3&&(ac.kind==Kind.AIR)!=(bc.kind==Kind.AIR)){deep++;note(examples,point(a,ax,y,az,"deep-air-face-change",ac,bc));}
    if((ac.kind==Kind.WATER)!=(bc.kind==Kind.WATER)){water++;note(examples,point(a,ax,y,az,"water-face-change",ac,bc));}
    if((ac.kind==Kind.LAVA)!=(bc.kind==Kind.LAVA)){lava++;note(examples,point(a,ax,y,az,"lava-face-change",ac,bc));}
    if(!ac.biome.equals(bc.biome))biome++;
   }
  }
  return new Face(dx,dz,Availability.CAPTURED,b.provenance,b.digest,count,pairs,missing,max,steep,deep,water,lava,biome,structure,examples);
 }
 private static Integer ground(Volume v,int x,int z){
  // Require a small coherent geological cap; a one-block floating structure must not
  // make the ordinary open sky below it appear to be a deep cave.
  for(int y=v.maxY();y>=v.minY+2;y--)if(v.at(x,y,z).kind==Kind.GEOLOGY&&v.at(x,y-1,z).kind==Kind.GEOLOGY&&v.at(x,y-2,z).kind==Kind.GEOLOGY)return y;
  return null;
 }
 private static Point point(Volume v,int x,int y,int z,String label,Cell a,Cell b){return new Point(v.coord.x*16+x,y,v.coord.z*16+z,label,a.canonicalState,b==null?"":b.canonicalState);}
 private static void note(List<Point> out,Point p){if(out.size()<12)out.add(p);}
}
