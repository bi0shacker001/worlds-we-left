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
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.ticks.LevelChunkTicks;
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
 private final ConcurrentMap<Key,LeafTickReplay.Partition> leafExpected=new ConcurrentHashMap<>();
 private final ConcurrentMap<Key,String> expectedBlocks=new ConcurrentHashMap<>();
 private final ConcurrentMap<Key,DetachedTerrain.Snapshot> expectedGroupStates=new ConcurrentHashMap<>();
 private int groupQuiescentTicks;
 private final Set<Key> leafStaged=ConcurrentHashMap.newKeySet(),entityTicking=ConcurrentHashMap.newKeySet(),leafDrained=ConcurrentHashMap.newKeySet();
 private final Set<Key> pair=Set.of(new Key(-21,22),new Key(-20,22));
 private volatile LeafTickReplay leafReplay;
 private volatile boolean groupReleased;
 private boolean effectGroup(Key k){return plugin.nativeSpruceMode()&&pair.contains(k);}
 private boolean tickingPermitted(Key k){return effectGroup(k)?groupReleased:committed.contains(k);}

 private final Set<Key> verifiedCarvers=ConcurrentHashMap.newKeySet(),requested=ConcurrentHashMap.newKeySet(),
  committed=ConcurrentHashMap.newKeySet(),sendReady=ConcurrentHashMap.newKeySet(),fullOnly=ConcurrentHashMap.newKeySet(),ticking=ConcurrentHashMap.newKeySet(),failed=ConcurrentHashMap.newKeySet();
 private volatile ChunkPublicationLedger ledger;
 private volatile ServerLevel level;
 private volatile CraftWorld bukkitWorld;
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
   planPin=IntegratedVirtualFixture.sha((plugin.nativeSpruceMode()?"native-player-lazy-spruce-group/v1:":"native-player-lazy/v1:")+NativeReferenceProbe.SEED+":"+registry+
      ":"+IntegratedVirtualFixture.reservationToken(NativeReferenceProbe.SEED,true)+":independent-native(-32,31)");
   Path directory=plugin.getDataFolder().toPath().resolve("publication-ledger");
   if(Files.exists(directory))try(var contents=Files.list(directory)){if(contents.findAny().isPresent())throw new IllegalArgumentException("existing ledger; resume unqualified");}
   ledger=new ChunkPublicationLedger(directory,planPin);
   // Only monotonic concurrent-set lookups or a bounded (<=3) demand marker in native queue.
   // The explicit unmanaged pass-through is a scratch-only vanilla compatibility scope.
   guard=Guard.registerDry(w.getName(),w.getUID(),
     (cx,cz)->{Key k=new Key(cx,cz);if(!targets.contains(k))return true;if(sendReady.contains(k))return true;requested.add(k);return false;},
     this::managed,(cx,cz)->committed.contains(new Key(cx,cz)),(cx,cz)->!managed(cx,cz),LevelChunk.class);
   if(plugin.nativeSpruceMode())leafReplay=new LeafTickReplay();
   FullCapBridge.arm(nativeLevel,k->managed(x(k),z(k)),k->tickingPermitted(new Key(x(k),z(k))));
   w.setGameRule(GameRule.RANDOM_TICK_SPEED,0);
   level=nativeLevel;bukkitWorld=w;ready=true;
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
 void reserve(int cx,int cz,String sourcePin,DetachedTerrain.Snapshot expected){reserve(cx,cz,sourcePin,expected,null);}
 void reserve(int cx,int cz,String sourcePin,DetachedTerrain.Snapshot expected,LeafTickReplay.Partition ticks){
  Key k=new Key(cx,cz);
  if(!ready||!targets.contains(k)||expected.blockTicks()!=0||expected.fluidTicks()!=0||
     expected.nativeBlockEntities()!=0||expected.nativeEntities()!=0||expected.postprocess().stream().anyMatch(v->!v.isEmpty()))
   throw new IllegalStateException("unqualified journal reservation");
  try{
   String blockHash=expectedDigest(cx,cz,expected);
   if(effectGroup(k)!=(ticks!=null)||ticks!=null&&(ticks.cx()!=cx||ticks.cz()!=cz||ticks.saved().isEmpty()))throw new IllegalArgumentException("exact pending group effect required");
   if(expectedBlocks.putIfAbsent(k,blockHash)!=null)throw new IllegalStateException("duplicate expected block hash");
   String exact=blockHash;
   if(ticks!=null){
    if(leafExpected.putIfAbsent(k,ticks)!=null||expectedGroupStates.putIfAbsent(k,expected)!=null)throw new IllegalStateException("duplicate pending effect pin");
    exact=LeafTickReplay.receiptDigest(blockHash,ticks.digest());
   }
   String evidence=IntegratedVirtualFixture.sha(sourcePin);
   var slice=new ChunkPublicationLedger.Slice(new ChunkPublicationLedger.Key(cx,cz),planPin,evidence,
      IntegratedVirtualFixture.sha(evidence+":"+exact),exact);
   var result=ledger.begin(slice,ChunkPublicationLedger.Observation.absent());
   if(result.decision()!=ChunkPublicationLedger.Decision.WRITE_RESERVED||prepared.putIfAbsent(k,result.record())!=null)
    throw new IllegalStateException("no unique fresh write claim "+result.decision());
   plugin.getLogger().info("WWL NATIVE GATE PREPARED "+cx+","+cz+" expected="+exact+" blocks="+blockHash+(ticks==null?"":" pending="+ticks.digest()));
  }catch(IOException ex){throw new IllegalStateException("durable reservation unavailable",ex);}
 }
 void stageLeafTicks(int x,int z,ProtoChunk proto,NativeSpruceGroupPlan.Entry entry){
  Key k=new Key(x,z);var expected=leafExpected.get(k);
  if(!effectGroup(k)||!prepared.containsKey(k)||expected==null||!expected.equals(entry.partition())||!leafStaged.add(k))
   throw new IllegalStateException("missing unique pending effect reservation");
  leafReplay.stageOwnedProto(proto,expected,entry.nativeFeature(),entry.rawTicks());
  plugin.getLogger().info("WWL NATIVE GROUP PROTO PENDING "+x+","+z+" unique="+expected.saved().size()+" digest="+expected.digest());
 }
 void carversVerified(int x,int z){
  Key k=new Key(x,z);if(!prepared.containsKey(k)||(effectGroup(k)&&!leafStaged.contains(k))||!verifiedCarvers.add(k))throw new IllegalStateException("missing unique journal claim");
 }
 private void poll(){
  ServerLevel w=level;if(!ready||w==null)return;
  for(Key k:targets){
   if(failed.contains(k)||!prepared.containsKey(k)||!verifiedCarvers.contains(k))continue;
   try{
    var holder=w.moonrise$getChunkTaskScheduler().chunkHolderManager.getChunkHolder(k.x,k.z);
    if(holder==null||!holder.isFullChunkReady())continue;
    if(committed.contains(k)){
     if(effectGroup(k)&&!groupReleased){
      if(holder.isTickingReady()||holder.isEntityTickingReady())throw new IllegalStateException("partial group ticked before group receipt");
      LevelChunk waiting=w.getChunkSource().moonrise$getFullChunkIfLoaded(k.x,k.z);
      if(waiting==null)throw new IllegalStateException("partial group owner no longer FULL");
      verifyPending(k,waiting);
      continue;
     }
     if(holder.isTickingReady()&&ticking.add(k))plugin.getLogger().info("WWL NATIVE GATE TICKING RELEASE "+k.x+","+k.z);
     if(holder.isEntityTickingReady()&&entityTicking.add(k))plugin.getLogger().info("WWL NATIVE GATE ENTITY TICKING RELEASE "+k.x+","+k.z);
     continue;
    }
    if(holder.isTickingReady()||holder.isEntityTickingReady())throw new IllegalStateException("managed chunk ticked before durable receipt");
    if(fullOnly.add(k))plugin.getLogger().info("WWL NATIVE GATE FULL ONLY "+k.x+","+k.z);
    // The native pre-dequeue queue head can block later owners. Whole-feature
    // group demand is established by a real player candidate, never by loading
    // or force-requesting a sibling. Qualify ordinary native postprocess on an
    // already FULL capped sibling on the native tick thread; all dry work empty.
    boolean groupDemand=effectGroup(k)&&pair.stream().anyMatch(requested::contains);
    if(!requested.contains(k)&&!groupDemand)continue;
    LevelChunk chunk=w.getChunkSource().moonrise$getFullChunkIfLoaded(k.x,k.z);
    if(chunk==null)continue;
    if(!chunk.moonrise$isPostProcessingDone()&&groupDemand){
     if(!Bukkit.isPrimaryThread()||!Guard.canPostprocess(bukkitWorld.getName(),bukkitWorld.getUID(),k.x,k.z,chunk))throw new IllegalStateException("group sibling ordinary dry postprocess not qualified");
     String prior=actualDigest(k.x,k.z,chunk);String pending=verifyPending(k,chunk);
     chunk.postProcessGeneration();
     if(!chunk.moonrise$isPostProcessingDone()||!prior.equals(actualDigest(k.x,k.z,chunk))||!pending.equals(verifyPending(k,chunk)))throw new IllegalStateException("group sibling postprocess changed exact state/queue");
     plugin.getLogger().info("WWL NATIVE GROUP SIBLING DRY POSTPROCESS "+k.x+","+k.z+" native no-op exact, already FULL, no request");
    }
    if(!chunk.moonrise$isPostProcessingDone())continue;
    if(chunk.getPos().x!=k.x||chunk.getPos().z!=k.z||chunk.getBlockEntities().size()!=0||
       !chunk.getBlockEntitiesPos().isEmpty()||(!effectGroup(k)&&chunk.getBlockTicks().count()!=0)||chunk.getFluidTicks().count()!=0||
       Arrays.stream(chunk.getPostProcessing()).anyMatch(list->list!=null&&!list.isEmpty())||!chunk.getUpgradeData().isEmpty())
      throw new IllegalStateException("unsupported FULL dry metadata or ticks");
    String blockHash=actualDigest(k.x,k.z,chunk);
    String actual=blockHash;
    if(effectGroup(k)){
     String pendingHash=verifyPending(k,chunk);
     actual=LeafTickReplay.receiptDigest(blockHash,pendingHash);
     plugin.getLogger().info("WWL NATIVE GROUP FULL PENDING "+k.x+","+k.z+" blocks="+blockHash+" pending="+pendingHash+" active=0");
    }
    var record=ledger.commit(prepared.get(k),ChunkPublicationLedger.Observation.full(actual));
    if(record.state()!=ChunkPublicationLedger.State.COMMITTED)throw new IllegalStateException("not committed");
    committed.add(k);
    plugin.getLogger().info("WWL NATIVE GATE COMMITTED "+k.x+","+k.z+" actual="+actual+" blocks="+blockHash);
    if(effectGroup(k)){
     maybeReleaseGroup(w);
    }else{
     boolean refreshed=FullCapBridge.refreshAfterReceipt(w,k.x,k.z);
     sendReady.add(k);
     plugin.getLogger().info("WWL NATIVE GATE recompute "+k.x+","+k.z+" changed="+refreshed);
    }
   }catch(Exception|LinkageError ex){failed.add(k);plugin.getLogger().log(java.util.logging.Level.SEVERE,"WWL NATIVE GATE target FAILED "+k,ex);}
  }
  if(groupReleased&&!leafDrained.containsAll(pair)&&pair.stream().noneMatch(failed::contains))try{auditGroupDrain(w);}catch(RuntimeException ex){failed.addAll(pair);plugin.getLogger().log(java.util.logging.Level.SEVERE,"WWL NATIVE GATE leaf drain FAILED",ex);}
 }

 private void auditGroupDrain(ServerLevel w){
  Map<Key,LevelChunk> actual=new HashMap<>();
  for(Key k:pair){
   var holder=w.moonrise$getChunkTaskScheduler().chunkHolderManager.getChunkHolder(k.x,k.z);
   var full=w.getChunkSource().moonrise$getFullChunkIfLoaded(k.x,k.z);
   if(holder==null||full==null||!holder.isTickingReady()||!holder.isEntityTickingReady()||full.getBlockTicks().count()!=0||full.getFluidTicks().count()!=0){groupQuiescentTicks=0;return;}
   actual.put(k,full);
  }
  if(++groupQuiescentTicks<2)return;
  for(Key k:pair){
   var full=actual.get(k);var before=expectedGroupStates.get(k);if(before==null||!full.getBlockEntitiesPos().isEmpty())throw new IllegalStateException("missing expected group or metadata drift");
   int changed=0;Map<String,Integer> transitions=new TreeMap<>();
   for(int y=-64;y<=319;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
    String a=before.blocks().get(((y+64)*16+z)*16+x),b=CraftBlockData.fromData(full.getBlockState(k.x*16+x,y,k.z*16+z)).getAsString();
    if(a.equals(b))continue;
    if(!qualifiedLeafDistance(a)||!qualifiedLeafDistance(b))throw new IllegalStateException("unexpected post-publication native leaf change "+k+" "+x+","+y+","+z+" "+a+" => "+b);
    changed++;transitions.merge(a+" => "+b,1,Integer::sum);
   }
   for(int q=-16;q<=79;q++)for(int z=0;z<4;z++)for(int x=0;x<4;x++)if(!before.biomes().get(((q+16)*4+z)*4+x).equals(full.getNoiseBiome(k.x*4+x,q,k.z*4+z).unwrapKey().orElseThrow().location().toString()))throw new IllegalStateException("post-leaf biome drift");
   String after=actualDigest(k.x,k.z,full);
   plugin.getLogger().info("WWL NATIVE GROUP LEAF DRAINED "+k.x+","+k.z+" before="+expectedBlocks.get(k)+" after="+after+" changed="+!after.equals(expectedBlocks.get(k))+" leafDistanceOnly="+changed+" transitions="+transitions+" bothOwnersQuiescent=true");
   leafDrained.add(k);
  }
 }

 private static boolean qualifiedLeafDistance(String s){
  String prefix="minecraft:spruce_leaves[distance=",suffix=",persistent=false,waterlogged=false]";
  return s.startsWith(prefix)&&s.endsWith(suffix)&&s.length()==prefix.length()+1+suffix.length()&&s.charAt(prefix.length())>='1'&&s.charAt(prefix.length())<='7';
 }
 private String verifyPending(Key k,LevelChunk chunk){
  var expected=leafExpected.get(k);
  if(expected==null||!(chunk.getBlockTicks() instanceof LevelChunkTicks<?> ticks))throw new IllegalStateException("missing exact pending FULL queue");
  return leafReplay.verifyPending(ticks,expected);
 }
 private void maybeReleaseGroup(ServerLevel w){
  if(groupReleased||!committed.containsAll(pair)||pair.stream().anyMatch(failed::contains))return;
  // Both receipts durable and exact queue still pending on BOTH owners, then
  // switch one volatile barrier (no partially released feature owner).
  for(Key k:pair){
   var holder=w.moonrise$getChunkTaskScheduler().chunkHolderManager.getChunkHolder(k.x,k.z);
   var full=w.getChunkSource().moonrise$getFullChunkIfLoaded(k.x,k.z);
   if(holder==null||full==null||!holder.isFullChunkReady()||holder.isTickingReady()||holder.isEntityTickingReady()||!full.moonrise$isPostProcessingDone()||
      !actualDigest(k.x,k.z,full).equals(expectedBlocks.get(k)))throw new IllegalStateException("group owner no longer exact FULL only");
   verifyPending(k,full);
  }
  groupReleased=true;
  plugin.getLogger().info("WWL NATIVE GROUP BOTH DURABLE release owners="+pair);
  for(Key k:pair)FullCapBridge.refreshAfterReceipt(w,k.x,k.z);
  sendReady.addAll(pair);
  plugin.getLogger().info("WWL NATIVE GROUP PACKET READY both owners");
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
