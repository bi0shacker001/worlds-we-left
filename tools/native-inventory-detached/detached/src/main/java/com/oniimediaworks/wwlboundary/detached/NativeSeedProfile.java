package com.oniimediaworks.wwlboundary.detached;

import com.google.gson.stream.JsonWriter;
import com.oniimediaworks.wwlboundary.AnalyticalTerrainSampler;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.state.BlockState;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Stream a bounded real-seed, detached pre-feature surface survey for the Python
 * city site planner. No level.dat, physical chunk requests, writes or FULL donor
 * claims. Survey is evidence only; structure/feature/old-context safety is later.
 */
public final class NativeSeedProfile {
 private NativeSeedProfile(){}
 private static final long MAX_COLUMNS=2_000_000L;
 public static final String CARVERS_STAGE="CARVERS_COMPLETE_PRE_FEATURES",SURFACE_STAGE="SURFACE_COMPLETE_PRE_CARVERS";
 private static final Set<String> AIR=Set.of("air","cave_air","void_air");
 public record Column(int lx,int lz,int ground,String groundState,int top,Integer water,int support,String biome,String wetState){}
 private static String sha(String s){return RegistryFingerprint.sha(s.getBytes(StandardCharsets.UTF_8));}
 private static String base(String s){return NativeGround.base(s);}
 private static boolean geology(String block){return NativeGround.geology(block);}
 private static String block(DetachedTerrain.Snapshot s,int lx,int y,int lz){return s.blocks().get(((y+64)*16+lz)*16+lx);}
 static Column column(DetachedTerrain.Snapshot s,int cx,int cz,int lx,int lz){
  int top=Integer.MIN_VALUE,ground=Integer.MIN_VALUE;
  Integer water=null;String groundState=null,wetState=null;
  // Same geological and water interpretation as cold native profile.py, but
  // actual pre-feature analytical voxels (no vegetation/decoration stage).
  for(int y=319;y>=-64;y--){
   String state=block(s,lx,y,lz),name=base(state);
   if(top==Integer.MIN_VALUE&&!AIR.contains(name))top=y;
   if(water==null&&NativeSurfaceKind.wet(state)){water=y;wetState=state;}
   // Python site planner has no exposed lava hazard channel; do not pass a
   // hazardous surface off as dry buildable land. Fail closed for this survey.
   if(name.equals("lava"))throw new IllegalArgumentException("exposed native lava above geological substrate at "+(cx*16+lx)+","+(cz*16+lz));
   if(NativeSurfaceKind.skip(state))continue;
   if(geology(name)){ground=y;groundState=state;break;}
   throw new IllegalArgumentException("unknown native surface obstruction "+name+" at "+(cx*16+lx)+","+(cz*16+lz));
  }
  if(ground==Integer.MIN_VALUE||top==Integer.MIN_VALUE)throw new IllegalArgumentException("unresolved native geological column "+(cx*16+lx)+","+(cz*16+lz));
  int support=0;
  for(int y=ground;y>=Math.max(-64,ground-15);y--)if(geology(base(block(s,lx,y,lz))))support++;else break;
  int q=Math.floorDiv(ground,4);
  String biome=s.biomes().get(((q+16)*4+(lz/4))*4+(lx/4));
  if(biome==null||!biome.matches("minecraft:[a-z0-9_./-]+"))throw new IllegalArgumentException("unqualified native surface biome");
  return new Column(lx,lz,ground,groundState,top,water,support,biome,wetState);
 }

 /** Exact direct surface projection; surface-only digest, never full snapshot identity. */
 public record SurfaceChunk(int cx,int cz,List<Column> columns,int postprocessMarks,int surfaceWaterColumns,String stage,String digest){
  public SurfaceChunk{columns=List.copyOf(columns);}
 }
 private record Kind(String state,String base,boolean geology,boolean wet){}
 private static final ThreadLocal<Map<BlockState,Kind>> KINDS=ThreadLocal.withInitial(IdentityHashMap::new);
 private static Kind kind(BlockState b){
  return KINDS.get().computeIfAbsent(b,v->{String state=DetachedTerrain.name(v),name=base(state);return new Kind(state,name,geology(name),NativeSurfaceKind.wet(state));});
 }
 private static Column directColumn(ProtoChunk p,int lx,int lz,Map<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>,String> biomeNames){
  int x0=p.getPos().getMinBlockX(),z0=p.getPos().getMinBlockZ();
  // Native WORLD_SURFACE_WG is NOT_AIR; getHeight returns firstAvailable-1.
  // No full-height string allocation/hash. Require representative parity proof
  // before rollout; direct top and immediate-above checks catch stale obvious maps.
  int top=p.getHeight(Heightmap.Types.WORLD_SURFACE_WG,lx,lz);
  if(top< -64||top>319||p.getBlockState(x0+lx,top,z0+lz).isAir()||
     (top<319&&!p.getBlockState(x0+lx,top+1,z0+lz).isAir()))
   throw new IllegalStateException("unqualified native surface heightmap at "+(x0+lx)+","+(z0+lz));
  int ground=Integer.MIN_VALUE;String groundState=null,wetState=null;Integer water=null;
  for(int y=top;y>=-64;y--){
   BlockState b=p.getBlockState(x0+lx,y,z0+lz);
   Kind k=kind(b);
   if(AIR.contains(k.base()))continue;
   if(water==null&&k.wet()){water=y;wetState=k.state();}
   if(k.base().equals("lava"))throw new IllegalArgumentException("exposed native lava above geological substrate at "+(x0+lx)+","+(z0+lz));
   if(NativeSurfaceKind.skip(k.state()))continue;
   if(k.geology()){ground=y;groundState=k.state();break;}
   throw new IllegalArgumentException("unknown native surface obstruction "+k.base()+" at "+(x0+lx)+","+(z0+lz));
  }
  if(ground==Integer.MIN_VALUE)throw new IllegalArgumentException("unresolved native geological column "+(x0+lx)+","+(z0+lz));
  int support=0;
  for(int y=ground;y>=Math.max(-64,ground-15);y--)if(kind(p.getBlockState(x0+lx,y,z0+lz)).geology())support++;else break;
  var holder=p.getNoiseBiome(Math.floorDiv(x0+lx,4),Math.floorDiv(ground,4),Math.floorDiv(z0+lz,4));
  String biome=biomeNames.computeIfAbsent(holder,h->{String value=h.unwrapKey().orElseThrow().location().toString();if(!value.matches("minecraft:[a-z0-9_./-]+"))throw new IllegalArgumentException("unqualified native biome");return value;});
  return new Column(lx,lz,ground,groundState,top,water,support,biome,wetState);
 }
 static SurfaceChunk project(ProtoChunk p,AnalyticalTerrainSampler.Identity identity,String stage){
  if(!Set.of(CARVERS_STAGE,SURFACE_STAGE).contains(stage))throw new IllegalArgumentException("unqualified profile stage");
  if(p.getMinBuildHeight()!=-64||p.getMaxBuildHeight()!=320||p.getBlockTicks().count()!=0||p.getFluidTicks().count()!=0||
     !p.getBlockEntityNbts().isEmpty()||!p.getBlockEntities().isEmpty()||!p.getEntities().isEmpty())
   throw new IllegalStateException("unqualified prefeature native survey proto");
  int cx=p.getPos().x,cz=p.getPos().z,marks=0,wet=0;
  for(var list:p.getPostProcessing())if(list!=null)marks+=list.size();
  var rows=new ArrayList<Column>(256);
  Map<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>,String> biomeNames=new IdentityHashMap<>();
  for(int lx=0;lx<16;lx++)for(int lz=0;lz<16;lz++){
   Column c=directColumn(p,lx,lz,biomeNames);rows.add(c);
   if(c.water()!=null&&c.water()>c.ground())wet++;
  }
  return new SurfaceChunk(cx,cz,rows,marks,wet,stage,surfaceDigest(identity,cx,cz,rows,marks,stage));
 }
 private static String surfaceDigest(AnalyticalTerrainSampler.Identity identity,int cx,int cz,List<Column> rows,int marks,String stage){
  // All strings native namespaced state/biome alphabet and fixed record order.
  StringBuilder text=new StringBuilder(16384);
  text.append("wwl-detached-surface-profile/v6\n").append(NativeGround.POLICY).append('|').append(stage).append('|').append(stage.equals(SURFACE_STAGE)?PreliminaryClimate.POLICY:"stock-native-context").append('|').append(identity.seed()).append('|').append(identity.dimension()).append('|')
   .append(identity.engine()).append('|').append(identity.samplerVersion()).append('|').append(identity.settingsDigest()).append('|')
   .append(identity.registryDigest()).append('|').append(identity.boundaryRevisionDigest()).append('|').append(cx).append('|').append(cz).append('|').append(marks).append('\n');
  for(Column c:rows)text.append(c.lx()).append('|').append(c.lz()).append('|').append(c.ground()).append('|').append(c.groundState()).append('|')
   .append(c.top()).append('|').append(c.water()).append('|').append(c.support()).append('|').append(c.biome()).append('|').append(c.wetState()).append('\n');
  return sha(text.toString());
 }
 /** Retained exhaustive projection for designated CI parity only. */
 static SurfaceChunk legacy(VirtualTerrainSource source,int cx,int cz){
  var e=source.chunk(cx,cz);var s=e.snapshot();List<Column> rows=new ArrayList<>(256);int wet=0;
  for(int lx=0;lx<16;lx++)for(int lz=0;lz<16;lz++){
   Column c=column(s,cx,cz,lx,lz);rows.add(c);if(c.water()!=null&&c.water()>c.ground())wet++;
  }
  return new SurfaceChunk(cx,cz,rows,e.markCount(),wet,CARVERS_STAGE,surfaceDigest(source.identity(),cx,cz,rows,e.markCount(),CARVERS_STAGE));
 }
 /** Exhaustive PRE-CARVERS reference for hosted parity, not publication. */
 static SurfaceChunk legacyPreliminary(VirtualTerrainSource source,int cx,int cz){
  var s=source.preliminarySnapshotForParity(cx,cz);List<Column> rows=new ArrayList<>(256);int wet=0,marks=s.postprocess().stream().mapToInt(List::size).sum();
  for(int lx=0;lx<16;lx++)for(int lz=0;lz<16;lz++){
   Column c=column(s,cx,cz,lx,lz);rows.add(c);if(c.water()!=null&&c.water()>c.ground())wet++;
  }
  return new SurfaceChunk(cx,cz,rows,marks,wet,SURFACE_STAGE,surfaceDigest(source.identity(),cx,cz,rows,marks,SURFACE_STAGE));
 }
 /** Inclusive chunk-aligned bounds. Atomic-ish temp/rename publication without
  * replacing an existing requested profile. Memory bounded to source LRU and
  * one chunk's 256 column records. Stable numeric chunk/column traversal.
  */
 public static void write(VirtualTerrainSource source,Path file,int minX,int maxX,int minZ,int maxZ)throws IOException{
  writeInternal(source,file,minX,maxX,minZ,maxZ,false,1);
 }
 /** Site/layout preview; caller must independently confirm complete CARVERS
  * terrain before accepting any plan, and may retry full survey on failure. */
 public static void writePreliminary(VirtualTerrainSource source,Path file,int minX,int maxX,int minZ,int maxZ)throws IOException{
  writePreliminary(source,file,minX,maxX,minZ,maxZ,1);
 }
 public static void writePreliminary(VirtualTerrainSource source,Path file,int minX,int maxX,int minZ,int maxZ,int workers)throws IOException{
  writeInternal(source,file,minX,maxX,minZ,maxZ,true,workers);
 }
 /** Only retry with workers=1 after failure if the parallel worker pool
  * actually stopped; try-with-resources may attach close failure as suppressed. */
 public static boolean preliminaryWorkersQuiescent(Throwable failure){
  if(failure==null)return true;
  Set<Throwable> seen=Collections.newSetFromMap(new IdentityHashMap<>());
  ArrayDeque<Throwable> queue=new ArrayDeque<>();queue.add(failure);
  while(!queue.isEmpty()){
   Throwable t=queue.remove();if(!seen.add(t))continue;
   if(t instanceof PreliminarySurveyBatch.WorkersNotQuiescent)return false;
   if(t.getCause()!=null)queue.add(t.getCause());
   Collections.addAll(queue,t.getSuppressed());
  }
  return true;
 }
 private static void writeInternal(VirtualTerrainSource source,Path file,int minX,int maxX,int minZ,int maxZ,boolean preliminary,int workers)throws IOException{
  Objects.requireNonNull(source);Objects.requireNonNull(file);
  long width=(long)maxX-minX+1,length=(long)maxZ-minZ+1;
  if(width<=0||length<=0||width>MAX_COLUMNS||length>MAX_COLUMNS||width*length>MAX_COLUMNS||
     Math.floorMod(minX,16)!=0||Math.floorMod(minZ,16)!=0||Math.floorMod(maxX,16)!=15||Math.floorMod(maxZ,16)!=15)
   throw new IllegalArgumentException("bounded inclusive chunk-aligned survey required (<=2,000,000 columns)");
  var identity=source.identity();
  if(!"minecraft:overworld".equals(identity.dimension())||!VirtualTerrainSource.VERSION.equals(identity.samplerVersion()))
   throw new IllegalArgumentException("unqualified detached native identity");
  String identityDigest=sha("wwl-detached-worldgen-identity/v1\nseed="+identity.seed()+"\ndimension="+identity.dimension()+
      "\nengine="+identity.engine()+"\nsampler="+identity.samplerVersion()+"\nsettings="+identity.settingsDigest()+
      "\nregistry="+identity.registryDigest()+"\nboundary="+identity.boundaryRevisionDigest()+"\n");
  Path dest=file.toAbsolutePath().normalize(),parent=dest.getParent();
  if(Files.exists(dest))throw new FileAlreadyExistsException(dest.toString());
  Files.createDirectories(parent);
  Path temp=Files.createTempFile(parent,".wwl-native-survey-",".json");
  boolean moved=false;
  try{
   try(var out=Files.newBufferedWriter(temp,StandardCharsets.UTF_8,StandardOpenOption.TRUNCATE_EXISTING);
       var json=new JsonWriter(out);
       var batch=preliminary?new PreliminarySurveyBatch(source,Math.floorDiv(minX,16),Math.floorDiv(maxX,16),Math.floorDiv(minZ,16),Math.floorDiv(maxZ,16),workers):null){
    json.setSerializeNulls(true);
    json.beginObject();
    json.name("schema_version").value(1);
    json.name("coverage_scope").value(preliminary?"detached-native-pre-carvers-preliminary-site-survey":"detached-native-pre-feature-research-survey");
    json.name("world_seed").value(identity.seed());
    json.name("minecraft_version").value("1.21.1");
    json.name("generator_identity").value("paper-1.21.1-build133/"+identity.engine()+"/"+identity.samplerVersion());
    json.name("generator_type").value("minecraft:noise");
    json.name("generate_structures").value(false);
    // gentle_site17's legacy field requires a nonempty value. Explicitly
    // distinguish this compatibility alias from actual on-disk NBT provenance.
    json.name("native_worldgen_nbt_sha256").value(identityDigest);
    json.name("native_worldgen_nbt_sha256_semantics").value("legacy profile-v1 compatibility alias of detached worldgen identity SHA-256; no native NBT read or serialized");
    json.name("native_detached_worldgen_identity_sha256").value(identityDigest);
    json.name("native_settings_sha256").value(identity.settingsDigest());
    json.name("native_registry_sha256").value(identity.registryDigest());
    json.name("native_boundary_revision_sha256").value(identity.boundaryRevisionDigest());
    json.name("physical_chunk_generation").value(false);
    json.name("terrain_stage").value(preliminary?SURFACE_STAGE:CARVERS_STAGE);
    json.name("final_terrain_qualification").value(false);
    if(preliminary)json.name("preliminary_climate_history_policy").value(PreliminaryClimate.POLICY);
    json.name("chunk_provenance_semantics").value("exact detached surface rows and source identity at declared stage only; not a full-height snapshot hash or final terrain");
    json.name("profile_bounds").beginArray().value(minX).value(maxX).value(minZ).value(maxZ).endArray();
    json.name("column_schema").beginArray();
    for(String name:List.of("local_x","local_z","ground_y","ground_state","highest_non_air_y","water_surface_y_or_null","support_depth_16cap"))json.value(name);
    json.endArray();
    json.name("surface_wet_state_schema").value("actual topmost known liquid or frozen/aquatic hazard block state, aligned with columns; null if none; only water[level=0] is bridge liquid");
    json.name("surface_biome_schema").value("one native biome ID at geological ground quart per row, aligned in row order");
    json.name("sampled_columns").value(width*length);
    json.name("chunks").beginObject();
    long sampled=0;
    for(int cx=Math.floorDiv(minX,16);cx<=Math.floorDiv(maxX,16);cx++){
     for(int cz=Math.floorDiv(minZ,16);cz<=Math.floorDiv(maxZ,16);cz++){
      if(Thread.currentThread().isInterrupted())throw new IOException("native survey interrupted");
      var evidence=preliminary?batch.next(cx,cz):source.profileChunk(cx,cz);
      if(evidence.cx()!=cx||evidence.cz()!=cz||evidence.columns().size()!=256||!evidence.stage().equals(preliminary?SURFACE_STAGE:CARVERS_STAGE))throw new IllegalStateException("incomplete native surface projection");
      List<Column> columns=evidence.columns();
      json.name(cx+","+cz).beginObject();
      json.name("native_surface_profile_sha256").value(evidence.digest());
      json.name("postprocess_mark_count").value(evidence.postprocessMarks());
      json.name("surface_water_column_count").value(evidence.surfaceWaterColumns());
      json.name("columns").beginArray();
      for(Column c:columns){
       json.beginArray().value(c.lx()).value(c.lz()).value(c.ground()).value(c.groundState()).value(c.top());
       if(c.water()==null)json.nullValue();else json.value(c.water());
       json.value(c.support()).endArray();sampled++;
      }
      json.endArray();
      json.name("surface_wet_states").beginArray();for(Column c:columns){if(c.wetState()==null)json.nullValue();else json.value(c.wetState());}json.endArray();
      json.name("surface_biomes").beginArray();for(Column c:columns)json.value(c.biome());json.endArray();
      json.endObject();
     }
    }
    if(sampled!=width*length||!identity.equals(source.identity()))throw new IllegalStateException("detached survey completeness/identity changed");
    json.endObject().endObject();json.flush();out.newLine();
   }
   // Same-directory move, no REPLACE_EXISTING. Never overwrite an old profile.
   Files.move(temp,dest);moved=true;
  }finally{if(!moved)Files.deleteIfExists(temp);}
 }
}
