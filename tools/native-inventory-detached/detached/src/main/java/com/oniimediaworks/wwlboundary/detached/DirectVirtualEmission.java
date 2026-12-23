package com.oniimediaworks.wwlboundary.detached;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GenerationStep.Carving;
import net.minecraft.world.level.levelgen.Heightmap;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.block.data.CraftBlockData;
import java.util.*;
import java.io.*;
import java.security.*;
import java.nio.charset.StandardCharsets;

/** Controlled native direct emission, exact Paper133 ProtoChunk before FEATURES.
 * No native feature application, no existing-world authority, no old chunk writes.
 */
final class DirectVirtualEmission {
 private DirectVirtualEmission(){}
 static void emit(ProtoChunk p,DetachedTerrain.Snapshot s){
  if(p.getPersistedStatus()!=ChunkStatus.BIOMES||p.isOldNoiseGeneration()||p.getBelowZeroRetrogen()!=null)
   throw new IllegalArgumentException("not fresh target BIOMES stage");
  if(p.getMinBuildHeight()!=-64||p.getMaxBuildHeight()!=320||s.blocks().size()!=98304||s.biomes().size()!=1536)
   throw new IllegalArgumentException("snapshot height/domain");
  if(s.blockTicks()!=0||s.fluidTicks()!=0||s.nativeBlockEntities()!=0||s.nativeEntities()!=0)
   throw new IllegalArgumentException("unqualified source side effects");
  // All parse/registry validation before any target block write.
  Map<String,BlockState> decoded=new HashMap<>();
  for(String state:new HashSet<>(s.blocks())){
   if(!state.startsWith("minecraft:"))throw new IllegalArgumentException("foreign state");
   var data=(CraftBlockData)Bukkit.createBlockData(state);
   if(!data.getAsString().equals(state))throw new IllegalArgumentException("inexact state codec "+state);
   BlockState nms=data.getState();
   if(nms.hasBlockEntity())throw new IllegalArgumentException("unsupported BE state "+state);
   decoded.put(state,nms);
  }
  var initial=DetachedTerrain.snapshot(p);
  if(!initial.biomes().equals(s.biomes()))throw new IllegalArgumentException("native BIOMES differs detached biome quarts");
  if(initial.blocks().stream().anyMatch(v->!v.equals("minecraft:air"))||
     initial.postprocess().stream().anyMatch(v->!v.isEmpty())||!initial.airCarvingMask().isEmpty()||
     initial.blockTicks()!=0||initial.fluidTicks()!=0||initial.nativeBlockEntities()!=0||initial.nativeEntities()!=0)
   throw new IllegalArgumentException("target preimage not empty");
  validateIntents(s);
  int x0=p.getPos().getMinBlockX(),z0=p.getPos().getMinBlockZ(),i=0;
  BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
  for(int y=-64;y<320;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
   BlockState state=decoded.get(s.blocks().get(i++));
   if(!state.is(Blocks.AIR))p.setBlockState(pos.set(x0+x,y,z0+z),state,false);
  }
  // Native prefeature state already includes all carvers. Heightmaps initialized
  // from exact resulting geometry rather than stale native pre-carve heightmap.
  Heightmap.primeHeightmaps(p,EnumSet.of(Heightmap.Types.WORLD_SURFACE_WG,Heightmap.Types.OCEAN_FLOOR_WG));
 }

 static void emitIntegrated(ProtoChunk p,IntegratedVirtualFixture.Entry entry,java.util.function.Consumer<String> log){
  var t=entry.terrain();var b=entry.structure();var f=entry.output();
  // Qualify ALL immutable intermediate and final states before writing any phase.
  Map<String,BlockState> decoded=new HashMap<>();
  for(var snapshot:List.of(t,b,f)){
   if(snapshot.blocks().size()!=98304||!snapshot.biomes().equals(f.biomes())||
      !snapshot.postprocess().equals(f.postprocess())||!snapshot.airCarvingMask().equals(f.airCarvingMask())||
      snapshot.blockTicks()!=0||snapshot.fluidTicks()!=0||snapshot.nativeBlockEntities()!=0||snapshot.nativeEntities()!=0)
    throw new IllegalArgumentException("integrated stage metadata drift");
   validateIntents(snapshot);
   for(String state:new HashSet<>(snapshot.blocks()))if(!decoded.containsKey(state)){
    var block=(CraftBlockData)Bukkit.createBlockData(state);
    if(!state.startsWith("minecraft:")||!block.getAsString().equals(state)||block.getState().hasBlockEntity())throw new IllegalArgumentException("unqualified integrated block "+state);
    decoded.put(state,block.getState());
   }
  }
  emit(p,t);qualifyPhase(p,t);
  log.accept("WWL INTEGRATED PHYSICAL TERRAIN "+p.getPos()+" states=98304 plan="+entry.planDigest());
  int structure=applyDelta(p,t,b,decoded);qualifyPhase(p,b);
  log.accept("WWL INTEGRATED PHYSICAL STRUCTURE "+p.getPos()+" writes="+structure+" plan="+entry.planDigest());
  int ecology=applyDelta(p,b,f,decoded);qualifyPhase(p,f);
  log.accept("WWL INTEGRATED PHYSICAL ECOLOGY "+p.getPos()+" writes="+ecology+" plan="+entry.planDigest());
  Heightmap.primeHeightmaps(p,EnumSet.of(Heightmap.Types.WORLD_SURFACE_WG,Heightmap.Types.OCEAN_FLOOR_WG));
 }
 private static void qualifyPhase(ProtoChunk p,DetachedTerrain.Snapshot expected){
  var current=DetachedTerrain.snapshot(p);
  if(!current.blocks().equals(expected.blocks())||!current.biomes().equals(expected.biomes())||
     current.postprocess().stream().anyMatch(v->!v.isEmpty())||!current.airCarvingMask().isEmpty()||
     current.blockTicks()!=0||current.fluidTicks()!=0||current.nativeBlockEntities()!=0||current.nativeEntities()!=0)
   throw new IllegalStateException("integrated physical stage differs exact immutable phase");
 }
 private static int applyDelta(ProtoChunk p,DetachedTerrain.Snapshot before,DetachedTerrain.Snapshot after,Map<String,BlockState> decoded){
  qualifyPhase(p,before);int changed=0,x0=p.getPos().getMinBlockX(),z0=p.getPos().getMinBlockZ();
  BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
  for(int i=0;i<before.blocks().size();i++){
   String old=before.blocks().get(i),now=after.blocks().get(i);if(old.equals(now))continue;
   int x=i%16,z=(i/16)%16,y=i/256-64;
   pos.set(x0+x,y,z0+z);
   if(!p.getBlockState(pos).equals(decoded.get(old)))throw new IllegalStateException("stage preimage drift "+pos);
   p.setBlockState(pos,decoded.get(now),false);changed++;
  }
  if(changed==0)throw new IllegalStateException("empty integrated phase on explicit seam-crossing target");
  return changed;
 }
 private static void validateIntents(DetachedTerrain.Snapshot s){
  if(s.postprocess().size()!=24||s.airCarvingMask().size()>1536)throw new IllegalArgumentException("invalid native masks");
  for(var marks:s.postprocess())for(int packed:marks)if(packed<0||packed>4095)throw new IllegalArgumentException("nonlocal packed mark");
 }
 /** Transfer only exact native per-target prefeature metadata at CARVERS callback.
  * No synthetic mark, no tick or neighbor write. Stock full promotion handles these
  * exact marks later; non-dry final block invariance is not yet guaranteed.
  */
 static void transferCarverIntents(ProtoChunk p,DetachedTerrain.Snapshot s){
  validateIntents(s);
  var current=DetachedTerrain.snapshot(p);
  if(!current.blocks().equals(s.blocks())||!current.biomes().equals(s.biomes())||
     current.postprocess().stream().anyMatch(v->!v.isEmpty())||!current.airCarvingMask().isEmpty()||
     current.blockTicks()!=0||current.fluidTicks()!=0||current.nativeBlockEntities()!=0||current.nativeEntities()!=0)
   throw new IllegalStateException("unexpected native mutation before exact intent transfer");
  for(int section=0;section<24;section++)for(int packed:s.postprocess().get(section))
   p.addPackedPostProcess((short)packed,section);
  long[] mask=s.airCarvingMask().stream().mapToLong(Long::longValue).toArray();
  p.setCarvingMask(Carving.AIR,new CarvingMask(mask,-64));
  var verdict=DetachedTerrain.compare(s,DetachedTerrain.snapshot(p));
  if(!verdict.pass())throw new IllegalStateException("direct proto mismatch "+verdict);
 }
 /** FULL loaded chunk semantic comparison only; no light, ticks, entities,
  * postprocessing, chunk storage or NBT equivalence asserted by this digest. */
 static String fullDigest(ChunkAccess p){
  try {
   var digest=MessageDigest.getInstance("SHA-256");
   var out=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),digest));
   if(p.getMinBuildHeight()!=-64||p.getMaxBuildHeight()!=320)throw new IllegalArgumentException("height domain");
   int x0=p.getPos().getMinBlockX(),z0=p.getPos().getMinBlockZ();
   out.writeInt(p.getPos().x);out.writeInt(p.getPos().z);
   for(int y=-64;y<320;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++)
    put(out,CraftBlockData.fromData(p.getBlockState(x0+x,y,z0+z)).getAsString());
   for(int y=-16;y<=79;y++)for(int z=0;z<4;z++)for(int x=0;x<4;x++)
    put(out,p.getNoiseBiome(p.getPos().x*4+x,y,p.getPos().z*4+z).unwrapKey().orElseThrow().location().toString());
   out.flush();return HexFormat.of().formatHex(digest.digest());
  }catch(IOException|NoSuchAlgorithmException e){throw new IllegalStateException(e);}
 }
 private static void put(DataOutputStream d,String s)throws IOException{
  byte[] b=s.getBytes(StandardCharsets.UTF_8);d.writeInt(b.length);d.write(b);
 }
}
