package com.oniimediaworks.wwl.youerprobe;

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
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.carver.*;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GenerationStep.Carving;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import java.util.*;
import java.util.function.Predicate;
import java.lang.reflect.Proxy;

/** Exact hosted Youer/NeoForge stock vanilla overworld terrain before FEATURES.
 * No real Level/ServerLevel/ChunkMap passed or opened by sampler. Source-only.
 */
public final class YouerDetachedTerrain {
 public static final String STAGE="CARVERS_COMPLETE_PRE_FEATURES";
 private final NoiseBasedChunkGenerator generator;
 private final RegistryAccess registries;
 private final long seed;
 private final String fingerprint;
 private final SurfaceRules.RuleSource detachedSurfaceRule;
 private final LevelHeightAccessor height=LevelHeightAccessor.create(-64,384);

 public YouerDetachedTerrain(NoiseBasedChunkGenerator generator,RegistryAccess registries,long actualWorldSeed,
                        boolean generateStructures,boolean bonusChest) {
  this.generator=Objects.requireNonNull(generator);this.registries=Objects.requireNonNull(registries);seed=actualWorldSeed;
  require(!generateStructures&&!bonusChest,"structures/bonus chest not qualified");

  require(generator.getClass()==NoiseBasedChunkGenerator.class&&generator.stable(NoiseGeneratorSettings.OVERWORLD),"not stock overworld noise generator");
  require(OverworldPolicy.selected(generator)&&OverworldPolicy.selectedBiomeSource(generator.getBiomeSource()),"not stock overworld biome preset");
  require(generator.getMinY()==-64&&generator.getGenDepth()==384,"unexpected height");
  fingerprint=Objects.requireNonNull(OverworldPolicy.digest);
  detachedSurfaceRule=generator.generatorSettings().value().surfaceRule();
 }
 public String fingerprint(){return fingerprint;}
 public long seed(){return seed;}
 private static void require(boolean c,String reason){if(!c)throw new IllegalArgumentException(reason);}
 /** Real primary stem metadata, not a real Level/ServerLevel/chunk source.
  * NeoForge mods may inspect dimension semantics while worldgen runs detached.
  * Only exact immutable metadata and pure height predicates are admitted. */
 private LevelAccessor detachedMetadata(){
  var stem=registries.registryOrThrow(Registries.LEVEL_STEM).getOrThrow(LevelStem.OVERWORLD);
  var type=stem.type();
  return (LevelAccessor)Proxy.newProxyInstance(LevelAccessor.class.getClassLoader(),new Class<?>[]{LevelAccessor.class},(proxy,method,args)->{
   String name=method.getName();int n=method.getParameterCount();
   if(n==0)return switch(name){
    case "dimensionType" -> type.value();
    case "dimensionTypeRegistration" -> type;
    case "registryAccess" -> registries;
    case "dimension" -> Level.OVERWORLD;
    case "getSeed" -> seed;
    case "isClientSide" -> false;
    case "getMinBuildHeight" -> height.getMinBuildHeight();
    case "getMaxBuildHeight" -> height.getMaxBuildHeight();
    case "getHeight" -> height.getHeight();
    case "getMinSection" -> height.getMinSection();
    case "getMaxSection" -> height.getMaxSection();
    case "getSectionsCount" -> height.getSectionsCount();
    default -> throw new IllegalStateException("detached terrain attempted LevelAccessor."+name);
   };
   if(n==1&&name.equals("isOutsideBuildHeight")){
    if(args[0] instanceof BlockPos pos)return height.isOutsideBuildHeight(pos);
    if(args[0] instanceof Integer y)return height.isOutsideBuildHeight(y);
   }
   throw new IllegalStateException("detached terrain attempted LevelAccessor."+name);
  });
 }
 private StructureManager noStructures(long seed){
  LevelAccessor metadata=detachedMetadata();
  // Exact dimension access observed in installed full modpack; independent
  // check using actual registry and same metadata proxy as structure manager.
  require(metadata.dimensionType()==registries.registryOrThrow(Registries.LEVEL_STEM).getOrThrow(LevelStem.OVERWORLD).type().value(),"detached primary dimension metadata mismatch");
  return new StructureManager(metadata,new WorldOptions(seed,false,false),null){
   @Override public List<StructureStart> startsForStructure(ChunkPos pos,Predicate<Structure> filter){return List.of();}
  };
 }
 private final Map<Long,List<Holder<Biome>>> biomeQuarts=new LinkedHashMap<>(128,.75f,true);
 private synchronized Holder<Biome> exactBiomeQuart(int qx,int qy,int qz,ProtoChunk current,RandomState random,StructureManager structures,Registry<Biome> biomes){
  int cx=Math.floorDiv(qx,4),cz=Math.floorDiv(qz,4),y=Math.max(-16,Math.min(79,qy));
  if(current.getPos().x==cx&&current.getPos().z==cz)return current.getNoiseBiome(qx,y,qz);
  long key=ChunkPos.asLong(cx,cz);
  List<Holder<Biome>> values=biomeQuarts.get(key);
  if(values==null){
   var proto=new ProtoChunk(new ChunkPos(cx,cz),UpgradeData.EMPTY,height,biomes,null);
   proto.setPersistedStatus(ChunkStatus.STRUCTURE_REFERENCES);
   require(generator.createBiomes(random,Blender.empty(),structures,proto).join()==proto,"neighbor biome stage switched chunk");
   proto.setPersistedStatus(ChunkStatus.BIOMES);
   var rows=new ArrayList<Holder<Biome>>(1536);
   for(int yy=-16;yy<=79;yy++)for(int z=0;z<4;z++)for(int x=0;x<4;x++)rows.add(proto.getNoiseBiome(cx*4+x,yy,cz*4+z));
   values=List.copyOf(rows);biomeQuarts.put(key,values);while(biomeQuarts.size()>96)biomeQuarts.remove(biomeQuarts.keySet().iterator().next());
  }
  return values.get(((y+16)*4+Math.floorMod(qz,4))*4+Math.floorMod(qx,4));
 }
 public Snapshot sample(int cx,int cz){return snapshot(generateDetachedProto(cx,cz,true));}
 ProtoChunk surveyProto(int cx,int cz,boolean carvers){return generateDetachedProto(cx,cz,carvers);}
 YouerSeedScout.HeightSource scoutHeightSource(){
  RandomState state=RandomState.create(generator.generatorSettings().value(),registries.lookupOrThrow(Registries.NOISE),seed);
  return (x,z)->new YouerSeedScout.Heights(generator.getBaseHeight(x,z,Heightmap.Types.WORLD_SURFACE_WG,height,state)-1,
   generator.getBaseHeight(x,z,Heightmap.Types.OCEAN_FLOOR_WG,height,state)-1);
 }
 private ProtoChunk generateDetachedProto(int cx,int cz,boolean includeCarvers){
  // Only bounded hosted preflight; no existing storage or real chunk reads.
  // Fresh independent RandomState avoids mutable per-sample coupling.
  RandomState random=RandomState.create(generator.generatorSettings().value(),registries.lookupOrThrow(Registries.NOISE),seed);
  Registry<Biome> biomes=registries.registryOrThrow(Registries.BIOME);
  StructureManager structures=noStructures(seed);
  ChunkPos target=new ChunkPos(cx,cz);
  ProtoChunk proto=new ProtoChunk(target,UpgradeData.EMPTY,height,biomes,null);
  require(!proto.isOldNoiseGeneration()&&proto.getBelowZeroRetrogen()==null,"old-context not qualified");
  proto.setPersistedStatus(ChunkStatus.STRUCTURE_REFERENCES);
  require(generator.createBiomes(random,Blender.empty(),structures,proto).join()==proto,"native biome stage switched chunk");
  proto.setPersistedStatus(ChunkStatus.BIOMES);
  require(generator.fillFromNoise(Blender.empty(),random,structures,proto).join()==proto,"native noise stage switched chunk");
  proto.setPersistedStatus(ChunkStatus.NOISE);
  BiomeManager biomeManager=new BiomeManager(
    (qx,qy,qz)->exactBiomeQuart(qx,qy,qz,proto,random,structures,biomes),
    BiomeManager.obfuscateSeed(seed));
  // Direct public overload: no WorldGenRegion; Level nullable. Any world-access
  // within an unsupported rule fails, not falls back to real world.
  // Exact NoiseBasedChunkGenerator.buildSurface overload delegates to this
  // public stock native function with its exact registry-bound surface rule.
  NoiseChunk noise=proto.getOrCreateNoiseChunk(c->{throw new IllegalStateException("target noise chunk missing");});
  random.surfaceSystem().buildSurface(random,biomeManager,biomes,generator.generatorSettings().value().useLegacyRandomSource(),
    new WorldGenerationContext(generator,height),proto,noise,detachedSurfaceRule);
  proto.setPersistedStatus(ChunkStatus.SURFACE);
  if(!includeCarvers)return proto;
  CarvingContext context=new CarvingContext(generator,registries,proto.getHeightAccessorForGeneration(),noise,random,detachedSurfaceRule);
  CarvingMask mask=proto.getOrCreateCarvingMask(Carving.AIR);
  WorldgenRandom rng=new WorldgenRandom(new LegacyRandomSource(0L));
  // Stock applyCarvers loops dx then dz [-8,8]; origin chunk is consulted only
  // for carverBiome cached from this deterministic supplier. Compute directly.
  for(int dx=-8;dx<=8;dx++)for(int dz=-8;dz<=8;dz++){
   ChunkPos origin=new ChunkPos(Math.addExact(cx,dx),Math.addExact(cz,dz));
   var biome=generator.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(origin.getMinBlockX()),0,QuartPos.fromBlock(origin.getMinBlockZ()),random.sampler());
   int carverIndex=0;
   for(var holder:generator.getBiomeGenerationSettings(biome).getCarvers(Carving.AIR)){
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
 private static final ThreadLocal<Map<BlockState,String>> STATE_NAMES=ThreadLocal.withInitial(IdentityHashMap::new);
 public static Snapshot snapshot(ProtoChunk p){
  Map<BlockState,String> names=STATE_NAMES.get();
  var blocks=new ArrayList<String>(98304);var biomes=new ArrayList<String>(1536);
  ChunkPos c=p.getPos();BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();for(int y=-64;y<=319;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++)
   blocks.add(names.computeIfAbsent(p.getBlockState(pos.set(c.getMinBlockX()+x,y,c.getMinBlockZ()+z)),BlockStateParser::serialize));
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

