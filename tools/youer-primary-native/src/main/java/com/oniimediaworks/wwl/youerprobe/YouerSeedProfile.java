package com.oniimediaworks.wwl.youerprobe;

import com.google.gson.stream.JsonWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.world.level.block.state.BlockState;

/** Stream a bounded real-seed, detached pre-feature surface survey for the Python
 * city site planner. No level.dat, physical chunk requests, writes or FULL donor
 * claims. Survey is evidence only; structure/feature/old-context safety is later.
 */
public final class YouerSeedProfile {
 private YouerSeedProfile(){}
 private static final long MAX_COLUMNS=2_000_000L;
 private static final Set<String> GEO=Set.of("stone","deepslate","granite","diorite","andesite","tuff","calcite","dripstone_block",
  "dirt","grass_block","coarse_dirt","rooted_dirt","podzol","mycelium","sand","red_sand","sandstone","red_sandstone","gravel",
  "clay","mud","packed_mud","moss_block","terracotta","bedrock","netherrack","basalt","blackstone","magma_block","smooth_basalt",
  "mossy_cobblestone","raw_iron_block","raw_copper_block");
 private static final Set<String> AIR=Set.of("air","cave_air","void_air");
 private static final Set<String> WET=Set.of("water","kelp","kelp_plant","seagrass","tall_seagrass");
 private record Column(int lx,int lz,int ground,String groundState,int top,Integer water,int support,String biome,String wetState){}
 private static String sha(String s){return RegistryFingerprint.sha(s.getBytes(StandardCharsets.UTF_8));}
 private static String base(String s){
  if(s==null||!s.startsWith("minecraft:"))throw new IllegalArgumentException("unqualified native block state");
  int i=s.indexOf('[');return s.substring(10,i<0?s.length():i);
 }
 private static boolean geology(String block){return GEO.contains(block)||block.endsWith("_ore")||block.endsWith("_terracotta");}
 private static String block(YouerDetachedTerrain.Snapshot s,int lx,int y,int lz){return s.blocks().get(((y+64)*16+lz)*16+lx);}
 private static Column column(YouerDetachedTerrain.Snapshot s,int cx,int cz,int lx,int lz){
  int top=Integer.MIN_VALUE,ground=Integer.MIN_VALUE;
  Integer water=null;String groundState=null,wetState=null;
  // Same geological and water interpretation as cold native profile.py, but
  // actual pre-feature analytical voxels (no vegetation/decoration stage).
  for(int y=319;y>=-64;y--){
   String state=block(s,lx,y,lz),name=base(state);
   if(top==Integer.MIN_VALUE&&!AIR.contains(name))top=y;
   if(water==null&&(WET.contains(name)||state.contains("waterlogged=true"))){water=y;wetState=state;}
   // Python site planner has no exposed lava hazard channel; do not pass a
   // hazardous surface off as dry buildable land. Fail closed for this survey.
   if(name.equals("lava"))throw new IllegalArgumentException("exposed native lava above geological substrate at "+(cx*16+lx)+","+(cz*16+lz));
   if(geology(name)){ground=y;groundState=state;break;}
  }
  if(ground==Integer.MIN_VALUE||top==Integer.MIN_VALUE)throw new IllegalArgumentException("unresolved native geological column "+(cx*16+lx)+","+(cz*16+lz));
  int support=0;
  for(int y=ground;y>=Math.max(-64,ground-15);y--)if(geology(base(block(s,lx,y,lz))))support++;else break;
  int q=Math.floorDiv(ground,4);
  String biome=s.biomes().get(((q+16)*4+(lz/4))*4+(lx/4));
  if(biome==null||!biome.matches("minecraft:[a-z0-9_./-]+"))throw new IllegalArgumentException("unqualified native surface biome");
  return new Column(lx,lz,ground,groundState,top,water,support,biome,wetState);
 }
 private record Kind(String state,String base,boolean geology,boolean wet){}
 private static final ThreadLocal<Map<BlockState,Kind>> KINDS=ThreadLocal.withInitial(IdentityHashMap::new);
 private static Kind kind(BlockState b){
  return KINDS.get().computeIfAbsent(b,v->{String state=BlockStateParser.serialize(v),name=base(state);return new Kind(state,name,geology(name),WET.contains(name)||state.contains("waterlogged=true"));});
 }
 private static Column directColumn(ProtoChunk p,int lx,int lz,Map<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>,String> biomeNames){
  int x0=p.getPos().getMinBlockX(),z0=p.getPos().getMinBlockZ();
  // Native WORLD_SURFACE_WG is NOT_AIR; getHeight returns firstAvailable-1.
  // No full-height string allocation/hash. Require representative parity proof
  // before rollout; direct top and immediate-above checks catch stale obvious maps.
  int top=p.getHeight(Heightmap.Types.WORLD_SURFACE_WG,lx,lz);
  if(top< -64||top>319||p.getBlockState(new BlockPos(x0+lx,top,z0+lz)).isAir()||
     (top<319&&!p.getBlockState(new BlockPos(x0+lx,top+1,z0+lz)).isAir()))
   throw new IllegalStateException("unqualified native surface heightmap at "+(x0+lx)+","+(z0+lz));
  int ground=Integer.MIN_VALUE;String groundState=null,wetState=null;Integer water=null;
  for(int y=top;y>=-64;y--){
   BlockState b=p.getBlockState(new BlockPos(x0+lx,y,z0+lz));
   if(b.isAir())continue;
   Kind k=kind(b);
   if(water==null&&k.wet()){water=y;wetState=k.state();}
   if(k.base().equals("lava"))throw new IllegalArgumentException("exposed native lava above geological substrate at "+(x0+lx)+","+(z0+lz));
   if(k.geology()){ground=y;groundState=k.state();break;}
  }
  if(ground==Integer.MIN_VALUE)throw new IllegalArgumentException("unresolved native geological column "+(x0+lx)+","+(z0+lz));
  int support=0;
  for(int y=ground;y>=Math.max(-64,ground-15);y--)if(kind(p.getBlockState(new BlockPos(x0+lx,y,z0+lz))).geology())support++;else break;
  var holder=p.getNoiseBiome(Math.floorDiv(x0+lx,4),Math.floorDiv(ground,4),Math.floorDiv(z0+lz,4));
  String biome=biomeNames.computeIfAbsent(holder,h->{String value=h.unwrapKey().orElseThrow().location().toString();if(!value.matches("minecraft:[a-z0-9_./-]+"))throw new IllegalArgumentException("unqualified native biome");return value;});
  return new Column(lx,lz,ground,groundState,top,water,support,biome,wetState);
 }

 private static List<Column> direct(ProtoChunk p){
  if(p.getBlockTicks().count()!=0||p.getFluidTicks().count()!=0||!p.getBlockEntityNbts().isEmpty()||!p.getBlockEntities().isEmpty()||!p.getEntities().isEmpty())
   throw new IllegalStateException("unqualified native survey proto");
  var cols=new ArrayList<Column>(256);
  Map<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>,String> names=new IdentityHashMap<>();
  for(int lx=0;lx<16;lx++)for(int lz=0;lz<16;lz++)cols.add(directColumn(p,lx,lz,names));
  return List.copyOf(cols);
 }
 /** Inclusive chunk-aligned bounds. Atomic-ish temp/rename publication without
  * replacing an existing requested profile. Memory bounded to source LRU and
  * one chunk's 256 column records. Stable numeric chunk/column traversal.
  */
 public static void write(YouerTerrainSource source,long seed,String fingerprint,Path file,int minX,int maxX,int minZ,int maxZ,boolean carvers)throws IOException{
  Objects.requireNonNull(source);Objects.requireNonNull(file);
  long width=(long)maxX-minX+1,length=(long)maxZ-minZ+1;
  if(width<=0||length<=0||width>MAX_COLUMNS||length>MAX_COLUMNS||width*length>MAX_COLUMNS||
     Math.floorMod(minX,16)!=0||Math.floorMod(minZ,16)!=0||Math.floorMod(maxX,16)!=15||Math.floorMod(maxZ,16)!=15)
   throw new IllegalArgumentException("bounded inclusive chunk-aligned survey required (<=2,000,000 columns)");
  String identityDigest=sha("wwl-youer-detached-worldgen/v1\nseed="+seed+"\nregistry="+fingerprint);
  Path dest=file.toAbsolutePath().normalize(),parent=dest.getParent();
  if(Files.exists(dest))throw new FileAlreadyExistsException(dest.toString());
  Files.createDirectories(parent);
  Path temp=Files.createTempFile(parent,".wwl-native-survey-",".json");
  boolean moved=false;
  try{
   try(var out=Files.newBufferedWriter(temp,StandardCharsets.UTF_8,StandardOpenOption.TRUNCATE_EXISTING);
       var json=new JsonWriter(out)){
    json.setSerializeNulls(true);
    json.beginObject();
    json.name("schema_version").value(1);
    json.name("coverage_scope").value("detached-native-pre-feature-research-survey");
    json.name("world_seed").value(seed);
    json.name("minecraft_version").value("1.21.1");
    json.name("generator_identity").value("youer-1.21.1-stable1055/detached-v1");
    json.name("generator_type").value("minecraft:noise");
    json.name("generate_structures").value(false);
    // gentle_site17's legacy field requires a nonempty value. Explicitly
    // distinguish this compatibility alias from actual on-disk NBT provenance.
    json.name("native_worldgen_nbt_sha256").value(identityDigest);
    json.name("native_worldgen_nbt_sha256_semantics").value("legacy profile-v1 compatibility alias of detached worldgen identity SHA-256; no native NBT read or serialized");
    json.name("native_detached_worldgen_identity_sha256").value(identityDigest);
    json.name("native_settings_sha256").value(fingerprint);
    json.name("native_registry_sha256").value(fingerprint);
    json.name("native_boundary_revision_sha256").value(identityDigest);
    json.name("physical_chunk_generation").value(false);
    json.name("terrain_stage").value(carvers?"CARVERS_COMPLETE_PRE_FEATURES":"SURFACE_COMPLETE_PRE_CARVERS");
    json.name("profile_bounds").beginArray().value(minX).value(maxX).value(minZ).value(maxZ).endArray();
    json.name("column_schema").beginArray();
    for(String name:List.of("local_x","local_z","ground_y","ground_state","highest_non_air_y","water_surface_y_or_null","support_depth_16cap"))json.value(name);
    json.endArray();
    json.name("surface_biome_schema").value("one native biome ID at geological ground quart per row, aligned in row order");
    json.name("sampled_columns").value(width*length);
    json.name("chunks").beginObject();
    long sampled=0;
    for(int cx=Math.floorDiv(minX,16);cx<=Math.floorDiv(maxX,16);cx++){
     for(int cz=Math.floorDiv(minZ,16);cz<=Math.floorDiv(maxZ,16);cz++){
      if(Thread.currentThread().isInterrupted())throw new IOException("native survey interrupted");
      var proto=source.surveyProto(cx,cz,carvers);var columns=direct(proto);
      int marks=0;for(var row:proto.getPostProcessing())if(row!=null)marks+=row.size();
      if(sampled==0&&carvers){
       var exact=source.chunk(cx,cz).snapshot();
       for(Column c:columns)if(!c.equals(column(exact,cx,cz,c.lx(),c.lz())))throw new IllegalStateException("direct profile projection parity failure "+c.lx()+","+c.lz());
      }
      String surfaceDigest=sha(identityDigest+"|"+carvers+"|"+cx+","+cz+"|"+marks+"|"+columns.toString());
      json.name(cx+","+cz).beginObject();
      json.name("native_surface_projection_sha256").value(surfaceDigest);
      json.name("postprocess_mark_count").value(marks);
      json.name("columns").beginArray();
      for(Column c:columns){
       json.beginArray().value(c.lx()).value(c.lz()).value(c.ground()).value(c.groundState()).value(c.top());
       if(c.water()==null)json.nullValue();else json.value(c.water());
       json.value(c.support()).endArray();sampled++;
      }
      json.endArray();
      json.name("surface_biomes").beginArray();for(Column c:columns)json.value(c.biome());json.endArray();
      json.name("surface_wet_states").beginArray();for(Column c:columns){if(c.wetState()==null)json.nullValue();else json.value(c.wetState());}json.endArray();
      json.endObject();
     }
    }
    if(sampled!=width*length)throw new IllegalStateException("detached survey completeness/identity changed");
    json.endObject().endObject();json.flush();out.newLine();
   }
   // Same-directory move, no REPLACE_EXISTING. Never overwrite an old profile.
   Files.move(temp,dest);moved=true;
  }finally{if(!moved)Files.deleteIfExists(temp);}
 }
}
