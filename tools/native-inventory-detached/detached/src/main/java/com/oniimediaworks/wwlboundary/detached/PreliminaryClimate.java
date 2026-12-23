package com.oniimediaworks.wwlboundary.detached;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import java.lang.reflect.Field;
import java.io.InputStream;
import java.util.*;

/** Private exact vanilla biome parameter index for preliminary worker.
 * Native RTree.lastResult is ThreadLocal and can resolve equal-distance ties
 * based on previous lookup. Canonical cold-per-chunk reset on PRIVATE cloned
 * index avoids worker-assignment/order influence without mutating stock index.
 */
final class PreliminaryClimate {
 static final String POLICY="paper133-private-rTree-cold-per-chunk/v1";
 private static final Map<String,String> PINS=Map.of(
  "net/minecraft/world/level/biome/Climate$ParameterList.class","6753e9e47dee1cef5d8714580e8b80941fff7ec65e86907499b3f993e819dbea",
  "net/minecraft/world/level/biome/Climate$RTree.class","48ce30cce852d9eb39cda67c514fefc3892d1f89ce44b196ce48c71c635f428a",
  "net/minecraft/world/level/biome/Climate$RTree$SubTree.class","aec7aebcb4e4a064d506bda18486f60cc84cd06b8e5222e282457ec6205eb4c3",
  "net/minecraft/world/level/biome/MultiNoiseBiomeSource.class","9e6973464ed9d4c3b27457dce202f68be63ad1875c6f96e396d15aca32d4e3e3",
  "net/minecraft/world/level/biome/MultiNoiseBiomeSourceParameterList.class","36a276f5b26e1ad49914f64a196ec5e0f86e39fb2f92caebd526020745e8b734");
 private final Thread owner=Thread.currentThread();
 private final ThreadLocal<?> last;
 private final NoiseBasedChunkGenerator generator;
 PreliminaryClimate(NoiseBasedChunkGenerator stock,RegistryAccess registry){
  for(var e:PINS.entrySet())try(InputStream in=NoiseBasedChunkGenerator.class.getClassLoader().getResourceAsStream(e.getKey())){
   if(in==null||!RegistryFingerprint.sha(in.readAllBytes()).equals(e.getValue()))throw new IllegalArgumentException("native climate index drift "+e.getKey());
  }catch(java.io.IOException ex){throw new IllegalStateException(ex);}
  if(!(stock.getBiomeSource() instanceof MultiNoiseBiomeSource src)||!src.stable(MultiNoiseBiomeSourceParameterLists.OVERWORLD))
   throw new IllegalArgumentException("stock overworld biome preset required");
  var original=registry.registryOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD).parameters();
  // Preserve exact native immutable parameter points, order and biome holders;
  // allocate entirely independent RTree/index and generator lazy suppliers.
  var privateParameters=new Climate.ParameterList<>(List.copyOf(original.values()));
  var privateBiomes=MultiNoiseBiomeSource.createFromList(privateParameters);
  generator=new NoiseBasedChunkGenerator(privateBiomes,stock.generatorSettings());
  try{
   Field index=Climate.ParameterList.class.getDeclaredField("index");index.setAccessible(true);
   Object privateIndex=index.get(privateParameters),originalIndex=index.get(original);
   if(privateIndex==null||privateIndex==originalIndex)throw new IllegalStateException("shared climate index");
   Field previous=privateIndex.getClass().getDeclaredField("lastResult");previous.setAccessible(true);
   Object threadLocal=previous.get(privateIndex);
   if(!(threadLocal instanceof ThreadLocal<?> value))throw new IllegalStateException("unexpected climate cache");
   last=value;
  }catch(ReflectiveOperationException e){throw new IllegalStateException("unqualified climate history reset",e);}
 }
 NoiseBasedChunkGenerator generator(){check();return generator;}
 void reset(){check();last.remove();}
 private void check(){if(Thread.currentThread()!=owner)throw new IllegalStateException("preliminary native generator escaped worker");}
}
