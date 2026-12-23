package com.oniimediaworks.wwlboundary.detached;

import com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import com.mojang.serialization.JsonOps;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.feature.*;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.feature.stateproviders.*;
import net.minecraft.world.level.levelgen.feature.trunkplacers.StraightTrunkPlacer;
import net.minecraft.world.level.levelgen.feature.foliageplacers.SpruceFoliagePlacer;
import net.minecraft.world.level.levelgen.feature.featuresize.TwoLayersFeatureSize;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.util.RandomSource;
import net.minecraft.tags.BlockTags;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.block.data.CraftBlockData;
import java.lang.reflect.Proxy;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Predicate;

/** Exact stock configured spruce only. Capture native leaf tick intents but do
 * not authorize publication while no exact scheduled-effect replay exists.
 * No real Level, native chunk map, block entities, entities or tick scheduler. */
public final class VirtualSpruceTransaction {
 public static final String ID="minecraft:spruce";
 private static final Map<String,String> PINS=Map.ofEntries(
  Map.entry("net/minecraft/world/level/levelgen/feature/ConfiguredFeature.class","4e32a74272da7e62bbe9fe0b223aadae7789a82e3ac3feecd0e4e54cdcfc5a74"),
  Map.entry("net/minecraft/world/level/levelgen/feature/Feature.class","eb7e4dc4e11dd2b983edc26c70eacac84672646f3125db3d50cc53f0d8cf5394"),
  Map.entry("net/minecraft/world/level/levelgen/feature/TreeFeature.class","cd556a3e0f38d950beb5bb59a4fedc9e23ec9a73c514e51dffb76a3281fb3ad3"),
  Map.entry("net/minecraft/world/level/levelgen/feature/TreeFeature$1.class","8f96885f408f405bf30354715292be10c9752af230a712f2cb90ea72533bdf95"),
  Map.entry("net/minecraft/world/level/levelgen/feature/configurations/TreeConfiguration.class","0b99739337b6d3214c231e7cfba758b6cfb74c31f49138ba351328f4f6964658"),
  Map.entry("net/minecraft/world/level/levelgen/feature/configurations/TreeConfiguration$TreeConfigurationBuilder.class","5d6de4565ecdd80aedb5db98bdaf4bae3f37700a358c55f06f4d0ebadacc7106"),
  Map.entry("net/minecraft/world/level/levelgen/feature/trunkplacers/TrunkPlacer.class","2b3f1a1aa3062477894683e3aa532cfe1c2f7ad230a5a8cf9b82b28b6f15ba65"),
  Map.entry("net/minecraft/world/level/levelgen/feature/trunkplacers/StraightTrunkPlacer.class","6c117dd5ad103e14eeb83cbfe3180e82c15a9c122b2b4d051c35d486c7c773eb"),
  Map.entry("net/minecraft/world/level/levelgen/feature/foliageplacers/FoliagePlacer.class","32ea7d3b9c107825a7541ed24c37f5f0af5dc9d956193ab856825e51d26f8576"),
  Map.entry("net/minecraft/world/level/levelgen/feature/foliageplacers/SpruceFoliagePlacer.class","1ec13d3672517339372861c21e93b4402d02a72f1ace4dff247201916930f9a1"),
  Map.entry("net/minecraft/world/level/levelgen/feature/featuresize/FeatureSize.class","ea7d9eb8c6a135b93349faddb8fe603510cb5af6215b1324e12ae26e75751406"),
  Map.entry("net/minecraft/world/level/levelgen/feature/featuresize/TwoLayersFeatureSize.class","76dffcb3371261ee77a63bfc2bdf351be268a87d836ea0485246ff29249b24a7"),
  Map.entry("net/minecraft/world/level/levelgen/feature/stateproviders/SimpleStateProvider.class","546b647aebfc063d06e2adac978ee19624c924b08cac43f328c8b8ab5e896864"),
  Map.entry("net/minecraft/util/valueproviders/UniformInt.class","23f6256545bc6a25848ba492910bd482105de4d368986707012ca396c17d3950"),
  Map.entry("net/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplate.class","a40de0403303b420293e8e171c9e5b9a4abf81c145ef2d027a24e8c4174917b8"),
  Map.entry("net/minecraft/world/level/block/LeavesBlock.class","574e2c17ecf7dda311efb9a685f5290356f6bd938dfbb42f9fd1cd18c356c6de"),
  Map.entry("net/minecraft/world/level/block/SnowyDirtBlock.class","7278ff3e2c97060adf7cc96507f8e97631974befce8d48b8ba1d27e8c91bf370"));
 private final NoiseBasedChunkGenerator generator;
 private final ConfiguredFeature<?,?> feature;
 private final FeatureEffectCertificate certificate;
 public record TickIntent(Pos pos,String block,int delay){}
 public record Result(Optional<Candidate> completePreview,Optional<Candidate> publishable,List<TickIntent> ticks,int reads,int attemptedWrites,String reason){
  public Result{ticks=List.copyOf(ticks);}
 }
 private record Edit(BlockState before,BlockState after){}
 private static final class Rejected extends RuntimeException{Rejected(String s){super(s);}}
 VirtualSpruceTransaction(NoiseBasedChunkGenerator generator,RegistryAccess registry){
  this.generator=generator;
  for(var p:PINS.entrySet())try(InputStream in=NoiseBasedChunkGenerator.class.getClassLoader().getResourceAsStream(p.getKey())){
   if(in==null||!RegistryFingerprint.sha(in.readAllBytes()).equals(p.getValue()))throw new IllegalArgumentException("native tree class drift "+p.getKey());
  }catch(java.io.IOException e){throw new IllegalStateException(e);}
  var key=ResourceKey.create(Registries.CONFIGURED_FEATURE,ResourceLocation.parse(ID));
  var holder=registry.registryOrThrow(Registries.CONFIGURED_FEATURE).getHolderOrThrow(key);
  feature=holder.value();
  if(!holder.unwrapKey().orElseThrow().equals(key)||feature.feature()!=Feature.TREE||feature.feature().getClass()!=TreeFeature.class||
      !(feature.config() instanceof TreeConfiguration cfg)||cfg.getClass()!=TreeConfiguration.class)
   throw new IllegalArgumentException("configured spruce identity drift");
  // Exact TreeFeatures bootstrap recipe (verified bytecode), full codec equality
  // including dirt provider, no roots/decorators, flags and all size providers.
  var expected=new TreeConfiguration.TreeConfigurationBuilder(BlockStateProvider.simple(Blocks.SPRUCE_LOG),
   new StraightTrunkPlacer(5,2,1),BlockStateProvider.simple(Blocks.SPRUCE_LEAVES),
   new SpruceFoliagePlacer(UniformInt.of(2,3),UniformInt.of(0,2),UniformInt.of(1,2)),new TwoLayersFeatureSize(2,0,2)).ignoreVines().build();
  var ops=RegistryOps.create(JsonOps.INSTANCE,registry);
  var actualJson=TreeConfiguration.CODEC.encodeStart(ops,cfg).getOrThrow();
  var expectedJson=TreeConfiguration.CODEC.encodeStart(ops,expected).getOrThrow();
  if(!actualJson.equals(expectedJson)||cfg.rootPlacer.isPresent()||!cfg.decorators.isEmpty()||
     cfg.trunkProvider.getClass()!=SimpleStateProvider.class||cfg.foliageProvider.getClass()!=SimpleStateProvider.class||
     cfg.dirtProvider.getClass()!=SimpleStateProvider.class)throw new IllegalArgumentException("configured spruce recipe drift");
  String digest=sha(ID+":"+actualJson+":"+new TreeMap<>(PINS));
  certificate=new FeatureEffectCertificate(ID,digest,PINS,
   Set.of("getBlockState","getFluidState","isStateAtPosition","isFluidAtPosition","getMinBuildHeight","getMaxBuildHeight","ensureCanWrite","setBlock","scheduleTick"),
   Set.of(19,2),Set.of("BLOCK_STATE","SPRUCE_LEAF_TICK"),Set.of("BLOCK_STATE"),"fresh exact footprint only; old/unknown fail closed");
 }
 public FeatureEffectCertificate certificate(){return certificate;}
 private static String sha(String s){return RegistryFingerprint.sha(s.getBytes(StandardCharsets.UTF_8));}
 private static String name(BlockState b){return CraftBlockData.fromData(b).getAsString();}
 private static Pos pos(BlockPos b){return new Pos(b.getX(),b.getY(),b.getZ());}
 private static boolean inside(VirtualConfiguredFeature.Terrain t,Pos o,Pos p){
  return p.y()>=t.minY()&&p.y()<=t.maxY()&&p.y()>=o.y()-2&&p.y()<=o.y()+16&&Math.abs((long)p.x()-o.x())<=8&&Math.abs((long)p.z()-o.z())<=8;
 }
 private static BlockState decode(String s){
  if(s==null||!s.startsWith("minecraft:"))throw new Rejected("unavailable/nonvanilla state");
  var b=(CraftBlockData)Bukkit.createBlockData(s);if(!b.getAsString().equals(s)||b.getState().hasBlockEntity())throw new Rejected("unqualified read state");
  return b.getState();
 }
 @SuppressWarnings("unchecked")
 public Result transact(VirtualConfiguredFeature.Terrain terrain,Pos origin){
  String terrainPin=terrain.digest();if(!terrainPin.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("terrain identity");
  Map<Pos,Edit> edits=new LinkedHashMap<>();Map<Pos,BlockState> reads=new HashMap<>();Map<String,BlockState> palette=new HashMap<>();
  List<TickIntent> ticks=new ArrayList<>();int[] access={0},writes={0};
  java.util.function.Function<Pos,BlockState> read=p->{
   if(!inside(terrain,origin,p)||++access[0]>32768||terrain.owner(p)==Ownership.UNKNOWN)throw new Rejected("unavailable native read envelope");
   Edit old=edits.get(p);if(old!=null)return old.after();
   return reads.computeIfAbsent(p,k->{String s=terrain.state(k);if(s==null)throw new Rejected("missing exact state");return palette.computeIfAbsent(s,VirtualSpruceTransaction::decode);});
  };
  Pos base=new Pos(origin.x(),origin.y()-1,origin.z());
  WorldGenLevel virtual=(WorldGenLevel)Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),new Class<?>[]{WorldGenLevel.class},(proxy,m,args)->{
   switch(m.getName()){
    case "getBlockState":return read.apply(pos((BlockPos)args[0]));
    case "getFluidState":return read.apply(pos((BlockPos)args[0])).getFluidState();
    case "isStateAtPosition":return ((Predicate<BlockState>)args[1]).test(read.apply(pos((BlockPos)args[0])));
    case "isFluidAtPosition":return ((Predicate<net.minecraft.world.level.material.FluidState>)args[1]).test(read.apply(pos((BlockPos)args[0])).getFluidState());
    case "getMinBuildHeight":return terrain.minY();
    case "getMaxBuildHeight":return terrain.maxY()+1;
    case "ensureCanWrite":{
     Pos p=pos((BlockPos)args[0]);return inside(terrain,origin,p)&&terrain.owner(p)==Ownership.AVAILABLE;
    }
    case "setBlock":{
     if(args.length!=3||!(args[1] instanceof BlockState after)||!certificate.allowedWriteFlags().contains((Integer)args[2]))throw new Rejected("unknown native write flags/overload");
     Pos p=pos((BlockPos)args[0]);int flags=(int)args[2];
     if(!inside(terrain,origin,p)||terrain.owner(p)!=Ownership.AVAILABLE||++writes[0]>8192||after.hasBlockEntity())throw new Rejected("nonvirgin/bounded write");
     var now=read.apply(p);var prev=edits.get(p);var before=prev==null?now:prev.before;
     boolean rootDirt=p.equals(base)&&before.is(BlockTags.DIRT)&&after.is(Blocks.DIRT);
     boolean spruce=(after.is(Blocks.SPRUCE_LOG)||after.is(Blocks.SPRUCE_LEAVES))&&before.isAir();
     // Shape repair may only refine previously staged native leaf state, no
     // foreign boundary shape writes or substrate replacement beyond root.
     if((!rootDirt&&!spruce)||(flags==2&&(prev==null||!now.is(Blocks.SPRUCE_LEAVES)||!after.is(Blocks.SPRUCE_LEAVES)))||before.hasBlockEntity())
      throw new Rejected("unqualified replacement/shape effect");
     edits.put(p,new Edit(before,after));return true;
    }
    case "scheduleTick":{
     if(args.length!=3||args[1]!=Blocks.SPRUCE_LEAVES||!Integer.valueOf(1).equals(args[2]))throw new Rejected("unknown scheduled effect");
     Pos p=pos((BlockPos)args[0]);
     if(!inside(terrain,origin,p)||terrain.owner(p)!=Ownership.AVAILABLE||ticks.size()>=8192||
        !edits.containsKey(p)||!read.apply(p).is(Blocks.SPRUCE_LEAVES))throw new Rejected("foreign leaf tick");
     ticks.add(new TickIntent(p,"minecraft:spruce_leaves",1));return null;
    }
    default:throw new Rejected("unqualified native API "+m.getName());
   }
  });
  try{
   if(terrain.owner(origin)!=Ownership.AVAILABLE||terrain.owner(base)!=Ownership.AVAILABLE||!read.apply(base).is(BlockTags.DIRT))
    throw new Rejected("root support/ownership");
   long seed=ByteBuffer.wrap(HexFormat.of().parseHex(sha("wwl-configured-tree/v1:"+terrain.seed()+":"+ID+":"+origin))).getLong();
   if(!feature.place(virtual,generator,RandomSource.create(seed),new BlockPos(origin.x(),origin.y(),origin.z())))throw new Rejected("native tree declined");
   if(edits.isEmpty()||!terrainPin.equals(terrain.digest())||!edits.containsKey(origin)||!edits.get(origin).after.is(Blocks.SPRUCE_LOG))throw new Rejected("missing exact tree root/input");
   Map<Pos,String> footprint=new HashMap<>();
   for(var e:edits.entrySet()){
    if(terrain.owner(e.getKey())!=Ownership.AVAILABLE||!e.getValue().before.equals(decode(terrain.state(e.getKey()))))
     throw new Rejected("tree preimage/owner drift");
    if(!e.getValue().after.equals(e.getValue().before))footprint.put(e.getKey(),name(e.getValue().after));
   }
   if(footprint.isEmpty())throw new Rejected("empty tree footprint");
   Candidate c=new Candidate(ID+":"+certificate.configDigest()+":"+origin,origin,footprint);
   Set<String> effects=ticks.isEmpty()?Set.of("BLOCK_STATE"):Set.of("BLOCK_STATE","SPRUCE_LEAF_TICK");
   Optional<Candidate> admitted=certificate.admits(effects)?Optional.of(c):Optional.empty();
   return new Result(Optional.of(c),admitted,ticks,reads.size(),writes[0],admitted.isPresent()?"qualified block-only result":"native leaf tick replay unqualified; preview only");
  }catch(Rejected e){return new Result(Optional.empty(),Optional.empty(),ticks,reads.size(),writes[0],e.getMessage());}
 }
}
