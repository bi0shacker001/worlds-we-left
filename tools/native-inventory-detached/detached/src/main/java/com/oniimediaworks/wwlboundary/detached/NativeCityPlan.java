package com.oniimediaworks.wwlboundary.detached;

import com.google.gson.*;
import com.oniimediaworks.wwlboundary.NativeEdgeAdmission;
import com.oniimediaworks.wwlboundary.NativeFenceAdmission;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.block.data.CraftBlockData;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import java.nio.file.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

/** Bounded exact surface city import for public CI: virtual qualify before
 * any physical write. Not a player admission or typed metadata adapter. */
final class NativeCityPlan {
 record Key(int x,int z){}
 record Op(int x0,int y0,int z0,int x1,int y1,int z1,String state){}
 record Engineered(int ground,Integer water,int target,String kind){}
 record Slice(int[] grade,List<Op> structure,List<Op> ecology,List<Op> bridge,Map<Integer,Engineered> engineered){}
 record Support(int x,int z,int bottom,int top,boolean anchored,boolean elevated){}
 record Entry(DetachedTerrain.Snapshot terrain,DetachedTerrain.Snapshot structure,DetachedTerrain.Snapshot output,String pin,List<Support> support,BitSet protectedCells){}
 final long seed;
 final String digest;
 final Map<Key,Slice> slices;
 final int maxCutFill;
 final boolean originAnchored;
 final int[] plazaBounds;
 final int plazaGround;
 final boolean engineeredOrigin;
 final boolean coarseOrigin;
 record Apron(int distance,int anchorGrade){}
 final Map<Long,Apron> apron;
 final int apronWidth;
 final boolean apronRepair,coastRepair,spanRepair,wetSpanRepair,retentionRepair,smoothRepair,dryEdgeRepair,commonFit,softFit,softDirection,naturalOuter;
 private final List<int[]> spanExcludedParcels;
 private volatile boolean startupSupportQualified;
 void markStartupSupportQualified(){startupSupportQualified=true;}
 private final Map<Key,Entry> startupWitness=new java.util.concurrent.ConcurrentHashMap<>();
 // Exact preparation is immutable and source-bound, not physical publication.
 // A normal demand and its support halo often request the same slice.
 private final LinkedHashMap<Key,Entry> prepared=new LinkedHashMap<>(32,0.75f,true);
 private final LinkedHashMap<Key,List<Support>> preparedSupport=new LinkedHashMap<>(128,0.75f,true);
 private final Map<Key,java.util.concurrent.CompletableFuture<Entry>> preparing=new HashMap<>();
 private VirtualTerrainSource preparedSource;
 static String semanticDigest(int x,int z,DetachedTerrain.Snapshot snapshot){
  return digest(x,z,snapshot,null);
 }
 static String protectedDigest(int x,int z,Entry e){return digest(x,z,e.output,e.protectedCells);}
 private static String digest(int x,int z,DetachedTerrain.Snapshot snapshot,BitSet only){
  try{
   var h=java.security.MessageDigest.getInstance("SHA-256");var d=new java.io.DataOutputStream(new java.security.DigestOutputStream(java.io.OutputStream.nullOutputStream(),h));
   d.writeInt(x);d.writeInt(z);
   for(int i=0;i<snapshot.blocks().size();i++)if(only==null||only.get(i)){if(only!=null)d.writeInt(i);put(d,snapshot.blocks().get(i));}
   for(String v:snapshot.biomes())put(d,v);d.flush();return HexFormat.of().formatHex(h.digest());
  }catch(Exception ex){throw new IllegalStateException(ex);}
 }
 private static void put(java.io.DataOutputStream d,String s)throws java.io.IOException{byte[] b=s.getBytes(StandardCharsets.UTF_8);d.writeInt(b.length);d.write(b);}
 static void need(boolean ok,String why){if(!ok)throw new IllegalArgumentException(why);}
 static int integer(JsonElement e){String s=e.getAsString();need(s.matches("-?[0-9]+"),"integer required");return Integer.parseInt(s);}
 static int idx(int x,int y,int z){return (y+64)*256+z*16+x;}
 static boolean air(String s){return Set.of("minecraft:air","minecraft:cave_air","minecraft:void_air").contains(s);}
 private static final Map<String,Boolean> SOLID=new java.util.concurrent.ConcurrentHashMap<>();
 static boolean solid(String s){return SOLID.computeIfAbsent(s,k->Bukkit.createBlockData(k).getMaterial().isSolid());}
 static boolean fluid(String s){return s.startsWith("minecraft:water")||s.startsWith("minecraft:lava")||s.contains("waterlogged=true");}
 static String canonical(String s){
  need(s.startsWith("minecraft:"),"only exact vanilla registry");
  var data=(CraftBlockData)Bukkit.createBlockData(s);
  need(!data.getState().hasBlockEntity()&&(!fluid(data.getAsString())||data.getAsString().equals("minecraft:water[level=0]")),"unsupported BE/fluid op "+s);
  return data.getAsString();
 }
 static List<Op> ops(JsonObject c,String field,int[] grades){
  if(!c.has(field))return List.of();
  ArrayList<Op> list=new ArrayList<>();long volume=0;
  for(var raw:c.getAsJsonArray(field)){
   var a=raw.getAsJsonArray();need(a.size()==7,"operation length");
   int x=integer(a.get(0)),y=integer(a.get(1)),z=integer(a.get(2)),xx=integer(a.get(3)),yy=integer(a.get(4)),zz=integer(a.get(5));
   need(x>=0&&xx<=15&&xx>=x&&z>=0&&zz<=15&&zz>=z&&y>=-63&&yy<320&&yy>=y,"invalid local op");
   for(int iz=z;iz<=zz;iz++)for(int ix=x;ix<=xx;ix++){
    int g=grades[ix+16*iz];need((g!=Integer.MIN_VALUE&&y>=g)||(field.equals("bridge_operations")&&g==Integer.MIN_VALUE&&y>=63&&yy<=68),"op outside owned grade or bridge permit");
   }
   volume+=(long)(xx-x+1)*(yy-y+1)*(zz-z+1);need(volume<=400000,"slice volume bound");
   list.add(new Op(x,y,z,xx,yy,zz,canonical(a.get(6).getAsString())));
  }
  return List.copyOf(list);
 }
 NativeCityPlan(Path p)throws Exception{this(p,true);}
 NativeCityPlan(Path p,boolean publicOnly)throws Exception{
  byte[] raw=Files.readAllBytes(p);need(raw.length<80_000_000,"plan size bound");
  digest=RegistryFingerprint.sha(raw);
  var d=JsonParser.parseString(new String(raw,StandardCharsets.UTF_8)).getAsJsonObject();
  String stage=d.get("stage").getAsString();
  need(integer(d.get("schema_version"))==1&&Set.of("terrain-confirmed","coarse-reserved").contains(stage),"confirmed or explicit coarse reservation required");
  originAnchored=d.has("origin_policy");
  int[] parsedPlaza=null;int parsedGround=0;boolean parsedEngineered=false,parsedCoarse=false;
  if(originAnchored){
   var origin=d.getAsJsonObject("origin_policy");var anchor=origin.getAsJsonArray("anchor");
   need(anchor.size()==2&&integer(anchor.get(0))==0&&integer(anchor.get(1))==0,"first city anchor must be world origin");
   var plaza=origin.getAsJsonArray("plaza_bounds");
   need(plaza.size()==4&&integer(plaza.get(0))<0&&integer(plaza.get(2))<0&&integer(plaza.get(0))+integer(plaza.get(1))==0&&integer(plaza.get(2))+integer(plaza.get(3))==0,"first square must be centered at world origin");
   var spawn=d.getAsJsonArray("spawn");need(spawn.size()==3&&integer(spawn.get(0))==0&&integer(spawn.get(2))==0,"first spawn must be world origin");
   parsedPlaza=new int[]{integer(plaza.get(0)),integer(plaza.get(1)),integer(plaza.get(2)),integer(plaza.get(3))};
   parsedGround=integer(spawn.get(1))-1;
   need(parsedPlaza[1]<=64&&parsedPlaza[3]<=64&&parsedGround>=-32&&parsedGround<200,"bounded origin square");
   need(origin.get("actual_source_profile_sha256").getAsString().matches("[0-9a-f]{64}"),"actual origin terrain survey identity");
   need(Set.of("native-fit","engineered-core-v1","coarse-native-v1").contains(origin.get("terrain_mode").getAsString()),"unqualified origin terrain policy");
   parsedEngineered=origin.get("terrain_mode").getAsString().equals("engineered-core-v1");
   parsedCoarse=origin.get("terrain_mode").getAsString().equals("coarse-native-v1");
   if(parsedCoarse)need(origin.get("spawn_source_sha256").getAsString().matches("[0-9a-f]{64}"),"exact local spawn source digest");
  }
  plazaBounds=parsedPlaza;plazaGround=parsedGround;engineeredOrigin=parsedEngineered;coarseOrigin=parsedCoarse;
  need(coarseOrigin==stage.equals("coarse-reserved"),"coarse reservations require explicit coarse stage");
  maxCutFill=d.has("max_cut_fill")?integer(d.get("max_cut_fill")):12;need(maxCutFill>=0&&maxCutFill<=32,"explicit bounded cut/fill");
  seed=d.get("world_seed").getAsLong();need(!publicOnly||Set.of(42L,123L,20261223L,8675309L,-987654321L).contains(seed),"public test seed only");
  var chunks=d.getAsJsonObject("chunks");need(chunks.size()>0&&chunks.size()<=(originAnchored?4096:1600),"bounded city");
  Map<Key,Slice> result=new LinkedHashMap<>();
  for(var e:chunks.entrySet()){
   String[] xy=e.getKey().split(",",-1);need(xy.length==2,"key");
   Key k=new Key(Integer.parseInt(xy[0]),Integer.parseInt(xy[1]));
   need(Math.abs(k.x)<=1024&&Math.abs(k.z)<=1024&&!result.containsKey(k),"coordinate scope");
   var c=e.getValue().getAsJsonObject();int[] grades=new int[256];Arrays.fill(grades,Integer.MIN_VALUE);
   need(!c.has("block_entities")||c.getAsJsonArray("block_entities").isEmpty(),"typed BE not in surface qualification");
   for(var r:c.getAsJsonArray("grade_columns")){
    var a=r.getAsJsonArray();need(a.size()==5,"grade record");
    int x=integer(a.get(0)),z=integer(a.get(1)),xx=integer(a.get(2)),zz=integer(a.get(3)),y=integer(a.get(4));
    need(x>=0&&xx<=15&&xx>=x&&z>=0&&zz<=15&&zz>=z&&y>=-32&&y<=200,"grade rectangle");
    for(int iz=z;iz<=zz;iz++)for(int ix=x;ix<=xx;ix++){int i=ix+16*iz;need(grades[i]==Integer.MIN_VALUE,"duplicate grade");grades[i]=y;}
   }
   var bridge=ops(c,"bridge_operations",grades);

   Map<Integer,Engineered> engineering=new HashMap<>();
   if(c.has("engineered_terrain_columns")){
    need(engineeredOrigin,"engineered origin terrain requires explicit policy");
    for(var rawColumn:c.getAsJsonArray("engineered_terrain_columns")){
     var a=rawColumn.getAsJsonArray();need(a.size()==7,"engineered column record");
     int x=integer(a.get(0)),z=integer(a.get(1)),bed=integer(a.get(2)),target=integer(a.get(4)),fill=integer(a.get(5));
     Integer wet=a.get(3).isJsonNull()?null:integer(a.get(3));String kind=a.get(6).getAsString();
     need(x>=0&&x<16&&z>=0&&z<16&&bed>=-63&&bed<320&&target==fill&&Math.abs(target-bed)<=64,"engineered column bounds or grade disagreement");
     boolean submerged=kind.equals("submerged-bank");
     need(submerged?grades[x+16*z]==Integer.MIN_VALUE:grades[x+16*z]==target,"engineered column dry ownership disagreement");
     need(Set.of("dry-core","retaining-grade","reclaimed-bank","submerged-bank").contains(kind),"unknown engineered terrain kind");
     need(submerged?wet!=null&&bed<target&&target<wet:wet==null&&!kind.equals("reclaimed-bank")||wet!=null&&kind.equals("reclaimed-bank")&&wet>bed&&wet<target,"reclaimed land or submerged bank must preserve qualified wet extent");
     need(engineering.putIfAbsent(x+16*z,new Engineered(bed,wet,target,kind))==null,"duplicate engineered column");
    }
   }
   need(Arrays.stream(grades).anyMatch(v->v!=Integer.MIN_VALUE)||!bridge.isEmpty()||!engineering.isEmpty(),"empty slice");
   result.put(k,new Slice(grades,ops(c,"operations",grades),ops(c,"ecology_operations",grades),bridge,Map.copyOf(engineering)));
  }
  int width=0;boolean repair=false,coast=false,span=false,wetSpan=false,retain=false,smooth=false,dryEdge=false,fit=false,soft=false,direction=false,natural=false;Map<Long,Apron> edge=new HashMap<>();
  if(coarseOrigin){
   var intent=d.getAsJsonObject("transition_intent");
   width=integer(intent.get("width"));need(width>=16&&width<=64,"bounded immutable coarse transition");
   if(intent.has("paper_apron_policy")){
    String policy=intent.get("paper_apron_policy").getAsString();
    natural=policy.equals("bounded-coast-and-local-span-v11");
    direction=natural||policy.equals("bounded-coast-and-local-span-v10");
    soft=direction||policy.equals("bounded-coast-and-local-span-v9");
    fit=soft||policy.equals("bounded-coast-and-local-span-v8");
    dryEdge=fit||policy.equals("bounded-coast-and-local-span-v7");
    smooth=dryEdge||policy.equals("bounded-coast-and-local-span-v6");
    retain=smooth||policy.equals("bounded-coast-and-local-span-v5");
    wetSpan=retain||policy.equals("bounded-coast-and-local-span-v4");
    span=wetSpan||policy.equals("bounded-coast-and-local-span-v3");
    coast=span||policy.equals("bounded-dry-rise-coast-v2");
    need(coast||policy.equals("bounded-dry-rise-retain-unsupported-v1"),"unknown Paper apron policy");repair=true;
   }
   // Reserve the whole apron before any publication. Multi-source BFS is
   // ordered by global integer coordinates; tie ownership independent of
   // native chunk-request order.
   Map<Long,Integer> fixed=new HashMap<>();
   for(var en:result.entrySet())for(int z=0;z<16;z++)for(int x=0;x<16;x++){
    int y=en.getValue().grade[x+16*z];if(y!=Integer.MIN_VALUE)fixed.put(columnKey(en.getKey().x*16+x,en.getKey().z*16+z),y);
   }
   var queue=new ArrayDeque<Long>();var sorted=new ArrayList<>(fixed.keySet());Collections.sort(sorted);
   for(long q:sorted){int x=(int)(q>>32),z=(int)q;for(int[] dir:DIRS){long t=columnKey(x+dir[0],z+dir[1]);if(!fixed.containsKey(t)&&edge.putIfAbsent(t,new Apron(1,fixed.get(q)))==null)queue.add(t);}}
   while(!queue.isEmpty()){
    long q=queue.remove();var a=edge.get(q);int x=(int)(q>>32),z=(int)q;
    if(a.distance>=width)continue;
    for(int[] dir:DIRS){long t=columnKey(x+dir[0],z+dir[1]);if(!fixed.containsKey(t)&&edge.putIfAbsent(t,new Apron(a.distance+1,a.anchorGrade))==null)queue.add(t);}
   }
   for(long q:edge.keySet()){
    int x=(int)(q>>32),z=(int)q;var key=new Key(x>>4,z>>4);
    if(!result.containsKey(key)){int[] empty=new int[256];Arrays.fill(empty,Integer.MIN_VALUE);result.put(key,new Slice(empty,List.of(),List.of(),List.of(),Map.of()));}
   }
   need(result.size()<=4096,"bounded origin apron chunks");
  }
  apron=Map.copyOf(edge);apronWidth=width;apronRepair=repair;coastRepair=coast;spanRepair=span;wetSpanRepair=wetSpan;retentionRepair=retain;smoothRepair=smooth;dryEdgeRepair=dryEdge;commonFit=fit;softFit=soft;softDirection=direction;naturalOuter=natural;slices=Map.copyOf(result);
  var excluded=new ArrayList<int[]>();
  if(wetSpan){
   var plots=d.getAsJsonObject("coarse_layout").getAsJsonArray("plots");
   need(plots.size()<=256,"bounded span exclusion layout");
   for(var plot:plots){
    var a=plot.getAsJsonObject().getAsJsonArray("bounds");need(a.size()==4,"parcel span bounds");
    int[] b={integer(a.get(0)),integer(a.get(1)),integer(a.get(2)),integer(a.get(3))};
    need(b[0]<=b[1]&&b[2]<=b[3]&&Arrays.stream(b).allMatch(v->v>=-1024&&v<=1024),"invalid span exclusion parcel");
    excluded.add(b);
   }
  }
  spanExcludedParcels=List.copyOf(excluded);
  if(originAnchored)for(int z=plazaBounds[2];z<=plazaBounds[3];z++)for(int x=plazaBounds[0];x<=plazaBounds[1];x++){
   var slice=slices.get(new Key(x>>4,z>>4));
   need(slice!=null&&slice.grade[(x&15)+16*(z&15)]==plazaGround,"origin square has unowned or nonlevel grade at "+x+","+z);
  }
 }
 static DetachedTerrain.Snapshot blocks(DetachedTerrain.Snapshot s,List<String> b,BitSet mask){return blocks(s,b,mask,Set.of());}
 static int markIndex(int section,int p){return section*4096+(p&15)+16*((p>>>8)&15)+256*((p>>>4)&15);}
 static DetachedTerrain.Snapshot blocks(DetachedTerrain.Snapshot s,List<String> b,BitSet mask,Set<Integer> obsolete){
  var marks=new ArrayList<List<Integer>>();
  for(int section=0;section<s.postprocess().size();section++){
   var row=new ArrayList<Integer>();for(int p:s.postprocess().get(section))if(!obsolete.contains(markIndex(section,p)))row.add(p);marks.add(List.copyOf(row));
  }
  return new DetachedTerrain.Snapshot(List.copyOf(b),s.biomes(),List.copyOf(marks),Arrays.stream(mask.toLongArray()).boxed().toList(),0,0,0,0);
 }
 static boolean carver(DetachedTerrain.Snapshot s,int i){return i/64<s.airCarvingMask().size()&&(s.airCarvingMask().get(i/64)&(1L<<(i%64)))!=0;}
 static void edit(List<String> b,DetachedTerrain.Snapshot s,Set<Integer> marks,BitSet mask,int i,String next,boolean terrain){
  if(b.get(i).equals(next))return;
  need(!marks.contains(i),"write intersects native postprocess intent "+i+" "+b.get(i)+" -> "+next);
  // Native AIR carvers already ran in the detached source. An exact authored
  // replacement supersedes this historical bit only at its own changed voxel.
  need(!fluid(b.get(i)),"write intersects native fluid "+i);
  b.set(i,next);mask.clear(i);
 }
 void rememberStartup(Key k,Entry entry){
  need(coarseOrigin&&k.x>=-2&&k.x<=1&&k.z>=-2&&k.z<=1,"bounded startup witness");
  need(startupWitness.putIfAbsent(k,entry)==null,"duplicate startup witness");
 }
 Entry resolve(VirtualTerrainSource source,Key k){
  var known=startupWitness.get(k);if(known!=null)return known;
  if(!coastRepair)return resolveExact(source,k);
  java.util.concurrent.CompletableFuture<Entry> pending;boolean owner,bypass;
  synchronized(prepared){
   if(preparedSource==null)preparedSource=source;
   bypass=preparedSource!=source;
   if(bypass){pending=null;owner=false;}
   else{
    var existing=prepared.get(k);if(existing!=null)return existing;
    pending=preparing.get(k);owner=pending==null;
    if(owner){pending=new java.util.concurrent.CompletableFuture<>();preparing.put(k,pending);}
   }
  }
  if(bypass)return resolveExact(source,k);
  if(!owner)return pending.join();
  try{
   var resolved=resolveExact(source,k);
   synchronized(prepared){
    prepared.put(k,resolved);preparedSupport.put(k,resolved.support());
    while(prepared.size()>24)prepared.remove(prepared.keySet().iterator().next());
    while(preparedSupport.size()>128)preparedSupport.remove(preparedSupport.keySet().iterator().next());
   }
   pending.complete(resolved);return resolved;
  }catch(RuntimeException ex){var failure=new IllegalStateException("exact prepared slice "+k+": "+ex.getMessage(),ex);pending.completeExceptionally(failure);throw failure;}
  catch(Error ex){pending.completeExceptionally(ex);throw ex;}
  finally{synchronized(prepared){preparing.remove(k,pending);}}
 }
 List<Support> supportFor(VirtualTerrainSource source,Key k){
  synchronized(prepared){
   if(preparedSource==source){var cached=preparedSupport.get(k);if(cached!=null)return cached;}
  }
  return resolve(source,k).support();
 }
 String preparedStats(){synchronized(prepared){return "prepared="+prepared.size()+" support-cache="+preparedSupport.size()+" inflight="+preparing.size();}}
 private Entry resolveExact(VirtualTerrainSource source,Key k){
  Slice slice=Objects.requireNonNull(slices.get(k),"unowned city slice");
  var e=source.chunk(k.x,k.z);var old=e.snapshot();var list=new ArrayList<>(old.blocks());
  var coarse=coarseOrigin?new CoarseColumns(source,k,e):null;
  List<Support> supports=new ArrayList<>();Set<Integer> marks=new HashSet<>(),obsolete=new HashSet<>();var mask=BitSet.valueOf(old.airCarvingMask().stream().mapToLong(Long::longValue).toArray());
  for(int section=0;section<24;section++)for(int p:old.postprocess().get(section))marks.add(section*4096+(p&15)+16*((p>>>8)&15)+256*((p>>>4)&15));
  for(int z=0;z<16;z++)for(int x=0;x<16;x++){
   int grade=slice.grade[x+16*z];
   var design=slice.engineered.get(x+16*z);
   var blend=apron.get(columnKey(k.x*16+x,k.z*16+z));
   if(blend!=null){
    var raw=coarse.raw(k.x*16+x,k.z*16+z);
    need(raw!=null,"unknown apron substrate");
    int ground=raw.ground(),top=raw.top(),target=coarse.target(k.x*16+x,k.z*16+z,raw);
    if(target==ground)continue;
    if(top>ground&&target<top){
     // Optional submerged transition banks do not authorize filling a
     // hollow native bed. Retain the entire original column instead; the
     // exact edge/wet proof still runs against that retained water.
     if(apronRepair&&!NativeEdgeAdmission.optionalSubmergedBed(ground,
          solid(old.blocks().get(idx(x,ground,z))),
          ground>-64&&solid(old.blocks().get(idx(x,ground-1,z)))))continue;
     design=new Engineered(ground,top,target,"submerged-bank");
    }else{grade=target;design=new Engineered(ground,top>ground?top:null,target,top>ground?"reclaimed-bank":"dry-core");}
   }
   if(grade==Integer.MIN_VALUE&&design==null)continue;
   int ground=VirtualTerrainSource.groundY(e,x,z).orElseThrow(()->new IllegalArgumentException("unknown terrain substrate"));
   if(coarseOrigin&&design==null){
    // Conditioning is derived from the *actual* local native precursor, not
    // the estimated lattice. The regional target and ownership never move.
    Integer wet=null;
    for(int y=ground+1;y<320;y++){
     String actual=old.blocks().get(idx(x,y,z));
     if(actual.equals("minecraft:water[level=0]"))wet=y;
     else need(air(actual)||actual.startsWith("minecraft:snow["),"coarse native upper hazard at "+k+" "+x+","+y+","+z+" "+actual);
    }
    need(wet==null||grade>wet,"coarse reservation would flood its authored land at "+k+" "+x+","+z);
    design=new Engineered(ground,wet,grade,wet==null?"dry-core":"reclaimed-bank");
   }
   if(design!=null&&design.kind.equals("submerged-bank")){
    need(design.ground==ground&&grade==Integer.MIN_VALUE,"submerged bank native bed disagreement");
    need(solid(old.blocks().get(idx(x,ground,z)))&&ground>-64&&solid(old.blocks().get(idx(x,ground-1,z))),"submerged bank requires exact solid bed support");
    for(int y=ground+1;y<320;y++){
     String actual=old.blocks().get(idx(x,y,z));
     need(y<=design.water?actual.equals("minecraft:water[level=0]"):air(actual),"submerged bank requires exact ordinary surface water at "+k+" "+x+","+y+","+z);
     if(y<=design.target){
      int i=idx(x,y,z);if(marks.remove(i))obsolete.add(i);
      list.set(i,"minecraft:stone");mask.clear(i);
     }
    }
    continue;
   }
   // Do not fill a >64 native cavity. New v4 also admits a small raised
   // deck over exact retained source water only for non-parcel circulation or
   // open fixed land with no load-bearing above-grade operation. v3 remains
   // dry-only with its original plan semantics.
   if(spanRepair&&design!=null&&blend==null&&(long)grade-ground>64&&(design.water==null||wetSpanRepair)){
    boolean permitted=!wetSpanRepair||spanEligible(k,slice,x,z,grade);
    boolean clear=true;
    for(int y=ground+1;y<320;y++){
     String actual=old.blocks().get(idx(x,y,z));
     boolean ordinaryDry=air(actual)||actual.startsWith("minecraft:snow[");
     // v5 keeps every native below-slab voxel. Actual ordinary source
     // water/air pockets need not be contiguous when nothing is reclaimed.
     clear&=design.water!=null&&y<=design.water?actual.equals("minecraft:water[level=0]")||retentionRepair&&ordinaryDry:ordinaryDry;
    }
    boolean qualified=design.water==null?NativeEdgeAdmission.elevatedDrySpan(ground,grade,permitted,true,clear):
      NativeEdgeAdmission.elevatedWetSpan(ground,grade,design.water,permitted,clear);
    need(qualified,"elevated span requires permitted fixed land, exact native clearance and retained water below slab at "+k+" "+x+","+z+
      " native-ground="+ground+" wet-surface="+design.water+" planned="+grade+" span-permitted="+permitted+" exact-clearance="+clear);
    for(int y=grade-2;y<grade;y++)edit(list,old,marks,mask,idx(x,y,z),"minecraft:stone",true);
    edit(list,old,marks,mask,idx(x,grade,z),"minecraft:grass_block[snowy=false]",true);
    for(int y=grade+1;y<320;y++)if(!air(list.get(idx(x,y,z))))edit(list,old,marks,mask,idx(x,y,z),"minecraft:air",true);
    supports.add(new Support(k.x*16+x,k.z*16+z,grade-2,grade,false,true));continue;
   }
   need(Math.abs(grade-ground)<=(design==null?maxCutFill:64),"grade exceeds explicit city cut/fill bound at "+k+" "+x+","+z+
       " actual="+ground+" planned="+grade+" retained-water="+(design==null?null:design.water)+" apron="+(blend!=null));
   if(design!=null){
    need(design.ground==ground&&design.target==grade,"engineered native ground/target drift at "+k+" "+x+","+z);
    for(int y=ground+1;y<320;y++){
     String actual=old.blocks().get(idx(x,y,z));
     if(design.water!=null&&y<=design.water)need(actual.equals("minecraft:water[level=0]"),"reclamation needs contiguous actual ordinary source water at "+k+" "+x+","+y+","+z+" found "+actual);
     else need(air(actual)||actual.startsWith("minecraft:snow["),"engineered surface obstruction "+actual+" at "+k+" "+x+","+y+","+z);
    }
    if(design.water!=null){
     // Only exact obsolete *surface water* intents at explicitly reclaimed
     // voxels are superseded. Cave/fluid marks anywhere else remain native.
     for(int y=ground+1;y<=design.water;y++){
      int i=idx(x,y,z);
      if(marks.remove(i))obsolete.add(i);
      list.set(i,y<grade-2?"minecraft:stone":"minecraft:dirt");mask.clear(i);
     }
    }
   }
   int sy=Math.min(grade,ground)-1,base=sy;
   int bottom=Math.max(-64,sy-32);
   while(base>=bottom&&air(list.get(idx(x,base,z))))base--;
   String anchor=base>=bottom?list.get(idx(x,base,z)):"minecraft:air";
   boolean anchored=base>=bottom&&!fluid(anchor)&&!air(anchor)&&solid(anchor);

   // Deep cavity/water is NOT filled to force a vertical pillar. For this
   // owned dry column reserve a shallow dry slab and qualify its actual
   // connected lateral support against the entire resolved grade domain.
   int start=anchored?base+1:Math.max(base+1,sy-1);
   for(int y=start;y<=sy;y++)if(air(list.get(idx(x,y,z))))edit(list,old,marks,mask,idx(x,y,z),"minecraft:stone",true);
   // An already solid native ground block is substrate, not fill. v6
   // preserves it (including exact native marks) and only builds above it.
   for(int y=smoothRepair?ground+1:Math.min(grade,ground);y<grade;y++)edit(list,old,marks,mask,idx(x,y,z),design!=null&&y<grade-2?"minecraft:stone":"minecraft:dirt",true);
   edit(list,old,marks,mask,idx(x,grade,z),"minecraft:grass_block[snowy=false]",true);
   for(int y=grade+1;y<320;y++){
    String a=list.get(idx(x,y,z));if(air(a))continue;
    need(y<=ground||a.startsWith("minecraft:snow["),"unknown surface obstruction "+a);
    edit(list,old,marks,mask,idx(x,y,z),"minecraft:air",true);
   }
   int low=grade;
   while(low>Math.max(-64,grade-34)){
    String q=list.get(idx(x,low-1,z));if(air(q)||fluid(q)||!solid(q))break;low--;
   }
   supports.add(new Support(k.x*16+x,k.z*16+z,low,grade,anchored,false));
  }
  if(coarseOrigin)verifyCoarseEdges(coarse,k,slice);
  var terrain=blocks(old,list,mask,obsolete);
  for(var op:slice.structure)apply(op,list,old,marks,mask);
  for(var op:slice.bridge){
   for(int z=op.z0;z<=op.z1;z++)for(int x=op.x0;x<=op.x1;x++)if(slice.grade[x+16*z]==Integer.MIN_VALUE){
    need(old.blocks().get(idx(x,62,z)).equals("minecraft:water[level=0]"),"bridge wet column missing exact native source water");
    for(int y=op.y0;y<=op.y1;y++)need(air(old.blocks().get(idx(x,y,z))),"bridge upper native obstruction");
   }
   apply(op,list,old,marks,mask);
  }
  var structure=blocks(old,list,mask,obsolete);
  for(var op:slice.ecology)apply(op,list,old,marks,mask);
  var finalSlice=blocks(old,list,mask,obsolete);
  verifyFences(source,coarse,k,slice,terrain,finalSlice);
  if(originAnchored)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
   int wx=k.x*16+x,wz=k.z*16+z;
   if(wx<plazaBounds[0]||wx>plazaBounds[1]||wz<plazaBounds[2]||wz>plazaBounds[3])continue;
   need(list.get(idx(x,plazaGround,z)).equals("minecraft:polished_andesite")&&air(list.get(idx(x,plazaGround+1,z)))&&air(list.get(idx(x,plazaGround+2,z))),"origin square floor/clearance mismatch at "+wx+","+wz);
  }
  String pin=RegistryFingerprint.sha((digest+":"+e.digest()+":"+k).getBytes(StandardCharsets.UTF_8));
  BitSet protectedCells=new BitSet(98304);
  for(int i=0;i<list.size();i++)if(!old.blocks().get(i).equals(list.get(i)))protectedCells.set(i);

  // A fill-only slope below sea level may sit in a naturally draining hollow.
  // Protect the new ground and every authored voxel. Only previously open,
  // unoccupied air over that slope is native drainage, never walking space.
  BitSet occupied=new BitSet(256);
  for(var ops:List.of(slice.structure,slice.ecology,slice.bridge))for(var op:ops)
   for(int z=op.z0;z<=op.z1;z++)for(int x=op.x0;x<=op.x1;x++)occupied.set(x+z*16);
  for(var c:supports){
   int x=Math.floorMod(c.x,16),z=Math.floorMod(c.z,16);
   boolean drainage=c.top<62&&!occupied.get(x+z*16)&&air(old.blocks().get(idx(x,c.top,z)));
   for(int y=Math.max(c.bottom,c.top-2);y<=Math.min(319,c.top+2);y++){
    int index=idx(x,y,z);
    if(!drainage||y<=c.top||!air(old.blocks().get(index))||!air(list.get(index)))protectedCells.set(index);
   }
  }
  for(var ops:List.of(slice.structure,slice.ecology,slice.bridge))for(var op:ops)
   for(int y=op.y0;y<=op.y1;y++)for(int z=op.z0;z<=op.z1;z++)for(int x=op.x0;x<=op.x1;x++)protectedCells.set(idx(x,y,z));
  var entry=new Entry(terrain,structure,finalSlice,pin,List.copyOf(supports),protectedCells);
  if(coarseOrigin&&protectedCells.isEmpty()){
   need(nativeOnlyApron(k,entry),"empty protection outside native-only apron "+k);
   // Explicitly prove all preparation phases retained exact source blocks,
   // biomes, native marks and carver mask. No authored or support scope
   // may be silently reduced to an empty digest.
   for(var phase:List.of(terrain,structure,finalSlice))need(
      phase.blocks().equals(old.blocks())&&phase.biomes().equals(old.biomes())&&
      phase.postprocess().equals(old.postprocess())&&phase.airCarvingMask().equals(old.airCarvingMask()),
      "empty protection changed native preparation "+k);
  }
  return entry;
 }
 boolean nativeOnlyApron(Key k,Entry e){
  var slice=slices.get(k);
  return coarseOrigin&&slice!=null&&e.protectedCells.isEmpty()&&e.support.isEmpty()&&
    Arrays.stream(slice.grade).allMatch(v->v==Integer.MIN_VALUE)&&slice.structure.isEmpty()&&
    slice.ecology.isEmpty()&&slice.bridge.isEmpty()&&slice.engineered.isEmpty();
 }
 /** Only unoccupied fixed land/roads may use v4 local spanning decks.
  * Entire building/farm parcels and origin plaza are excluded. Above-grade
  * structure/ecology is excluded except a single ordinary road stair. */
 boolean spanEligible(Key k,Slice slice,int x,int z,int grade){
  int wx=k.x*16+x,wz=k.z*16+z;
  if(plazaBounds!=null&&wx>=plazaBounds[0]&&wx<=plazaBounds[1]&&wz>=plazaBounds[2]&&wz<=plazaBounds[3])return false;
  for(int[] b:spanExcludedParcels)if(wx>=b[0]&&wx<=b[1]&&wz>=b[2]&&wz<=b[3])return false;
  for(var ops:List.of(slice.structure,slice.ecology,slice.bridge))for(var op:ops)
   if(x>=op.x0&&x<=op.x1&&z>=op.z0&&z<=op.z1&&op.y1>grade&&
     !(op.y0==grade+1&&op.y1==grade+1&&op.state.startsWith("minecraft:stone_brick_stairs[")))return false;
  return true;
 }
 /** Exact detached diagnostic for a public test witness, before preparation.
  * Never constructs or modifies a physical chunk. */
 String spanDiagnostic(VirtualTerrainSource source,int wx,int wz){
  var k=new Key(wx>>4,wz>>4);var slice=Objects.requireNonNull(slices.get(k));
  int x=wx&15,z=wz&15,grade=slice.grade[x+16*z];var e=source.chunk(k.x,k.z);
  var g=VirtualTerrainSource.groundY(e,x,z);if(g.isEmpty())return "coord="+wx+","+wz+" no qualified native ground";
  int ground=g.getAsInt(),wet=Integer.MIN_VALUE;var b=e.snapshot().blocks();
  for(int y=ground+1;y<320;y++)if(b.get(idx(x,y,z)).equals("minecraft:water[level=0]"))wet=y;
  boolean contiguous=true,deckClear=true;
  for(int y=ground+1;y<320;y++){
   String actual=b.get(idx(x,y,z));boolean dry=air(actual)||actual.startsWith("minecraft:snow[");
   contiguous&=y<=wet?actual.equals("minecraft:water[level=0]"):dry;
   deckClear&=y<=wet?actual.equals("minecraft:water[level=0]")||dry:dry;
  }
  return "coord="+wx+","+wz+" native-ground="+ground+" retained-water="+wet+" planned="+grade+
     " fixed="+(grade!=Integer.MIN_VALUE)+" span-permitted="+spanEligible(k,slice,x,z,grade)+
     " contiguous-water-clearance="+contiguous+" untouched-under-deck-clearance="+deckClear;

 }
 String fitDiagnostic(VirtualTerrainSource source,int wx,int wz){
  var k=new Key(wx>>4,wz>>4);var coarse=new CoarseColumns(source,k,source.chunk(k.x,k.z));
  return coarse.fitDiagnostic(wx,wz);
 }
 /** Verify final authored fence occupancy against prepared terrain before any
  * physical mutation. Fixed neighboring ownership is already reserved; an
  * unowned or no-op/submerged apron neighbor must use exact retained terrain.
  * Do not recursively resolve/admit a neighboring chunk from this proof. */
 void verifyFences(VirtualTerrainSource source,CoarseColumns coarse,Key k,Slice slice,DetachedTerrain.Snapshot terrain,DetachedTerrain.Snapshot output){
  BitSet fences=new BitSet(98304);
  for(var ops:List.of(slice.structure,slice.bridge,slice.ecology))for(var op:ops)
   NativeFenceAdmission.markFence(fences,op.x0,op.y0,op.z0,op.x1,op.y1,op.z1,op.state);
  if(fences.isEmpty())return;
  Map<Key,VirtualTerrainSource.ChunkEvidence> nearby=new HashMap<>();
  NativeFenceAdmission.verifyFences(k.x,k.z,terrain.blocks(),output.blocks(),fences,(wx,wz)->{
   var nk=new Key(wx>>4,wz>>4);int x=wx&15,z=wz&15;var neighbor=slices.get(nk);
   int fixed=neighbor==null?Integer.MIN_VALUE:neighbor.grade[x+16*z];
   if(fixed!=Integer.MIN_VALUE)return fixed;
   var nativeChunk=nearby.computeIfAbsent(nk,q->source.chunk(q.x,q.z));
   if(coarseOrigin&&apron.containsKey(columnKey(wx,wz))){
    var projected=coarse.column(wx,wz);
    if(projected.authoredDry())return projected.finalSurface();
   }
   return NativeFenceAdmission.terrainTop(nativeChunk.snapshot().blocks(),x,z);
  });
 }
 /** Local proof across the immutable reservation and untouched native edge.
  * Fixed-owned edges require only the plan; edge columns with native evidence
  * retain surface wetness separately from the final visible elevation. */
 void verifyCoarseEdges(CoarseColumns coarse,Key k,Slice slice){
  for(int z=0;z<16;z++)for(int x=0;x<16;x++){
   int wx=k.x*16+x,wz=k.z*16+z;
   int fixed=slice.grade[x+16*z];
   if(fixed==Integer.MIN_VALUE&&!apron.containsKey(columnKey(wx,wz)))continue;
   for(int[] d:DIRS){
    int nx=wx+d[0],nz=wz+d[1];var nk=new Key(nx>>4,nz>>4);var neighbor=slices.get(nk);
    int next=neighbor==null?Integer.MIN_VALUE:neighbor.grade[(nx&15)+16*(nz&15)];
    String edge=wx+","+wz+" -> "+nx+","+nz;
    // The immutable fixed grades are already exact; never sample native
    // terrain to admit an excessive step between them.
    if(fixed!=Integer.MIN_VALUE&&next!=Integer.MIN_VALUE){
     NativeEdgeAdmission.verifyFixed(fixed,next,edge);continue;
    }
    var a=coarse.column(wx,wz);
    var bb=coarse.column(nx,nz);
    try{NativeEdgeAdmission.verify(a,bb,edge+" "+a+" / "+bb);}
    catch(IllegalArgumentException unsafe){
     if(!commonFit)throw unsafe;
     throw new IllegalArgumentException(unsafe.getMessage()+" fit-a="+coarse.fitDiagnostic(wx,wz)+" fit-b="+coarse.fitDiagnostic(nx,nz),unsafe);
    }
   }
  }
 }
 int blendTarget(int ground,int top,Apron a){
  int target=ground+(int)Math.round((a.anchorGrade-ground)*(apronWidth-a.distance)/(double)apronWidth);
  if(top>ground){target=Math.max(ground,target);if(target==top)target=top-1;}
  need(Math.abs(target-ground)<=64,"native apron exceeds explicit local displacement");
  return target;
 }
 record RawApron(int ground,int top,int target){}
 /** An exact writer and its edge/terrain checks use the same deterministic
  * per-column projection. The four-column optional correction halo shares
  * detached native chunk evidence, never recursively resolves a slice. */
 final class CoarseColumns {
  final VirtualTerrainSource source;
  final Map<Key,VirtualTerrainSource.ChunkEvidence> chunks=new HashMap<>();
  final Map<Long,RawApron> raw=new HashMap<>();
  final Map<Long,NativeEdgeAdmission.Column> columns=new HashMap<>(),nativeColumns=new HashMap<>();
  final Map<Long,CoastBounds> coastBounds=new HashMap<>();
  final Map<Long,NativeEdgeAdmission.Column> fitCandidates=new HashMap<>();
  final Map<Long,NativeEdgeAdmission.FitBounds> fitIntervals=new HashMap<>();
  final Map<Key,int[]> nativeMarkHeights=new HashMap<>();
  final Map<Long,Integer> coastCeilings=new HashMap<>(),provisionalTargets=new HashMap<>(),targets=new HashMap<>();
  CoarseColumns(VirtualTerrainSource source,Key k,VirtualTerrainSource.ChunkEvidence own){
   this.source=source;chunks.put(k,own);
   // A real demand that intersects optional transition terrain can inspect
   // its exact local halo. Submit bounded native clones together rather than
   // serially waiting for each neighbor; never acquire physical chunk tickets.
   if(coastRepair){
    boolean nearApron=false;
    for(int z=-5;z<=20&&!nearApron;z++)for(int x=-5;x<=20;x++)
     if(apron.containsKey(columnKey(k.x*16+x,k.z*16+z))){nearApron=true;break;}
    if(nearApron)for(var evidence:source.localBatch(k.x,k.z))chunks.put(new Key(evidence.cx(),evidence.cz()),evidence);
   }
  }
  VirtualTerrainSource.ChunkEvidence chunk(int wx,int wz){
   return chunks.computeIfAbsent(new Key(wx>>4,wz>>4),q->source.chunk(q.x,q.z));
  }
  int fixed(int wx,int wz){
   var s=slices.get(new Key(wx>>4,wz>>4));
   return s==null?Integer.MIN_VALUE:s.grade[(wx&15)+16*(wz&15)];
  }
  RawApron raw(int wx,int wz){
   long key=columnKey(wx,wz);
   if(raw.containsKey(key))return raw.get(key);
   var a=apron.get(key);if(a==null)return null;
   var e=chunk(wx,wz);int x=wx&15,z=wz&15;
   var ground=VirtualTerrainSource.groundY(e,x,z);
   if(ground.isEmpty()){raw.put(key,null);return null;}
   int top=surface(e,x,z),g=ground.getAsInt();
   var r=new RawApron(g,top,blendTarget(g,top,a));raw.put(key,r);return r;
  }
  boolean dry(RawApron r){return r!=null&&r.target()!=r.ground()&&!(r.top()>r.ground()&&r.target()<r.top());}
  NativeEdgeAdmission.Column nativeColumn(int wx,int wz){
   return nativeColumns.computeIfAbsent(columnKey(wx,wz),ignored->{
    var e=chunk(wx,wz);int x=wx&15,z=wz&15,top=surface(e,x,z);
    return NativeEdgeAdmission.nativeColumn(top,-64,y->e.snapshot().blocks().get(idx(x,y,z)));
   });
  }
  record CoastBounds(int ceiling,int wetFloor){}
  CoastBounds coast(int wx,int wz,RawApron r){
   return coastBounds.computeIfAbsent(columnKey(wx,wz),ignored->{
    int ceiling=Integer.MAX_VALUE,floor=Integer.MIN_VALUE;
    if(coastRepair&&dry(r))for(var d:DIRS){
     int nx=wx+d[0],nz=wz+d[1];
     if(fixed(nx,nz)!=Integer.MIN_VALUE||dry(raw(nx,nz)))continue;
     var retained=nativeColumn(nx,nz);
     ceiling=Math.min(ceiling,NativeEdgeAdmission.retainedCoastCeiling(r.top(),retained));
     floor=Math.max(floor,retained.retainedWetSurface());
    }
    return new CoastBounds(ceiling,floor);
   });
  }
  int directCap(int wx,int wz){
   if(fixed(wx,wz)!=Integer.MIN_VALUE)return Integer.MAX_VALUE;
   var r=raw(wx,wz);
   return dry(r)?coast(wx,wz,r).ceiling():Integer.MAX_VALUE;
  }
  int coastCeiling(int wx,int wz){
   return coastRepair?coastCeilings.computeIfAbsent(columnKey(wx,wz),
       ignored->NativeEdgeAdmission.coastalApronCeiling(wx,wz,this::directCap)):Integer.MAX_VALUE;
  }
  int base(int wx,int wz,RawApron r){
   if(!coastRepair||!dry(r))return r.target();
   var bounds=coast(wx,wz,r);
   return NativeEdgeAdmission.coastalApronBase(r.ground(),r.top(),r.target(),bounds.wetFloor(),coastCeiling(wx,wz));
  }
  int authoredRaw(int wx,int wz){
   int g=fixed(wx,wz);if(g!=Integer.MIN_VALUE)return g;
   var r=raw(wx,wz);if(!dry(r))return Integer.MIN_VALUE;
   // Do not compute another four-column halo for each neighbor read by the
   // rise projection. The target's own propagated coast cap already bounds
   // every direct coast constraint in the same radius.
   var c=coast(wx,wz,r);
   int b=coastRepair?NativeEdgeAdmission.coastalApronBase(r.ground(),r.top(),r.target(),c.wetFloor(),c.ceiling()):r.target();
   return b==r.ground()?Integer.MIN_VALUE:b;
  }
  int provisionalTarget(int wx,int wz,RawApron r){
   return provisionalTargets.computeIfAbsent(columnKey(wx,wz),ignored->{
    if(!apronRepair||!dry(r))return r.target();
    int b=base(wx,wz,r);
    if(b==r.ground())return b;
    int cap=Math.min(Math.min(319,r.ground()+64),coastCeiling(wx,wz));
    return NativeEdgeAdmission.raisedApronTarget(wx,wz,b,cap,this::authoredRaw,this::fixed);
   });
  }
  NativeEdgeAdmission.Column provisionalColumn(int wx,int wz){
   int g=fixed(wx,wz);if(g!=Integer.MIN_VALUE)return NativeEdgeAdmission.dryColumn(surface(chunk(wx,wz),wx&15,wz&15),g);
   var n=nativeColumn(wx,wz);var r=raw(wx,wz);
   return r==null?n:NativeEdgeAdmission.projectApron(r.ground(),provisionalTarget(wx,wz,r),n);
  }
  boolean retainNaturalOuter(int wx,int wz,RawApron r){
   var a=apron.get(columnKey(wx,wz));if(!naturalOuter||a==null||a.distance()<=apronWidth/2||r==null||r.top()!=r.ground())return false;
   var k=new Key(wx>>4,wz>>4);var slice=slices.get(k);int x=wx&15,z=wz&15;
   // Genuine optional exterior only. Any fixed land, authored structure,
   // bridge, ecology or engineering ownership rules out retaining native.
   if(slice==null||fixed(wx,wz)!=Integer.MIN_VALUE||slice.engineered.containsKey(x+16*z))return false;
   for(var ops:List.of(slice.structure,slice.ecology,slice.bridge))for(var op:ops)
    if(x>=op.x0&&x<=op.x1&&z>=op.z0&&z<=op.z1)return false;
   var neighbors=new ArrayList<NativeEdgeAdmission.Column>(4);
   for(var d:DIRS){int nx=wx+d[0],nz=wz+d[1];if(fixed(nx,nz)==Integer.MIN_VALUE)neighbors.add(nativeColumn(nx,nz));}
   return NativeEdgeAdmission.retainNaturalOuterApron(a.distance(),apronWidth,nativeColumn(wx,wz),neighbors);
  }
  NativeEdgeAdmission.Column fitCandidate(int wx,int wz){
   return fitCandidates.computeIfAbsent(columnKey(wx,wz),ignored->{
    var candidate=provisionalColumn(wx,wz);var r=raw(wx,wz);
    if(fixed(wx,wz)!=Integer.MIN_VALUE||r==null||!candidate.authoredDry())return candidate;
    // This output is an actual native no-op, never a relaxed authored
    // edge. Immutable retained columns constrain every neighboring fit;
    // the writer skips them and the original exact final verifier runs.
    if(retainNaturalOuter(wx,wz,r))return nativeColumn(wx,wz);
    // Existing safe-retained wet decision uses immutable provisional inputs,
    // before any final fitting; never author a submerged reclamation.
    if(r.top()>r.ground()&&candidate.finalSurface()>r.top()){
     var retained=nativeColumn(wx,wz);var neighbors=new ArrayList<NativeEdgeAdmission.Column>(4);
     for(var d:DIRS)neighbors.add(provisionalColumn(wx+d[0],wz+d[1]));
     if(NativeEdgeAdmission.safeRetainedWetApron(candidate,retained,neighbors))return retained;
    }
    return candidate;
   });
  }
  int highestNativeCutProtected(int wx,int wz,int ground){
   var k=new Key(wx>>4,wz>>4);var heights=nativeMarkHeights.computeIfAbsent(k,ignored->{
    var h=new int[256];Arrays.fill(h,Integer.MIN_VALUE);var old=chunk(wx,wz).snapshot();
    for(int section=0;section<24;section++)for(int p:old.postprocess().get(section)){
     int x=p&15,z=(p>>>8)&15,y=section*16+((p>>>4)&15)-64;
     h[x+16*z]=Math.max(h[x+16*z],y);
    }
    return h;
   });
   int mark=heights[(wx&15)+16*(wz&15)];
   // Above-ground marks already receive the existing exact write denial.
   // Proposing a native no-op is valid, but cannot cut underneath one.
   return Math.max(Math.min(ground,mark),nativeColumn(wx,wz).retainedWetSurface());
  }
  NativeEdgeAdmission.FitBounds fitInterval(int wx,int wz){
   long key=columnKey(wx,wz);
   if(fitIntervals.containsKey(key))return fitIntervals.get(key);
   int fixed=fixed(wx,wz);NativeEdgeAdmission.FitBounds b=null;
   if(fixed!=Integer.MIN_VALUE)b=new NativeEdgeAdmission.FitBounds(fixed,fixed,true);
   else{
    var r=raw(wx,wz);var candidate=fitCandidate(wx,wz);
    if(r!=null&&candidate.authoredDry()){
     int preferred=candidate.finalSurface(),lower=Math.min(r.ground(),preferred),upper=Math.max(r.ground(),preferred);
     if(r.top()>r.ground())lower=Math.max(lower,r.top()+1);
     b=softDirection&&r.top()==r.ground()?NativeEdgeAdmission.optionalDryPhysicalBounds(r.ground(),r.top(),preferred,highestNativeCutProtected(wx,wz,r.ground())):
       softFit?NativeEdgeAdmission.optionalPhysicalBounds(r.ground(),r.top(),preferred):new NativeEdgeAdmission.FitBounds(lower,upper,false);
     for(var d:DIRS){
      int nx=wx+d[0],nz=wz+d[1];var adjacent=fitCandidate(nx,nz);
      if(!adjacent.authoredDry())b=NativeEdgeAdmission.constrainRetained(b,r.top(),adjacent);
      else if(fixed(nx,nz)==Integer.MIN_VALUE){
       var nr=raw(nx,nz);var retained=nativeColumn(nx,nz);
       // The neighbor may fit exactly back to native dry ground. A real
       // below-surface water pocket then remains; protect its floor now.
       if(nr!=null&&nr.top()==nr.ground())b=new NativeEdgeAdmission.FitBounds(
         Math.max(b.lower(),retained.retainedWetSurface()),b.upper(),false,b.preferred());
      }
     }
    }
   }
   fitIntervals.put(key,b);return b;
  }
  String fitPrimitive(int wx,int wz){
   var r=raw(wx,wz);var candidate=fitCandidate(wx,wz);var bounds=fitInterval(wx,wz);
   var retained=new ArrayList<String>(4);
   for(var d:DIRS){int nx=wx+d[0],nz=wz+d[1];var c=fitCandidate(nx,nz);
    if(!c.authoredDry())retained.add(nx+","+nz+":"+c);
   }
   return "coord="+wx+","+wz+" fixed="+fixed(wx,wz)+" apron="+apron.get(columnKey(wx,wz))+" raw="+r+
      " candidate="+candidate+" physical="+bounds+" highest-cut-protected="+(r==null?Integer.MIN_VALUE:highestNativeCutProtected(wx,wz,r.ground()))+
      " retained-neighbors="+retained;
  }
  String fitPrimitive(String coord){
   var pieces=coord.split(",");return fitPrimitive(Integer.parseInt(pieces[0]),Integer.parseInt(pieces[1]));
  }
  String fitDiagnostic(int wx,int wz){
   var candidate=fitCandidate(wx,wz);var interval=fitInterval(wx,wz);var r=raw(wx,wz);
   var result=interval==null?null:softFit?NativeEdgeAdmission.fitPreferredEvidence(wx,wz,candidate.finalSurface(),this::fitInterval):
      NativeEdgeAdmission.fitOptionalEvidence(wx,wz,candidate.finalSurface(),this::fitInterval);
   return "coord="+wx+","+wz+" fixed="+fixed(wx,wz)+" apron="+apron.get(columnKey(wx,wz))+" raw="+r+
      " candidate="+candidate+" natural-outer-retained="+(provisionalColumn(wx,wz).authoredDry()&&retainNaturalOuter(wx,wz,r))+" local-interval="+interval+" result="+result+" final="+(softFit&&result!=null&&result.conflict()?"unresolved":column(wx,wz))+
      (result!=null&&result.conflict()?" lower-source="+fitPrimitive(result.lowerAt())+" upper-source="+fitPrimitive(result.upperAt()):"");
  }
  int target(int wx,int wz,RawApron r){
   return targets.computeIfAbsent(columnKey(wx,wz),ignored->{
    int proposed=provisionalTarget(wx,wz,r);
    if(commonFit){
     var candidate=fitCandidate(wx,wz);
     if(!candidate.authoredDry())return NativeEdgeAdmission.projectApron(r.ground(),proposed,nativeColumn(wx,wz)).authoredDry()?r.ground():proposed;
     if(softFit){
      var fit=NativeEdgeAdmission.fitPreferredEvidence(wx,wz,candidate.finalSurface(),this::fitInterval);
      if(fit.conflict())throw new IllegalArgumentException("incompatible immutable optional physical bounds at "+wx+","+wz+" "+fit+
        " lower-source="+fitPrimitive(fit.lowerAt())+" upper-source="+fitPrimitive(fit.upperAt()));
      return fit.target();
     }
     return NativeEdgeAdmission.fitOptional(wx,wz,candidate.finalSurface(),this::fitInterval);
    }
    if(smoothRepair&&proposed>r.ground()&&NativeEdgeAdmission.projectApron(r.ground(),proposed,nativeColumn(wx,wz)).authoredDry()){
     int cap=NativeEdgeAdmission.optionalFillCeiling(wx,wz,proposed,(x,z)->{
      var candidate=provisionalColumn(x,z);return candidate.authoredDry()?candidate.finalSurface():Integer.MIN_VALUE;
     });
     if(dryEdgeRepair)for(var d:DIRS){
      var adjacent=provisionalColumn(wx+d[0],wz+d[1]);
      cap=Math.min(cap,NativeEdgeAdmission.retainedDryFillCeiling(r.top(),adjacent));
     }
     proposed=NativeEdgeAdmission.coastalApronBase(r.ground(),r.top(),proposed,coast(wx,wz,r).wetFloor(),cap);
    }
    if(retentionRepair&&r.top()>r.ground()&&proposed>r.top()){
     var nativeWet=nativeColumn(wx,wz);
     var authored=NativeEdgeAdmission.projectApron(r.ground(),proposed,nativeWet);
     var neighbors=new ArrayList<NativeEdgeAdmission.Column>(4);
     for(var d:DIRS)neighbors.add(provisionalColumn(wx+d[0],wz+d[1]));
     if(NativeEdgeAdmission.safeRetainedWetApron(authored,nativeWet,neighbors))return r.ground();
    }
    return proposed;
   });
  }
  NativeEdgeAdmission.Column column(int wx,int wz){
   return columns.computeIfAbsent(columnKey(wx,wz),ignored->{
    var e=chunk(wx,wz);int x=wx&15,z=wz&15,top=surface(e,x,z);
    int grade=fixed(wx,wz);
    if(grade!=Integer.MIN_VALUE)return NativeEdgeAdmission.dryColumn(top,grade);
    var nativeColumn=nativeColumn(wx,wz);
    if(!apron.containsKey(columnKey(wx,wz)))return nativeColumn;
    var r=raw(wx,wz);need(r!=null,"unknown apron substrate");
    return NativeEdgeAdmission.projectApron(r.ground(),target(wx,wz,r),nativeColumn);
   });
  }
 }
 static int surface(VirtualTerrainSource.ChunkEvidence e,int x,int z){
  for(int y=319;y>=-64;y--){String s=e.snapshot().blocks().get(idx(x,y,z));if(!air(s)&&!s.startsWith("minecraft:snow["))return y;}
  throw new IllegalArgumentException("coarse native surface absent");
 }
 static final int[][] DIRS={{1,0},{-1,0},{0,1},{0,-1}};
 static long columnKey(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
 static String verifySupport(Collection<Support> support,VirtualTerrainSource source){return verifySupport(support,source,null);}
 static String verifySupport(Collection<Support> support,VirtualTerrainSource source,Key requiredChunk){
  Map<Long,Support> by=new HashMap<>();Map<Long,Integer> dist=new HashMap<>();ArrayDeque<Long> queue=new ArrayDeque<>();
  for(var c:support){
   long key=columnKey(c.x,c.z);need(by.putIfAbsent(key,c)==null,"duplicate support proof");
   if(c.anchored){dist.put(key,0);queue.add(key);}
  }
  int max=0,unanchored=0,nativeBankAnchors=0;
  Map<Key,VirtualTerrainSource.ChunkEvidence> banks=new HashMap<>();
  for(var c:support)if(!c.anchored){
   unanchored++;long k=columnKey(c.x,c.z);
   boolean connected=false;
   for(int[] m:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
    int x=c.x+m[0],z=c.z+m[1];if(by.containsKey(columnKey(x,z)))continue;
    connected=bankSupports(source,banks,x,z,c.bottom,c.top);
    if(connected)break;
   }
   if(connected){dist.put(k,0);queue.add(k);nativeBankAnchors++;}
  }
  while(!queue.isEmpty()){
   long k=queue.remove();Support a=by.get(k);int d=dist.get(k);
   for(int[] m:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
    long next=columnKey(a.x+m[0],a.z+m[1]);Support b=by.get(next);
    if(b!=null&&!dist.containsKey(next)&&Math.max(a.bottom,b.bottom)<=Math.min(a.top,b.top)){
     dist.put(next,d+1);max=Math.max(max,d+1);queue.add(next);
    }
   }
  }
  List<String> detached=by.entrySet().stream().filter(e->!dist.containsKey(e.getKey())).limit(15).map(e->e.getValue().toString()).toList();
  long missing=by.values().stream().filter(c->(requiredChunk==null||(c.x>>4)==requiredChunk.x&&(c.z>>4)==requiredChunk.z)&&!dist.containsKey(columnKey(c.x,c.z))).count();
  need(missing==0,"unanchored detached terrain support columns "+missing+" examples="+detached);
  for(var c:by.values())if(c.elevated&&(requiredChunk==null||(c.x>>4)==requiredChunk.x&&(c.z>>4)==requiredChunk.z))
   NativeEdgeAdmission.verifyElevatedSpanDistance(dist.get(columnKey(c.x,c.z)),c.x+","+c.z);
  return "support="+by.size()+" laterally-supported="+unanchored+" untouched-native-bank anchors="+nativeBankAnchors+" max graph span="+max;
 }
 /** Same qualified native ground and exact block states as sample(), without
  * building full RLE and biome maps or revisiting the bounded LRU per column. */
 static boolean bankSupports(VirtualTerrainSource source,Map<Key,VirtualTerrainSource.ChunkEvidence> banks,int wx,int wz,int bottom,int top){
  var k=new Key(wx>>4,wz>>4);if(!source.inDomain(k.x,k.z))return false;
  var e=banks.computeIfAbsent(k,key->source.chunk(key.x,key.z));int x=wx&15,z=wz&15;
  var g=VirtualTerrainSource.groundY(e,x,z);if(g.isEmpty())return false;
  int ground=g.getAsInt();var b=e.snapshot().blocks();
  if(ground<bottom||ground>=319||fluid(b.get(idx(x,ground+1,z))))return false;
  for(int y=Math.min(top,ground);y>=bottom;y--){
   String upper=b.get(idx(x,y,z)),below=b.get(idx(x,y-1,z));
   if(!fluid(upper)&&!fluid(below)&&solid(upper)&&solid(below))return true;
  }
  return false;
 }
 void verifyLocalSupport(VirtualTerrainSource source,Key key,Entry own){
  if(!coarseOrigin||startupSupportQualified&&startupWitness.get(key)==own||own.support.stream().allMatch(Support::anchored))return;
  var exact=new ArrayList<>(own.support);
  for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++){
   if(dx==0&&dz==0)continue;var neighbor=new Key(key.x+dx,key.z+dz);
   if(slices.containsKey(neighbor))exact.addAll(supportFor(source,neighbor));
  }
  verifySupport(exact,source,key);
 }
 record WorldPos(int x,int y,int z){}
 void verifyIrrigation(VirtualTerrainSource source){
  Set<WorldPos> water=new HashSet<>();
  for(var e:slices.entrySet())for(var ops:List.of(e.getValue().structure,e.getValue().ecology))for(var op:ops)if(op.state.equals("minecraft:water[level=0]"))
   for(int y=op.y0;y<=op.y1;y++)for(int z=op.z0;z<=op.z1;z++)for(int x=op.x0;x<=op.x1;x++)water.add(new WorldPos(e.getKey().x*16+x,y,e.getKey().z*16+z));
  need(water.size()<=128,"bounded authored irrigation");
  Map<Key,Entry> cache=new HashMap<>();
  java.util.function.Function<WorldPos,String> at=p->{
   Key k=new Key(Math.floorDiv(p.x,16),Math.floorDiv(p.z,16));
   need(slices.containsKey(k),"irrigation edge unowned");
   return cache.computeIfAbsent(k,x->resolve(source,x)).output.blocks().get(idx(Math.floorMod(p.x,16),p.y,Math.floorMod(p.z,16)));
  };
  for(var p:water){
   need(at.apply(p).equals("minecraft:water[level=0]"),"authored water overridden");
   for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
    String a=at.apply(new WorldPos(p.x+d[0],p.y,p.z+d[1]));
    need(a.equals("minecraft:stone_bricks")||a.equals("minecraft:farmland[moisture=7]"),"authored irrigation side unsupported "+a);
   }
   String below=at.apply(new WorldPos(p.x,p.y-1,p.z));
   need(!fluid(below)&&!air(below)&&solid(below),"authored irrigation substrate");
  }
 }
 static void apply(Op op,List<String> list,DetachedTerrain.Snapshot nativeStates,Set<Integer> marks,BitSet mask){
  for(int y=op.y0;y<=op.y1;y++)for(int z=op.z0;z<=op.z1;z++)for(int x=op.x0;x<=op.x1;x++){
   int i=idx(x,y,z);edit(list,nativeStates,marks,mask,i,op.state,false);
  }
 }
 static void physical(ProtoChunk p,Entry e){
  DirectVirtualEmission.emit(p,e.terrain);
  delta(p,e.terrain,e.structure);
  delta(p,e.structure,e.output);
  Heightmap.primeHeightmaps(p,EnumSet.of(Heightmap.Types.WORLD_SURFACE_WG,Heightmap.Types.OCEAN_FLOOR_WG));
 }
 static void delta(ProtoChunk p,DetachedTerrain.Snapshot a,DetachedTerrain.Snapshot b){
  need(DetachedTerrain.snapshot(p).blocks().equals(a.blocks()),"physical phase preimage");
  Map<String,net.minecraft.world.level.block.state.BlockState> decoded=new HashMap<>();
  BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
  for(int i=0;i<a.blocks().size();i++){
   String old=a.blocks().get(i),now=b.blocks().get(i);if(old.equals(now))continue;
   var nms=decoded.computeIfAbsent(now,s->((CraftBlockData)Bukkit.createBlockData(s)).getState());
   p.setBlockState(pos.set(p.getPos().getMinBlockX()+i%16,i/256-64,p.getPos().getMinBlockZ()+i/16%16),nms,false);
  }
  need(DetachedTerrain.snapshot(p).blocks().equals(b.blocks()),"physical phase exact");
 }
}
