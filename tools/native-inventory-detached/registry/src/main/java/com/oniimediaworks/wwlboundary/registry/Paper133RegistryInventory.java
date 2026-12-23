package com.oniimediaworks.wwlboundary.registry;

import com.google.gson.*;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.carver.ConfiguredWorldCarver;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.bukkit.craftbukkit.generator.CustomChunkGenerator;

/** Exact Paper133 native metadata inventory. Never requests chunks or invokes placement/generation. */
public final class Paper133RegistryInventory {
 private static String sha(String text){
  try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));}
  catch(Exception e){throw new IllegalStateException(e);}
 }
 private static JsonElement canonical(JsonElement e){
  if(e.isJsonObject()){var o=new JsonObject();e.getAsJsonObject().keySet().stream().sorted().forEach(k->o.add(k,canonical(e.getAsJsonObject().get(k))));return o;}
  if(e.isJsonArray()){var a=new JsonArray();for(var x:e.getAsJsonArray())a.add(canonical(x));return a;}
  return e;
 }
 private static <T> JsonObject configDigest(Codec<T> codec,T value,RegistryAccess access){
  var row=new JsonObject();try{
   var encoded=codec.encodeStart(RegistryOps.create(JsonOps.INSTANCE,access),value).result();
   if(encoded.isPresent()){row.addProperty("canonical_codec_sha256",sha(canonical(encoded.get()).toString()));row.addProperty("status","ENCODED_NATIVE_CODEC");}
   else row.addProperty("status","UNKNOWN_CODEC_ENCODE_FAILED");
  }catch(RuntimeException ex){row.addProperty("status","UNKNOWN_CODEC_EXCEPTION");row.addProperty("exception_type",ex.getClass().getName());}
  return row;
 }
 private static String holder(Holder<?> h){return h.unwrapKey().map(k->k.location().toString()).orElse(null);}
 private static <T> String id(Registry<T> r,T v){var key=r.getKey(v);return key==null?null:key.toString();}
 private static JsonObject row(String type,String implementation){var j=new JsonObject();j.addProperty("native_type_id",type);j.addProperty("implementation_class",implementation);j.addProperty("effects_certificate","UNQUALIFIED");return j;}
 private static <T> JsonObject types(Registry<T> r){
  var j=new JsonObject();for(var e:r.entrySet()){var v=e.getValue();j.add(e.getKey().location().toString(),row(e.getKey().location().toString(),v.getClass().getName()));}return canonical(j).getAsJsonObject();
 }
 private static void use(Map<String,SortedSet<String>> uses,String id,String step){
  if(id!=null)uses.computeIfAbsent(id,k->new TreeSet<>()).add(step);
 }
 private static JsonArray strings(Collection<String> values){var a=new JsonArray();values.forEach(a::add);return a;}
 private static void observed(JsonObject j,Map<String,SortedSet<String>> uses,String id,boolean incomplete){
  var s=uses.getOrDefault(id,new TreeSet<>());
  j.add("observed_direct_stages",strings(s));j.addProperty("stage_classification",ObservedStages.classify(s,incomplete).name());
 }
 private static String typeClass(Object o){return o.getClass().getName();}
 public static JsonObject capture(ServerLevel level){
  Objects.requireNonNull(level);
  RegistryAccess access=level.registryAccess();
  ChunkGenerator actual=level.getChunkSource().getGenerator(),generator=actual;
  if(actual instanceof CustomChunkGenerator wrapped)generator=wrapped.getDelegate();
  var out=new JsonObject();
  out.addProperty("schema_version",1);out.addProperty("mode","READ_ONLY_NATIVE_REGISTRY_EVIDENCE_NOT_EFFECTS_AUTHORIZATION");
  out.addProperty("paper_target","1.21.1-133-ver/1.21.1@3cb8529");
  out.addProperty("dimension_registry_id",level.dimension().location().toString());
  out.addProperty("native_generator_class",typeClass(generator));out.addProperty("wrapper_generator_class",typeClass(actual));
  out.addProperty("native_biome_source_class",typeClass(generator.getBiomeSource()));
  out.addProperty("seed_disclosed",false);out.addProperty("would_generate_or_write",false);out.addProperty("effects_qualified",false);
  out.addProperty("observed_step_scope","dimension effective direct biome settings; unused registry entries may be nested or used elsewhere");
  out.addProperty("unknown_nested_configuration_references","not traversed as arbitrary unkeyed recursive native streams; codec digest only, no inferred effects");
  var registryTypes=new JsonObject();
  registryTypes.add("feature",types(BuiltInRegistries.FEATURE));registryTypes.add("carver",types(BuiltInRegistries.CARVER));
  registryTypes.add("placement_modifier",types(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE));
  registryTypes.add("structure",types(BuiltInRegistries.STRUCTURE_TYPE));registryTypes.add("structure_piece",types(BuiltInRegistries.STRUCTURE_PIECE));
  registryTypes.add("structure_placement",types(BuiltInRegistries.STRUCTURE_PLACEMENT));registryTypes.add("structure_processor",types(BuiltInRegistries.STRUCTURE_PROCESSOR));
  registryTypes.add("structure_pool_element",types(BuiltInRegistries.STRUCTURE_POOL_ELEMENT));
  registryTypes.add("tree_decorator",types(BuiltInRegistries.TREE_DECORATOR_TYPE));registryTypes.add("trunk_placer",types(BuiltInRegistries.TRUNK_PLACER_TYPE));registryTypes.add("foliage_placer",types(BuiltInRegistries.FOLIAGE_PLACER_TYPE));registryTypes.add("root_placer",types(BuiltInRegistries.ROOT_PLACER_TYPE));
  registryTypes.add("block_entity",types(BuiltInRegistries.BLOCK_ENTITY_TYPE));registryTypes.add("entity",types(BuiltInRegistries.ENTITY_TYPE));registryTypes.add("fluid",types(BuiltInRegistries.FLUID));
  registryTypes.add("density_function_type",types(BuiltInRegistries.DENSITY_FUNCTION_TYPE));registryTypes.add("material_rule_type",types(BuiltInRegistries.MATERIAL_RULE));registryTypes.add("material_condition_type",types(BuiltInRegistries.MATERIAL_CONDITION));
  out.add("native_type_registries",registryTypes);
  var configuredRegistry=access.registryOrThrow(Registries.CONFIGURED_FEATURE);
  var placedRegistry=access.registryOrThrow(Registries.PLACED_FEATURE);
  var biomeRegistry=access.registryOrThrow(Registries.BIOME);
  var carverRegistry=access.registryOrThrow(Registries.CONFIGURED_CARVER);
  var structureRegistry=access.registryOrThrow(Registries.STRUCTURE);
  var structureSetRegistry=access.registryOrThrow(Registries.STRUCTURE_SET);
  var effectiveBiomes=generator.getBiomeSource().possibleBiomes();
  var possibleKeys=new TreeSet<String>();boolean unkeyed=false;
  for(var h:effectiveBiomes){String k=holder(h);if(k==null)unkeyed=true;else possibleKeys.add(k);}
  var biomeRows=new JsonObject();var placedUses=new HashMap<String,SortedSet<String>>();var configuredUses=new HashMap<String,SortedSet<String>>();var carverUses=new HashMap<String,SortedSet<String>>();
  boolean incomplete=unkeyed;
  for(var h:biomeRegistry.holders().toList()){
   String key=holder(h);if(key==null){incomplete=true;continue;}
   var br=new JsonObject();boolean possible=possibleKeys.contains(key);br.addProperty("possible_for_native_dimension",possible);
   if(possible){
    var settings=generator.getBiomeGenerationSettings(h);
    var steps=new JsonArray();var featureStages=settings.features();
    var known=GenerationStep.Decoration.values();
    for(int i=0;i<featureStages.size();i++){
     String stage=i<known.length?known[i].getSerializedName():"UNKNOWN_ORDINAL_"+i;
     if(i>=known.length)incomplete=true;
     var sr=new JsonObject();sr.addProperty("ordinal",i);sr.addProperty("native_stage",stage);
     var uses=new JsonArray();int ordinal=0;
     for(var ph:featureStages.get(i)){
      String pid=holder(ph),cid=holder(ph.value().feature());
      var pair=new JsonObject();pair.addProperty("order_within_stage",ordinal++);pair.addProperty("placed_feature",pid);pair.addProperty("configured_feature",cid);
      if(pid==null||cid==null){incomplete=true;pair.addProperty("classification","UNKNOWN_INLINE_UNKEYED_HOLDER");}
      use(placedUses,pid,stage);use(configuredUses,cid,stage);uses.add(pair);
     }
     sr.add("features",uses);steps.add(sr);
    }
    br.add("decoration_steps",steps);
    var carvers=new JsonObject();for(var stage:GenerationStep.Carving.values()){
     var ids=new JsonArray();for(var ch:settings.getCarvers(stage)){String cid=holder(ch);if(cid==null){ids.add(JsonNull.INSTANCE);incomplete=true;}else{ids.add(cid);use(carverUses,cid,stage.getSerializedName());}}
     carvers.add(stage.getSerializedName(),ids);
    }
    br.add("carving_steps",carvers);
   }
   biomeRows.add(key,br);
  }
  out.add("biomes",biomeRows);out.addProperty("incomplete_effective_biome_mapping",incomplete);
  var configured=new JsonObject();for(var e:configuredRegistry.entrySet()){
   String key=e.getKey().location().toString();var f=e.getValue();var j=row(id(BuiltInRegistries.FEATURE,f.feature()),typeClass(f.feature()));j.addProperty("configuration_class",typeClass(f.config()));
   j.add("configuration",configDigest(ConfiguredFeature.DIRECT_CODEC,f,access));observed(j,configuredUses,key,incomplete);configured.add(key,j);
  }out.add("configured_features",configured);
  var placed=new JsonObject();for(var e:placedRegistry.entrySet()){
   String key=e.getKey().location().toString();var v=e.getValue();var j=row("placed_feature",typeClass(v));j.addProperty("configured_feature",holder(v.feature()));
   var modifiers=new JsonArray();for(var p:v.placement())modifiers.add(row(id(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE,p.type()),typeClass(p)));
   j.add("placement_modifiers_ordered",modifiers);j.add("configuration",configDigest(PlacedFeature.DIRECT_CODEC,v,access));observed(j,placedUses,key,incomplete||holder(v.feature())==null);placed.add(key,j);
  }out.add("placed_features",placed);
  var carvers=new JsonObject();for(var e:carverRegistry.entrySet()){
   String key=e.getKey().location().toString();var c=e.getValue();var j=row(id(BuiltInRegistries.CARVER,c.worldCarver()),typeClass(c.worldCarver()));j.addProperty("configuration_class",typeClass(c.config()));
   j.add("configuration",configDigest(ConfiguredWorldCarver.DIRECT_CODEC,c,access));observed(j,carverUses,key,incomplete);carvers.add(key,j);
  }out.add("configured_carvers",carvers);
  var structures=new JsonObject();for(var e:structureRegistry.entrySet()){
   var s=e.getValue();var j=row(id(BuiltInRegistries.STRUCTURE_TYPE,s.type()),typeClass(s));j.addProperty("declared_decoration_step",s.step().getSerializedName());j.addProperty("terrain_adaptation",s.terrainAdaptation().name());
   var ids=new JsonArray();for(var b:s.biomes()){String k=holder(b);if(k==null)ids.add(JsonNull.INSTANCE);else ids.add(k);}
   j.add("declared_biome_holders",ids);j.addProperty("can_generate_in_this_dimension","UNPROVEN_BY_REGISTRY_ONLY");
   j.add("configuration",configDigest(Structure.DIRECT_CODEC,s,access));structures.add(e.getKey().location().toString(),j);
  }out.add("structures",structures);
  var sets=new JsonObject();for(var e:structureSetRegistry.entrySet()){
   var s=e.getValue();var j=row(id(BuiltInRegistries.STRUCTURE_PLACEMENT,s.placement().type()),typeClass(s.placement()));var entries=new JsonArray();
   for(var m:s.structures()){var r=new JsonObject();r.addProperty("structure",holder(m.structure()));r.addProperty("weight",m.weight());entries.add(r);}
   j.add("entries",entries);j.add("configuration",configDigest(StructureSet.DIRECT_CODEC,s,access));sets.add(e.getKey().location().toString(),j);
  }out.add("structure_sets",sets);
  var terrain=new JsonObject();
  if(generator instanceof NoiseBasedChunkGenerator n){
   var h=n.generatorSettings();var s=h.value();terrain.addProperty("noise_settings_key",holder(h));terrain.addProperty("min_y",s.noiseSettings().minY());terrain.addProperty("height",s.noiseSettings().height());terrain.addProperty("sea_level",s.seaLevel());terrain.addProperty("aquifers",s.isAquifersEnabled());terrain.addProperty("ore_veins",s.oreVeinsEnabled());
   terrain.addProperty("default_block_type",id(BuiltInRegistries.BLOCK,s.defaultBlock().getBlock()));terrain.addProperty("default_fluid_block_type",id(BuiltInRegistries.BLOCK,s.defaultFluid().getBlock()));
   terrain.add("selected_settings_configuration",configDigest(NoiseGeneratorSettings.DIRECT_CODEC,s,access));
  }else terrain.addProperty("status","UNKNOWN_NON_NOISE_GENERATOR");
  var allNoise=new JsonObject();for(var e:access.registryOrThrow(Registries.NOISE_SETTINGS).entrySet())allNoise.add(e.getKey().location().toString(),configDigest(NoiseGeneratorSettings.DIRECT_CODEC,e.getValue(),access));
  terrain.add("registered_noise_settings",allNoise);out.add("terrain_settings",terrain);
  var result=canonical(out).getAsJsonObject();result.addProperty("inventory_sha256",sha(result.toString()));return result;
 }
}
