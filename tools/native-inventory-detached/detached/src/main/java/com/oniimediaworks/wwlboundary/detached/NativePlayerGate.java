package com.oniimediaworks.wwlboundary.detached;

import com.oniimediaworks.wwlboundary.ChunkPublicationLedger;
import com.oniimediaworks.wwlboundary.ChunkSemanticDigest;
import org.bukkit.*;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.block.data.CraftBlockData;
import org.bukkit.event.*;
import org.bukkit.event.world.WorldInitEvent;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import wwl.admission.Guard;
import wwl.fullcap.FullCapBridge;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.IOException;

/** Exact disposable public player-demand fixture. No console chunk requests,
 * no forced tickets, no existing-world adoption, no recovery or production claims. */
final class NativePlayerGate implements Listener,AutoCloseable {
 static final String BOT="WWLCIProbe";
 record Key(int x,int z){}
 private final NativeReferenceProbe plugin;
 private final Set<Key> targets=Set.of(new Key(-21,22),new Key(-20,22),new Key(-32,31));
 private final ConcurrentMap<Key,ChunkPublicationLedger.Record> prepared=new ConcurrentHashMap<>();
 private final Set<Key> verifiedCarvers=ConcurrentHashMap.newKeySet(),requested=ConcurrentHashMap.newKeySet(),
  committed=ConcurrentHashMap.newKeySet(),sendReady=ConcurrentHashMap.newKeySet(),fullOnly=ConcurrentHashMap.newKeySet(),ticking=ConcurrentHashMap.newKeySet(),failed=ConcurrentHashMap.newKeySet();
 private volatile ChunkPublicationLedger ledger;
 private volatile ServerLevel level;
 private volatile String planPin;
 private volatile AutoCloseable guard;
 private volatile boolean ready;
 NativePlayerGate(NativeReferenceProbe plugin){this.plugin=Objects.requireNonNull(plugin);}
 private boolean managed(int x,int z){return targets.contains(new Key(x,z));}
 private static int x(long k){return (int)k;}private static int z(long k){return (int)(k>>>32);}
 boolean active(){return ready;}
 @EventHandler public void init(WorldInitEvent event){
  if(!event.getWorld().getName().equals(NativeReferenceProbe.NAME))return;
  if(!plugin.playerMode())return;
  try{
   if(!Boolean.getBoolean("wwl.virtual.player-scratch")||!Boolean.getBoolean("wwl.virtual.scratch")||
      !Guard.hookActive()||level!=null||event.getWorld().getSeed()!=NativeReferenceProbe.SEED||
      !event.getWorld().getPlayers().isEmpty()||event.getWorld().getLoadedChunks().length!=0)
    throw new IllegalArgumentException("fresh exact player scratch and active packet gate required");
   var w=(CraftWorld)event.getWorld();
   for(String name:List.of("region","entities","poi","playerdata","advancements","stats")){
    Path dir=w.getWorldFolder().toPath().resolve(name);
    if(Files.exists(dir))try(var contents=Files.list(dir)){if(contents.findAny().isPresent())throw new IllegalArgumentException("existing world content "+name);}
   }
   var nativeLevel=w.getHandle();var options=nativeLevel.getServer().getWorldData().worldGenOptions();
   if(options.generateStructures()||options.generateBonusChest()||nativeLevel.paperConfig().environment.generateFlatBedrock)
    throw new IllegalArgumentException("unqualified native settings");
   String registry=System.getProperty("wwl.virtual.registry.sha256");
   if(registry==null||!registry.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("missing exact registry pin");
   planPin=IntegratedVirtualFixture.sha("native-player-lazy/v1:"+NativeReferenceProbe.SEED+":"+registry+
      ":"+IntegratedVirtualFixture.reservationToken(NativeReferenceProbe.SEED,true)+":independent-native(-32,31)");
   Path directory=plugin.getDataFolder().toPath().resolve("publication-ledger");
   if(Files.exists(directory))try(var contents=Files.list(directory)){if(contents.findAny().isPresent())throw new IllegalArgumentException("existing ledger; resume unqualified");}
   ledger=new ChunkPublicationLedger(directory,planPin);
   // Only monotonic concurrent-set lookups or a bounded (<=3) demand marker in native queue.
   // The explicit unmanaged pass-through is a scratch-only vanilla compatibility scope.
   guard=Guard.registerDry(w.getName(),w.getUID(),
     (cx,cz)->{Key k=new Key(cx,cz);if(!targets.contains(k))return true;if(sendReady.contains(k))return true;requested.add(k);return false;},
     this::managed,(cx,cz)->committed.contains(new Key(cx,cz)),(cx,cz)->!managed(cx,cz),LevelChunk.class);
   FullCapBridge.arm(nativeLevel,k->managed(x(k),z(k)),k->committed.contains(new Key(x(k),z(k))));
   w.setGameRule(GameRule.RANDOM_TICK_SPEED,0);
   level=nativeLevel;ready=true;
   plugin.getServer().getScheduler().runTaskTimer(plugin,this::poll,1L,1L);
   plugin.getLogger().info("WWL NATIVE GATE bound targets="+targets+" plan="+planPin+" no physical requests");
  }catch(Exception ex){plugin.getLogger().log(java.util.logging.Level.SEVERE,"WWL NATIVE GATE bind FAILED closed",ex);throw new IllegalStateException(ex);}
 }
 @EventHandler public void login(PlayerLoginEvent e){
  if(!plugin.playerMode()){
   e.disallow(PlayerLoginEvent.Result.KICK_OTHER,"Isolated reference/direct fixture; login prohibited");return;
  }
  if(!ready||!Boolean.getBoolean("wwl.virtual.player-scratch")||!BOT.equals(e.getPlayer().getName())||
      e.getAddress()==null||!e.getAddress().isLoopbackAddress())
   e.disallow(PlayerLoginEvent.Result.KICK_OTHER,"Explicit isolated loopback CI bot only");
 }
 private boolean safe(Location l){
  if(l==null||l.getWorld()==null||!l.getWorld().getName().equals(NativeReferenceProbe.NAME))return false;
  Key k=new Key(l.getBlockX()>>4,l.getBlockZ()>>4);return !targets.contains(k)||sendReady.contains(k);
 }
 @EventHandler(priority=EventPriority.HIGHEST) public void move(PlayerMoveEvent e){if(plugin.playerMode()&&!safe(e.getTo()))e.setCancelled(true);}
 @EventHandler(priority=EventPriority.HIGHEST) public void teleport(PlayerTeleportEvent e){if(plugin.playerMode()&&!safe(e.getTo()))e.setCancelled(true);}
 /** Called on actual virgin NOISE callback before any target block mutation.
  * WorldInit certified entire disk scope absent; unique journal claim is never reused. */
 void reserve(int cx,int cz,String sourcePin,DetachedTerrain.Snapshot expected){
  Key k=new Key(cx,cz);
  if(!ready||!targets.contains(k)||expected.blockTicks()!=0||expected.fluidTicks()!=0||
     expected.nativeBlockEntities()!=0||expected.nativeEntities()!=0||expected.postprocess().stream().anyMatch(v->!v.isEmpty()))
   throw new IllegalStateException("unqualified journal reservation");
  try{
   String exact=expectedDigest(cx,cz,expected);
   String evidence=IntegratedVirtualFixture.sha(sourcePin);
   var slice=new ChunkPublicationLedger.Slice(new ChunkPublicationLedger.Key(cx,cz),planPin,evidence,
      IntegratedVirtualFixture.sha(evidence+":"+exact),exact);
   var result=ledger.begin(slice,ChunkPublicationLedger.Observation.absent());
   if(result.decision()!=ChunkPublicationLedger.Decision.WRITE_RESERVED||prepared.putIfAbsent(k,result.record())!=null)
    throw new IllegalStateException("no unique fresh write claim "+result.decision());
   plugin.getLogger().info("WWL NATIVE GATE PREPARED "+cx+","+cz+" expected="+exact);
  }catch(IOException ex){throw new IllegalStateException("durable reservation unavailable",ex);}
 }
 void carversVerified(int x,int z){
  Key k=new Key(x,z);if(!prepared.containsKey(k)||!verifiedCarvers.add(k))throw new IllegalStateException("missing unique journal claim");
 }
 private void poll(){
  ServerLevel w=level;if(!ready||w==null)return;
  for(Key k:targets){
   if(failed.contains(k)||!prepared.containsKey(k)||!verifiedCarvers.contains(k))continue;
   try{
    var holder=w.moonrise$getChunkTaskScheduler().chunkHolderManager.getChunkHolder(k.x,k.z);
    if(holder==null||!holder.isFullChunkReady())continue;
    if(committed.contains(k)){
     if(holder.isTickingReady()&&holder.isEntityTickingReady()&&ticking.add(k))plugin.getLogger().info("WWL NATIVE GATE TICKING RELEASE "+k.x+","+k.z);
     continue;
    }
    if(holder.isTickingReady()||holder.isEntityTickingReady())throw new IllegalStateException("managed chunk ticked before durable receipt");
    if(fullOnly.add(k))plugin.getLogger().info("WWL NATIVE GATE FULL ONLY "+k.x+","+k.z);
    // Native pre-dequeue must have called readiness following native postprocess.
    if(!requested.contains(k))continue;
    LevelChunk chunk=w.getChunkSource().moonrise$getFullChunkIfLoaded(k.x,k.z);
    if(chunk==null||!chunk.moonrise$isPostProcessingDone())continue;
    if(chunk.getPos().x!=k.x||chunk.getPos().z!=k.z||chunk.getBlockEntities().size()!=0||
       !chunk.getBlockEntitiesPos().isEmpty()||chunk.getBlockTicks().count()!=0||chunk.getFluidTicks().count()!=0||
       Arrays.stream(chunk.getPostProcessing()).anyMatch(list->list!=null&&!list.isEmpty())||!chunk.getUpgradeData().isEmpty())
      throw new IllegalStateException("unsupported FULL dry metadata or ticks");
    String actual=actualDigest(k.x,k.z,chunk);
    var record=ledger.commit(prepared.get(k),ChunkPublicationLedger.Observation.full(actual));
    if(record.state()!=ChunkPublicationLedger.State.COMMITTED)throw new IllegalStateException("not committed");
    committed.add(k);
    plugin.getLogger().info("WWL NATIVE GATE COMMITTED "+k.x+","+k.z+" actual="+actual);
    boolean refreshed=FullCapBridge.refreshAfterReceipt(w,k.x,k.z);
    sendReady.add(k);
    plugin.getLogger().info("WWL NATIVE GATE recompute "+k.x+","+k.z+" changed="+refreshed);
   }catch(Exception|LinkageError ex){failed.add(k);plugin.getLogger().log(java.util.logging.Level.SEVERE,"WWL NATIVE GATE target FAILED "+k,ex);}
  }
 }
 private static String expectedDigest(int cx,int cz,DetachedTerrain.Snapshot snapshot){
  return ChunkSemanticDigest.hash(new ChunkSemanticDigest.Snapshot(){
   public String dimension(){return "minecraft:overworld";}public int chunkX(){return cx;}public int chunkZ(){return cz;}
   public int minY(){return -64;}public int maxY(){return 319;}
   public String block(int x,int y,int z){return snapshot.blocks().get(((y+64)*16+z)*16+x);}
   public String biome(int x,int y,int z){return snapshot.biomes().get(((y+16)*4+z)*4+x);}
   public Collection<ChunkSemanticDigest.Tile> tiles(){return List.of();}
  });
 }
 private static String actualDigest(int cx,int cz,LevelChunk p){
  return ChunkSemanticDigest.hash(new ChunkSemanticDigest.Snapshot(){
   public String dimension(){return "minecraft:overworld";}public int chunkX(){return cx;}public int chunkZ(){return cz;}
   public int minY(){return p.getMinBuildHeight();}public int maxY(){return p.getMaxBuildHeight()-1;}
   public String block(int x,int y,int z){return CraftBlockData.fromData(p.getBlockState(cx*16+x,y,cz*16+z)).getAsString();}
   public String biome(int x,int y,int z){return p.getNoiseBiome(cx*4+x,y,cz*4+z).unwrapKey().orElseThrow().location().toString();}
   public Collection<ChunkSemanticDigest.Tile> tiles(){return List.of();}
  });
 }
 @Override public void close(){ready=false;if(guard!=null)try{guard.close();}catch(Exception e){throw new IllegalStateException(e);}}
}
