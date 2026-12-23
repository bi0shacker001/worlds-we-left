package com.oniimediaworks.wwl.youerprobe;
import java.io.*;
import java.security.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
/** Loader-neutral native evidence adapter on exact Youer detached sampler. */
final class YouerTerrainSource {
 static final int MIN_Y=-64,MAX_Y=319;
  private static final Set<String> GEOLOGY=Set.of("bedrock","stone","deepslate","granite","diorite","andesite",
 "tuff","calcite","dripstone_block","gravel","sand","red_sand","sandstone","red_sandstone","dirt","coarse_dirt",
 "grass_block","podzol","mycelium","mud","clay","rooted_dirt","terracotta","white_terracotta","orange_terracotta",
 "yellow_terracotta","brown_terracotta","red_terracotta","light_gray_terracotta","packed_mud","moss_block",
 "snow_block","packed_ice","blue_ice","ice","basalt","smooth_basalt","blackstone","obsidian",
 "coal_ore","iron_ore","copper_ore","gold_ore","redstone_ore","lapis_ore","diamond_ore","emerald_ore",
 "deepslate_coal_ore","deepslate_iron_ore","deepslate_copper_ore","deepslate_gold_ore","deepslate_redstone_ore",
 "deepslate_lapis_ore","deepslate_diamond_ore","deepslate_emerald_ore","raw_iron_block","raw_copper_block");
 private static final Set<String> NON_GROUND=Set.of("air","cave_air","void_air","water","lava","snow","powder_snow");

 private final YouerDetachedTerrain source; private final LinkedHashMap<Long,ChunkEvidence> cache=new LinkedHashMap<>(16,.75f,true);
 YouerTerrainSource(YouerDetachedTerrain source){this.source=source;}
 net.minecraft.world.level.chunk.ProtoChunk surveyProto(int cx,int cz,boolean carvers){return source.surveyProto(cx,cz,carvers);}
 YouerSeedScout.HeightSource scoutHeightSource(){return source.scoutHeightSource();}
 record ChunkEvidence(YouerDetachedTerrain.Snapshot snapshot,String digest){}
 record Column(int groundY,List<String> blocks){String state(int y){if(y<MIN_Y||y>MAX_Y)return "minecraft:void_air";return blocks.get(y-MIN_Y);}}
 synchronized ChunkEvidence chunk(int cx,int cz){
  long key=net.minecraft.world.level.ChunkPos.asLong(cx,cz);var old=cache.get(key);if(old!=null)return old;
  var snap=source.sample(cx,cz);YouerCityPlan.need(snap.blockTicks()==0&&snap.fluidTicks()==0&&snap.nativeBlockEntities()==0&&snap.nativeEntities()==0,"unqualified native side effects");
  var e=new ChunkEvidence(snap,digest(snap));cache.put(key,e);while(cache.size()>8)cache.remove(cache.keySet().iterator().next());return e;
 }
 static OptionalInt groundY(YouerDetachedTerrain.Snapshot snapshot,int lx,int lz){
  for(int y=MAX_Y;y>=MIN_Y;y--){
   String v=snapshot.blocks().get((y-MIN_Y)*256+lz*16+lx);YouerCityPlan.need(v.startsWith("minecraft:"),"foreign state");
   int i=v.indexOf('[');String b=v.substring(10,i<0?v.length():i);
   if(NON_GROUND.contains(b))continue;
   if(GEOLOGY.contains(b))return OptionalInt.of(y);
   return OptionalInt.empty();
  }
  return OptionalInt.empty();
 }
 synchronized Optional<Column> sample(int x,int z){
  var s=chunk(Math.floorDiv(x,16),Math.floorDiv(z,16)).snapshot();int lx=Math.floorMod(x,16),lz=Math.floorMod(z,16);int ground=Integer.MIN_VALUE;
  List<String> blocks=new ArrayList<>(384);
  for(int y=MIN_Y;y<=MAX_Y;y++)blocks.add(s.blocks().get((y-MIN_Y)*256+lz*16+lx));
  for(int y=MAX_Y;y>=MIN_Y;y--){String v=blocks.get(y-MIN_Y);YouerCityPlan.need(v.startsWith("minecraft:"),"foreign state");int i=v.indexOf('[');String b=v.substring(10,i<0?v.length():i);
   if(NON_GROUND.contains(b))continue;if(GEOLOGY.contains(b)){ground=y;break;}return Optional.empty();}
  return ground==Integer.MIN_VALUE?Optional.empty():Optional.of(new Column(ground,List.copyOf(blocks)));
 }
 static String digest(YouerDetachedTerrain.Snapshot s){
  try{var h=MessageDigest.getInstance("SHA-256");var d=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),h));
   for(String v:s.blocks())put(d,v);for(String v:s.biomes())put(d,v);
   for(var row:s.postprocess()){d.writeInt(row.size());for(int i:row)d.writeInt(i);}
   d.writeInt(s.airCarvingMask().size());for(long v:s.airCarvingMask())d.writeLong(v);
   d.writeInt(s.blockTicks());d.writeInt(s.fluidTicks());d.writeInt(s.nativeBlockEntities());d.writeInt(s.nativeEntities());d.flush();
   return HexFormat.of().formatHex(h.digest());
  }catch(Exception e){throw new IllegalStateException(e);}
 }
 private static void put(DataOutputStream d,String s)throws IOException{byte[] b=s.getBytes(StandardCharsets.UTF_8);d.writeInt(b.length);d.write(b);}
}

