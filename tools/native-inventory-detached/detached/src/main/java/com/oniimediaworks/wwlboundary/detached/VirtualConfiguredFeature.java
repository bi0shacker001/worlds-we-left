package com.oniimediaworks.wwlboundary.detached;

import com.oniimediaworks.wwlboundary.RegionalFeaturePlanner;
import com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HugeMushroomBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.feature.*;
import net.minecraft.world.level.levelgen.feature.configurations.HugeMushroomFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.stateproviders.SimpleStateProvider;
import net.minecraft.util.RandomSource;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.block.data.CraftBlockData;
import java.lang.reflect.Proxy;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Exact registered vanilla configured huge red mushroom only. Not PlacedFeature,
 * not native biome-distribution scheduling, not a mod API. No physical world.
 * Whole native callback runs into an immutable-reads, local read-your-writes buffer;
 * candidate is returned only after all reads/writes/ownership are qualified.
 */
public final class VirtualConfiguredFeature {
 public static final String ID="minecraft:huge_red_mushroom";
 private static final String PREFIX="net/minecraft/world/level/levelgen/feature/";
 private static final Map<String,String> PINS=Map.of(
  "ConfiguredFeature.class","4e32a74272da7e62bbe9fe0b223aadae7789a82e3ac3feecd0e4e54cdcfc5a74",
  "Feature.class","eb7e4dc4e11dd2b983edc26c70eacac84672646f3125db3d50cc53f0d8cf5394",
  "AbstractHugeMushroomFeature.class","7c06c7ab6b67866144e66229469583b913d1a2df2471508c0412dbb6aab49315",
  "HugeRedMushroomFeature.class","0c15fd82d88574b5632982dfd610e88c5ee2fc32fb8bc0afa772c3e63307c015",
  "configurations/HugeMushroomFeatureConfiguration.class","33fe71c7162c67ae19d849cfccc1f1d7292c13cf47a2c1634ff63c84dcca9910",
  "stateproviders/SimpleStateProvider.class","546b647aebfc063d06e2adac978ee19624c924b08cac43f328c8b8ab5e896864");
 public interface Terrain {
  String digest();long seed();int minY();int maxY();
  String state(Pos p);Ownership owner(Pos p);
 }
 public record Result(Optional<Candidate> candidate,int reads,int attemptedWrites,String reason,String configDigest){}
 private record Edit(BlockState before,BlockState after){}
 private static final class Rejected extends RuntimeException{Rejected(String reason){super(reason);}}
 private final NoiseBasedChunkGenerator generator;
 private final ConfiguredFeature<?,?> feature;
 private final String configDigest;
 VirtualConfiguredFeature(NoiseBasedChunkGenerator generator,RegistryAccess registry){
  this.generator=Objects.requireNonNull(generator);verifyPins();
  ResourceKey<ConfiguredFeature<?,?>> key=ResourceKey.create(Registries.CONFIGURED_FEATURE,ResourceLocation.parse(ID));
  var holder=registry.registryOrThrow(Registries.CONFIGURED_FEATURE).getHolderOrThrow(key);
  if(!holder.unwrapKey().orElseThrow().equals(key))throw new IllegalArgumentException("feature key identity");
  feature=holder.value();
  if(feature.feature()!=Feature.HUGE_RED_MUSHROOM||feature.feature().getClass()!=HugeRedMushroomFeature.class||
     feature.config().getClass()!=HugeMushroomFeatureConfiguration.class)throw new IllegalArgumentException("unqualified configured feature");
  var cfg=(HugeMushroomFeatureConfiguration)feature.config();
  if(cfg.foliageRadius!=2||cfg.capProvider.getClass()!=SimpleStateProvider.class||cfg.stemProvider.getClass()!=SimpleStateProvider.class)
   throw new IllegalArgumentException("configured feature provider/radius drift");
  // Exact vanilla TreeFeatures bootstrap state semantics: cap down=false,
  // stem up/down=false, all other defaults. Simple providers are constant.
  BlockState cap=Blocks.RED_MUSHROOM_BLOCK.defaultBlockState().setValue(HugeMushroomBlock.DOWN,false);
  BlockState stem=Blocks.MUSHROOM_STEM.defaultBlockState().setValue(HugeMushroomBlock.UP,false).setValue(HugeMushroomBlock.DOWN,false);
  if(!cfg.capProvider.getState(RandomSource.create(0),BlockPos.ZERO).equals(cap)||
     !cfg.stemProvider.getState(RandomSource.create(0),BlockPos.ZERO).equals(stem))throw new IllegalArgumentException("configured feature constant-state drift");
  configDigest=sha(ID+"|radius=2|"+state(cap)+"|"+state(stem)+"|"+new TreeMap<>(PINS));
 }
 public String configDigest(){return configDigest;}
 public FeatureEffectCertificate certificate(){return new FeatureEffectCertificate(ID,configDigest,PINS,Set.of("getBlockState","getMinBuildHeight","getMaxBuildHeight","ensureCanWrite","setBlock"),Set.of(3),Set.of("BLOCK_STATE"),Set.of("BLOCK_STATE"),"fresh exact footprint only; old/unknown fail closed");}
 static void verifyPins(){
  for(var pin:PINS.entrySet())try(InputStream in=NoiseBasedChunkGenerator.class.getClassLoader().getResourceAsStream(PREFIX+pin.getKey())){
   if(in==null||!RegistryFingerprint.sha(in.readAllBytes()).equals(pin.getValue()))throw new IllegalArgumentException("native configured feature class drift "+pin.getKey());
  }catch(java.io.IOException ex){throw new IllegalStateException(ex);}
 }
 private static String state(BlockState s){return CraftBlockData.fromData(s).getAsString();}
 private static BlockState decode(String s){
  if(s==null||!s.startsWith("minecraft:"))throw new Rejected("unknown/nonvanilla terrain evidence");
  var d=(CraftBlockData)Bukkit.createBlockData(s);
  if(!d.getAsString().equals(s)||d.getState().hasBlockEntity())throw new Rejected("unqualified read state");
  return d.getState();
 }
 private static String sha(String s){return RegistryFingerprint.sha(s.getBytes(StandardCharsets.UTF_8));}
 private static Pos pos(BlockPos p){return new Pos(p.getX(),p.getY(),p.getZ());}
 private static long originSeed(long seed,Pos p){
  byte[] b=HexFormat.of().parseHex(sha("wwl-registered-feature/v1|"+seed+"|"+ID+"|"+p.x()+","+p.y()+","+p.z()));
  return ByteBuffer.wrap(b).getLong();
 }
 private static boolean local(Pos origin,Pos p,Terrain t){
  return Math.abs((long)p.x()-origin.x())<=3&&Math.abs((long)p.z()-origin.z())<=3&&p.y()>=t.minY()&&p.y()<=t.maxY()&&p.y()>=origin.y()-1&&p.y()<=origin.y()+18;
 }
 public Result transact(Terrain terrain,Pos origin){
  Objects.requireNonNull(terrain);Objects.requireNonNull(origin);
  String terrainPin=terrain.digest();
  if(!terrainPin.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("missing exact terrain pin");
  Map<Pos,Edit> edits=new LinkedHashMap<>();Map<Pos,BlockState> reads=new HashMap<>();
  Map<String,BlockState> decoded=new HashMap<>();int[] accesses={0},attempted={0};
  java.util.function.Function<Pos,BlockState> read=p->{
   if(!local(origin,p,terrain)||++accesses[0]>8192)throw new Rejected("read outside exact footprint envelope");
   Ownership o=terrain.owner(p);if(o==Ownership.UNKNOWN)throw new Rejected("unknown terrain ownership");
   Edit e=edits.get(p);if(e!=null)return e.after();
   return reads.computeIfAbsent(p,k->{String s=terrain.state(k);if(s==null)throw new Rejected("unavailable terrain state");
      return decoded.computeIfAbsent(s,VirtualConfiguredFeature::decode);});
  };
  WorldGenLevel virtual=(WorldGenLevel)Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),new Class<?>[]{WorldGenLevel.class},(proxy,m,args)->{
   switch(m.getName()){
    case "getBlockState": {if(args.length!=1||!(args[0] instanceof BlockPos p))throw new Rejected("unqualified read overload");return read.apply(pos(p));}
    case "getMinBuildHeight": return terrain.minY();
    case "getMaxBuildHeight": return terrain.maxY()+1;
    case "ensureCanWrite": {
     Pos p=pos((BlockPos)args[0]);return local(origin,p,terrain)&&terrain.owner(p)==Ownership.AVAILABLE;
    }
    case "setBlock": {
     if(args.length!=3||!(args[0] instanceof BlockPos p)||!(args[1] instanceof BlockState after)||!Integer.valueOf(3).equals(args[2]))throw new Rejected("unknown native write overload/flags");
     Pos target=pos(p);
     if(!local(origin,target,terrain)||terrain.owner(target)!=Ownership.AVAILABLE||++attempted[0]>4096)throw new Rejected("write outside virgin ownership");
     BlockState now=read.apply(target);Edit previous=edits.get(target);BlockState before=previous==null?now:previous.before();
     if(!before.isAir()||before.hasBlockEntity()||after.hasBlockEntity()||(!after.is(Blocks.RED_MUSHROOM_BLOCK)&&!after.is(Blocks.MUSHROOM_STEM)))
      throw new Rejected("unqualified replacement/effect");
     edits.put(target,new Edit(before,after));return true;
    }
    default:throw new Rejected("unqualified native API "+m.getName());
   }
  });
  try{
   if(terrain.owner(origin)!=Ownership.AVAILABLE)throw new Rejected("origin not virgin");
   boolean ok=feature.place(virtual,generator,RandomSource.create(originSeed(terrain.seed(),origin)),new BlockPos(origin.x(),origin.y(),origin.z()));
   if(!ok||edits.isEmpty())throw new Rejected("native placement declined");
   if(!terrainPin.equals(terrain.digest()))throw new Rejected("terrain identity drift");
   Map<Pos,String> footprint=new HashMap<>();
   for(var e:edits.entrySet()){
    if(terrain.owner(e.getKey())!=Ownership.AVAILABLE||!e.getValue().before().equals(decode(terrain.state(e.getKey()))))
     throw new Rejected("preimage/ownership changed");
    footprint.put(e.getKey(),state(e.getValue().after()));
   }
   // Whole recipe-specific 26-neighbor touching native cap+stem with root in exact native stem.
   if(!edits.containsKey(origin)||!edits.get(origin).after().is(Blocks.MUSHROOM_STEM))throw new Rejected("missing root");
   Set<Pos> connected=new HashSet<>();ArrayDeque<Pos> queue=new ArrayDeque<>();connected.add(origin);queue.add(origin);
   while(!queue.isEmpty()){Pos p=queue.remove();for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++){if(dx==0&&dy==0&&dz==0)continue;Pos n=new Pos(p.x()+dx,p.y()+dy,p.z()+dz);if(footprint.containsKey(n)&&connected.add(n))queue.add(n);}}
   if(!connected.equals(footprint.keySet()))throw new Rejected("native complete footprint disconnected");
   Candidate c=new Candidate(ID+"|"+configDigest+"|"+origin,origin,footprint);
   return new Result(Optional.of(c),reads.size(),attempted[0],"accepted",configDigest);
  }catch(Rejected rejection){return new Result(Optional.empty(),reads.size(),attempted[0],rejection.getMessage(),configDigest);}
 }
}
