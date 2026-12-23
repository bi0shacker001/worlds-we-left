package com.oniimediaworks.wwlboundary.detached;

import net.minecraft.core.*;
import net.minecraft.resources.RegistryOps;
import com.mojang.serialization.JsonOps;
import com.google.gson.*;
import net.minecraft.core.registries.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.carver.*;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GenerationStep.Carving;
import org.bukkit.craftbukkit.block.data.CraftBlockData;
import java.util.*;
import java.util.function.Predicate;
import java.lang.reflect.Proxy;

/** EXACT Paper133, fresh structure-free vanilla overworld terrain before FEATURES.
 * No real Level/ServerLevel/ChunkMap passed or opened by sampler. Source-only.
 */
public final class DetachedTerrain {
 public static final String STAGE="CARVERS_COMPLETE_PRE_FEATURES";
 private final NoiseBasedChunkGenerator generator;
 private final RegistryAccess registries;
 private final long seed;
 private final String fingerprint;
 private final SurfaceRules.RuleSource detachedSurfaceRule;
 private final LevelHeightAccessor height=LevelHeightAccessor.create(-64,384);

 public DetachedTerrain(NoiseBasedChunkGenerator generator,RegistryAccess registries,long actualWorldSeed,
                        boolean generateStructures,boolean bonusChest,boolean generateFlatBedrock,String expectedFingerprint) {
  this.generator=Objects.requireNonNull(generator);this.registries=Objects.requireNonNull(registries);seed=actualWorldSeed;
  require(!generateStructures&&!bonusChest,"structures/bonus chest not qualified");
  require(!generateFlatBedrock,"only stock non-flat Paper bedrock is qualified for detached rule");
  verifyExactClasses();
  require(generator.getClass()==NoiseBasedChunkGenerator.class&&generator.stable(NoiseGeneratorSettings.OVERWORLD),"not stock overworld noise generator");
  require(generator.getBiomeSource() instanceof MultiNoiseBiomeSource b&&b.stable(MultiNoiseBiomeSourceParameterLists.OVERWORLD),"not stock overworld biome preset");
  require(generator.getMinY()==-64&&generator.getGenDepth()==384,"unexpected height");
  require(expectedFingerprint!=null&&expectedFingerprint.matches("[0-9a-f]{64}"),"independently pinned exact registry fingerprint required");
  fingerprint=RegistryFingerprint.of(registries,generator);
  require(expectedFingerprint.equals(fingerprint),"registry/content fingerprint differs qualified vanilla");
  detachedSurfaceRule=normalizeNonFlatBedrock(registries,generator.generatorSettings().value().surfaceRule());
 }
 public String fingerprint(){return fingerprint;}
 public long seed(){return seed;}
 public VirtualConfiguredFeature configuredMushroom(){return new VirtualConfiguredFeature(generator,registries);}
 public VirtualSpruceTransaction configuredSpruce(){return new VirtualSpruceTransaction(generator,registries);}
 ProtoChunk emptyProtoForTickProof(int cx,int cz){return new ProtoChunk(new ChunkPos(cx,cz),UpgradeData.EMPTY,height,registries.registryOrThrow(Registries.BIOME),null);}
 private static void require(boolean c,String reason){if(!c)throw new IllegalArgumentException(reason);}
 private static final Map<String,String> CLASS_PINS=Map.of(
   "net/minecraft/world/level/levelgen/NoiseBasedChunkGenerator.class","7a3b1c01ef52f4ecfd75b02024c99a74e4fde270c5b7732958b35752eb7f468b",
   "net/minecraft/world/level/chunk/ProtoChunk.class","8e6279342be74dc53ce4871ded32cf4995033d840bb77a70f7a702e305fc18b3",
   "net/minecraft/world/level/levelgen/SurfaceSystem.class","4f4968dcce14f4341e5cf7daf37227e4eb2efe72fc874dba5262ab559749bdc1",
   "net/minecraft/world/level/levelgen/carver/WorldCarver.class","e282b762ad97c311c589755f455461d0d93326c07d9f04ee0a01211a93915034",
   "net/minecraft/world/level/levelgen/carver/CaveWorldCarver.class","cd941028b98109888b94b909192a8f1e7c8710ac7350bddf43edbd5824ea60cb",
   "net/minecraft/world/level/levelgen/carver/CanyonWorldCarver.class","9e702103e5b484fd9e13074e9a54853bc64827adda6745d389a5fb909d400878",
   "io/papermc/paper/world/worldgen/OptionallyFlatBedrockConditionSource.class","def6695c1cd594fd654955f7f79b89ab88eddf73c01ab1e9002d763026203ecf",
   "io/papermc/paper/world/worldgen/OptionallyFlatBedrockConditionSource$1VerticalGradientCondition.class","9dac99ec366d46aa6f6327bdcd818468ae24b4d5ea77cff942259cbe7fc328ac",
   "net/minecraft/world/level/levelgen/SurfaceRules$VerticalGradientConditionSource.class","92efd8125a5e6a2ed3443ef0c4b147c6ae530eebbb08cf07273ff7359743dd3a",
   "net/minecraft/world/level/levelgen/SurfaceRules$VerticalGradientConditionSource$1VerticalGradientCondition.class","802b9879c53b0ffd6a5f846cb0a4926c7a0f8559bfdc21000c2cfcf7ab909fc2"
 );
 static void verifyExactClasses(){
  ClassLoader loader=NoiseBasedChunkGenerator.class.getClassLoader();
  for(var e:CLASS_PINS.entrySet())try(var in=loader.getResourceAsStream(e.getKey())){
   require(in!=null&&RegistryFingerprint.sha(in.readAllBytes()).equals(e.getValue()),"native class resource changed "+e.getKey());
  }catch(java.io.IOException ex){throw new IllegalArgumentException("class pin unavailable",ex);}
 }
 /** Paper133's optional-flat-bedrock apply reads Level.paperConfig only.
  * Its non-flat branch is bytecode-equivalent to the native vertical gradient:
  * same anchor resolution, positional random factory, threshold and float draw.
  * Keep the original pinned registry, substitute only this local immutable rule.
  * No mutation of the native generator/settings and no Level passed to sampling. */
 private static SurfaceRules.RuleSource normalizeNonFlatBedrock(RegistryAccess regs,SurfaceRules.RuleSource source){
  var ops=RegistryOps.create(JsonOps.INSTANCE,regs);
  JsonElement original=SurfaceRules.RuleSource.CODEC.encodeStart(ops,source).getOrThrow();
  JsonElement copy=original.deepCopy();
  int[] converted={0};convertBedrock(copy,converted);
  require(converted[0]==1,"expected exactly one stock Overworld bedrock rule; got "+converted[0]);
  return SurfaceRules.RuleSource.CODEC.parse(ops,copy).getOrThrow();
 }
 private static void convertBedrock(JsonElement element,int[] converted){
  if(element.isJsonArray()){for(var child:element.getAsJsonArray())convertBedrock(child,converted);return;}
  if(!element.isJsonObject())return;
  JsonObject obj=element.getAsJsonObject();
  JsonElement type=obj.get("type");
  if(type!=null&&type.isJsonPrimitive()&&type.getAsString().equals("paper:optionally_flat_bedrock_condition_source")){
   require(obj.keySet().equals(Set.of("type","random_name","true_at_and_below","false_at_and_above","is_roof")),"unqualified Paper bedrock codec fields");
   require(obj.get("is_roof").isJsonPrimitive()&&!obj.get("is_roof").getAsBoolean(),"only Overworld floor rule expected");
   obj.remove("is_roof");obj.addProperty("type","minecraft:vertical_gradient");converted[0]++;
  }
  for(var child:obj.entrySet())convertBedrock(child.getValue(),converted);
 }
 /** The no-real-world LevelAccessor proxy is a fallible tripwire, not a world implementation. */
 private static StructureManager noStructures(long seed){
  LevelAccessor deny=(LevelAccessor)Proxy.newProxyInstance(LevelAccessor.class.getClassLoader(),new Class<?>[]{LevelAccessor.class},
   (proxy,method,args)->{throw new IllegalStateException("detached terrain attempted LevelAccessor."+method.getName());});
  return new StructureManager(deny,new WorldOptions(seed,false,false),null){
   @Override public List<StructureStart> startsForStructure(ChunkPos pos,Predicate<Structure> filter){return List.of();}
  };
 }
 /** Full exact publication evidence remains unchanged. */
 public Snapshot sample(int cx,int cz){return snapshot(generateDetachedProto(cx,cz,true));}
 /** Only the bounded internal profile projector obtains this newly allocated
  * virtual proto; no physical Level/chunk map and no retention outside call. */
 NativeSeedProfile.SurfaceChunk surfaceProfile(int cx,int cz,com.oniimediaworks.wwlboundary.AnalyticalTerrainSampler.Identity identity){
  return NativeSeedProfile.project(generateDetachedProto(cx,cz,true),identity,NativeSeedProfile.CARVERS_STAGE);
 }
 /** Preliminary site/layout evidence ONLY, before native carvers. Never used
  * by full snapshot/actual publication resolve path. */
 NativeSeedProfile.SurfaceChunk preliminarySurfaceProfile(int cx,int cz,com.oniimediaworks.wwlboundary.AnalyticalTerrainSampler.Identity identity){
  return newPreliminaryWorker().profile(cx,cz,identity);
 }
 PreliminaryWorker newPreliminaryWorker(){return new PreliminaryWorker(new PreliminaryClimate(generator,registries));}
 final class PreliminaryWorker {
  private final PreliminaryClimate climate;
  PreliminaryWorker(PreliminaryClimate climate){this.climate=climate;}
  NativeSeedProfile.SurfaceChunk profile(int cx,int cz,com.oniimediaworks.wwlboundary.AnalyticalTerrainSampler.Identity identity){
   climate.reset();
   try{return NativeSeedProfile.project(generateDetachedProto(cx,cz,false,climate.generator()),identity,NativeSeedProfile.SURFACE_STAGE);}
   finally{climate.reset();}
  }
  Snapshot exact(int cx,int cz){
   climate.reset();
   try{return snapshot(generateDetachedProto(cx,cz,true,climate.generator()));}
   finally{climate.reset();}
  }
  Snapshot exhaustive(int cx,int cz){
   climate.reset();
   try{return snapshot(generateDetachedProto(cx,cz,false,climate.generator()));}
   finally{climate.reset();}
  }
 }
 /** Exhaustive pre-carver comparison for hosted qualification only. */
 Snapshot preliminarySurfaceSnapshot(int cx,int cz){return newPreliminaryWorker().exhaustive(cx,cz);}
 /** Native noise-only height scout with one local RandomState for the
  * bounded scouting call, no native chunk or storage. */
 NativeSeedScout.HeightSource scoutHeightSource(){
  RandomState state=RandomState.create(generator.generatorSettings().value(),registries.lookupOrThrow(Registries.NOISE),seed);
  return (x,z)->new NativeSeedScout.Heights(
    generator.getBaseHeight(x,z,Heightmap.Types.WORLD_SURFACE_WG,height,state)-1,
    generator.getBaseHeight(x,z,Heightmap.Types.OCEAN_FLOOR_WG,height,state)-1);
 }
 private ProtoChunk generateDetachedProto(int cx,int cz,boolean includeCarvers){
  return generateDetachedProto(cx,cz,includeCarvers,generator);
 }
 private ProtoChunk generateDetachedProto(int cx,int cz,boolean includeCarvers,NoiseBasedChunkGenerator selected){
  // Caller must use bounded worker outside server tick. Paper133 futures use inline
  // Runnable.run executor. Fresh independent RandomState avoids mutable per-sample coupling.
  RandomState random=RandomState.create(selected.generatorSettings().value(),registries.lookupOrThrow(Registries.NOISE),seed);
  Registry<Biome> biomes=registries.registryOrThrow(Registries.BIOME);
  StructureManager structures=noStructures(seed);
  ChunkPos target=new ChunkPos(cx,cz);
  ProtoChunk proto=new ProtoChunk(target,UpgradeData.EMPTY,height,biomes,null);
  require(!proto.isOldNoiseGeneration()&&proto.getBelowZeroRetrogen()==null,"old-context not qualified");
  proto.setPersistedStatus(ChunkStatus.STRUCTURE_REFERENCES);
  require(selected.createBiomes(random,Blender.empty(),structures,proto).join()==proto,"native biome stage switched chunk");
  proto.setPersistedStatus(ChunkStatus.BIOMES);
  require(selected.fillFromNoise(Blender.empty(),random,structures,proto).join()==proto,"native noise stage switched chunk");
  proto.setPersistedStatus(ChunkStatus.NOISE);
  BiomeManager biomeManager=new BiomeManager(
    (qx,qy,qz)->selected.getBiomeSource().getNoiseBiome(qx,qy,qz,random.sampler()),
    BiomeManager.obfuscateSeed(seed));
  // Direct public overload: no WorldGenRegion; Level nullable. Any world-access
  // within an unsupported rule fails, not falls back to real world.
  // Exact NoiseBasedChunkGenerator.buildSurface overload delegates to this
  // public native function with its settings rule; use only our normalized copy.
  NoiseChunk noise=proto.getOrCreateNoiseChunk(c->{throw new IllegalStateException("target noise chunk missing");});
  random.surfaceSystem().buildSurface(random,biomeManager,biomes,selected.generatorSettings().value().useLegacyRandomSource(),
    new WorldGenerationContext(selected,height),proto,noise,detachedSurfaceRule);
  proto.setPersistedStatus(ChunkStatus.SURFACE);
  if(!includeCarvers)return proto; // Explicit PRE-CARVERS site-only survey.
  CarvingContext context=new CarvingContext(selected,registries,proto.getHeightAccessorForGeneration(),noise,random,detachedSurfaceRule,null);
  CarvingMask mask=proto.getOrCreateCarvingMask(Carving.AIR);
  WorldgenRandom rng=new WorldgenRandom(new LegacyRandomSource(0L));
  // Stock applyCarvers loops dx then dz [-8,8]; origin chunk is consulted only
  // for carverBiome cached from this deterministic supplier. Compute directly.
  for(int dx=-8;dx<=8;dx++)for(int dz=-8;dz<=8;dz++){
   ChunkPos origin=new ChunkPos(Math.addExact(cx,dx),Math.addExact(cz,dz));
   var biome=selected.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(origin.getMinBlockX()),0,QuartPos.fromBlock(origin.getMinBlockZ()),random.sampler());
   int carverIndex=0;
   for(var holder:selected.getBiomeGenerationSettings(biome).getCarvers(Carving.AIR)){
    ConfiguredWorldCarver<?> c=holder.value();
    Class<?> impl=c.worldCarver().getClass();
    require(impl==CaveWorldCarver.class||impl==CanyonWorldCarver.class,"unqualified native carver implementation "+impl);
    require(holder.unwrapKey().isPresent()&&holder.unwrapKey().orElseThrow().location().getNamespace().equals("minecraft"),"unqualified carver registry identity");
    rng.setLargeFeatureSeed(seed+carverIndex,origin.x,origin.z);
    if(c.isStartChunk(rng))c.carve(context,proto,biomeManager::getBiome,rng,noise.aquifer(),origin,mask);
    carverIndex++;
   }
  }
  // No generateFeatures, no light, stage promotion or chunk storage.
  return proto;
 }
 public record Snapshot(List<String> blocks,List<String> biomes,List<List<Integer>> postprocess,
                        List<Long> airCarvingMask,int blockTicks,int fluidTicks,int nativeBlockEntities,int nativeEntities) {}
 private static final ThreadLocal<Map<BlockState,String>> NAMES=ThreadLocal.withInitial(IdentityHashMap::new);
 static String name(BlockState b){return NAMES.get().computeIfAbsent(b,v->CraftBlockData.fromData(v).getAsString());}
 public static Snapshot snapshot(ProtoChunk p){
  var blocks=new ArrayList<String>(98304);var biomes=new ArrayList<String>(1536);
  ChunkPos c=p.getPos();for(int y=-64;y<=319;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++)
   blocks.add(name(p.getBlockState(c.getMinBlockX()+x,y,c.getMinBlockZ()+z)));
  for(int y=-16;y<=79;y++)for(int z=0;z<4;z++)for(int x=0;x<4;x++)
   biomes.add(p.getNoiseBiome(c.x*4+x,y,c.z*4+z).unwrapKey().orElseThrow().location().toString());
  var marks=new ArrayList<List<Integer>>();
  for(var values:p.getPostProcessing()){
   var row=new ArrayList<Integer>();
   if(values!=null)for(short v:values.toShortArray())row.add(Short.toUnsignedInt(v));
   marks.add(List.copyOf(row));
  }
  CarvingMask mask=p.getCarvingMask(Carving.AIR);
  var bits=mask==null?List.<Long>of():Arrays.stream(mask.toArray()).boxed().toList();
  // No feature stage entities expected. Exact API's ProtoChunk.getEntities() returns NBT tags.
  return new Snapshot(List.copyOf(blocks),List.copyOf(biomes),List.copyOf(marks),bits,p.getBlockTicks().count(),p.getFluidTicks().count(),p.getBlockEntityNbts().size()+p.getBlockEntities().size(),p.getEntities().size());
 }
 public record Comparison(int blockStates,int blockMismatch,int biomeQuarts,int biomeMismatch,
                          boolean postProcessExact,boolean carvingMaskExact,boolean tickCountsExact,boolean entityCountsExact) {
  public boolean pass(){return blockMismatch==0&&biomeMismatch==0&&postProcessExact&&carvingMaskExact&&tickCountsExact&&entityCountsExact;}
 }
 public static Comparison compare(Snapshot a,Snapshot b){
  require(a.blocks.size()==98304&&b.blocks.size()==98304&&a.biomes.size()==1536&&b.biomes.size()==1536,"incomplete snapshots");
  int bd=0,bi=0;for(int i=0;i<a.blocks.size();i++)if(!a.blocks.get(i).equals(b.blocks.get(i)))bd++;
  for(int i=0;i<a.biomes.size();i++)if(!a.biomes.get(i).equals(b.biomes.get(i)))bi++;
  return new Comparison(98304,bd,1536,bi,a.postprocess.equals(b.postprocess),a.airCarvingMask.equals(b.airCarvingMask),a.blockTicks==0&&b.blockTicks==0&&a.fluidTicks==0&&b.fluidTicks==0,a.nativeBlockEntities==0&&b.nativeBlockEntities==0&&a.nativeEntities==0&&b.nativeEntities==0);
 }
}
