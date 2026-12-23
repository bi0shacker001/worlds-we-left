package com.oniimediaworks.wwlboundary;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import static com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.Pos;

/** Loader-neutral exact fresh dry terrain planning. A single shared resolved
 * grade field is consumed for every road, lawn, parcel and public space. No
 * physical writes, no implicit grading of waterways or old chunks. */
public final class RegionGradeResolver {
 private RegionGradeResolver(){}
 public record Column(int x,int z){}
 public enum Owner { FRESH, OLD, RESERVED, UNKNOWN }
 public enum EdgeKind { RETAINING_STRUCTURE_REQUIRED, STAIR_STRUCTURE_REQUIRED, BRIDGE_APPROACH_STRUCTURE_REQUIRED }
 public record Edge(Column a,Column b,EdgeKind kind){
  public Edge {
   Objects.requireNonNull(a);Objects.requireNonNull(b);Objects.requireNonNull(kind);
   if(Math.abs((long)a.x-b.x)+Math.abs((long)a.z-b.z)!=1)throw new IllegalArgumentException("edge must be adjacent");
   if(COLS.compare(a,b)>0){Column t=a;a=b;b=t;}
  }
 }
 public record Target(Column column,int targetY,String surfaceState){
  public Target{Objects.requireNonNull(column);if(!Set.of("minecraft:grass_block[snowy=false]","minecraft:dirt","minecraft:podzol[snowy=false]","minecraft:coarse_dirt").contains(surfaceState))throw new IllegalArgumentException("unqualified dry grade surface");}
 }
 public interface Terrain {
  String identityDigest();int minY();int maxY();
  int groundY(Column c);String state(Pos p);Owner owner(Column c);boolean carved(Pos p);
 }
 public record Edit(Pos position,String exactBefore,String exactAfter){}
 public record Plan(String terrainDigest,String gradeDigest,Map<Column,Target> targets,List<Edit> edits,Set<Edge> requiredStructures,int minGrade,int maxGrade){
  public Plan{targets=Map.copyOf(targets);edits=List.copyOf(edits);requiredStructures=Set.copyOf(requiredStructures);}
  public List<Edit> slice(int cx,int cz){return edits.stream().filter(e->Math.floorDiv(e.position.x(),16)==cx&&Math.floorDiv(e.position.z(),16)==cz).toList();}
 }
 private static final Comparator<Column> COLS=Comparator.comparingInt(Column::x).thenComparingInt(Column::z);
 private static final Comparator<Pos> POS=Comparator.comparingInt(Pos::x).thenComparingInt(Pos::z).thenComparingInt(Pos::y);
 private static final Set<String> AIR=Set.of("minecraft:air","minecraft:cave_air","minecraft:void_air");
 private static final Set<String> GROUND=Set.of("minecraft:stone","minecraft:deepslate[axis=x]","minecraft:deepslate[axis=y]","minecraft:deepslate[axis=z]","minecraft:granite","minecraft:diorite","minecraft:andesite","minecraft:tuff","minecraft:dirt","minecraft:grass_block[snowy=false]","minecraft:grass_block[snowy=true]","minecraft:podzol[snowy=false]","minecraft:podzol[snowy=true]","minecraft:coarse_dirt","minecraft:rooted_dirt");
 private static final int[][] D={{1,0},{-1,0},{0,1},{0,-1}};
 private static boolean digest(String x){return x!=null&&x.matches("[0-9a-f]{64}");}
 private static Pos pos(Column c,int y){return new Pos(c.x,y,c.z);}
 private static String requireState(Terrain t,Pos p){
  String s=t.state(p);if(s==null||!s.startsWith("minecraft:"))throw new IllegalArgumentException("unknown grade source state "+p);return s;
 }
 private static String support(Terrain t,Pos p){
  String state=requireState(t,p);if(!GROUND.contains(state)||t.carved(p))throw new IllegalArgumentException("unqualified foundation "+p+" "+state);return state;
 }
 private static void put(Terrain t,Map<Pos,Edit> out,Pos p,String after){
  if(t.carved(p))throw new IllegalArgumentException("grade intersects native carver evidence "+p);
  String before=requireState(t,p);if(!before.equals(after)&&out.putIfAbsent(p,new Edit(p,before,after))!=null)throw new IllegalStateException("duplicate grade write");
 }
 private static String hash(List<String> rows){
  try{var md=MessageDigest.getInstance("SHA-256");var out=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),md));for(String row:rows){byte[] b=row.getBytes(StandardCharsets.UTF_8);out.writeInt(b.length);out.write(b);}out.flush();return HexFormat.of().formatHex(md.digest());}
  catch(IOException|NoSuchAlgorithmException e){throw new IllegalStateException(e);}
 }
 public static Plan resolve(Terrain terrain,Collection<Target> field,Collection<Edge> approvedStructureEdges,int maxCutFill,int maxColumns,int maxEdits){
  Objects.requireNonNull(terrain);String source=terrain.identityDigest();
  if(!digest(source)||maxCutFill<0||maxCutFill>32||maxColumns<1||maxColumns>1_000_000||maxEdits<1||maxEdits>10_000_000||field.isEmpty()||field.size()>maxColumns||terrain.minY()>terrain.maxY())throw new IllegalArgumentException("bounded exact grade evidence required");
  var targets=new TreeMap<Column,Target>(COLS);
  for(Target target:field)if(targets.put(target.column,target)!=null)throw new IllegalArgumentException("duplicate grade column");
  var exceptions=new HashMap<List<Column>,Edge>();
  for(Edge e:approvedStructureEdges){if(!targets.containsKey(e.a)&&!targets.containsKey(e.b)||exceptions.put(List.of(e.a,e.b),e)!=null)throw new IllegalArgumentException("unowned/duplicate structural edge");}
  Set<Edge> required=new HashSet<>();Map<Pos,Edit> edits=new TreeMap<>(POS);
  int min=Integer.MAX_VALUE,max=Integer.MIN_VALUE;
  for(Target target:targets.values()){
   Column c=target.column;int y=target.targetY,old=terrain.groundY(c);
   if(terrain.owner(c)!=Owner.FRESH||y<terrain.minY()+2||y>terrain.maxY()-2||old<terrain.minY()+2||old>terrain.maxY()-1||Math.abs((long)y-old)>maxCutFill)
    throw new IllegalArgumentException("old/unknown/unbounded grade column "+c);
   support(terrain,pos(c,Math.min(old,y)-1));
   // Every native source column above ground is exact dry bare substrate; snow
   // is allowed only as the stock one-layer cap. Any fluid or unknown feature
   // makes this simple stage ineligible; a separate certified stage is needed.
   for(int yy=old+1;yy<=terrain.maxY();yy++){
    Pos p=pos(c,yy);String state=requireState(terrain,p);
    if(AIR.contains(state))continue;
    if(yy!=old+1||!state.equals("minecraft:snow[layers=1]"))throw new IllegalArgumentException("unqualified native overground "+p+" "+state);
    put(terrain,edits,p,"minecraft:air");
   }
   // Cut only inert native geological material. Bedrock, caves, ores, liquids
   // and structures have no implicit replacement permission.
   for(int yy=y+1;yy<=old;yy++){Pos p=pos(c,yy);support(terrain,p);put(terrain,edits,p,"minecraft:air");}
   if(y>=old){
    support(terrain,pos(c,old));
    for(int yy=old;yy<y;yy++){
     Pos p=pos(c,yy);String before=requireState(terrain,p);
     if(yy!=old&&!AIR.contains(before)&&!before.equals("minecraft:snow[layers=1]"))throw new IllegalArgumentException("fill into nonair "+p);
     if(before.equals("minecraft:snow[layers=1]"))edits.remove(p);
     put(terrain,edits,p,"minecraft:dirt");
    }
   }else support(terrain,pos(c,y));
   String before=requireState(terrain,pos(c,y));
   if(y>old&&!AIR.contains(before)&&!before.equals("minecraft:snow[layers=1]"))throw new IllegalArgumentException("grade crest not air");
   // If the removed single snow layer was itself the new target, merge its
   // explicit replacement rather than duplicate edits.
   Pos crest=pos(c,y);Edit prior=edits.remove(crest);put(terrain,edits,crest,target.surfaceState);
   if(prior!=null&&!prior.exactBefore.equals(before))throw new IllegalStateException("crest preimage mismatch");
   if(edits.size()>maxEdits)throw new IllegalArgumentException("grade edit budget");
   min=Math.min(min,y);max=Math.max(max,y);
   for(int[] d:D){
    Column n=new Column(Math.addExact(c.x,d[0]),Math.addExact(c.z,d[1]));
    Target other=targets.get(n);if(other==null&&terrain.owner(n)==Owner.UNKNOWN)throw new IllegalArgumentException("unknown neighboring grade");
    int there=other==null?terrain.groundY(n):other.targetY;
    Column a=COLS.compare(c,n)<0?c:n,b=COLS.compare(c,n)<0?n:c;
    Edge edge=exceptions.get(List.of(a,b));
    if(Math.abs((long)y-there)>1){if(edge==null||(edge.kind!=EdgeKind.RETAINING_STRUCTURE_REQUIRED&&edge.kind!=EdgeKind.BRIDGE_APPROACH_STRUCTURE_REQUIRED))throw new IllegalArgumentException("unqualified grade cliff "+c+" "+n);required.add(edge);}
    else if(edge!=null&&edge.kind==EdgeKind.STAIR_STRUCTURE_REQUIRED&&y!=there)required.add(edge);
    else if(edge!=null&&(edge.kind==EdgeKind.RETAINING_STRUCTURE_REQUIRED||edge.kind==EdgeKind.BRIDGE_APPROACH_STRUCTURE_REQUIRED))required.add(edge);
   }
  }
  if(!source.equals(terrain.identityDigest()))throw new IllegalStateException("source identity drift");
  if(!exceptions.values().stream().allMatch(required::contains))throw new IllegalArgumentException("unused/mismatched structural edge");
  List<String> pin=new ArrayList<>(List.of("wwl-shared-grade/v1",source));
  targets.forEach((k,t)->pin.add(k.x+","+k.z+","+t.targetY+":"+t.surfaceState));
  edits.values().forEach(e->pin.add(e.position+":"+e.exactBefore+"=>"+e.exactAfter));
  required.stream().sorted(Comparator.comparing((Edge e)->e.a,COLS).thenComparing(e->e.b,COLS).thenComparing(Edge::kind)).forEach(e->pin.add(e.toString()));
  return new Plan(source,hash(pin),targets,List.copyOf(edits.values()),required,min,max);
 }
}
