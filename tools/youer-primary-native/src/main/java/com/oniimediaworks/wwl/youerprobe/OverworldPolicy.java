package com.oniimediaworks.wwl.youerprobe;

import com.google.gson.*;
import com.mojang.datafixers.util.Pair;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.carver.ConfiguredWorldCarver;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import com.oniimediaworks.wwl.youerprobe.mixin.GeneratorSettingsAccess;
import static com.oniimediaworks.wwl.youerprobe.YouerCityEngine.need;

/** Each primary generator owns a separate feature schedule and vanilla climate
 * table. No biome registry, source in other dimensions or mod config is edited. */
public final class OverworldPolicy {
 private OverworldPolicy(){}
 static volatile ChunkGenerator target;
 static volatile MultiNoiseBiomeSource primary;
 static volatile Climate.ParameterList<Holder<Biome>> table;
 static volatile Map<ResourceKey<Biome>,BiomeGenerationSettings> schedules=Map.of();
 static volatile String digest;
 static volatile JsonObject rules;
 static final class VanillaTable {
  Climate.ParameterList<Holder<Biome>> build(Registry<Biome> registry){
   var rows=new ArrayList<Pair<Climate.ParameterPoint,Holder<Biome>>>();
   ((com.oniimediaworks.wwl.youerprobe.mixin.OverworldTableAccess)(Object)new OverworldBiomeBuilder()).wwl$addBiomes(p->rows.add(Pair.of(p.getFirst(),registry.getHolderOrThrow(p.getSecond()))));
   return new Climate.ParameterList<>(List.copyOf(rows));
  }
 }
 public static boolean selected(Object generator){return generator==target&&target!=null;}
 public static boolean selectedBiomeSource(Object source){return source==primary&&primary!=null;}
 public static Holder<Biome> lookup(int x,int y,int z,Climate.Sampler sampler){
  return table.findValue(sampler.sample(x,y,z));
 }
 private static String vanilla(Holder<?> h){
  var key=h.unwrapKey().orElseThrow().location();need(key.getNamespace().equals("minecraft"),"expected native registry identity "+key);return key.toString();
 }
 private static JsonObject describe(Holder<Biome> b){
  var original=b.value().modifiableBiomeInfo().getOriginalBiomeInfo().generationSettings();
  JsonObject doc=new JsonObject();
  var carvers=new JsonArray();
  for(var c:original.getCarvers(GenerationStep.Carving.AIR))carvers.add(vanilla(c));
  doc.add("air_carvers",carvers);
  var all=new JsonArray();
  for(var stage:original.features()){
   var entries=new JsonArray();
   for(var f:stage)entries.add(vanilla(f));
   all.add(entries);
  }
  doc.add("features",all);return doc;
 }
 private static <T> Holder<T> exact(Registry<T> reg,JsonElement key){
  var id=ResourceLocation.parse(key.getAsString());need(id.getNamespace().equals("minecraft"),"unapproved integration "+id);
  return reg.getHolderOrThrow(ResourceKey.create(reg.key(),id));
 }
 private static BiomeGenerationSettings fromRules(Registry<ConfiguredWorldCarver<?>> carvers,Registry<PlacedFeature> features,JsonObject rules){
  var config=new BiomeGenerationSettings.PlainBuilder();
  for(var c:rules.getAsJsonArray("air_carvers"))config.addCarver(GenerationStep.Carving.AIR,exact(carvers,c));
  int i=0;
  for(var stage:rules.getAsJsonArray("features")){
   for(var key:stage.getAsJsonArray())config.addFeature(i,exact(features,key));
   i++;
  }
  return config.build();
 }
 static void bind(RegistryAccess reg,NoiseBasedChunkGenerator generator,JsonObject accepted){
  need(target==null&&generator.stable(NoiseGeneratorSettings.OVERWORLD),"single stock noise generator required");
  var bios=reg.registryOrThrow(Registries.BIOME);var carvers=reg.registryOrThrow(Registries.CONFIGURED_CARVER);
  var features=reg.registryOrThrow(Registries.PLACED_FEATURE);
  var climate=new VanillaTable().build(bios);var source=MultiNoiseBiomeSource.createFromList(climate);
  var allowed=new LinkedHashMap<ResourceKey<Biome>,BiomeGenerationSettings>();
  JsonObject root=new JsonObject();
  var distinct=new TreeMap<String,Holder<Biome>>();
  for(var row:climate.values())distinct.put(vanilla(row.getSecond()),row.getSecond());
  for(var e:distinct.entrySet()){
   var b=e.getValue();var recipe=accepted==null?describe(b):accepted.getAsJsonObject(e.getKey());
   need(recipe!=null,"unqualified native biome "+e.getKey());
   allowed.put(b.unwrapKey().orElseThrow(),fromRules(carvers,features,recipe));
   root.add(e.getKey(),recipe);
  }
  need(accepted==null||root.equals(accepted),"vanilla climate domain mismatch");
  rules=root;digest=RegistryFingerprint.sha(root.toString().getBytes(StandardCharsets.UTF_8));
  schedules=Map.copyOf(allowed);table=climate;target=generator;primary=source;
  generator.setBiomeSource(source);
  ((GeneratorSettingsAccess)(Object)generator).wwl$bindGenerationSettings(h->schedules.getOrDefault(h.unwrapKey().orElseThrow(),BiomeGenerationSettings.EMPTY));
  generator.refreshFeaturesPerStep();
  for(var b:distinct.values()){
   var active=generator.getBiomeGenerationSettings(b);
   need(active==schedules.get(b.unwrapKey().orElseThrow()),"foreign primary generation schedule");
   for(var f:active.features())for(var h:f)vanilla(h);
  }
  System.out.println("WWL YOUER CITY POLICY "+allowed.size()+" native biome schedules, "+climate.values().size()+" climate intervals, registry "+digest);
 }
}
