package com.oniimediaworks.wwlboundary.detached;

import com.google.gson.*;
import com.oniimediaworks.wwlboundary.ChunkPublicationLedger;
import org.bukkit.*;
import org.bukkit.generator.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.generator.*;
import org.bukkit.event.*;
import org.bukkit.event.world.WorldInitEvent;
import org.bukkit.event.player.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import wwl.admission.Guard;
import wwl.fullcap.FullCapBridge;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Actual fresh-world surface generator entry. No console generation loop.
 * A qualified exact plan and actual native admission certificate are inputs.
 * Source-only stage until actual map-derived dry/wet player CI passes.
 */
public final class NativeCityEngine extends JavaPlugin implements Listener {
 record Pin(String source,String blocks,int marks){}
 private NativeCityPlan plan;
 private Map<NativeCityPlan.Key,Pin> pins=Map.of();
 private volatile VirtualTerrainSource source;
 private volatile ChunkPublicationLedger ledger;
 private volatile ServerLevel level;
 private volatile boolean ready;
 private volatile AutoCloseable registration;
 private final ConcurrentMap<NativeCityPlan.Key,ChunkPublicationLedger.Record> reservations=new ConcurrentHashMap<>();
 private final ConcurrentMap<NativeCityPlan.Key,DetachedTerrain.Snapshot> emitted=new ConcurrentHashMap<>();
 private final Set<NativeCityPlan.Key> preparedCarvers=ConcurrentHashMap.newKeySet(),requested=ConcurrentHashMap.newKeySet(),
  committed=ConcurrentHashMap.newKeySet(),sendReady=ConcurrentHashMap.newKeySet(),failed=ConcurrentHashMap.newKeySet();
 private String worldName,registry,manifestDigest;
 private int sx,sy,sz;
 static void need(boolean condition,String why){if(!condition)throw new IllegalStateException(why);}
 @Override public void onEnable(){
  try{
   Class.forName("ca.spottedleaf.moonrise.patches.chunk_system.player.RegionizedPlayerChunkLoader$PlayerChunkLoaderData",true,getServer().getClass().getClassLoader());
   Class.forName("ca.spottedleaf.moonrise.patches.chunk_system.scheduling.NewChunkHolder",true,getServer().getClass().getClassLoader());
  }catch(ClassNotFoundException ex){throw new IllegalStateException("exact startup admission hooks required",ex);}
  getServer().getPluginManager().registerEvents(this,this);
 }
 void readExactInputs(String name){
  try{
   worldName=System.getProperty("wwl.engine.world","");
   need(Boolean.getBoolean("wwl.engine.fresh-surface-test")&&name.equals(worldName),"explicit fresh surface test world");
   Path base=getDataFolder().toPath();Path planFile=base.resolve("city-plan.json"),cert=base.resolve("native-city-acceptance.json");
   plan=new NativeCityPlan(planFile,false);
   byte[] raw=Files.readAllBytes(cert);manifestDigest=RegistryFingerprint.sha(raw);
   need(manifestDigest.equals(System.getProperty("wwl.engine.acceptance.sha256")),"explicit accepted certificate digest missing/drift");
   var doc=JsonParser.parseString(new String(raw,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
   need(doc.get("schema_version").getAsInt()==1&&doc.get("world_seed").getAsLong()==plan.seed&&doc.get("plan_sha256").getAsString().equals(plan.digest),"exact plan/certificate identity");
   need(doc.get("mode").getAsString().equals("player-qualified-dry-surface")&&doc.get("decorations").getAsString().equals("disabled-for-isolated-geometry-test"),"no player qualification or explicit decoration policy");
   registry=doc.get("native_registry_sha256").getAsString();need(registry.matches("[0-9a-f]{64}"),"registry pin");
   var spawn=doc.getAsJsonArray("spawn");need(spawn.size()==3,"confirmed spawn");
   sx=spawn.get(0).getAsInt();sy=spawn.get(1).getAsInt();sz=spawn.get(2).getAsInt();
   Map<NativeCityPlan.Key,Pin> m=new HashMap<>();
   for(var e:doc.getAsJsonObject("chunks").entrySet()){
    String[] coord=e.getKey().split(",",-1);need(coord.length==2,"certificate coord");
    var k=new NativeCityPlan.Key(Integer.parseInt(coord[0]),Integer.parseInt(coord[1]));var v=e.getValue().getAsJsonObject();
    var p=new Pin(v.get("source_pin").getAsString(),v.get("block_digest").getAsString(),v.get("native_marks").getAsInt());
    need(p.source.matches("[0-9a-f]{64}")&&p.blocks.matches("[0-9a-f]{64}")&&p.marks==0&&m.putIfAbsent(k,p)==null,"dry player certificate missing or unqualified");
   }
   need(m.keySet().equals(plan.slices.keySet())&&m.containsKey(new NativeCityPlan.Key(sx>>4,sz>>4)),"certificate incomplete or spawn unowned");
   pins=Map.copyOf(m);
  }catch(Exception ex){throw new IllegalStateException("exact engine inputs refused",ex);}
 }
 boolean managed(int x,int z){return pins.containsKey(new NativeCityPlan.Key(x,z));}
 @Override public ChunkGenerator getDefaultWorldGenerator(String name,String id){
  need("confirmed-city".equals(id)&&plan==null,"explicit confirmed-city generator only");readExactInputs(name);
  return new ChunkGenerator(){
   @Override public Location getFixedSpawnLocation(World w,Random r){return new Location(w,sx+0.5,sy,sz+0.5);}
   @Override public boolean shouldGenerateNoise(WorldInfo i,Random r,int x,int z){return !managed(x,z);}
   @Override public boolean shouldGenerateSurface(WorldInfo i,Random r,int x,int z){return !managed(x,z);}
   @Override public boolean shouldGenerateCaves(WorldInfo i,Random r,int x,int z){return !managed(x,z);}
   // Deliberate temporary geometry-only policy. Native wild terrain remains:
   // normal vanilla noise/surface/carvers outside planned owner coordinates.
   @Override public boolean shouldGenerateDecorations(WorldInfo i,Random r,int x,int z){return false;}
   @Override public boolean shouldGenerateStructures(WorldInfo i,Random r,int x,int z){return false;}
   @Override public boolean shouldGenerateMobs(WorldInfo i,Random r,int x,int z){return !managed(x,z);}
   @Override public void generateNoise(WorldInfo i,Random r,int x,int z,ChunkData d){
    if(!managed(x,z))return;var k=new NativeCityPlan.Key(x,z);
    try{
     need(ready&&!failed.contains(k)&&i.getSeed()==plan.seed&&d instanceof CraftChunkData,"unready native engine");
     var e=plan.resolve(source,k);var pin=pins.get(k);
     need(e.pin().equals(pin.source)&&NativeCityPlan.semanticDigest(x,z,e.output()).equals(pin.blocks)&&e.output().postprocess().stream().allMatch(List::isEmpty),"on-demand native source/qualified slice changed");
     if((sx>>4)==x&&(sz>>4)==z){
      int lx=sx&15,lz=sz&15;var b=e.output().blocks();need(NativeCityPlan.air(b.get(NativeCityPlan.idx(lx,sy,lz)))&&NativeCityPlan.air(b.get(NativeCityPlan.idx(lx,sy+1,lz)))&&Bukkit.createBlockData(b.get(NativeCityPlan.idx(lx,sy-1,lz))).getMaterial().isSolid(),"spawn clearance/support");
     }
     var slice=new ChunkPublicationLedger.Slice(new ChunkPublicationLedger.Key(x,z),manifestDigest,pin.source,pin.blocks,pin.blocks);
     var result=ledger.begin(slice,ChunkPublicationLedger.Observation.absent());
     need(result.decision()==ChunkPublicationLedger.Decision.WRITE_RESERVED&&reservations.putIfAbsent(k,result.record())==null,"unique virgin publication claim absent");
     var nativeChunk=((CraftChunkData)d).getHandle();need(nativeChunk instanceof ProtoChunk&&emitted.putIfAbsent(k,e.output())==null,"duplicate native physical generation");
     NativeCityPlan.physical((ProtoChunk)nativeChunk,e);
    }catch(Exception|LinkageError ex){failed.add(k);getLogger().log(java.util.logging.Level.SEVERE,"WWL ENGINE FAILED "+k,ex);throw new IllegalStateException(ex);}
   }
   @Override public void generateCaves(WorldInfo i,Random r,int x,int z,ChunkData d){
    if(!managed(x,z))return;var k=new NativeCityPlan.Key(x,z);
    try{
     var e=Objects.requireNonNull(emitted.remove(k));DirectVirtualEmission.transferCarverIntents((ProtoChunk)((CraftChunkData)d).getHandle(),e);
     need(preparedCarvers.add(k),"duplicate native stage");
    }catch(RuntimeException|LinkageError ex){failed.add(k);getLogger().log(java.util.logging.Level.SEVERE,"WWL ENGINE FAILED "+k,ex);throw ex;}
   }
  };
 }
 @EventHandler public void init(WorldInitEvent event){
  if(!Objects.equals(event.getWorld().getName(),worldName))return;
  try{
   var w=(CraftWorld)event.getWorld();need(plan!=null&&w.getSeed()==plan.seed&&Guard.hookActive()&&FullCapBridge.hookActive()&&w.getPlayers().isEmpty()&&w.getLoadedChunks().length==0,"fresh pinned world with native admission hooks");
   // Existing/previously started worlds not adopted by this first test entry.
   for(String folder:List.of("region","entities","poi","playerdata","advancements","stats")){
    Path d=w.getWorldFolder().toPath().resolve(folder);if(Files.exists(d))try(var entries=Files.list(d)){need(entries.findAny().isEmpty(),"existing world content "+folder);}
   }
   Path dir=getDataFolder().toPath().resolve("publication-ledger");if(Files.exists(dir))try(var files=Files.list(dir)){need(files.findAny().isEmpty(),"existing journal recovery not qualified");}
   level=w.getHandle();var settings=level.getServer().getWorldData().worldGenOptions();
   var generator=level.getChunkSource().getGenerator();if(generator instanceof CustomChunkGenerator wrapper)generator=wrapper.getDelegate();
   need(generator instanceof NoiseBasedChunkGenerator,"stock native delegate");
   source=new VirtualTerrainSource(new DetachedTerrain((NoiseBasedChunkGenerator)generator,level.registryAccess(),w.getSeed(),settings.generateStructures(),settings.generateBonusChest(),level.paperConfig().environment.generateFlatBedrock,registry),4,-1024,-1024,1024,1024);
   ledger=new ChunkPublicationLedger(dir,manifestDigest);
   registration=Guard.registerDry(worldName,w.getUID(),(x,z)->{
    var k=new NativeCityPlan.Key(x,z);if(!managed(x,z))return true;if(sendReady.contains(k))return true;requested.add(k);return false;
   },this::managed,(x,z)->committed.contains(new NativeCityPlan.Key(x,z)),(x,z)->!managed(x,z),LevelChunk.class);
   FullCapBridge.arm(level,k->managed((int)k,(int)(k>>>32)),k->committed.contains(new NativeCityPlan.Key((int)k,(int)(k>>>32))));
   ready=true;
   getServer().getScheduler().runTaskTimer(this,this::publish,1L,1L);
   getLogger().info("WWL ENGINE lazy normal generation ready; no physical regional pregen; pinned "+pins.size()+" city slices; explicitly feature-free native geometry test scope");
  }catch(Exception|LinkageError ex){ready=false;getLogger().log(java.util.logging.Level.SEVERE,"WWL ENGINE startup failed closed",ex);throw new IllegalStateException(ex);}
 }
 @EventHandler public void login(PlayerLoginEvent e){
  if(!ready||Boolean.getBoolean("wwl.engine.loopback-ci")&&(!"WWLCIProbe".equals(e.getPlayer().getName())||e.getAddress()==null||!e.getAddress().isLoopbackAddress()))
   e.disallow(PlayerLoginEvent.Result.KICK_OTHER,"Exact native city policy not ready");
 }
 private boolean canMove(Location to){return to!=null&&to.getWorld()!=null&&(!to.getWorld().getName().equals(worldName)||!managed(to.getBlockX()>>4,to.getBlockZ()>>4)||sendReady.contains(new NativeCityPlan.Key(to.getBlockX()>>4,to.getBlockZ()>>4)));}
 @EventHandler(priority=EventPriority.HIGHEST) public void move(PlayerMoveEvent e){if(!canMove(e.getTo()))e.setCancelled(true);}
 @EventHandler(priority=EventPriority.HIGHEST) public void teleport(PlayerTeleportEvent e){if(!canMove(e.getTo()))e.setCancelled(true);}
 void publish(){
  if(!ready)return;
  for(var k:requested){
   if(sendReady.contains(k)||failed.contains(k)||!preparedCarvers.contains(k))continue;
   try{
    var holder=level.moonrise$getChunkTaskScheduler().chunkHolderManager.getChunkHolder(k.x(),k.z());
    if(holder==null||!holder.isFullChunkReady())continue;
    need(!holder.isTickingReady()&&!holder.isEntityTickingReady(),"unpublished target already ticking");
    var chunk=level.getChunkSource().moonrise$getFullChunkIfLoaded(k.x(),k.z());
    if(chunk==null||!chunk.moonrise$isPostProcessingDone())continue;
    need(chunk.getBlockEntitiesPos().isEmpty()&&chunk.getBlockTicks().count()==0&&chunk.getFluidTicks().count()==0&&Arrays.stream(chunk.getPostProcessing()).allMatch(m->m==null||m.isEmpty())&&chunk.getUpgradeData().isEmpty(),"unqualified FULL metadata");
    String actual=DirectVirtualEmission.fullDigest(chunk);need(actual.equals(pins.get(k).blocks),"native actual FULL digest differs");
    var r=ledger.commit(reservations.get(k),ChunkPublicationLedger.Observation.full(actual));need(r.state()==ChunkPublicationLedger.State.COMMITTED,"durable commit refused");
    committed.add(k);FullCapBridge.refreshAfterReceipt(level,k.x(),k.z());sendReady.add(k);requested.remove(k);
   }catch(Exception|LinkageError ex){failed.add(k);getLogger().log(java.util.logging.Level.SEVERE,"WWL ENGINE publication failed closed "+k,ex);}
  }
 }
 @Override public void onDisable(){ready=false;if(registration!=null)try{registration.close();}catch(Exception e){throw new IllegalStateException(e);}}
}
