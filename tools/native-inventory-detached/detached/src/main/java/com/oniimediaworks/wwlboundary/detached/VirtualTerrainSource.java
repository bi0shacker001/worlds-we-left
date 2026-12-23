package com.oniimediaworks.wwlboundary.detached;

import com.oniimediaworks.wwlboundary.AnalyticalTerrainSampler;
import com.oniimediaworks.wwlboundary.AnalyticalTerrainSampler.*;
import java.io.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.DigestOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Actual native detached terrain, not a frozen donor; no physical chunk or world access.
 * Pre-feature evidence ONLY, never claims a final graded/boundary-conditioned window.
 * Cache and request domain bounded; one sampler worker per adapter.
 */
public final class VirtualTerrainSource implements AnalyticalTerrainSampler.Source {
 public static final String VERSION="paper133-detached-surface-carvers/v2";
 public static final int MIN_Y=-64,MAX_Y=319;
 private static final Set<String> GEOLOGY=Set.of("bedrock","stone","deepslate","granite","diorite","andesite",
 "tuff","calcite","dripstone_block","gravel","sand","red_sand","sandstone","red_sandstone","dirt","coarse_dirt",
 "grass_block","podzol","mycelium","mud","clay","rooted_dirt","terracotta","white_terracotta","orange_terracotta",
 "yellow_terracotta","brown_terracotta","red_terracotta","light_gray_terracotta","packed_mud","moss_block",
 "snow_block","packed_ice","blue_ice","ice","basalt","smooth_basalt","blackstone","obsidian",
 "coal_ore","iron_ore","copper_ore","gold_ore","redstone_ore","lapis_ore","diamond_ore","emerald_ore",
 "deepslate_coal_ore","deepslate_iron_ore","deepslate_copper_ore","deepslate_gold_ore","deepslate_redstone_ore",
 "deepslate_lapis_ore","deepslate_diamond_ore","deepslate_emerald_ore","raw_iron_block","raw_copper_block");
 private static final Set<String> NON_GROUND=Set.of("air","cave_air","void_air","water","lava","snow","powder_snow");
 private final DetachedTerrain sampler;
 private final AnalyticalTerrainSampler.Identity identity;
 private final int maxCachedChunks,minChunkX,minChunkZ,maxChunkX,maxChunkZ;
 private final LinkedHashMap<Long,ChunkEvidence> cache=new LinkedHashMap<>(16,0.75f,true);
 private long constructions;
 public VirtualTerrainSource(DetachedTerrain sampler,int maxCachedChunks,int minChunkX,int minChunkZ,int maxChunkX,int maxChunkZ){
  this.sampler=Objects.requireNonNull(sampler);
  if(maxCachedChunks<1||maxCachedChunks>16||minChunkX>maxChunkX||minChunkZ>maxChunkZ||
     minChunkX< -1874999||maxChunkX>1874999||minChunkZ< -1874999||maxChunkZ>1874999)throw new IllegalArgumentException("invalid cache/coordinate policy");
  this.maxCachedChunks=maxCachedChunks;this.minChunkX=minChunkX;this.minChunkZ=minChunkZ;this.maxChunkX=maxChunkX;this.maxChunkZ=maxChunkZ;
  String registry=sampler.fingerprint();
  identity=new AnalyticalTerrainSampler.Identity(sampler.seed(),"minecraft:overworld","wwl-generation-engine",VERSION,
    sha("native-stock-overworld/structure-off/bonus-off/flat-bedrock-false/"+registry),registry,
    sha("no-existing-boundary-context;pre-feature-only"));
 }
 public AnalyticalTerrainSampler.Identity identity(){return identity;}
 public synchronized long constructions(){return constructions;}
 public synchronized int cachedChunks(){return cache.size();}
 private static long key(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
 public record ChunkEvidence(int cx,int cz,String digest,DetachedTerrain.Snapshot snapshot,int markCount,int nonAirFluidCells){
  public boolean dryReplayEligible(){
   return markCount==0&&nonAirFluidCells==0&&snapshot.blockTicks()==0&&snapshot.fluidTicks()==0&&snapshot.nativeBlockEntities()==0&&snapshot.nativeEntities()==0;
  }
 }
 public synchronized ChunkEvidence chunk(int cx,int cz){
  if(cx<minChunkX||cx>maxChunkX||cz<minChunkZ||cz>maxChunkZ)throw new IllegalArgumentException("outside sampler domain");
  long key=key(cx,cz);
  ChunkEvidence existing=cache.get(key);if(existing!=null)return existing;
  DetachedTerrain.Snapshot s=sampler.sample(cx,cz);
  if(s.blocks().size()!=98304||s.biomes().size()!=1536||s.postprocess().size()!=24)
   throw new IllegalStateException("incomplete native snapshot");
  if(s.blockTicks()!=0||s.fluidTicks()!=0||s.nativeBlockEntities()!=0||s.nativeEntities()!=0)
   throw new IllegalStateException("unsupported native side effects");
  int marks=s.postprocess().stream().mapToInt(List::size).sum();
  int fluid=0;for(String state:s.blocks())if(state.startsWith("minecraft:water")||state.startsWith("minecraft:lava")||state.contains("waterlogged=true"))fluid++;
  ChunkEvidence e=new ChunkEvidence(cx,cz,digest(cx,cz,s),s,marks,fluid);
  constructions++;
  cache.put(key,e);while(cache.size()>maxCachedChunks)cache.remove(cache.keySet().iterator().next());
  return e;
 }
 /** Survey-only projection from actual detached native terrain. Does not
  * populate the full snapshot cache or conflate surface digest with full digest. */
 public synchronized NativeSeedScout.Result scout(int minX,int maxX,int minZ,int maxZ,int cw,int cl,int ring,int lattice,int stride,int limit){
  if(Math.floorDiv(minX,16)<minChunkX||Math.floorDiv(maxX,16)>maxChunkX||Math.floorDiv(minZ,16)<minChunkZ||Math.floorDiv(maxZ,16)>maxChunkZ)
   throw new IllegalArgumentException("outside native scout domain");
  return NativeSeedScout.rankInternal(identity,sampler.scoutHeightSource(),minX,maxX,minZ,maxZ,cw,cl,ring,lattice,stride,limit);
 }
 public synchronized NativeSeedProfile.SurfaceChunk profileChunk(int cx,int cz){
  if(cx<minChunkX||cx>maxChunkX||cz<minChunkZ||cz>maxChunkZ)throw new IllegalArgumentException("outside sampler domain");
  var profile=sampler.surfaceProfile(cx,cz,identity);constructions++;return profile;
 }
 /** Pre-carver preliminary survey, never inserted in complete source cache. */
 public synchronized NativeSeedProfile.SurfaceChunk preliminaryProfileChunk(int cx,int cz){
  if(cx<minChunkX||cx>maxChunkX||cz<minChunkZ||cz>maxChunkZ)throw new IllegalArgumentException("outside preliminary survey domain");
  var profile=sampler.preliminarySurfaceProfile(cx,cz,identity);constructions++;return profile;
 }
 /** A survey executor creates its own native generator/index on each worker
  * thread; only immutable identity/registries shared, no full snapshot cache.
  * The synchronized counter is diagnostics only, not generation state. */
 DetachedTerrain.PreliminaryWorker newPreliminaryWorker(){return sampler.newPreliminaryWorker();}
 NativeSeedProfile.SurfaceChunk preliminaryProfileOnWorker(DetachedTerrain.PreliminaryWorker worker,int cx,int cz){
  if(cx<minChunkX||cx>maxChunkX||cz<minChunkZ||cz>maxChunkZ)throw new IllegalArgumentException("outside preliminary survey domain");
  var profile=worker.profile(cx,cz,identity);
  synchronized(this){constructions++;}
  return profile;
 }
 synchronized DetachedTerrain.Snapshot preliminarySnapshotForParity(int cx,int cz){
  if(cx<minChunkX||cx>maxChunkX||cz<minChunkZ||cz>maxChunkZ)throw new IllegalArgumentException("outside preliminary parity domain");
  constructions++;return sampler.preliminarySurfaceSnapshot(cx,cz);
 }
 private static String block(DetachedTerrain.Snapshot s,int x,int y,int z){
  return s.blocks().get(((y-MIN_Y)*16+z)*16+x);
 }
 private static String base(String state){
  if(!state.startsWith("minecraft:"))throw new IllegalArgumentException("nonvanilla state");
  int i=state.indexOf('[');return state.substring(10,i<0?state.length():i);
 }
 /** Ground-only projection of qualified immutable native evidence. No full
  * column RLE, biome map, cache lookup or new native generation. */
 public static OptionalInt groundY(ChunkEvidence evidence,int lx,int lz){
  Objects.requireNonNull(evidence,"native chunk evidence");
  if(lx<0||lx>=16||lz<0||lz>=16)throw new IllegalArgumentException("local column bounds");
  return groundY(evidence.snapshot(),lx,lz);
 }
 private static OptionalInt groundY(DetachedTerrain.Snapshot s,int lx,int lz){
  // Same top-down qualification as the original complete sample. Unknown
  // top state is NOT skipped: this column cannot nominate a ground.
  for(int y=MAX_Y;y>=MIN_Y;y--){
   String b=base(block(s,lx,y,lz));
   if(NON_GROUND.contains(b))continue;
   if(GEOLOGY.contains(b))return OptionalInt.of(y);
   return OptionalInt.empty();
  }
  return OptionalInt.empty();
 }
 public synchronized Optional<Column> sample(int x,int z){
  int cx=Math.floorDiv(x,16),cz=Math.floorDiv(z,16);
  if(cx<minChunkX||cx>maxChunkX||cz<minChunkZ||cz>maxChunkZ)return Optional.empty();
  ChunkEvidence evidence=chunk(cx,cz);var s=evidence.snapshot();
  int lx=Math.floorMod(x,16),lz=Math.floorMod(z,16);
  var qualifiedGround=groundY(evidence,lx,lz);
  if(qualifiedGround.isEmpty())return Optional.empty();
  int ground=qualifiedGround.getAsInt();
  ArrayList<Run> runs=new ArrayList<>();String previous=block(s,lx,MIN_Y,lz);int start=MIN_Y;
  for(int y=MIN_Y+1;y<=MAX_Y;y++){
   String now=block(s,lx,y,lz);
   if(!previous.equals(now)){runs.add(new Run(start,y-1,previous));start=y;previous=now;}
  }
  runs.add(new Run(start,MAX_Y,previous));
  Map<Integer,String> biomes=new TreeMap<>();
  for(int q=-16;q<=79;q++)biomes.put(q,s.biomes().get(((q+16)*4+(lz/4))*4+(lx/4)));
  // Density intentionally 0: feature/ecology planning requires final terrain and ownership.
  return Optional.of(new Column(x,z,MIN_Y,MAX_Y,ground,Evidence.ANALYTICAL_NATIVE,Stage.SURFACE_AND_CARVERS,evidence.digest(),runs,biomes,0));
 }
 private String digest(int cx,int cz,DetachedTerrain.Snapshot s){
  try {
   var m=MessageDigest.getInstance("SHA-256");
   var d=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),m));
   put(d,VERSION);d.writeLong(identity.seed());put(d,identity.settingsDigest());put(d,identity.registryDigest());put(d,identity.boundaryRevisionDigest());
   d.writeInt(cx);d.writeInt(cz);
   d.writeInt(s.blocks().size());for(String state:s.blocks())put(d,state);
   d.writeInt(s.biomes().size());for(String biome:s.biomes())put(d,biome);
   d.writeInt(s.postprocess().size());for(var section:s.postprocess()){d.writeInt(section.size());for(int mark:section)d.writeInt(mark);}
   d.writeInt(s.airCarvingMask().size());for(long mask:s.airCarvingMask())d.writeLong(mask);
   d.writeInt(s.blockTicks());d.writeInt(s.fluidTicks());d.writeInt(s.nativeBlockEntities());d.writeInt(s.nativeEntities());
   d.flush();return HexFormat.of().formatHex(m.digest());
  }catch(IOException|NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}
 }
 private static void put(DataOutputStream d,String s)throws IOException{
  byte[] b=s.getBytes(StandardCharsets.UTF_8);d.writeInt(b.length);d.write(b);
 }
 private static String sha(String s){return RegistryFingerprint.sha(s.getBytes(StandardCharsets.UTF_8));}
}
