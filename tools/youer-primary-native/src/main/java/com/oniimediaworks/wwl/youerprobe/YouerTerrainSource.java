package com.oniimediaworks.wwl.youerprobe;
import java.io.*;
import java.security.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
/** Loader-neutral native evidence adapter on exact Youer detached sampler. */
final class YouerTerrainSource {
 static final int MIN_Y=-64,MAX_Y=319;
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
 synchronized Optional<Column> sample(int x,int z){
  var s=chunk(Math.floorDiv(x,16),Math.floorDiv(z,16)).snapshot();int lx=Math.floorMod(x,16),lz=Math.floorMod(z,16);int ground=Integer.MIN_VALUE;
  List<String> blocks=new ArrayList<>(384);
  for(int y=MIN_Y;y<=MAX_Y;y++)blocks.add(s.blocks().get((y-MIN_Y)*256+lz*16+lx));
  for(int y=MAX_Y;y>=MIN_Y;y--){String v=blocks.get(y-MIN_Y);YouerCityPlan.need(v.startsWith("minecraft:"),"foreign state");int i=v.indexOf('[');String b=v.substring(10,i<0?v.length():i);
   if(NativeSurfaceKind.skip(v))continue;if(NativeSurfaceKind.geology(b)){ground=y;break;}return Optional.empty();}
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

