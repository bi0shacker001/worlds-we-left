package com.oniimediaworks.wwlboundary.detached;

import com.google.gson.*;
import com.oniimediaworks.wwlboundary.ChunkPublicationLedger;
import org.bukkit.*;
import org.bukkit.generator.*;
import org.bukkit.entity.Player;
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

/** Fresh-world seed-derived surface generator; no physical regional pregen.
 * An old certificate input path is retained only for historical loopback CI.
 * Ordinary startup creates its own regional plan from actual native terrain.
 */
public final class NativeCityEngine extends JavaPlugin implements Listener {
 record Pin(String source,String blocks,int marks){}
 private NativeCityPlan plan;
 private final ConcurrentMap<NativeCityPlan.Key,Pin> pins=new ConcurrentHashMap<>();
 private volatile VirtualTerrainSource source;
 private volatile ChunkPublicationLedger ledger;
 private volatile ServerLevel level;
 private volatile boolean ready, initialized;
 private volatile AutoCloseable registration;
 private final ConcurrentMap<NativeCityPlan.Key,ChunkPublicationLedger.Record> reservations=new ConcurrentHashMap<>();
 private final ConcurrentMap<NativeCityPlan.Key,DetachedTerrain.Snapshot> emitted=new ConcurrentHashMap<>();
 private final ConcurrentMap<NativeCityPlan.Key,NativeCityPlan.Entry> witnesses=new ConcurrentHashMap<>();
 private final Set<NativeCityPlan.Key> wetSeen=ConcurrentHashMap.newKeySet(),awaitTick=ConcurrentHashMap.newKeySet();
 private boolean trial;
 private boolean spawnGeneration=true;
 private final Set<NativeCityPlan.Key> recorded=ConcurrentHashMap.newKeySet();
 private final Set<NativeCityPlan.Key> restoredPrepared=ConcurrentHashMap.newKeySet();
 private Map<NativeCityPlan.Key,Integer> featureDistance=Map.of();
 private boolean nativeOrigin(int x,int z){
  int d=featureDistance.getOrDefault(new NativeCityPlan.Key(x,z),5);
  if(d<=1)return false;
  if(d>=5)return true;
  return Math.floorMod(net.minecraft.util.Mth.getSeed(x,0,z)^plan.seed,4)<d-1;
 }
 private final Set<NativeCityPlan.Key> preparedCarvers=ConcurrentHashMap.newKeySet(),requested=ConcurrentHashMap.newKeySet(),
  committed=ConcurrentHashMap.newKeySet(),sendReady=ConcurrentHashMap.newKeySet(),failed=ConcurrentHashMap.newKeySet();
 private String worldName,registry,manifestDigest;
 private int sx,sy,sz;
 // Main-thread only, one accepted cold-command request per player.
 private record DeferredTeleport(Location destination,UUID fromWorld,PlayerTeleportEvent.TeleportCause cause){}
 private final Map<UUID,DeferredTeleport> deferredTeleports=new HashMap<>();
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
   String mode=doc.get("mode").getAsString();trial=Boolean.getBoolean("wwl.engine.loopback-ci")
     && "true".equals(System.getenv("GITHUB_ACTIONS"))&&worldName.equals("wwl-city-engine-player-scratch")
     && (mode.equals("offline-only")&&doc.has("cold_exact")&&doc.get("cold_exact").getAsBoolean()
         || mode.equals("virtual-only-ci")&&plan.seed==8675309L&&plan.slices.size()==905);
   need((trial||mode.equals("player-qualified-dry-surface")||mode.equals("player-qualified-native-intents"))&&doc.get("decorations").getAsString().equals("native-whole-origins-buffer-v1"),"no player qualification or explicit decoration policy");
   registry=doc.get("native_registry_sha256").getAsString();need(registry.matches("[0-9a-f]{64}"),"registry pin");
   var spawn=doc.getAsJsonArray("spawn");need(spawn.size()==3,"confirmed spawn");
   sx=spawn.get(0).getAsInt();sy=spawn.get(1).getAsInt();sz=spawn.get(2).getAsInt();
   Map<NativeCityPlan.Key,Pin> m=new HashMap<>();
   for(var e:doc.getAsJsonObject("chunks").entrySet()){
    String[] coord=e.getKey().split(",",-1);need(coord.length==2,"certificate coord");
    var k=new NativeCityPlan.Key(Integer.parseInt(coord[0]),Integer.parseInt(coord[1]));var v=e.getValue().getAsJsonObject();
    var p=new Pin(v.get("source_pin").getAsString(),v.get("block_digest").getAsString(),v.get("native_marks").getAsInt());
    need(p.source.matches("[0-9a-f]{64}")&&p.blocks.matches("[0-9a-f]{64}")&&p.marks>=0&&(trial||!mode.equals("player-qualified-dry-surface")||p.marks==0)&&m.putIfAbsent(k,p)==null,"dry player certificate missing or unqualified");
   }
   need(m.keySet().equals(plan.slices.keySet())&&m.containsKey(new NativeCityPlan.Key(sx>>4,sz>>4)),"certificate incomplete or spawn unowned");
   pins.putAll(m);setFeatureDistance();
  }catch(Exception ex){throw new IllegalStateException("exact engine inputs refused",ex);}
 }
 void setFeatureDistance(){
  var dist=new HashMap<NativeCityPlan.Key,Integer>();
  for(var k:plan.slices.keySet())for(int a=-4;a<=4;a++)for(int b=-4;b<=4;b++)
   dist.merge(new NativeCityPlan.Key(k.x()+a,k.z()+b),Math.max(Math.abs(a),Math.abs(b)),Math::min);
  featureDistance=Map.copyOf(dist);
 }
 static Pin pin(NativeCityPlan.Key k,NativeCityPlan.Entry e){
  return new Pin(e.pin(),NativeCityPlan.semanticDigest(k.x(),k.z(),e.output()),e.output().postprocess().stream().mapToInt(List::size).sum());
 }
 boolean managed(int x,int z){return plan!=null&&plan.slices.containsKey(new NativeCityPlan.Key(x,z));}
 @Override public ChunkGenerator getDefaultWorldGenerator(String name,String id){
  need("confirmed-city".equals(id)&&worldName==null,"explicit confirmed-city generator only");
  spawnGeneration=getConfig().getBoolean("spawn-gen",true);
  if(!spawnGeneration){
   worldName=name;
   // No city generator means normal native terrain/structures/spawn. The
   // admission bridge still needs an explicit native-only identity binding.
   return null;
  }
  if(Boolean.getBoolean("wwl.engine.loopback-ci")&&System.getProperty("wwl.engine.acceptance.sha256")!=null)readExactInputs(name);
  else {worldName=name;trial=Boolean.getBoolean("wwl.engine.loopback-ci")&&"true".equals(System.getenv("GITHUB_ACTIONS"));}
  return new ChunkGenerator(){
   @Override public Location getFixedSpawnLocation(World w,Random r){need(initialized,"seed plan not ready");return trial&&Boolean.getBoolean("wwl.engine.staging-spawn")?new Location(w,0.5,100,0.5):new Location(w,sx+0.5,sy,sz+0.5);}
   @Override public boolean shouldGenerateNoise(WorldInfo i,Random r,int x,int z){need(initialized,"seed plan not ready");return !managed(x,z);}
   @Override public boolean shouldGenerateSurface(WorldInfo i,Random r,int x,int z){need(initialized,"seed plan not ready");return !managed(x,z);}
   @Override public boolean shouldGenerateCaves(WorldInfo i,Random r,int x,int z){need(initialized,"seed plan not ready");return !managed(x,z);}
   // FEATURES writes within a one-chunk halo. Keep whole origins outside
   // the owner buffer, increasing their density through the next three rings.
   @Override public boolean shouldGenerateDecorations(WorldInfo i,Random r,int x,int z){need(initialized,"seed plan not ready");return nativeOrigin(x,z);}
   @Override public boolean shouldGenerateStructures(WorldInfo i,Random r,int x,int z){return false;}
   @Override public boolean shouldGenerateMobs(WorldInfo i,Random r,int x,int z){need(initialized,"seed plan not ready");return !managed(x,z);}
   @Override public void generateNoise(WorldInfo i,Random r,int x,int z,ChunkData d){
    if(!managed(x,z))return;var k=new NativeCityPlan.Key(x,z);
    try{
     need(initialized&&!failed.contains(k)&&i.getSeed()==plan.seed&&d instanceof CraftChunkData,"unready native engine");
     long start=System.nanoTime();var e=plan.resolve(source,k);long resolved=System.nanoTime();
     plan.verifyLocalSupport(source,k,e);
     if(trial&&System.nanoTime()-start>1_000_000_000L)getLogger().info("WWL exact demand "+k+" resolve seconds="+((resolved-start)/1e9)+" support seconds="+((System.nanoTime()-resolved)/1e9)+" native constructions="+source.constructions()+" cache="+source.cachedChunks()+" cache-hits="+source.cacheHits()+" "+plan.preparedStats());
     var pin=pins.computeIfAbsent(k,key->pin(key,e));
     need(e.pin().equals(pin.source)&&NativeCityPlan.semanticDigest(x,z,e.output()).equals(pin.blocks)&&e.output().postprocess().stream().mapToInt(List::size).sum()==pin.marks,"on-demand native source/qualified slice changed");
     if((sx>>4)==x&&(sz>>4)==z){
      int lx=sx&15,lz=sz&15;var b=e.output().blocks();need(NativeCityPlan.air(b.get(NativeCityPlan.idx(lx,sy,lz)))&&NativeCityPlan.air(b.get(NativeCityPlan.idx(lx,sy+1,lz)))&&Bukkit.createBlockData(b.get(NativeCityPlan.idx(lx,sy-1,lz))).getMaterial().isSolid(),"spawn clearance/support");
     }
     String protectedHash=NativeCityPlan.protectedDigest(x,z,e);
     String receipt=protectedHash;
     var slice=new ChunkPublicationLedger.Slice(new ChunkPublicationLedger.Key(x,z),manifestDigest,pin.source,pin.blocks,receipt);
     var result=ledger.begin(slice,ChunkPublicationLedger.Observation.absent());
     need(result.decision()==ChunkPublicationLedger.Decision.WRITE_RESERVED&&reservations.putIfAbsent(k,result.record())==null,"unique virgin publication claim absent");
     if(trial){Path proof=getDataFolder().toPath().resolve("planned-protection");Files.createDirectories(proof);var json=new JsonObject();json.addProperty("digest",protectedHash);json.addProperty("mask",Base64.getEncoder().encodeToString(e.protectedCells().toByteArray()));json.addProperty("source_pin",pin.source);json.addProperty("prepared_semantic_digest",pin.blocks);json.addProperty("native_only_apron",plan.nativeOnlyApron(k,e));json.addProperty("native_marks",pin.marks);Files.writeString(proof.resolve("c."+x+"."+z+".json"),json.toString(),StandardOpenOption.CREATE_NEW);}
     var nativeChunk=((CraftChunkData)d).getHandle();need(nativeChunk instanceof ProtoChunk&&emitted.putIfAbsent(k,e.output())==null&&witnesses.putIfAbsent(k,new NativeCityPlan.Entry(null,null,e.output(),e.pin(),List.of(),e.protectedCells()))==null,"duplicate native physical generation");
     NativeCityPlan.physical((ProtoChunk)nativeChunk,e);
    }catch(Exception|LinkageError ex){failed.add(k);getLogger().log(java.util.logging.Level.SEVERE,"WWL ENGINE FAILED "+k,ex);throw new IllegalStateException(ex);}
   }
   @Override public void generateCaves(WorldInfo i,Random r,int x,int z,ChunkData d){
    if(!managed(x,z))return;var k=new NativeCityPlan.Key(x,z);
    try{
     var e=emitted.remove(k);
     if(e==null&&restoredPrepared.remove(k)){e=witnesses.get(k).output();preparedCarvers.remove(k);}
     Objects.requireNonNull(e);DirectVirtualEmission.transferCarverIntents((ProtoChunk)((CraftChunkData)d).getHandle(),e);
     need(preparedCarvers.add(k),"duplicate native stage");
    }catch(RuntimeException|LinkageError ex){failed.add(k);getLogger().log(java.util.logging.Level.SEVERE,"WWL ENGINE FAILED "+k,ex);throw ex;}
   }
  };
 }
 @EventHandler public void init(WorldInitEvent event){
  if(!Objects.equals(event.getWorld().getName(),worldName))return;
  try{
   var w=(CraftWorld)event.getWorld();
   if(!spawnGeneration){
    need(Guard.hookActive()&&FullCapBridge.hookActive(),"explicit native-only admission hooks");
    Path journal=getDataFolder().toPath().resolve("publication-ledger/world.uuid");
    need(!Files.exists(journal)&&!Files.exists(w.getWorldFolder().toPath().resolve("wwl-generated-city.json")),"spawn-gen cannot disable an existing managed city ledger");
    level=w.getHandle();
    registration=Guard.registerNativeIntents(worldName,w.getUID(),(x,z)->true,(x,z)->false,(x,z)->false,(x,z)->true,LevelChunk.class,(x,z,o)->false);
    FullCapBridge.arm(level,k->false,k->true);
    initialized=true;ready=true;
    getLogger().info("WWL spawn-gen disabled; native-only world, no city planning or physical pregen");return;
   }
   need((plan==null||w.getSeed()==plan.seed)&&Guard.hookActive()&&FullCapBridge.hookActive()&&w.getPlayers().isEmpty()&&w.getLoadedChunks().length==0,"fresh pinned world with native admission hooks");
   Path dir=getDataFolder().toPath().resolve("publication-ledger");
   Path owner=dir.resolve("world.uuid");
   boolean resume=Files.isRegularFile(owner,LinkOption.NOFOLLOW_LINKS);
   if(resume){
    need(Files.readString(owner).trim().equals(w.getUID().toString())&&Files.isRegularFile(dir.resolve("identity")),"wrong world identity");
   }else{
    for(String folder:List.of("region","entities","poi")){
     Path data=w.getWorldFolder().toPath().resolve(folder);
     if(Files.exists(data))try(var entries=Files.list(data)){need(entries.findAny().isEmpty(),"existing world content "+folder);}
    }
    if(Files.exists(dir))try(var files=Files.list(dir)){need(files.findAny().isEmpty(),"unbound world journal");}
   }
   @SuppressWarnings("unchecked") GameRule<Integer> radius=(GameRule<Integer>)GameRule.getByName("spawnChunkRadius");
   need(w.setGameRule(GameRule.SPAWN_RADIUS,0)&&radius!=null&&w.setGameRule(radius,0),"explicit no startup spawn-region pregeneration");
   level=w.getHandle();var settings=level.getServer().getWorldData().worldGenOptions();
   var generator=level.getChunkSource().getGenerator();if(generator instanceof CustomChunkGenerator wrapper)generator=wrapper.getDelegate();
   need(generator instanceof NoiseBasedChunkGenerator,"stock native delegate");
   source=new VirtualTerrainSource(new DetachedTerrain((NoiseBasedChunkGenerator)generator,level.registryAccess(),w.getSeed(),settings.generateStructures(),settings.generateBonusChest(),level.paperConfig().environment.generateFlatBedrock,registry==null?"063653af24cad54635f980cd3c3584626d7d0d41728363dd33f6a4683a41915d":registry),getConfig().getBoolean("city.fast-origin",false)?(trial?64:16):4,-1024,-1024,1024,1024,
       trial&&getConfig().getBoolean("city.fast-origin",false)?3:0);
   if(!resume&&Boolean.getBoolean("wwl.ci.profile-parity")&&"true".equals(System.getenv("GITHUB_ACTIONS"))){
    NativeSeedProfileParity.run(source,NativeSeedProfileParity.publicTargets(),getLogger()::info);
    GroundProjectionParity.run(source,List.of(new int[]{-21,22},new int[]{37,-29}),getLogger()::info);
    NativeGroundParity.run(source,List.of(new int[]{-15,11},new int[]{-21,22},new int[]{37,-29}),getLogger()::info);
    Path parity=Files.createTempDirectory("wwl-profile-parity-");
    NativeSeedProfileParity.parallelParity(source,parity.resolve("a"),-336,-305,352,383,getLogger()::info);
    NativeSeedProfileParity.parallelParity(source,parity.resolve("b"),592,623,-464,-433,getLogger()::info);
   }
   if(plan==null){
    var generated=SeedCityBootstrap.prepare(this,w,source,resume);
    plan=generated.plan();manifestDigest=plan.digest;registry=source.identity().registryDigest();
    sx=generated.x();sy=generated.y();sz=generated.z();
    setFeatureDistance();
   }
   ledger=new ChunkPublicationLedger(dir,manifestDigest);
   if(!resume)Files.writeString(owner,w.getUID().toString(),StandardOpenOption.CREATE_NEW);
   else restore(w);

   registration=Guard.registerNativeIntents(worldName,w.getUID(),(x,z)->{
    var k=new NativeCityPlan.Key(x,z);if(!managed(x,z))return true;if(sendReady.contains(k))return true;requested.add(k);return false;
   },(x,z)->managed(x,z)&&!committed.contains(new NativeCityPlan.Key(x,z)),
   (x,z)->committed.contains(new NativeCityPlan.Key(x,z)),(x,z)->!managed(x,z)||committed.contains(new NativeCityPlan.Key(x,z)),LevelChunk.class,this::qualifyNativeIntents);
   FullCapBridge.arm(level,k->managed((int)k,(int)(k>>>32)),k->committed.contains(new NativeCityPlan.Key((int)k,(int)(k>>>32))));
   initialized=true;ready=true;
   getServer().getScheduler().runTaskTimer(this,this::publish,1L,1L);
   getLogger().info("WWL ENGINE lazy normal generation ready; no physical regional pregen; planned "+plan.slices.size()+" city slices; whole native decoration origins with one-chunk safety halo and density gradient");
  }catch(Exception|LinkageError ex){ready=false;getLogger().log(java.util.logging.Level.SEVERE,"WWL ENGINE startup failed closed",ex);getServer().shutdown();throw new IllegalStateException(ex);}
 }
 void restore(CraftWorld w)throws Exception{
  for(var k:plan.slices.keySet()){
   var key=new ChunkPublicationLedger.Key(k.x(),k.z());
   var record=ledger.lookup(key).orElse(null);if(record==null)continue;
   var slice=record.slice();
   need(slice.key().equals(key)&&slice.worldPlanDigest().equals(manifestDigest),"journal source drift "+k);
   var oldPin=pins.get(k);
   if(oldPin!=null)need(slice.evidenceDigest().equals(oldPin.source)&&slice.sliceDigest().equals(oldPin.blocks),"legacy qualified journal drift "+k);
   var region=w.getWorldFolder().toPath().resolve("region/r."+Math.floorDiv(k.x(),32)+"."+Math.floorDiv(k.z(),32)+".mca");
   need(Files.isRegularFile(region,LinkOption.NOFOLLOW_LINKS),"existing claim has no region "+k);
   try(var f=new java.io.RandomAccessFile(region.toFile(),"r")){
    f.seek(4L*(Math.floorMod(k.x(),32)+32*Math.floorMod(k.z(),32)));int sector=f.readInt();
    need((sector>>>8)>=2&&(sector&255)>0&&((long)(sector>>>8)+(sector&255))*4096L<=f.length(),"missing or incomplete region slot "+k);
   }
   if(record.state()==ChunkPublicationLedger.State.COMMITTED){
    // A historical receipt authorizes delivery, never a restoration of
    // original blocks over subsequent gameplay or player modifications.
    committed.add(k);sendReady.add(k);awaitTick.add(k);
   }else{
    // No new claim, no physical world write. Recompute bounded witnesses
    // and wait for the original native generation to complete on demand.
    var e=plan.resolve(source,k);
    var pin=pins.computeIfAbsent(k,key2->pin(key2,e));
    need(e.pin().equals(slice.evidenceDigest())&&NativeCityPlan.semanticDigest(k.x(),k.z(),e.output()).equals(slice.sliceDigest())
      &&NativeCityPlan.protectedDigest(k.x(),k.z(),e).equals(slice.expectedFullDigest()),"restored slice witness drift "+k);
    reservations.put(k,record);
    witnesses.put(k,new NativeCityPlan.Entry(null,null,e.output(),e.pin(),List.of(),e.protectedCells()));
    restoredPrepared.add(k);preparedCarvers.add(k);
   }
  }
  getLogger().info("WWL ENGINE RESUMED committed="+committed.size()+" prepared="+restoredPrepared.size()+" no physical replay");
 }
 @EventHandler public void login(PlayerLoginEvent e){
  if(!ready||Boolean.getBoolean("wwl.engine.loopback-ci")&&(!"WWLCIProbe".equals(e.getPlayer().getName())||e.getAddress()==null||!e.getAddress().isLoopbackAddress()))
   e.disallow(PlayerLoginEvent.Result.KICK_OTHER,"Exact native city policy not ready");
 }
 private boolean canMove(Location to){return to!=null&&to.getWorld()!=null&&(!to.getWorld().getName().equals(worldName)||!managed(to.getBlockX()>>4,to.getBlockZ()>>4)||sendReady.contains(new NativeCityPlan.Key(to.getBlockX()>>4,to.getBlockZ()>>4)));}
 @EventHandler(priority=EventPriority.HIGHEST) public void move(PlayerMoveEvent e){if(!canMove(e.getTo()))e.setCancelled(true);}
 @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void teleport(PlayerTeleportEvent e){
  var p=e.getPlayer();var id=p.getUniqueId();deferredTeleports.remove(id);
  var to=e.getTo();
  // This guard remains authoritative before asynchronous work and again when
  // the accepted command is resumed. Never load an unadmitted managed target.
  if(!canMove(to)){e.setCancelled(true);return;}
  if(!ready||e.getCause()!=PlayerTeleportEvent.TeleportCause.COMMAND||!to.getWorld().getName().equals(worldName))return;
  int cx=to.getBlockX()>>4,cz=to.getBlockZ()>>4;
  if(to.getWorld().isChunkLoaded(cx,cz))return;
  // The command has already been authorized by the ordinary server path.
  // Paper 1.21.1 getChunkAtAsync completes on its main thread; do not join it
  // or issue any generation/ticket request except this accepted destination.
  e.setCancelled(true);
  var request=new DeferredTeleport(to.clone(),p.getWorld().getUID(),e.getCause());
  deferredTeleports.put(id,request);
  if(trial)getLogger().info("WWL async command destination requested "+cx+","+cz);
  to.getWorld().getChunkAtAsync(cx,cz,true,true).whenComplete((chunk,error)->{
   if(!Bukkit.isPrimaryThread()){getLogger().warning("WWL cold command callback was not on server thread");return;}
   if(deferredTeleports.get(id)!=request)return;
   if(error!=null||chunk==null||chunk.getX()!=cx||chunk.getZ()!=cz){
    deferredTeleports.remove(id,request);
    getLogger().warning("WWL async command destination unavailable "+cx+","+cz+" error="+(error==null?"none":error)+" returned="+(chunk==null?"null":chunk.getX()+","+chunk.getZ()));return;
   }
   if(!request.destination().getWorld().isChunkLoaded(cx,cz)){
    if(trial)getLogger().info("WWL async command exact chunk ready but not registered "+cx+","+cz+"; one deferred tick");
    // A successful exact async result can precede registration. Allow one
    // ordinary main-thread tick only; never issue another load or ticket.
    Bukkit.getScheduler().runTask(this,()->resumeDeferredTeleport(p,id,request,cx,cz));
   }else resumeDeferredTeleport(p,id,request,cx,cz);
  });
 }
 private void resumeDeferredTeleport(Player p,UUID id,DeferredTeleport request,int cx,int cz){
  if(!deferredTeleports.remove(id,request))return;
  if(!ready||!p.isOnline()||!p.getWorld().getUID().equals(request.fromWorld())||!canMove(request.destination()))return;
  if(!request.destination().getWorld().isChunkLoaded(cx,cz)){
   getLogger().warning("WWL async command exact chunk still not registered "+cx+","+cz);return;
  }
  // Resume through the ordinary teleport event, now with the exact
  // destination already loaded. Other event subscribers may still deny it.
  boolean moved=p.teleport(request.destination(),request.cause());
  if(trial)getLogger().info("WWL async command destination completed "+cx+","+cz+" moved="+moved);
 }
 @EventHandler public void quit(PlayerQuitEvent e){deferredTeleports.remove(e.getPlayer().getUniqueId());}
 void publish(){
  if(!ready)return;
  for(var k:awaitTick){var h=level.moonrise$getChunkTaskScheduler().chunkHolderManager.getChunkHolder(k.x(),k.z());if(h!=null&&h.isTickingReady()&&h.isEntityTickingReady()){awaitTick.remove(k);getLogger().info("WWL ENGINE TICK RELEASE "+k.x()+","+k.z());}}
  for(var k:wetSeen){
   if(committed.contains(k)||failed.contains(k)||!recorded.add(k))continue;
   try{
    var f=intentReceipt(k);String pin=pins.get(k).source;
    if(Files.exists(f))need(Files.readString(f).equals(pin),"native intent receipt changed");
    else Files.writeString(f,pin,StandardOpenOption.CREATE_NEW);
   }catch(Exception ex){failed.add(k);getLogger().log(java.util.logging.Level.SEVERE,"WWL ENGINE FAILED intent persistence "+k,ex);}
  }
  int budget=2;
  for(var k:requested){
   if(sendReady.contains(k)||failed.contains(k)||!preparedCarvers.contains(k))continue;if(budget<=0)break;
   try{
    var holder=level.moonrise$getChunkTaskScheduler().chunkHolderManager.getChunkHolder(k.x(),k.z());
    if(holder==null||!holder.isFullChunkReady())continue;
    need(!holder.isTickingReady()&&!holder.isEntityTickingReady(),"unpublished target already ticking");
    var chunk=level.getChunkSource().moonrise$getFullChunkIfLoaded(k.x(),k.z());
    if(chunk==null||!chunk.moonrise$isPostProcessingDone())continue;
    budget--;var pin=pins.get(k);var e=Objects.requireNonNull(witnesses.get(k));
    if(!(chunk.getBlockEntitiesPos().isEmpty()&&Arrays.stream(chunk.getPostProcessing()).allMatch(m->m==null||m.isEmpty())&&chunk.getUpgradeData().isEmpty()))
     throw new IllegalStateException("unqualified FULL metadata "+metadata(k,chunk,e));
    var gravity=verifyNativeGravityTicks(k,chunk,e);
    String actual=DirectVirtualEmission.fullDigest(chunk),receipt=NativeCityPlan.protectedDigest(k.x(),k.z(),e);int changed=0,fluidTicks=0;
    if(pin.marks==0){if(chunk.getFluidTicks().count()!=0||!actual.equals(pin.blocks)){
      changed=verifyNativeEffects(k,chunk,e);fluidTicks=verifyFluidTicks(k,chunk);
      need(changed>0||fluidTicks>0,"unexplained dry native digest drift");
      need(fluidTicks>0||restoredPrepared.contains(k),"unmarked fluid transition without native tick");
      // The journal commits protected geometry when ordinary neighbors may flow.
     }}
    else {need(wetSeen.contains(k)||restoredPrepared.contains(k)&&Files.isRegularFile(intentReceipt(k))&&Files.readString(intentReceipt(k)).equals(pin.source),"original native marks were not qualified before postprocess");changed=verifyNativeEffects(k,chunk,e);fluidTicks=verifyFluidTicks(k,chunk);receipt=NativeCityPlan.protectedDigest(k.x(),k.z(),e);}
    var r=ledger.commit(reservations.get(k),ChunkPublicationLedger.Observation.full(receipt));need(r.state()==ChunkPublicationLedger.State.COMMITTED,"durable commit refused");
    committed.add(k);FullCapBridge.refreshAfterReceipt(level,k.x(),k.z());sendReady.add(k);requested.remove(k);awaitTick.add(k);witnesses.remove(k);
    getLogger().info("WWL ENGINE COMMITTED "+k.x()+","+k.z()+" scope="+receipt+" protected="+NativeCityPlan.protectedDigest(k.x(),k.z(),e)+" actual="+actual+" nativeMarks="+pin.marks+" nativeFluidChanges="+changed+" nativeFluidTicks="+fluidTicks+" nativeGravityTicks="+gravity.ticks()+" nativeGravityFalling="+gravity.falling());
   }catch(Exception|LinkageError ex){failed.add(k);getLogger().log(java.util.logging.Level.SEVERE,"WWL ENGINE publication failed closed "+k,ex);}
  }
 }
 Path intentReceipt(NativeCityPlan.Key k){return getDataFolder().toPath().resolve("publication-ledger").resolve("intent."+k.x()+"."+k.z());}
 boolean qualifyNativeIntents(int x,int z,Object object){
  var k=new NativeCityPlan.Key(x,z);var e=witnesses.get(k);var pin=pins.get(k);
  if(!ready||failed.contains(k)||e==null||pin==null||pin.marks<=0||!(object instanceof LevelChunk chunk))return false;
  try{
   need(Bukkit.isPrimaryThread()&&preparedCarvers.contains(k),"native intent before owned prefeature");
   var actual=chunk.getPostProcessing();var expected=e.output().postprocess();
   need(actual.length==expected.size(),"native mark section count");
   for(int section=0;section<actual.length;section++){
    List<Integer> list=new ArrayList<>();if(actual[section]!=null)for(short value:actual[section])list.add((int)value&0xffff);
    need(list.equals(expected.get(section)),"native ordered mark drift");
    for(int mark:list){
     int i=section*4096+(mark&15)+16*((mark>>>8)&15)+256*((mark>>>4)&15);
     String s=e.output().blocks().get(i);
     boolean stableIce=plan.smoothRepair&&s.equals("minecraft:packed_ice");
     need(s.startsWith("minecraft:water[")||s.startsWith("minecraft:lava[")||stableIce,"unqualified native mark type "+s);
     need(!e.protectedCells().get(i),"native mark intersects authored protection "+k+" "+i+" "+s);
     if(stableIce){
      var state=chunk.getBlockState(k.x()*16+(i&15),i/256-64,k.z()*16+((i>>>4)&15));
      need(DetachedTerrain.name(state).equals(s)&&state.getFluidState().isEmpty(),"native stable packed ice mark state drift "+k+" "+i);
      if(trial)getLogger().info("WWL ENGINE NATIVE STABLE MARK "+k+" voxel="+i+" "+s);
     }
    }
   }
   verifyNativeEffects(k,chunk,e);
   wetSeen.add(k);getLogger().info("WWL ENGINE NATIVE INTENTS "+x+","+z+" exact original marks="+pin.marks);
   return true;
  }catch(RuntimeException|LinkageError ex){failed.add(k);getLogger().log(java.util.logging.Level.SEVERE,"WWL ENGINE native intent FAILED "+k,ex);return false;}
 }
 static String metadata(NativeCityPlan.Key k,LevelChunk chunk,NativeCityPlan.Entry e){
  var b=new StringBuilder("blockEntities=").append(chunk.getBlockEntitiesPos().size());
  for(var p:chunk.getBlockEntitiesPos().stream().limit(16).toList())b.append(" BE ").append(p).append(" ").append(DetachedTerrain.name(chunk.getBlockState(p)));
  b.append(" blockTicks=").append(chunk.getBlockTicks().count());
  if(chunk.getBlockTicks() instanceof net.minecraft.world.ticks.LevelChunkTicks<?> ticks){
   for(var t:ticks.getAll().limit(16).toList()){
    var p=t.pos();int ix=NativeCityPlan.idx(p.getX()&15,p.getY(),p.getZ()&15);
    b.append(" ACTIVE ").append(t.type()).append(" ").append(p).append(" protected=").append(e.protectedCells().get(ix)).append(" actual=").append(DetachedTerrain.name(chunk.getBlockState(p)));
   }
   try{
    var pending=PENDING.get(ticks);
    if(pending instanceof List<?> list)for(var item:list.stream().limit(16).toList())if(item instanceof net.minecraft.world.ticks.SavedTick<?> t){
     var p=t.pos();int ix=NativeCityPlan.idx(p.getX()&15,p.getY(),p.getZ()&15);
     b.append(" PENDING ").append(t.type()).append(" ").append(p).append(" protected=").append(e.protectedCells().get(ix)).append(" actual=").append(DetachedTerrain.name(chunk.getBlockState(p)));
    }
   }catch(Exception ex){b.append(" pending-inspection-refused=").append(ex.getClass().getSimpleName());}
  }
  int post=0;
  for(var section:chunk.getPostProcessing())if(section!=null)post+=section.size();
  b.append(" postprocess=").append(post).append(" upgradeEmpty=").append(chunk.getUpgradeData().isEmpty());
  return b.toString();
 }
 record GravityProof(int ticks,int falling){}
 static boolean gravityState(String state){
  return Set.of("minecraft:sand","minecraft:red_sand","minecraft:gravel").contains(state);
 }
 static boolean freeForGravity(net.minecraft.world.level.block.state.BlockState state){
  return net.minecraft.world.level.block.FallingBlock.isFree(state);
 }
 boolean plannedProtection(NativeCityPlan.Key own,NativeCityPlan.Entry entry,int x,int y,int z,Map<NativeCityPlan.Key,NativeCityPlan.Entry> nearby){
  var target=new NativeCityPlan.Key(x>>4,z>>4);
  if(!managed(target.x(),target.z()))return false;
  var e=target.equals(own)?entry:nearby.computeIfAbsent(target,key->plan.resolve(source,key));
  return e.protectedCells().get(NativeCityPlan.idx(x&15,y,z&15));
 }
 boolean verifyGravityTick(NativeCityPlan.Key k,LevelChunk chunk,NativeCityPlan.Entry e,Object type,net.minecraft.core.BlockPos p,Map<NativeCityPlan.Key,NativeCityPlan.Entry> nearby){
  need(type instanceof net.minecraft.world.level.block.Block block&&gravityState(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).toString()),"unqualified native block tick type "+type+" at "+p);
  int x=p.getX(),z=p.getZ(),y=p.getY();
  need((x>>4)==k.x()&&(z>>4)==k.z()&&y>=-63&&y<320,"native gravity tick outside source chunk "+p);
  int lx=x&15,lz=z&15;
  String expected=e.output().blocks().get(NativeCityPlan.idx(lx,y,lz)),actual=DetachedTerrain.name(chunk.getBlockState(p));
  need(gravityState(expected)&&expected.equals(actual)&&chunk.getBlockState(p).getBlock()==type&&!e.protectedCells().get(NativeCityPlan.idx(lx,y,lz)),"gravity tick is not exact unchanged native substrate "+p+" "+expected+" -> "+actual);
  // A contiguous stack of native gravity blocks may react when the lowest
  // block loses support. Check both the support chain and the whole possible
  // vertically falling corridor before delivering the chunk. Do not drop ticks.
  int top=y;
  while(top<319&&gravityState(DetachedTerrain.name(chunk.getBlockState(x,top+1,z)))){
   top++;
   int idx=NativeCityPlan.idx(lx,top,lz);
   need(!e.protectedCells().get(idx)&&e.output().blocks().get(idx).equals(DetachedTerrain.name(chunk.getBlockState(x,top,z))),"gravity cascade could touch authored or changed block "+x+","+top+","+z);
  }
  int base=y-1;boolean falling=false;
  for(;base>=-64;base--){
   int idx=NativeCityPlan.idx(lx,base,lz);var state=chunk.getBlockState(x,base,z);String now=DetachedTerrain.name(state),prior=e.output().blocks().get(idx);
   need(!e.protectedCells().get(idx),"native gravity path touches authored support "+x+","+base+","+z);
   if(gravityState(now)){
    need(now.equals(prior),"native gravity support chain changed "+x+","+base+","+z);
    continue;
   }
   if(freeForGravity(state)){
    // Native fluid intents may already have changed ordinary air/water/lava
    // here; the existing native-effects witness separately qualifies that.
    need(now.equals(prior)||ordinaryFluidState(now)&&ordinaryFluidState(prior),"native gravity path has unqualified change "+x+","+base+","+z);
    falling=true;continue;
   }
   need(now.equals(prior)&&NativeCityPlan.solid(now)&&!NativeCityPlan.fluid(now)&&!Bukkit.createBlockData(now).getMaterial().hasGravity(),"native gravity landing support unknown "+x+","+base+","+z+" "+prior+" -> "+now);
   break;
  }
  need(base>=-64,"native gravity path has no qualified solid landing");
  if(falling){
   // Vanilla FallingBlock spawns at cell center with zero horizontal
   // velocity. It applies vertical gravity, so the corridor is this column.
   // Protect a one-cell collision margin, including adjacent city slices,
   // and reject authored blocks anywhere above/below in this support column.
   for(int yy=-64;yy<320;yy++)need(!plannedProtection(k,e,x,yy,z,nearby),"falling native column under authored support "+x+","+yy+","+z);
   for(int yy=base;yy<=top;yy++)for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++)
    need(!plannedProtection(k,e,x+dx,yy,z+dz,nearby),"falling native path intersects authored collision margin "+(x+dx)+","+yy+","+(z+dz));
  }
  return falling;
 }
 GravityProof verifyNativeGravityTicks(NativeCityPlan.Key k,LevelChunk chunk,NativeCityPlan.Entry e){
  if(chunk.getBlockTicks().count()==0)return new GravityProof(0,0);
  need(chunk.getBlockTicks() instanceof net.minecraft.world.ticks.LevelChunkTicks<?>,"native gravity queue class");
  var ticks=(net.minecraft.world.ticks.LevelChunkTicks<?>)chunk.getBlockTicks();
  var active=ticks.getAll().toList();int falling=0,count=0;
  var nearby=new HashMap<NativeCityPlan.Key,NativeCityPlan.Entry>();
  for(var tick:active){if(verifyGravityTick(k,chunk,e,tick.type(),tick.pos(),nearby))falling++;count++;}
  try{
   Object pending=PENDING.get(ticks);List<?> stored=pending==null?List.of():(List<?>)pending;
   for(Object value:stored){need(value instanceof net.minecraft.world.ticks.SavedTick<?>,"native gravity SavedTick required");
    var tick=(net.minecraft.world.ticks.SavedTick<?>)value;
    if(verifyGravityTick(k,chunk,e,tick.type(),tick.pos(),nearby))falling++;count++;
   }
   need(count==ticks.count(),"unaccounted native gravity ticks "+k);
   return new GravityProof(count,falling);
  }catch(IllegalAccessException ex){throw new IllegalStateException(ex);}
 }
 static boolean ordinaryFluidState(String s){return NativeCityPlan.air(s)||s.startsWith("minecraft:water[")||s.startsWith("minecraft:lava[");}
 static int verifyNativeEffects(NativeCityPlan.Key k,LevelChunk chunk,NativeCityPlan.Entry e){
  int changed=0;
  for(int y=-64;y<320;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
   int i=NativeCityPlan.idx(x,y,z);String before=e.output().blocks().get(i),after=DetachedTerrain.name(chunk.getBlockState(k.x()*16+x,y,k.z()*16+z));
   if(before.equals(after))continue;
   boolean cooled=before.startsWith("minecraft:lava[")&&
     (before.equals("minecraft:lava[level=0]")?after.equals("minecraft:obsidian"):after.equals("minecraft:cobblestone"))||
     before.startsWith("minecraft:water[")&&after.equals("minecraft:stone");
   need(!e.protectedCells().get(i)&&(ordinaryFluidState(before)&&ordinaryFluidState(after)||cooled),"native effect changed authored or non-fluid state "+k+" "+x+","+y+","+z+" "+before+" -> "+after);
   changed++;
  }
  for(int q=-16;q<=79;q++)for(int z=0;z<4;z++)for(int x=0;x<4;x++)need(e.output().biomes().get(((q+16)*4+z)*4+x).equals(chunk.getNoiseBiome(k.x()*4+x,q,k.z()*4+z).unwrapKey().orElseThrow().location().toString()),"native biome drift");
  return changed;
 }
 private static final java.lang.reflect.Field PENDING=pendingField();
 static java.lang.reflect.Field pendingField(){
  try{
   // Same exact pinned class contract used for the native leaf tick proof.
   new LeafTickReplay();
   var f=net.minecraft.world.ticks.LevelChunkTicks.class.getDeclaredField("pendingTicks");f.setAccessible(true);return f;
  }catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}
 }
 static void verifyFluid(NativeCityPlan.Key k,Object type,net.minecraft.core.BlockPos pos){
  need(type instanceof net.minecraft.world.level.material.Fluid,"native nonfluid scheduled");
  String id=net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey((net.minecraft.world.level.material.Fluid)type).toString();
  need(Set.of("minecraft:water","minecraft:flowing_water","minecraft:lava","minecraft:flowing_lava").contains(id)
    &&(pos.getX()>>4)==k.x()&&(pos.getZ()>>4)==k.z()&&pos.getY()>=-64&&pos.getY()<320,"unqualified fluid tick "+k+" "+id+" at "+pos);
 }
 static int verifyFluidTicks(NativeCityPlan.Key k,LevelChunk chunk){
  need(chunk.getFluidTicks() instanceof net.minecraft.world.ticks.LevelChunkTicks<?>,"native fluid queue class");
  var ticks=(net.minecraft.world.ticks.LevelChunkTicks<?>)chunk.getFluidTicks();
  var list=ticks.getAll().toList();
  for(var tick:list)verifyFluid(k,tick.type(),tick.pos());
  // getAll() enumerates active scheduled ticks only. A reloaded FULL-only
  // owner may also carry serialized, not-yet-unpacked native SavedTicks.
  try{
   Object pending=PENDING.get(ticks);List<?> stored=pending==null?List.of():(List<?>)pending;
   for(Object v:stored){
    need(v instanceof net.minecraft.world.ticks.SavedTick<?>,"native SavedTick required");
    var tick=(net.minecraft.world.ticks.SavedTick<?>)v;verifyFluid(k,tick.type(),tick.pos());
   }
   need(list.size()+stored.size()==ticks.count(),"unaccounted native fluid ticks "+k);
   return ticks.count();
  }catch(IllegalAccessException ex){throw new IllegalStateException(ex);}
 }
 @Override public void onDisable(){ready=false;deferredTeleports.clear();try{if(registration!=null)registration.close();}catch(Exception e){throw new IllegalStateException(e);}finally{if(source!=null)source.closeExactWorkers();}}
}
