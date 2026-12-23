package com.oniimediaworks.wwlboundary.detached;

import com.oniimediaworks.wwlboundary.*;
import com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.*;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.block.data.CraftBlockData;
import java.util.*;
import java.nio.charset.StandardCharsets;

/** Exactly two public fresh chunks; closed authored reservation, not wild decoration.
 * Reserve footprint -> actual detached native terrain -> shared grade -> whole
 * structure confirmation -> complete authored spruce admission -> immutable slices.
 */
final class IntegratedVirtualFixture {
 static final int AX=-21,BX=-20,CZ=22;
 static final Rect REGION=new Rect(-336,352,-305,367);
 static final Rect PAD=new Rect(-326,354,-313,365);
 static final Rect BUILDING=new Rect(-324,356,-317,360);
 static final int TREE_Z=363;
 static final String RULE="wwl-integrated-native-public/v2-registered-native-mushroom";
 record Entry(DetachedTerrain.Snapshot terrain,DetachedTerrain.Snapshot structure,DetachedTerrain.Snapshot output,String sourceDigest,String planDigest,int marks,int fluids){}
 private final Map<Integer,Entry> entries;
 private final int grade;
 private final String digest;
 private IntegratedVirtualFixture(Map<Integer,Entry> entries,int grade,String digest){this.entries=Map.copyOf(entries);this.grade=grade;this.digest=digest;}
 Entry entry(int cx,int cz){if(cz!=CZ||!entries.containsKey(cx))throw new IllegalArgumentException("outside integrated reservation");return entries.get(cx);}
 int grade(){return grade;}String digest(){return digest;}
 static String reservationToken(long seed){return reservationToken(seed,false);}
 static String reservationToken(long seed,boolean testRaise){return sha(RULE+":"+seed+":"+REGION+":"+PAD+":"+BUILDING+":native-red-mushroom-root-seam:z"+TREE_Z+":raise="+testRaise);}
 static boolean in(Rect r,int x,int z){return x>=r.minX()&&x<=r.maxX()&&z>=r.minZ()&&z<=r.maxZ();}
 static boolean air(String s){return s.equals("minecraft:air")||s.equals("minecraft:cave_air")||s.equals("minecraft:void_air");}
 static String sha(String s){return RegistryFingerprint.sha(s.getBytes(StandardCharsets.UTF_8));}
 static int idx(int x,int y,int z){if(y< -64||y>=320)throw new IllegalArgumentException("vertical coordinate");return ((y+64)*16+Math.floorMod(z,16))*16+Math.floorMod(x,16);}
 private static String decode(String state){var data=(CraftBlockData)Bukkit.createBlockData(state);if(!data.getAsString().equals(state)||data.getState().hasBlockEntity())throw new IllegalArgumentException("unqualified state "+state);return state;}
 private static String read(Map<Integer,ArrayList<String>> data,Pos p){if(!in(REGION,p.x(),p.z()))throw new IllegalArgumentException("outside closed region");return data.get(Math.floorDiv(p.x(),16)).get(idx(p.x(),p.y(),p.z()));}
 private static void put(Map<Integer,ArrayList<String>> data,Pos p,String s){if(!in(REGION,p.x(),p.z()))throw new IllegalArgumentException("outside closed region");data.get(Math.floorDiv(p.x(),16)).set(idx(p.x(),p.y(),p.z()),s);}
 private static final Comparator<Pos> ORDER=Comparator.comparingInt(Pos::x).thenComparingInt(Pos::z).thenComparingInt(Pos::y);
 private static String changesDigest(Map<Pos,String> edits){var b=new StringBuilder();edits.entrySet().stream().sorted(Map.Entry.comparingByKey(ORDER)).forEach(e->b.append(e.getKey()).append('=').append(e.getValue()).append('\n'));return sha(b.toString());}
 private static DetachedTerrain.Snapshot withBlocks(DetachedTerrain.Snapshot old,List<String> states){return new DetachedTerrain.Snapshot(states,old.biomes(),old.postprocess(),old.airCarvingMask(),0,0,0,0);}
 private static boolean intersectsCarve(DetachedTerrain.Snapshot s,Pos p){int i=idx(p.x(),p.y(),p.z());return i/64<s.airCarvingMask().size()&&(s.airCarvingMask().get(i/64)&(1L<<(i%64)))!=0;}
 static IntegratedVirtualFixture prepare(VirtualTerrainSource source,java.util.function.Consumer<String> log){throw new IllegalStateException("explicit registered native effect adapter required");}
 static IntegratedVirtualFixture prepare(VirtualTerrainSource source,java.util.function.Consumer<String> log,boolean testRaise,VirtualConfiguredFeature nativeFeature){
  Objects.requireNonNull(nativeFeature);
  long seed=source.identity().seed();String reserved=reservationToken(seed,testRaise);
  // Exact horizontal footprints and closed ownership policy have been established
  // BEFORE the first analytical native sample. Absolute Y is resolved from actual terrain.
  log.accept("WWL INTEGRATED RESERVE region="+REGION+" pad="+PAD+" structure="+BUILDING+" pin="+reserved);
  Map<Integer,VirtualTerrainSource.ChunkEvidence> nativeChunks=new TreeMap<>();
  Map<Integer,ArrayList<String>> data=new HashMap<>();
  for(int cx:new int[]{AX,BX}){
   var e=source.chunk(cx,CZ);if(!e.dryReplayEligible())throw new IllegalArgumentException("integrated source not dry "+cx);
   nativeChunks.put(cx,e);data.put(cx,new ArrayList<>(e.snapshot().blocks()));
  }
  String nativeDigest=sha(reserved+nativeChunks.get(AX).digest()+nativeChunks.get(BX).digest());
  log.accept("WWL INTEGRATED TERRAIN native="+nativeDigest+" exactChunks=2 actualSeed="+seed);
  Map<Long,Integer> grounds=new HashMap<>();ArrayList<Integer> samples=new ArrayList<>();
  for(int z=PAD.minZ();z<=PAD.maxZ();z++)for(int x=PAD.minX();x<=PAD.maxX();x++){
   var col=source.sample(x,z).orElseThrow(()->new IllegalArgumentException("unknown pad substrate"));
   if(!"minecraft:snowy_taiga".equals(col.biome(col.groundY())))throw new IllegalArgumentException("fixture biome differs");
   grounds.put(((long)x<<32)|(z&0xffffffffL),col.groundY());samples.add(col.groundY());
  }
  Collections.sort(samples);int grade=samples.get(samples.size()/2)+(testRaise?1:0);
  Map<Pos,String> graded=new HashMap<>();
  String grass=decode("minecraft:grass_block[snowy=false]");
  for(int z=PAD.minZ();z<=PAD.maxZ();z++)for(int x=PAD.minX();x<=PAD.maxX();x++){
   int gy=grounds.get(((long)x<<32)|(z&0xffffffffL));
   if(Math.abs(gy-grade)>3)throw new IllegalArgumentException("pad grade exceeds modest adjustment "+x+","+z+" "+gy+"->"+grade);
   int bottom=Math.min(gy,grade)-1;
   Pos foundation=new Pos(x,bottom,z);
   if(air(read(data,foundation))||intersectsCarve(nativeChunks.get(Math.floorDiv(x,16)).snapshot(),foundation))throw new IllegalArgumentException("pad support cavity");
   for(int y=Math.min(gy,grade);y<grade;y++)graded.put(new Pos(x,y,z),"minecraft:dirt");
   graded.put(new Pos(x,grade,z),grass);
   // Any cut is bounded to existing qualified ground + snow, never below local grade.
   for(int y=grade+1;y<320;y++){
    Pos p=new Pos(x,y,z);String original=read(data,p);
    if(air(original))continue;
    if(y>gy&&!original.startsWith("minecraft:snow["))throw new IllegalArgumentException("unqualified upper pad obstruction "+p+" "+original);
    if(y>Math.max(grade,gy)+1)throw new IllegalArgumentException("unbounded obstruction "+p);
    graded.put(p,"minecraft:air");
   }
  }
  graded.entrySet().removeIf(e->read(data,e.getKey()).equals(e.getValue()));
  if(testRaise&&graded.isEmpty())throw new IllegalStateException("player fixture requires actual nonzero grading");
  for(var e:graded.entrySet()){
   if(intersectsCarve(nativeChunks.get(Math.floorDiv(e.getKey().x(),16)).snapshot(),e.getKey()))throw new IllegalArgumentException("grade intersects exact native AIR carver bit");
   put(data,e.getKey(),e.getValue());
  }
  Map<Integer,List<String>> terrainSlices=new TreeMap<>();
  data.forEach((cx,blocks)->terrainSlices.put(cx,List.copyOf(blocks)));
  String gradeDigest=sha(nativeDigest+changesDigest(graded));
  log.accept("WWL INTEGRATED GRADE y="+grade+" changed="+graded.size()+" columns="+samples.size()+" min="+samples.getFirst()+" max="+samples.getLast()+" digest="+gradeDigest);
  // Structure support/clearance are bound to finalized shared grade. Pavilion: one
  // stone platform, four log posts, simple plank canopy crossing the seam.
  Map<Pos,String> writes=new HashMap<>();Map<Pos,Set<String>> req=new HashMap<>();Set<Pos> clearance=new HashSet<>();
  for(int z=BUILDING.minZ();z<=BUILDING.maxZ();z++)for(int x=BUILDING.minX();x<=BUILDING.maxX();x++){
   boolean corner=(x==BUILDING.minX()||x==BUILDING.maxX())&&(z==BUILDING.minZ()||z==BUILDING.maxZ());
   Pos floor=new Pos(x,grade,z),below=new Pos(x,grade-1,z);
   String support=read(data,below);if(air(support))throw new IllegalArgumentException("structure support cavity");
   req.put(below,Set.of(support));writes.put(floor,"minecraft:stone_bricks");
   for(int y=grade+1;y<=grade+4;y++){
    Pos p=new Pos(x,y,z);if(!air(read(data,p)))throw new IllegalArgumentException("structure clearance obstructed");
    if(y==grade+4)writes.put(p,"minecraft:spruce_planks");
    else if(corner)writes.put(p,"minecraft:spruce_log[axis=y]");
    else clearance.add(p);
   }
  }
  var alt=new StructureConfirmation.Alternative("pavilion-v1",0,writes,req,clearance,Map.of());
  var proposals=List.of(new StructureConfirmation.Proposal("public-pavilion",true,List.of(alt)));
  var ident=new StructureConfirmation.Identity(seed,"minecraft:overworld",sha(RULE),source.identity().registryDigest(),
      StructureConfirmation.contentDigest(REGION,proposals));
  var prelim=new StructureConfirmation.Preliminary(ident,REGION,proposals);
  var confirmed=StructureConfirmation.confirm(prelim,new StructureConfirmation.Terrain(){
   public StructureConfirmation.Identity identity(){return ident;}
   public StructureConfirmation.Stage stage(){return StructureConfirmation.Stage.FINAL_TERRAIN;}
   public String terrainDigest(){return gradeDigest;}
   public boolean complete(Rect r){return r.equals(REGION);}
   public String state(Pos p){return read(data,p);}
   public StructureConfirmation.Owner owner(Pos p){return in(BUILDING,p.x(),p.z())?StructureConfirmation.Owner.FRESH:StructureConfirmation.Owner.RESERVED;}
   public boolean registeredState(String s){try{return decode(s).equals(s);}catch(RuntimeException e){return false;}}
   public boolean requiresTypedMetadata(String s){return ((CraftBlockData)Bukkit.createBlockData(s)).getState().hasBlockEntity();}
   public boolean typedMetadataQualified(Pos pos,String state,String digest){return false;}
  },2,1024);
  Map<Pos,String> joined=new HashMap<>();
  for(int cx:new int[]{AX,BX})confirmed.slice(cx,CZ).writes().forEach((p,s)->{if(joined.put(p,s)!=null)throw new IllegalStateException("structure slice overlap");});
  if(!joined.equals(confirmed.writes())||confirmed.selected().size()!=1||!confirmed.metadata().isEmpty())throw new IllegalStateException("incomplete structural confirmation");
  for(var e:joined.entrySet())put(data,e.getKey(),e.getValue());
  Map<Integer,List<String>> structureSlices=new TreeMap<>();
  data.forEach((cx,blocks)->structureSlices.put(cx,List.copyOf(blocks)));
  log.accept("WWL INTEGRATED STRUCTURE confirmed="+confirmed.confirmationDigest()+" writes="+joined.size()+" slices="+confirmed.slice(AX,CZ).writes().size()+","+confirmed.slice(BX,CZ).writes().size());
  // Exact registered native configured feature callback runs against finalized
  // graded/confirmed terrain; no physical Level is passed and writes remain virtual.
  int rootX=-321+(int)(seed&1),rootZ=TREE_Z;
  Pos root=new Pos(rootX,grade+1,rootZ);
  if(!read(data,new Pos(rootX,grade,rootZ)).equals(grass)||air(read(data,new Pos(rootX,grade-1,rootZ))))throw new IllegalArgumentException("native root unsupported");
  String confirmedTerrain=sha(gradeDigest+confirmed.confirmationDigest());
  var result=nativeFeature.transact(new VirtualConfiguredFeature.Terrain(){
   public String digest(){return confirmedTerrain;}
   public long seed(){return seed;}public int minY(){return -64;}public int maxY(){return 319;}
   public String state(Pos p){return read(data,p);}
   public Ownership owner(Pos p){
    return !in(PAD,p.x(),p.z())||in(BUILDING,p.x(),p.z())||confirmed.clearance().contains(p)?Ownership.RESERVED:Ownership.AVAILABLE;
   }
  },root);
  Candidate candidate=result.candidate().orElseThrow(()->new IllegalStateException("registered native complete feature declined: "+result.reason()));
  Map<Pos,String> tree=candidate.footprint();
  for(var e:tree.entrySet())decode(e.getValue());
  Pin featurePin=new Pin(seed,RULE,confirmedTerrain,source.identity().registryDigest(),nativeFeature.configDigest());
  Context context=new Context(){
   public Pin pin(){return featurePin;}
   public boolean complete(Rect r){return r.minX()>=REGION.minX()-12&&r.maxX()<=REGION.maxX()+12&&r.minZ()>=REGION.minZ()-12&&r.maxZ()<=REGION.maxZ()+12;}
   public Ownership ownership(Pos p,String s){
    if(!in(PAD,p.x(),p.z())||in(BUILDING,p.x(),p.z())||confirmed.clearance().contains(p))return Ownership.RESERVED;
    return air(read(data,p))?Ownership.AVAILABLE:Ownership.UNSAFE;
   }
   public Emission emission(Pos p,String s){return Emission.UNPUBLISHED;}
   public Collection<Candidate> enumerate(Rect origins){return in(origins,rootX,rootZ)?List.of(candidate):List.of();}
  };
  Rect left=new Rect(-336,352,-321,367),right=new Rect(-320,352,-305,367);
  var l=RegionalFeaturePlanner.plan(context,left,3,8,1024);var r=RegionalFeaturePlanner.plan(context,right,3,8,1024);
  var r2=RegionalFeaturePlanner.plan(context,right,3,8,1024);var l2=RegionalFeaturePlanner.plan(context,left,3,8,1024);
  Map<Pos,String> foliage=new HashMap<>(l.writes());
  r.writes().forEach((p,s)->{if(foliage.put(p,s)!=null)throw new IllegalStateException("feature slice overlap");});
  if(!l.equals(l2)||!r.equals(r2)||l.writes().isEmpty()||r.writes().isEmpty()||!foliage.equals(tree))throw new IllegalStateException("incomplete/order-dependent cross-edge registered native mushroom");
  for(var e:foliage.entrySet())put(data,e.getKey(),e.getValue());
  String planDigest=sha(reserved+gradeDigest+confirmed.confirmationDigest()+nativeFeature.configDigest()+changesDigest(foliage));
  log.accept("WWL INTEGRATED FEATURES registered-native-mushroom root="+root+" writes="+foliage.size()+" crossSlices="+l.writes().size()+","+r.writes().size()+" plan="+planDigest);
  Map<Integer,Entry> finalEntries=new TreeMap<>();
  for(int cx:new int[]{AX,BX}){
   var src=nativeChunks.get(cx);var old=src.snapshot();var finalBlocks=data.get(cx);
   // Independent exact changed-cell confinement and belowground preservation.
   for(int i=0;i<finalBlocks.size();i++)if(!finalBlocks.get(i).equals(old.blocks().get(i))){
    int x=cx*16+i%16,z=CZ*16+(i/16)%16,y=i/256-64;
    Pos p=new Pos(x,y,z);
    if(!in(PAD,x,z)||(!graded.containsKey(p)&&!joined.containsKey(p)&&!foliage.containsKey(p))||intersectsCarve(old,p))
     throw new IllegalStateException("unqualified final change "+p);
   }
   finalEntries.put(cx,new Entry(withBlocks(old,terrainSlices.get(cx)),withBlocks(old,structureSlices.get(cx)),
       withBlocks(old,List.copyOf(finalBlocks)),
       src.digest(),planDigest,src.markCount(),src.nonAirFluidCells()));
  }
  return new IntegratedVirtualFixture(finalEntries,grade,planDigest);
 }
}
