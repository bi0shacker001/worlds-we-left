package com.oniimediaworks.wwlboundary.context;

import com.oniimediaworks.wwlboundary.*;
import com.oniimediaworks.wwlboundary.detached.*;
import java.util.*;
import java.security.*;
import java.nio.charset.StandardCharsets;
import static com.oniimediaworks.wwlboundary.ExteriorAudit.*;

/** Bounded detached-native old-boundary virtual fixture; never emits to a world. */
public final class ContextPlan {
 public static final long OLD_SEED=42L,TARGET_SEED=20261223L;
 public static final String REGISTRY="063653af24cad54635f980cd3c3584626d7d0d41728363dd33f6a4683a41915d";
 static final Set<String> SIMPLE=Set.of("minecraft:stone","minecraft:dirt","minecraft:grass_block[snowy=false]","minecraft:grass_block[snowy=true]","minecraft:coarse_dirt","minecraft:podzol[snowy=false]","minecraft:podzol[snowy=true]","minecraft:deepslate[axis=y]","minecraft:deepslate[axis=x]","minecraft:deepslate[axis=z]","minecraft:mycelium[snowy=false]","minecraft:mycelium[snowy=true]","minecraft:rooted_dirt","minecraft:calcite","minecraft:granite","minecraft:diorite","minecraft:andesite","minecraft:tuff");
 static final Set<String> AIR=Set.of("minecraft:air","minecraft:cave_air");
 static final Set<String> GEO=Set.of("bedrock","stone","dirt","grass_block","coarse_dirt","podzol","mycelium","deepslate","granite","diorite","andesite","tuff","sand","sandstone","red_sand","red_sandstone","gravel","clay","calcite","dripstone_block","mud","rooted_dirt","snow_block");
 public enum SourceProvenance { DETACHED_NATIVE_PREFEATURE_STRUCTURE_DISABLED, PHYSICAL_FULL_COLD_IMPORTED_STRUCTURE_DISABLED }
 public record Capture(long originalSeed,int cx,int cz,String originalNativeDigest,String registryDigest,SourceProvenance provenance,DetachedTerrain.Snapshot nativeSections){
  public Capture{require(originalNativeDigest.matches("[a-f0-9]{64}")&&REGISTRY.equals(registryDigest)&&provenance!=null,"unqualified original source provenance");}
 }
 public record NeighborCapture(BoundaryConditioner.Side side,Availability availability,Capture capture){
  public NeighborCapture{if((availability==Availability.CAPTURED)!=(capture!=null))throw new IllegalArgumentException("explicit captured/absent/unavailable");}
 }
 public record Delta(int x,int y,int z,String before,String after,String stage){}
 public record Result(int cx,int cz,String originalTargetNativeDigest,List<String> originalBoundaryPins,List<Delta> ordered,
   int surfaceColumns,int surfaceEdits,int caveEdits,int cornerConflicts,int qualifiedCaveBoundaryMismatches,
   int protectedBedrock,int protectedFluid,int protectedOther,int preservedBiomeQuarts,String finalDigest,boolean writeAuthorized){}
 static String sha(String s){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
 static void require(boolean b,String why){if(!b)throw new IllegalArgumentException(why);}
 public static Capture capture(VirtualTerrainSource source,int cx,int cz){
  var e=source.chunk(cx,cz);var n=e.snapshot();
  require(n.blocks().size()==98304&&n.biomes().size()==1536&&n.nativeBlockEntities()==0&&n.nativeEntities()==0,"incomplete/pre-feature native identity");
  // Original digest includes native source seed/settings/registry/coordinates, actual
  // block/biome arrays, marks and carver evidence. Copy nested immutable values.
  var copy=new DetachedTerrain.Snapshot(List.copyOf(n.blocks()),List.copyOf(n.biomes()),n.postprocess().stream().map(List::copyOf).toList(),List.copyOf(n.airCarvingMask()),n.blockTicks(),n.fluidTicks(),n.nativeBlockEntities(),n.nativeEntities());
  return new Capture(source.identity().seed(),cx,cz,e.digest(),source.identity().registryDigest(),SourceProvenance.DETACHED_NATIVE_PREFEATURE_STRUCTURE_DISABLED,copy);
 }
 static int idx(int x,int y,int z){return x+16*z+256*(y+64);}
 static String at(Capture c,int x,int y,int z){return c.nativeSections.blocks().get(idx(x,y,z));}
 static String base(String s){return s.substring(10,s.indexOf('[')<0?s.length():s.indexOf('['));}
 static Kind kind(String s){
  if(!s.startsWith("minecraft:"))return Kind.OTHER;
  String n=base(s);if(AIR.contains(s)||n.equals("void_air"))return Kind.AIR;
  if(n.equals("water")||s.contains("waterlogged=true"))return Kind.WATER;if(n.equals("lava"))return Kind.LAVA;
  if(GEO.contains(n)||n.endsWith("_ore"))return Kind.GEOLOGY;return Kind.OTHER;
 }
 static String biome(Capture c,int x,int y,int z){return c.nativeSections.biomes().get((Math.floorDiv(y,4)+16)*16+(z/4)*4+x/4);}
 static Volume volume(Capture c,Pin context){
  Cell[] a=new Cell[98304];
  for(int y=-64;y<=319;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
   String s=at(c,x,y,z);a[idx(x,y,z)]=new Cell(s,kind(s),biome(c,x,y,z),false);
  }
  // Pin here is an explicit *fixture context* identity, NOT original source seed.
  // Original source pins remain in Result; no physical import authorization.
  return new Volume(context,new Coordinates(c.cx,c.cz),-64,384,Evidence.KNOWN_NATIVE,a);
 }
 static int ground(Capture c,int x,int z){
  for(int y=319;y>=-61;y--){
   String a=at(c,x,y,z);if(AIR.contains(a))continue;
   // Surface proof uses only known dry top, exact coherent foundation.
   if(!SIMPLE.contains(a)||!SIMPLE.contains(at(c,x,y-1,z))||!SIMPLE.contains(at(c,x,y-2,z)))throw new IllegalArgumentException("unsupported dry surface column at "+x+","+z+" "+a);
   return y;
  }throw new IllegalArgumentException("no ground");
 }
 static boolean fluid(String s){return kind(s)==Kind.WATER||kind(s)==Kind.LAVA;}
 static List<Integer> profile(Capture c){var h=new ArrayList<Integer>(256);for(int z=0;z<16;z++)for(int x=0;x<16;x++)h.add(ground(c,x,z));return h;}
 static List<Integer> edge(Capture c,BoundaryConditioner.Side side){
  var h=new ArrayList<Integer>();for(int i=0;i<side.samples;i++){int x=side.dx<0?15:side.dx>0?0:i,z=side.dz<0?15:side.dz>0?0:i;h.add(ground(c,x,z));}return h;
 }
 static String fingerprint(Capture c){
  try{
   var d=MessageDigest.getInstance("SHA-256");
   java.util.function.Consumer<String> add=v->{byte[] b=v.getBytes(StandardCharsets.UTF_8);d.update(java.nio.ByteBuffer.allocate(4).putInt(b.length).array());d.update(b);};
   add.accept(c.originalSeed+"|"+c.cx+","+c.cz+"|"+c.originalNativeDigest+"|"+c.registryDigest+"|"+c.provenance);
   c.nativeSections.blocks().forEach(add);c.nativeSections.biomes().forEach(add);
   c.nativeSections.postprocess().forEach(v->{add.accept(Integer.toString(v.size()));v.forEach(m->add.accept(Integer.toString(m)));});
   c.nativeSections.airCarvingMask().forEach(m->add.accept(Long.toString(m)));
   add.accept(c.nativeSections.blockTicks()+"|"+c.nativeSections.fluidTicks()+"|"+c.nativeSections.nativeBlockEntities()+"|"+c.nativeSections.nativeEntities());
   return HexFormat.of().formatHex(d.digest());
  }catch(Exception e){throw new IllegalStateException(e);}
 }
 public static Result plan(Capture target,List<NeighborCapture> neighbors){
  require(target.originalSeed==TARGET_SEED&&target.provenance==SourceProvenance.DETACHED_NATIVE_PREFEATURE_STRUCTURE_DISABLED&&neighbors.size()==8,"actual target and all eight decisions");
  var old=new EnumMap<BoundaryConditioner.Side,NeighborCapture>(BoundaryConditioner.Side.class);var pins=new ArrayList<String>();
  for(var n:neighbors){require(n.availability==Availability.CAPTURED&&old.put(n.side,n)==null,"this fixture requires eight exact captured authorities; absence/unavailable cannot be assumed");
   if(n.capture!=null)require(n.capture.originalSeed==OLD_SEED&&n.capture.provenance==SourceProvenance.PHYSICAL_FULL_COLD_IMPORTED_STRUCTURE_DISABLED&&n.capture.cx==target.cx+n.side.dx&&n.capture.cz==target.cz+n.side.dz,"wrong original source seed or coordinate");
   pins.add(n.side.name()+"="+fingerprint(n.capture));
  }pins.sort(String::compareTo);
  var targetPin=new Pin(new UUID(0,20261223),TARGET_SEED,"exact-detached-Paper133-virtual-boundary",sha(REGISTRY+target.originalNativeDigest+pins));
  var id=new BoundaryConditioner.Identity(targetPin.world(),TARGET_SEED,targetPin.rulesDigest());
  var bc=new BoundaryConditioner.Chunk(target.cx,target.cz);var hs=new ArrayList<BoundaryConditioner.Neighbor>();var vs=new ArrayList<Neighbor>();
  var originalHashes=new ArrayList<String>();for(var n:old.values()){
   List<Integer> h=edge(n.capture,n.side);originalHashes.add(fingerprint(n.capture));
   // Density/protection/player provenance unavailable in virtual fixture; do not claim fullEvidence3D.
   hs.add(new BoundaryConditioner.Neighbor(id,bc.offset(n.side),n.side,BoundaryConditioner.Presence.EXISTING,h,List.of(),BoundaryConditioner.digestProfile(h,List.of()),true,null));
   vs.add(new Neighbor(n.side.dx,n.side.dz,Availability.CAPTURED,volume(n.capture,targetPin)));
  }
  List<Integer> nativeGround=profile(target);
  var height=BoundaryConditioner.condition(BoundaryConditioner.Donor.of(id,bc,nativeGround),hs,new BoundaryConditioner.Settings(-60,310,24,8,256));
  Collections.reverse(hs);var reversedHeight=BoundaryConditioner.condition(BoundaryConditioner.Donor.of(id,bc,nativeGround),hs,new BoundaryConditioner.Settings(-60,310,24,8,256));
  require(height.heights().equals(reversedHeight.heights()),"surface order independence");
  Volume donor=volume(target,targetPin);var cfg=new VoxelBoundaryConditioner.Settings(4,48,3,16384);
  var cave=VoxelBoundaryConditioner.condition(donor,vs,cfg);Collections.reverse(vs);
  require(cave.equals(VoxelBoundaryConditioner.condition(donor,vs,cfg)),"cave order independence");
  var edits=new ArrayList<Delta>();var state=target.nativeSections.blocks().toArray(String[]::new);int columns=0;
  String[] original=state.clone();
  // One conservative dry height-application policy. Never sculpt through unknown
  // state, fluid, bedrock, ore, cave void or structure. Fill/cut material only
  // within a coherent simple native top, cap from the original target.
  int surfaceMin=319;
  for(int z=0;z<16;z++)for(int x=0;x<16;x++){
   int y=nativeGround.get(z*16+x),g=height.height(x,z);
   surfaceMin=Math.min(surfaceMin,Math.min(y,g));
   if(y==g)continue;columns++;
   require(g>=53&&y>=53,"surface/cave band separation");
   String cap=at(target,x,y,z);
   int lo=Math.min(y,g),hi=Math.max(y,g);
   require(SIMPLE.contains(at(target,x,lo-1,z))&&SIMPLE.contains(at(target,x,lo-2,z)),"surface support not coherent");
   for(int yy=lo;yy<=hi;yy++){
    String before=at(target,x,yy,z);
    if(yy<=y)require(SIMPLE.contains(before),"surface cut touches unqualified geology/cave");
    else require(AIR.contains(before),"surface raise touches non-air");
    require(!protectedAdjacent(target,old,x,yy,z),"surface adjacency fluid/unknown");
    String after=yy==g?cap:yy>g?"minecraft:air":at(target,x,y-1,z);
    if(!before.equals(after)){state[idx(x,yy,z)]=after;edits.add(new Delta(x,yy,z,before,after,"surface"));}
   }
  }
  int surfaceEdits=edits.size();
  require(surfaceMin>52,"cave band too close to surface");
  for(var e:cave.edits()){
   var p=e.position();int j=idx(p.x(),p.y(),p.z());require(state[j].equals(e.exactBefore()),"surface/cave overlap");
   require(!protectedAdjacent(target,old,p.x(),p.y(),p.z()),"cave edit adjacent to old/target unqualified material");
   state[j]=e.exactAfter();edits.add(new Delta(p.x(),p.y(),p.z(),e.exactBefore(),e.exactAfter(),"cave"));
  }
  // Independent all-voxel invariants. Bedrock, fluids, ore, nonqualified
  // states and all 1536 biome quarts remain exactly native target evidence.
  int bedrock=0,fluids=0,other=0;for(int j=0;j<state.length;j++){
   String before=original[j];boolean protectedState=false;
   if(before.equals("minecraft:bedrock")){bedrock++;protectedState=true;}
   else if(fluid(before)){fluids++;protectedState=true;}
   else if(!SIMPLE.contains(before)&&!AIR.contains(before)){other++;protectedState=true;}
   require(!protectedState||state[j].equals(before),"protected exact target state changed");
  }
  for(int z=0;z<16;z++)for(int x=0;x<16;x++){
   int expect=height.height(x,z),actual=319;
   while(actual>=-64&&AIR.contains(state[idx(x,actual,z)]))actual--;
   require(actual==expect,"final virtual grade mismatch");
  }
  for(var n:old.values())if(n.capture!=null)require(originalHashes.contains(fingerprint(n.capture)),"old native capture changed");
  require(!edits.isEmpty()&&columns>0&&surfaceEdits>0&&!cave.edits().isEmpty(),"need actual nonzero surface AND cave correction");
  // Stable block semantic digest binds exact target biome quarts unchanged.
  return new Result(target.cx,target.cz,target.originalNativeDigest,List.copyOf(pins),List.copyOf(edits),columns,surfaceEdits,cave.edits().size(),cave.cornerConflicts(),cave.qualifiedBoundaryMismatches(),bedrock,fluids,other,target.nativeSections.biomes().size(),sha(String.join("\n",state)+"\n"+target.nativeSections.biomes()),false);
 }
 static boolean protectedAdjacent(Capture c,Map<BoundaryConditioner.Side,NeighborCapture> old,int x,int y,int z){
  for(int[] d:new int[][]{{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}}){
   int a=x+d[0],b=y+d[1],e=z+d[2];if(b< -64||b>319)return true;
   String v;
   if(a<0||a>15||e<0||e>15){
    int dx=Math.floorDiv(a,16),dz=Math.floorDiv(e,16);var side=Arrays.stream(BoundaryConditioner.Side.values()).filter(s->s.dx==dx&&s.dz==dz).findFirst().orElseThrow();
    var n=old.get(side);if(n==null||n.capture==null)return true;
    v=at(n.capture,Math.floorMod(a,16),b,Math.floorMod(e,16));
   }else v=at(c,a,b,e);if(fluid(v)||!SIMPLE.contains(v)&&!AIR.contains(v))return true;
  }return false;
 }
}
