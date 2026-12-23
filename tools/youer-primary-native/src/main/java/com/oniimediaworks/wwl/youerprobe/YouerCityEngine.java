package com.oniimediaworks.wwl.youerprobe;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.WorldGenContext;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.GenerationStep.Carving;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import com.oniimediaworks.wwl.youerprobe.YouerDetachedTerrain.Snapshot;
import com.oniimediaworks.wwl.youerprobe.YouerCityPlan.Key;

/** Preflight is detached and bounded. Worldgen never waits on nested terrain
 * futures. Per-chunk ownership begins after CARVERS and ends before LIGHT. */
@Mod("wwl_youer_city")
public final class YouerCityEngine {
 static volatile long SEED;
 static final boolean HOSTED="true".equals(System.getenv("GITHUB_ACTIONS"))&&"1".equals(System.getenv("WWL_DESIGNATED_BUILD"));
 static final String WORLD=HOSTED?"wwl-youer-city-public-scratch":"world";
 final boolean resume;
 static final Path ROOT=Path.of(System.getProperty("wwl.youer.world-root",WORLD)).toAbsolutePath().normalize();
 static final AtomicInteger completed=new AtomicInteger();
 static final ConcurrentHashMap<Long,ChunkAccess> entered=new ConcurrentHashMap<>();
 static volatile Map<Long,Slice> slices=Map.of();
 static volatile Map<Long,Integer> distance=Map.of();
 static volatile boolean ready;
 static volatile boolean enabled;
 static volatile boolean serverMode;
 public static boolean active(){return enabled;}
 YouerCityPlan plan;
 BlockPos spawn;
 static void need(boolean b,String why){
  if(!b){System.err.println("WWL YOUER CITY FAIL "+why);throw new IllegalStateException("WWL YOUER CITY FAIL "+why);}
 }
 record Delta(int[] indices,BlockState[] blocks,long[] carvers,List<List<Integer>> marks,String expected){
  static Delta of(Snapshot from,Snapshot to){
   int n=0;
   for(int i=0;i<98304;i++)if(!from.blocks().get(i).equals(to.blocks().get(i)))n++;
   int[] ids=new int[n];BlockState[] palette=new BlockState[n];int w=0;
   for(int i=0;i<98304;i++)if(!from.blocks().get(i).equals(to.blocks().get(i))){
    ids[w]=i;palette[w++]=YouerCityPlan.decode(to.blocks().get(i));
   }
   need(to.biomes().equals(from.biomes()),"native biome altered by plan");
   for(int section=0;section<from.postprocess().size();section++){
    var a=from.postprocess().get(section);var b=to.postprocess().get(section);
    need(a.containsAll(b),"authored plan added native postprocess intent");
    for(int mark:a)if(!b.contains(mark)){
     int i=section*4096+(mark&15)+16*((mark>>>8)&15)+256*((mark>>>4)&15);
     need(from.blocks().get(i).equals("minecraft:water[level=0]")&&YouerCityPlan.solid(to.blocks().get(i)),"only exact replaced surface source water marks may be removed");
    }
   }
   return new Delta(ids,palette,to.airCarvingMask().stream().mapToLong(Long::longValue).toArray(),to.postprocess(),YouerTerrainSource.digest(to));
  }
  void apply(ProtoChunk p,String phase){
   var pos=new BlockPos.MutableBlockPos();
   for(int j=0;j<indices.length;j++){
    int i=indices[j];
    p.setBlockState(pos.set(p.getPos().getMinBlockX()+i%16,i/256-64,p.getPos().getMinBlockZ()+i/16%16),blocks[j],false);
   }
   for(int section=0;section<marks.size();section++){
    var nativeRow=p.getPostProcessing()[section];var expectedRow=marks.get(section);
    if(nativeRow==null){need(expectedRow.isEmpty(),"missing native postprocess section");continue;}
    for(int i=nativeRow.size()-1;i>=0;i--)if(!expectedRow.contains(Short.toUnsignedInt(nativeRow.getShort(i))))nativeRow.removeShort(i);
   }
   p.setCarvingMask(Carving.AIR,new CarvingMask(carvers,-64));
   Heightmap.primeHeightmaps(p,EnumSet.of(Heightmap.Types.WORLD_SURFACE_WG,Heightmap.Types.OCEAN_FLOOR_WG,Heightmap.Types.MOTION_BLOCKING,Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,Heightmap.Types.OCEAN_FLOOR,Heightmap.Types.WORLD_SURFACE));
   verify(p,expected,phase);
  }
 }
 record Slice(String source,Delta terrain,Delta structure,Delta ecology){}
 static void verify(ProtoChunk p,String expected,String phase){
  var snap=YouerDetachedTerrain.snapshot(p);var actual=YouerTerrainSource.digest(snap);
  need(actual.equals(expected),phase+" "+p.getPos()+" expected="+expected+" actual="+actual+
       " ticks="+snap.blockTicks()+"/"+snap.fluidTicks()+" BE="+snap.nativeBlockEntities()+" entities="+snap.nativeEntities()+
       " marks="+snap.postprocess().stream().mapToInt(List::size).sum());
 }
 public YouerCityEngine()throws Exception {
  // This loader is the dedicated-server adapter. The optional mod pair
  // must not force a first city or server-only behavior in a client world.
  if(net.neoforged.fml.loading.FMLEnvironment.dist!=net.neoforged.api.distmarker.Dist.DEDICATED_SERVER){
   resume=false;return;
  }
  Path settings=Path.of("wwl-city","planner.json");
  JsonObject policy=Files.exists(settings)?JsonParser.parseString(Files.readString(settings)).getAsJsonObject():new JsonObject();
  serverMode=!policy.has("server_mode")||policy.get("server_mode").getAsBoolean();
  boolean gen=!policy.has("spawn_gen")||policy.get("spawn_gen").getAsBoolean();
  if(!gen){resume=false;System.out.println("WWL spawn generation disabled; native generator unchanged");return;}
  enabled=true;
  need((HOSTED||Boolean.getBoolean("wwl.youer.fresh-test"))&&WORLD.equals(ROOT.getFileName().toString())
       &&ROOT.equals(Path.of(WORLD).toAbsolutePath().normalize())&&!Files.isSymbolicLink(ROOT),"wrong test world binding");
  Path cache=ROOT.resolve("wwl-generated-city.json");
  resume=Files.exists(cache);
  if(!resume)need(!Files.exists(ROOT.resolve("region"))&&!Files.exists(ROOT.resolve("level.dat")),"refusing existing world without WWL generated identity");
  NeoForge.EVENT_BUS.addListener(this::preflight);
  NeoForge.EVENT_BUS.addListener(this::spawnEvent);
  System.out.println("WWL YOUER CITY ENGINE registered seed-derived planner");
 }
 void spawnEvent(net.neoforged.neoforge.event.level.LevelEvent.CreateSpawnPosition event){
  if(!(event.getLevel() instanceof ServerLevel level)||!level.dimension().equals(Level.OVERWORLD))return;
  identity(level);level.setDefaultSpawnPos(spawn,0);event.setCanceled(true);
  level.getGameRules().getRule(GameRules.RULE_SPAWN_RADIUS).set(0,level.getServer());
  level.getGameRules().getRule(GameRules.RULE_SPAWN_CHUNK_RADIUS).set(0,level.getServer());
  System.out.println("WWL YOUER CITY PLAZA "+spawn);
 }
 private void preflight(ServerAboutToStartEvent event){
  var server=event.getServer();var reg=server.registryAccess();var options=server.getWorldData().worldGenOptions();
  need(!ready&&server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(ROOT),"world root mismatch");
  SEED=options.seed();need(options.generateStructures()&&!options.generateBonusChest(),"world options");
  var gen=reg.registryOrThrow(Registries.LEVEL_STEM).getOrThrow(LevelStem.OVERWORLD).generator();
  need(gen instanceof NoiseBasedChunkGenerator,"stock overworld generator required");
  OverworldPolicy.bind(reg,(NoiseBasedChunkGenerator)gen,null);
  var sampler=new YouerDetachedTerrain((NoiseBasedChunkGenerator)gen,reg,SEED,false,false);
  System.out.println("WWL YOUER CITY REGISTRY "+sampler.fingerprint());
  var src=new YouerTerrainSource(sampler);
  try {
   Path pins=ROOT.resolve("wwl-generated-city-proof.json");
   JsonObject accepted=resume?JsonParser.parseString(Files.readString(pins)).getAsJsonObject():null;
   if(resume)need(sampler.fingerprint().equals(accepted.get("registry").getAsString()),"world registry identity changed");
   YouerSeedBootstrap.prepare(ROOT,SEED,src,sampler.fingerprint(),resume,serverMode,candidate->{
    plan=candidate.plan();spawn=new BlockPos(candidate.x(),candidate.y(),candidate.z());
    qualify(src,sampler.fingerprint(),accepted);
   });
   ready=true;
   System.out.println("WWL YOUER CITY READY "+slices.size()+" exact seed-derived preflight; no physical region requests");
  }catch(Exception ex){throw new IllegalStateException("WWL seed planning declined",ex);}
 }
 private void qualify(YouerTerrainSource src,String fingerprint,JsonObject accepted)throws Exception{
  var support=new ArrayList<YouerCityPlan.Support>();var refinements=new ArrayList<YouerCityPlan.Refinement>();
  Map<Long,Slice> work=new HashMap<>();Map<Long,Integer> dist=new HashMap<>();JsonObject pins=new JsonObject();
  var order=new ArrayList<>(plan.slices.keySet());order.sort(Comparator.comparingInt(Key::z).thenComparingInt(Key::x));
  for(var k:order){
   int x=k.x(),z=k.z();long key=ChunkPos.asLong(x,z);
   var e=plan.resolve(src,k);support.addAll(e.support());refinements.addAll(e.refinements());
   var slice=new Slice(YouerTerrainSource.digest(e.nativePreimage()),Delta.of(e.nativePreimage(),e.terrain()),
                       Delta.of(e.terrain(),e.structure()),Delta.of(e.structure(),e.output()));
   need(work.putIfAbsent(key,slice)==null,"duplicate owner");
   if((spawn.getX()>>4)==x&&(spawn.getZ()>>4)==z){
    int i=YouerCityPlan.idx(spawn.getX()&15,spawn.getY(),spawn.getZ()&15);var b=e.output().blocks();
    need(YouerCityPlan.solid(b.get(i-256))&&YouerCityPlan.air(b.get(i))&&YouerCityPlan.air(b.get(i+256)),"unsafe plaza spawn");
   }
   if(plan.originAnchored){
    int y=spawn.getY()-1;
    for(int wz=Math.max(-22,z*16);wz<=Math.min(22,z*16+15);wz++)
     for(int wx=Math.max(-24,x*16);wx<=Math.min(24,x*16+15);wx++){
      int lx=wx&15,lz=wz&15;var b=e.output().blocks();int i=YouerCityPlan.idx(lx,y,lz);
      need(plan.slices.get(k).grade()[lx+16*lz]==y&&b.get(i).equals("minecraft:polished_andesite")&&YouerCityPlan.air(b.get(i+256))&&YouerCityPlan.air(b.get(i+512)),"exact origin plaza surface/clearance failed at "+wx+","+wz);
     }
   }
   JsonObject item=new JsonObject();
   item.addProperty("source_pin",slice.source());item.addProperty("native_marks",e.output().postprocess().stream().mapToInt(List::size).sum());
   item.addProperty("protected_digest",YouerCityPlan.protectedDigest(x,z,e));
   item.addProperty("protected_mask",Base64.getEncoder().encodeToString(e.protectedCells().toByteArray()));
   item.addProperty("block_digest",YouerCityPlan.semanticDigest(x,z,e.output()));
   if(accepted!=null)need(item.equals(accepted.getAsJsonObject("chunks").get(x+","+z)),"unqualified detached slice "+x+","+z);
   pins.add(x+","+z,item);
   for(int a=-4;a<=4;a++)for(int b=-4;b<=4;b++)
    dist.merge(ChunkPos.asLong(x+a,z+b),Math.max(Math.abs(a),Math.abs(b)),Math::min);
   if(work.size()%64==0)System.out.println("WWL YOUER CITY detached "+work.size()+"/"+order.size());
  }
  need(refinements.size()<=YouerCityPlan.refinementColumnBudget(support.size(),plan.refinementMaxColumns),"too many local native refinements; exact terrain replan required count="+refinements.size());
  var proof=YouerCityPlan.verifySupport(support,src);plan.verifyIrrigation(src);
  need(!support.isEmpty(),"empty native ground support");
  JsonObject doc=new JsonObject();doc.addProperty("world_seed",SEED);doc.addProperty("plan_sha256",plan.digest);
  doc.addProperty("registry",fingerprint);doc.addProperty("support_proof",proof);doc.add("chunks",pins);
  doc.add("native_schedules",OverworldPolicy.rules);
  if(plan.refinementMaxColumns>0)doc.add("native_refinements",new Gson().toJsonTree(refinements));
  if(accepted!=null)need(accepted.equals(doc),"changed native admission proof");
  else Files.writeString(ROOT.resolve("wwl-generated-city-proof.json"),doc.toString());
  distance=Map.copyOf(dist);slices=Map.copyOf(work);
  System.out.println("WWL YOUER CITY QUALIFIED "+slices.size()+" "+proof+" local native refinements="+refinements.size());
 }
 public static void identity(ServerLevel level){
  need(ready&&level.getSeed()==SEED&&level.getServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(ROOT),"world identity");
 }
 public static boolean skipDecoration(WorldGenLevel region,ChunkAccess c){
  var level=region.getLevel();if(!enabled||!level.dimension().equals(Level.OVERWORLD))return false;
  identity(level);
  int d=distance.getOrDefault(c.getPos().toLong(),5);
  // Native FEATURES is allowed to write across a one-chunk border. Decide
  // once for the whole origin. Never trim individual trees at owner edges.
  if(d<=1)return true;
  if(d>=5)return false;
  long h=net.minecraft.util.Mth.getSeed(c.getPos().x,0,c.getPos().z)^SEED;
  return Math.floorMod(h,4)>=d-1;
 }
 public static boolean pending(ChunkAccess c){return entered.get(c.getPos().toLong())==c;}
 public static void before(WorldGenContext ctx,ChunkAccess c){
  if(!enabled||!ctx.level().dimension().equals(Level.OVERWORLD))return;
  identity(ctx.level());long k=c.getPos().toLong();var s=slices.get(k);if(s==null)return;
  need(c instanceof ProtoChunk&&!c.getClass().getSimpleName().contains("Imposter")&&c.getPersistedStatus()==ChunkStatus.CARVERS,"virgin CARVERS only "+c.getPos());
  ProtoChunk p=(ProtoChunk)c;
  need(!p.isOldNoiseGeneration()&&p.getBelowZeroRetrogen()==null&&p.getUpgradeData().isEmpty()&&entered.putIfAbsent(k,p)==null,"old or duplicate target");
  verify(p,s.source,"native predecessor");
  s.terrain.apply(p,"terrain");
 }
 public static ChunkAccess after(WorldGenContext ctx,ChunkAccess c){
  identity(ctx.level());long k=c.getPos().toLong();var s=Objects.requireNonNull(slices.get(k));
  need(pending(c),"lost proto ownership");var p=(ProtoChunk)c;
  verify(p,s.terrain.expected,"after native features");
  s.structure.apply(p,"structure");s.ecology.apply(p,"ecology");
  need(entered.remove(k,c),"duplicate completion");int n=completed.incrementAndGet();
  if(n%32==0||n==slices.size())System.out.println("WWL YOUER CITY APPLIED "+n+"/"+slices.size());
  return c;
 }
}
