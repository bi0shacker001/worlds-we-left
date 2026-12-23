package com.oniimediaworks.wwlboundary.detached;
import com.google.gson.*;
import com.mojang.serialization.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.carver.ConfiguredWorldCarver;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Exact pre-feature registry evidence; must be independently pinned from verified vanilla runtime. */
public final class RegistryFingerprint {
 private RegistryFingerprint(){}
 public static String of(RegistryAccess access,NoiseBasedChunkGenerator generator){
  DynamicOps<JsonElement> ops=RegistryOps.create(JsonOps.INSTANCE,access);
  JsonObject data=new JsonObject();
  data.add("native_noise",NoiseGeneratorSettings.DIRECT_CODEC.encodeStart(ops,generator.generatorSettings().value()).getOrThrow());
  data.add("native_biome_source",MultiNoiseBiomeSource.CODEC.codec().encodeStart(ops,(MultiNoiseBiomeSource)generator.getBiomeSource()).getOrThrow());
  data.add("noise",registry(access.registryOrThrow(Registries.NOISE),NormalNoise.NoiseParameters.DIRECT_CODEC,ops));
  data.add("density",registry(access.registryOrThrow(Registries.DENSITY_FUNCTION),DensityFunction.DIRECT_CODEC,ops));
  data.add("noise_settings",registry(access.registryOrThrow(Registries.NOISE_SETTINGS),NoiseGeneratorSettings.DIRECT_CODEC,ops));
  data.add("biomes",registry(access.registryOrThrow(Registries.BIOME),Biome.DIRECT_CODEC,ops));
  data.add("biome_presets",registry(access.registryOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST),MultiNoiseBiomeSourceParameterList.DIRECT_CODEC,ops));
  data.add("configured_carvers",registry(access.registryOrThrow(Registries.CONFIGURED_CARVER),ConfiguredWorldCarver.DIRECT_CODEC,ops));
  data.add("block_tags",tags(BuiltInRegistries.BLOCK));
  data.add("fluid_tags",tags(BuiltInRegistries.FLUID));
  return sha(canonical(data).toString().getBytes(StandardCharsets.UTF_8));
 }
 private static <T> JsonObject registry(Registry<T> r,Codec<T> codec,DynamicOps<JsonElement> ops){
  JsonObject out=new JsonObject(),values=new JsonObject();
  for(var e:r.entrySet().stream().sorted(Comparator.comparing(e->e.getKey().location().toString())).toList()){
   if(!e.getKey().location().getNamespace().equals("minecraft"))throw new IllegalArgumentException("nonvanilla registry key "+e.getKey());
   values.add(e.getKey().location().toString(),codec.encodeStart(ops,e.getValue()).getOrThrow());
  }
  out.add("values",values);out.add("tags",tags(r));return out;
 }
 private static <T> JsonObject tags(Registry<T> r){
  JsonObject out=new JsonObject();
  for(var pair:r.getTags().sorted(Comparator.comparing(p->p.getFirst().location().toString())).toList()){
   JsonArray list=new JsonArray();
   pair.getSecond().stream().map(h->h.unwrapKey().orElseThrow().location().toString()).sorted().forEach(list::add);
   out.add(pair.getFirst().location().toString(),list);
  }
  return out;
 }
 private static JsonElement canonical(JsonElement e){
  if(e.isJsonObject()){JsonObject j=new JsonObject();e.getAsJsonObject().keySet().stream().sorted().forEach(k->j.add(k,canonical(e.getAsJsonObject().get(k))));return j;}
  if(e.isJsonArray()){JsonArray a=new JsonArray();for(var v:e.getAsJsonArray())a.add(canonical(v));return a;}
  return e;
 }
 static String sha(byte[] bytes){
  try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
  catch(Exception e){throw new IllegalStateException(e);}
 }
}
