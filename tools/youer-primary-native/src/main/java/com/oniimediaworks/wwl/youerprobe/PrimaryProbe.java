package com.oniimediaworks.wwl.youerprobe;

import com.google.gson.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.WorldGenContext;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

/** Narrow hosted fixture. No Bukkit generator, no post-FULL editor, no production activation. */
@Mod("wwl_youer_primary_probe")
public final class PrimaryProbe {
 private static final String WORLD="wwl-youer-primary-public-scratch";
 private static final long SEED=123L;
 private record Edit(int x,int y,int z, BlockState block) {}
 private record Slice(List<Edit> grade,List<Edit> structure) {}
 private static volatile Map<Long,Slice> slices=Map.of();
 private static final Map<Long,ChunkAccess> entered=new ConcurrentHashMap<>();
 private static volatile Map<Long,YouerDetachedTerrain.Snapshot> detached=Map.of();
 static void need(boolean b,String message) { if(!b) throw new IllegalStateException("WWL YOUER PRIMARY FAIL "+message); }
 public PrimaryProbe() throws Exception {
  need(Boolean.getBoolean("wwl.youer.primary-scratch") && "true".equals(System.getenv("GITHUB_ACTIONS")) && "1".equals(System.getenv("WWL_DESIGNATED_BUILD")), "disposable hosted fixture only");
  Path p=Path.of(System.getProperty("wwl.youer.plan")).toRealPath();
  byte[] bytes=Files.readAllBytes(p);
  String digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
  need(digest.equals(System.getProperty("wwl.youer.plan-sha")),"plan digest");
  JsonObject json=JsonParser.parseString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
  need(json.get("schema_version").getAsInt()==1&&json.get("world_seed").getAsLong()==SEED&&"terrain-confirmed".equals(json.get("stage").getAsString()),"fixture schema");
  Map<Long,Slice> parsed=new HashMap<>();
  for(var entry:json.getAsJsonObject("chunks").entrySet()){
   String[] coord=entry.getKey().split(",");int cx=Integer.parseInt(coord[0]),cz=Integer.parseInt(coord[1]);
   need(cx==-1&&(cz==21||cz==22),"unexpected target");
   JsonObject c=entry.getValue().getAsJsonObject();
   List<Edit> grade=new ArrayList<>(),structure=new ArrayList<>();
   for(JsonElement je:c.getAsJsonArray("grade_columns")){
    JsonArray a=je.getAsJsonArray();need(a.size()==5,"grade columns");
    int x=a.get(0).getAsInt(),z=a.get(1).getAsInt(),X=a.get(2).getAsInt(),Z=a.get(3).getAsInt(),y=a.get(4).getAsInt();
    bounds(x,z,X,Z,y,y);
    for(int i=x;i<=X;i++)for(int j=z;j<=Z;j++)grade.add(new Edit(i,y,j,Blocks.POLISHED_ANDESITE.defaultBlockState()));
   }
   for(JsonElement je:c.getAsJsonArray("operations")){
    JsonArray a=je.getAsJsonArray();need(a.size()==7,"operations");
    int x=a.get(0).getAsInt(),y=a.get(1).getAsInt(),z=a.get(2).getAsInt(),X=a.get(3).getAsInt(),Y=a.get(4).getAsInt(),Z=a.get(5).getAsInt();
    bounds(x,z,X,Z,y,Y);
    String id=a.get(6).getAsString();need(Set.of("minecraft:stone_bricks","minecraft:spruce_planks","minecraft:gold_block").contains(id),"unsupported fixture palette");
    BlockState block=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState();
    for(int i=x;i<=X;i++)for(int j=y;j<=Y;j++)for(int k=z;k<=Z;k++)structure.add(new Edit(i,j,k,block));
   }
   need(grade.size()==9&&structure.size()==18,"fixture volume");
   Set<String> footprint=new HashSet<>();grade.forEach(e->footprint.add(e.x+","+e.z));
   need(structure.stream().allMatch(e->footprint.contains(e.x+","+e.z)),"operation outside grade ownership");
   need(parsed.put(ChunkPos.asLong(cx,cz),new Slice(List.copyOf(grade),List.copyOf(structure)))==null,"duplicate chunk");
  }
  need(parsed.size()==2,"fixture target count");
  slices=Map.copyOf(parsed);
  if(Boolean.getBoolean("wwl.youer.detached-test"))NeoForge.EVENT_BUS.addListener(this::preflight);
  System.out.println("WWL YOUER PRIMARY MOD READY exact plan "+digest);
 }
 private void preflight(ServerAboutToStartEvent event) {
  var s=event.getServer();var reg=s.registryAccess();var options=s.getWorldData().worldGenOptions();
  need(options.seed()==SEED&&!options.generateStructures()&&!options.generateBonusChest(),"detached world options");
  var generator=reg.registryOrThrow(Registries.LEVEL_STEM).getOrThrow(LevelStem.OVERWORLD).generator();
  need(generator instanceof NoiseBasedChunkGenerator,"detached native generator");
  YouerDetachedTerrain source=new YouerDetachedTerrain((NoiseBasedChunkGenerator)generator,reg,SEED,false,false);
  Map<Long,YouerDetachedTerrain.Snapshot> evidence=new HashMap<>();
  for(long key:slices.keySet()){
   int cx=ChunkPos.getX(key),cz=ChunkPos.getZ(key);var a=source.sample(cx,cz);var b=source.sample(cx,cz);
   need(YouerDetachedTerrain.compare(a,b).pass(),"detached repeat identity "+cx+","+cz);
   evidence.put(key,a);
  }
  detached=Map.copyOf(evidence);
  System.out.println("WWL YOUER DETACHED PREFLIGHT two independently repeated native samples before world generation fingerprint="+source.fingerprint());
 }
 static void bounds(int x,int z,int X,int Z,int y,int Y){need(0<=x&&x<=X&&X<16&&0<=z&&z<=Z&&Z<16&&60<=y&&y<=Y&&Y<=90,"volume out of bounds");}
 public static boolean skipDecoration(net.minecraft.world.level.WorldGenLevel level){
  if(!Boolean.getBoolean("wwl.youer.detached-test"))return false;
  ServerLevel l=level.getLevel();
  Path actual=l.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize();
  Path expected=Path.of(System.getProperty("wwl.youer.world-root")).toAbsolutePath().normalize();
  return l.dimension().equals(Level.OVERWORLD)&&l.getSeed()==SEED&&actual.equals(expected)&&WORLD.equals(expected.getFileName().toString());
 }
 static long key(ChunkAccess c){return c.getPos().toLong();}
 public static boolean pending(ChunkAccess c){return entered.containsKey(key(c));}
 static Slice selected(WorldGenContext ctx,ChunkAccess c){
  Slice s=slices.get(key(c));if(s==null)return null;
  ServerLevel l=ctx.level();
  if(!l.dimension().equals(Level.OVERWORLD))return null;
  Path actual=l.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize();
  Path expected=Path.of(System.getProperty("wwl.youer.world-root")).toAbsolutePath().normalize();
  need(l.getSeed()==SEED&&actual.equals(expected)&&WORLD.equals(expected.getFileName().toString()),"world identity actual="+actual+" expected="+expected+" seed="+l.getSeed());
  System.out.println("WWL YOUER PRIMARY IDENTITY "+actual+" seed="+l.getSeed()+" dimension="+l.dimension().location());
  need(c instanceof ProtoChunk&&!c.getClass().getSimpleName().contains("Imposter"),"new ProtoChunk only");
  return s;
 }
 static BlockPos pos(ChunkAccess c,Edit e){return new BlockPos(c.getPos().getMinBlockX()+e.x,e.y,c.getPos().getMinBlockZ()+e.z);}
 public static void before(WorldGenContext ctx,ChunkAccess c) {
  Slice s=selected(ctx,c);if(s==null)return;
  need(c.getPersistedStatus()==ChunkStatus.CARVERS,"not exact CARVERS persisted predecessor: "+c.getPersistedStatus());
  need(entered.putIfAbsent(key(c),c)==null,"duplicate native generation invocation");
  if(Boolean.getBoolean("wwl.youer.detached-test")){
   var expected=detached.get(key(c));need(expected!=null,"detached preflight missing");
   var actual=YouerDetachedTerrain.snapshot((ProtoChunk)c);
   var compare=YouerDetachedTerrain.compare(expected,actual);
   if(!compare.pass()){
    Map<String,Integer> differences=new TreeMap<>();List<String> examples=new ArrayList<>();
    for(int i=0;i<actual.blocks().size();i++)if(!actual.blocks().get(i).equals(expected.blocks().get(i))){
     String pair=expected.blocks().get(i)+" -> "+actual.blocks().get(i);differences.merge(pair,1,Integer::sum);
     if(examples.size()<12)examples.add((i%16)+","+(i/256-64)+","+(i/16%16)+":"+pair);
    }
    System.out.println("WWL YOUER DETACHED DIFFERENCE "+differences+" examples="+examples+" ticks expected="+expected.blockTicks()+"/"+expected.fluidTicks()+" actual="+actual.blockTicks()+"/"+actual.fluidTicks());
   }
   need(compare.pass(),"exact detached vs actual predecessor differs "+compare);
   System.out.println("WWL YOUER DETACHED MATCH "+c.getPos()+" "+compare);
  }
  // Validate every planned support and structure location before any writes.
  for(Edit e:s.grade){BlockPos p=pos(c,e);BlockState old=c.getBlockState(p);
   need(old.is(Blocks.GRASS_BLOCK)&&old.getFluidState().isEmpty()&&!old.hasBlockEntity(),"non-grass exact donor floor "+p+" "+old);
   for(int j=1;j<=4;j++)need(c.getBlockState(p.above(j)).isAir(),"native overhead obstruction "+p.above(j));
  }
  for(Edit e:s.structure)need(c.getBlockState(pos(c,e)).isAir(),"native structure preimage");
  for(Edit e:s.grade)c.setBlockState(pos(c,e),e.block,false);
  for(Edit e:s.grade)need(c.getBlockState(pos(c,e)).equals(e.block),"grade write mismatch");
  System.out.println("WWL YOUER PRIMARY PRE "+c.getPos().x+","+c.getPos().z+" "+c.getClass().getName()+" status="+c.getPersistedStatus()+" generator="+ctx.generator().getClass().getName());
 }
 public static ChunkAccess after(WorldGenContext ctx,ChunkAccess c){
  Slice s=selected(ctx,c);if(s==null)return c;
  need(entered.remove(key(c))==c,"post feature without exact prefeature ownership");
  for(Edit e:s.grade)need(c.getBlockState(pos(c,e)).equals(e.block),"feature changed owned floor");
  for(Edit e:s.structure)need(c.getBlockState(pos(c,e)).isAir(),"native decoration overlaps fixture "+pos(c,e));
  for(Edit e:s.structure)c.setBlockState(pos(c,e),e.block,false);
  for(Edit e:s.structure)need(c.getBlockState(pos(c,e)).equals(e.block),"structure write mismatch");
  System.out.println("WWL YOUER PRIMARY POST "+c.getPos().x+","+c.getPos().z+" before light/full "+c.getPersistedStatus());
  return c;
 }
}
