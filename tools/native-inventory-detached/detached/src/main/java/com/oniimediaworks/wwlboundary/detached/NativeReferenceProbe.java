package com.oniimediaworks.wwlboundary.detached;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.generator.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.generator.CraftChunkData;
import org.bukkit.craftbukkit.generator.CustomChunkGenerator;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Controlled CI scratch harness only: physical reference world generates vanilla
 * terrain, disables decoration/mobs/structures, compares at native generateCaves
 * callback immediately AFTER vanilla delegate AIR carvers, before FEATURES.
 */
public final class NativeReferenceProbe extends JavaPlugin {
 static final String NAME="wwl-virtual-scratch";
 static final long SEED=20261223L;
 record Target(int x,int z){}
 private static final Set<Target> TARGETS=Set.of(new Target(-32,31),new Target(37,-29));
 private final Map<Target,DetachedTerrain.Comparison> results=new ConcurrentHashMap<>();
 private volatile DetachedTerrain sampler;
 private volatile VirtualTerrainSource virtualSource;
 private volatile boolean directMode;
 private volatile boolean integratedMode;
 private volatile boolean playerMode,nativeSpruceMode;
 private volatile NativeSpruceGroupPlan spruceGroupPlan;
 boolean nativeSpruceMode(){return nativeSpruceMode;}
 private NativePlayerGate playerGate;
 boolean playerMode(){return playerMode;}
 private boolean isIntegratedTarget(int x,int z){return integratedMode&&z==IntegratedVirtualFixture.CZ&&(x==IntegratedVirtualFixture.AX||x==IntegratedVirtualFixture.BX);}
 @Override public void onEnable(){
  if(Boolean.getBoolean("wwl.virtual.player-scratch"))try{
   Class.forName("ca.spottedleaf.moonrise.patches.chunk_system.player.RegionizedPlayerChunkLoader$PlayerChunkLoaderData",true,getServer().getClass().getClassLoader());
   Class.forName("ca.spottedleaf.moonrise.patches.chunk_system.scheduling.NewChunkHolder",true,getServer().getClass().getClassLoader());
  }catch(ClassNotFoundException ex){throw new IllegalStateException("exact startup native agents unavailable",ex);}
  if(Boolean.getBoolean("wwl.square.preview-fixture")){
   if(!"true".equals(System.getenv("GITHUB_ACTIONS"))||!"1".equals(System.getenv("WWL_DESIGNATED_BUILD"))||!Boolean.getBoolean("wwl.virtual.scratch"))
    throw new IllegalStateException("square preview requires designated isolated scratch");
   getServer().getPluginManager().registerEvents(new org.bukkit.event.Listener(){
    @org.bukkit.event.EventHandler public void worldInit(org.bukkit.event.world.WorldInitEvent event){
     World w=event.getWorld();
     if(!NAME.equals(w.getName()))return;
     if((w.getSeed()!=123L&&w.getSeed()!=-987654321L)||w.getLoadedChunks().length!=0)
      throw new IllegalStateException("square preview requires fresh designated scratch");
     @SuppressWarnings("unchecked") GameRule<Integer> radius=(GameRule<Integer>)GameRule.getByName("spawnChunkRadius");
     if(!w.setGameRule(GameRule.SPAWN_RADIUS,0)||radius==null||!w.setGameRule(radius,0))
      throw new IllegalStateException("square preview requires no spawn-region pregeneration");
     getLogger().info("WWL SQUARE preview startup spawn chunk radius disabled");
    }
   },this);
  }
  playerGate=new NativePlayerGate(this);
  getServer().getPluginManager().registerEvents(playerGate,this);
 }
 private volatile IntegratedVirtualFixture integratedPlan;
 private Set<Target> directTargets=Set.of();
 private final Map<Target,DetachedTerrain.Snapshot> directEmitted=new ConcurrentHashMap<>();
 private final Map<Target,String> directPins=new ConcurrentHashMap<>();
 private final Set<Target> directValidated=ConcurrentHashMap.newKeySet();
 private final Map<Target,String> fullInitial=new ConcurrentHashMap<>();
 private final java.util.concurrent.atomic.AtomicBoolean directBusy=new java.util.concurrent.atomic.AtomicBoolean();
 private boolean allowExactMarks;
 private synchronized NativeSpruceGroupPlan spruceGroup(CraftWorld world){
  if(spruceGroupPlan==null){
   getLogger().info("WWL NATIVE GROUP reserve pair before actual sampler; prior authored ecology output discarded");
   spruceGroupPlan=NativeSpruceGroupPlan.prepare(getOrCreateVirtualSource(world),integrated(world),getOrCreateSampler(world).configuredSpruce(),getLogger()::info);
  }
  return spruceGroupPlan;
 }
 private synchronized IntegratedVirtualFixture integrated(CraftWorld world){
  if(integratedPlan==null)integratedPlan=IntegratedVirtualFixture.prepare(getOrCreateVirtualSource(world),getLogger()::info,playerMode);
  return integratedPlan;
 }
 private boolean isDirect(int x,int z){return directMode&&directTargets.contains(new Target(x,z));}
 private static Set<Target> parseTargets(String spec){
  String[] pairs=spec.split(";",-1);if(pairs.length!=2)throw new IllegalArgumentException("exactly two direct targets");
  Set<Target> result=new HashSet<>();
  for(String pair:pairs){String[] xy=pair.split(",",-1);if(xy.length!=2)throw new IllegalArgumentException("target coordinate");
   int x=Integer.parseInt(xy[0]),z=Integer.parseInt(xy[1]);
   if(x< -128||x>128||z< -128||z>128||!result.add(new Target(x,z)))throw new IllegalArgumentException("bounded distinct target");
  }
  var list=new ArrayList<>(result);
  int d=Math.abs(list.get(0).x-list.get(1).x)+Math.abs(list.get(0).z-list.get(1).z);
  if(d!=1)throw new IllegalArgumentException("adjacent direct targets required");
  return Set.copyOf(result);
 }
 private final java.util.concurrent.ExecutorService profileWorker=java.util.concurrent.Executors.newSingleThreadExecutor(r->{
  Thread t=new Thread(r,"wwl-detached-profile");t.setDaemon(true);return t;
 });
 private final java.util.concurrent.atomic.AtomicBoolean profileBusy=new java.util.concurrent.atomic.AtomicBoolean();
 @Override public void onDisable(){
  profileWorker.shutdownNow();
  if(playerGate!=null)playerGate.close();
  if(directMode){World w=getServer().getWorld(NAME);if(w!=null)w.removePluginChunkTickets(this);}
 }
 private synchronized VirtualTerrainSource getOrCreateVirtualSource(CraftWorld w){
  if(virtualSource==null)virtualSource=new VirtualTerrainSource(getOrCreateSampler(w),4,-128,-128,128,128);
  return virtualSource;
 }
 @Override public ChunkGenerator getDefaultWorldGenerator(String name,String id){
  if(!NAME.equals(name)||!Set.of("detached-reference","detached-direct","detached-integrated","detached-integrated-player","detached-integrated-player-spruce").contains(id)||!Boolean.getBoolean("wwl.virtual.scratch"))throw new IllegalArgumentException("explicit isolated native reference only");
  nativeSpruceMode=id.equals("detached-integrated-player-spruce");
  playerMode=id.equals("detached-integrated-player")||nativeSpruceMode;
  integratedMode=id.equals("detached-integrated")||playerMode;
  directMode=id.equals("detached-direct")||integratedMode;
  if(directMode){
   directTargets=playerMode?Set.of(new Target(-21,22),new Target(-20,22),new Target(-32,31)):integratedMode?Set.of(new Target(IntegratedVirtualFixture.AX,IntegratedVirtualFixture.CZ),new Target(IntegratedVirtualFixture.BX,IntegratedVirtualFixture.CZ)):parseTargets(System.getProperty("wwl.virtual.direct.targets","-32,31;-31,31"));
   allowExactMarks=Boolean.getBoolean("wwl.virtual.direct.allow-exact-marks");
  }
  return new ChunkGenerator(){
   @Override public Location getFixedSpawnLocation(World w,Random ignored){return new Location(w,0.5,90,0.5);}
   @Override public boolean shouldGenerateNoise(WorldInfo i,Random r,int x,int z){return !isDirect(x,z);}
   @Override public boolean shouldGenerateSurface(WorldInfo i,Random r,int x,int z){return !isDirect(x,z);}
   @Override public boolean shouldGenerateCaves(WorldInfo i,Random r,int x,int z){return !isDirect(x,z);}
   @Override public boolean shouldGenerateDecorations(WorldInfo i,Random r,int x,int z){return false;}
   @Override public boolean shouldGenerateStructures(WorldInfo i,Random r,int x,int z){return false;}
   @Override public boolean shouldGenerateMobs(WorldInfo i,Random r,int x,int z){return false;}
   @Override public void generateNoise(WorldInfo info,Random ignored,int cx,int cz,ChunkData data){
    if(!isDirect(cx,cz))return;
    Target target=new Target(cx,cz);
    try{
     if(!(info instanceof CraftWorld w)||!(data instanceof CraftChunkData cd)||!(cd.getHandle() instanceof ProtoChunk p)||
        !w.getName().equals(NAME)||w.getSeed()!=SEED)throw new IllegalStateException("direct scratch identity");
     DetachedTerrain.Snapshot exact;
     String sourcePin;int marks,fluids;
     if(isIntegratedTarget(cx,cz)){
      var effect=nativeSpruceMode?spruceGroup(w).entry(cx,cz):null;
      var planned=effect==null?integrated(w).entry(cx,cz):effect.geometry();
      exact=planned.output();sourcePin=planned.sourceDigest()+":plan="+planned.planDigest();marks=planned.marks();fluids=planned.fluids();
      if(playerMode)playerGate.reserve(cx,cz,sourcePin,exact,effect==null?null:effect.partition());
      DirectVirtualEmission.emitIntegrated(p,planned,getLogger()::info);
     }else{
      var evidence=getOrCreateVirtualSource(w).chunk(cx,cz);
      if((playerMode||!allowExactMarks)&&!evidence.dryReplayEligible())throw new IllegalStateException("non-dry direct source; explicit exact-mark scratch trial required");
      exact=evidence.snapshot();sourcePin=evidence.digest();marks=evidence.markCount();fluids=evidence.nonAirFluidCells();
     }
     if(!isIntegratedTarget(cx,cz)){if(playerMode)playerGate.reserve(cx,cz,sourcePin,exact);DirectVirtualEmission.emit(p,exact);}
     if(directEmitted.putIfAbsent(target,exact)!=null)throw new IllegalStateException("duplicate direct noise callback");
     directPins.put(target,sourcePin);
     getLogger().info("WWL VIRTUAL DIRECT NOISE "+cx+","+cz+" digest="+sourcePin+" marks="+marks+" fluids="+fluids);
    }catch(RuntimeException|Error ex){getLogger().log(java.util.logging.Level.SEVERE,"WWL VIRTUAL DIRECT NOISE FAILED "+target,ex);throw ex;}
   }
   @Override public void generateCaves(WorldInfo info,Random ignored,int cx,int cz,ChunkData data){
    if(isDirect(cx,cz)){
     Target target=new Target(cx,cz);
     try{
      if(!(data instanceof CraftChunkData cd)||!(cd.getHandle() instanceof ProtoChunk p))throw new IllegalStateException("expected direct ProtoChunk");
      var source=Objects.requireNonNull(directEmitted.get(target),"missing analytical direct source");
      DirectVirtualEmission.transferCarverIntents(p,source);
      if(!directValidated.add(target))throw new IllegalStateException("duplicate direct cave callback");
      if(playerMode){
       if(nativeSpruceMode&&isIntegratedTarget(cx,cz)){
        if(!(info instanceof CraftWorld w))throw new IllegalStateException("native spruce world identity unavailable");
        playerGate.stageLeafTicks(cx,cz,p,spruceGroup(w).entry(cx,cz));
       }
       playerGate.carversVerified(cx,cz);
      }
      getLogger().info("WWL VIRTUAL DIRECT PREFEATURE PASS "+cx+","+cz+" states=98304 quarts=1536 exact marks="+source.postprocess().stream().mapToInt(List::size).sum()+" source="+directPins.get(target));
     }catch(RuntimeException|Error ex){getLogger().log(java.util.logging.Level.SEVERE,"WWL VIRTUAL DIRECT CARVERS FAILED "+target,ex);throw ex;}
     return;
    }
    if(directMode)return;
    Target target=new Target(cx,cz);if(!TARGETS.contains(target))return;
    try{
    if(!(info instanceof CraftWorld w)||!(data instanceof CraftChunkData cd)||!w.getName().equals(NAME)||w.getSeed()!=SEED)throw new IllegalStateException("scratch identity");
    ChunkAccess handle=cd.getHandle();if(!(handle instanceof ProtoChunk p))throw new IllegalStateException("expected native reference ProtoChunk");
    var nativeSnapshot=DetachedTerrain.snapshot(p); // exact native after CARVERS; never retain live ProtoChunk beyond callback
    DetachedTerrain local=getOrCreateSampler(w);
    var detached=local.sample(cx,cz);
    var verdict=DetachedTerrain.compare(nativeSnapshot,detached);
    // Repeat exact sample once to exercise deterministic second construction.
    var repeat=DetachedTerrain.compare(detached,local.sample(cx,cz));
    if(!verdict.pass()||!repeat.pass())throw new IllegalStateException("native detached mismatch "+target+" native="+verdict+" repeat="+repeat);
    results.put(target,verdict);
    getLogger().info("WWL DETACHED PASS "+cx+","+cz+" "+verdict+" repeat="+repeat+" registry="+local.fingerprint());
    }catch(RuntimeException|Error ex){getLogger().log(java.util.logging.Level.SEVERE,"WWL DETACHED native callback exception "+target,ex);throw ex;}
   }
  };
 }
 synchronized DetachedTerrain getOrCreateSampler(CraftWorld w){
  if(sampler!=null)return sampler;
  var level=w.getHandle();var gen=level.getChunkSource().getGenerator();
  if(gen instanceof CustomChunkGenerator wrapper)gen=wrapper.getDelegate();
  if(!(gen instanceof NoiseBasedChunkGenerator vanilla))throw new IllegalStateException("not native noise delegate");
  var options=level.getServer().getWorldData().worldGenOptions();
  sampler=new DetachedTerrain(vanilla,level.registryAccess(),level.getSeed(),options.generateStructures(),options.generateBonusChest(),level.paperConfig().environment.generateFlatBedrock,System.getProperty("wwl.virtual.registry.sha256"));
  return sampler;
 }
 @Override public boolean onCommand(CommandSender sender,Command c,String l,String[] args){
  if(!(sender instanceof ConsoleCommandSender))return true;
  if(c.getName().equalsIgnoreCase("wwlvirtualprofile"))return profile(args);
  if(c.getName().equalsIgnoreCase("wwlvirtualfeature"))return featureProbe(args);
  if(c.getName().equalsIgnoreCase("wwlvirtualdirect"))return directCommand(args);
  if(directMode)throw new IllegalStateException("reference command not available in direct mode");
  if(args.length==1&&args[0].equals("fingerprint")){
   World world=getServer().getWorld(NAME);
   if(!(world instanceof CraftWorld w)||!Boolean.getBoolean("wwl.virtual.scratch")||w.getSeed()!=SEED||!w.getPlayers().isEmpty())throw new IllegalStateException("scratch identity");
   var level=w.getHandle();var options=level.getServer().getWorldData().worldGenOptions();
   if(options.generateStructures()||options.generateBonusChest()||level.paperConfig().environment.generateFlatBedrock)throw new IllegalStateException("structure/bonus unsupported");
   var nativeGen=level.getChunkSource().getGenerator();
   if(nativeGen instanceof CustomChunkGenerator wrapper)nativeGen=wrapper.getDelegate();
   if(!(nativeGen instanceof NoiseBasedChunkGenerator n))throw new IllegalStateException("not native delegate");
   DetachedTerrain.verifyExactClasses();
   getLogger().info("WWL DETACHED REGISTRY FINGERPRINT "+RegistryFingerprint.of(level.registryAccess(),n));return true;
  }
  if(args.length==1&&args[0].equals("parallel")){
   World world=getServer().getWorld(NAME);
   if(!(world instanceof CraftWorld w)||!Boolean.getBoolean("wwl.virtual.scratch")||w.getSeed()!=SEED||!w.getPlayers().isEmpty()||!profileBusy.compareAndSet(false,true))throw new IllegalStateException("exact parallel scratch scope");
   var nativeSampler=getOrCreateSampler(w);
   profileWorker.execute(()->{
    try{ParallelExactParity.run(nativeSampler,getLogger()::info);}
    catch(RuntimeException|Error ex){getLogger().log(java.util.logging.Level.SEVERE,"WWL PARALLEL EXACT FAILED",ex);}
    finally{profileBusy.set(false);}
   });return true;
  }
  // Explicit hosted scratch-only diagnostic; one exact detached CARVERS
  // chunk, no physical world requests, no published runtime city manifest.
  if(args.length==3&&(args[0].equals("square-profile")||args[0].equals("square-full"))){
   boolean full=args[0].equals("square-full");
   World world=getServer().getWorld(NAME);
   if(!(world instanceof CraftWorld w)||!Boolean.getBoolean("wwl.virtual.scratch")||
      !Boolean.getBoolean("wwl.square.preview-fixture")||!"true".equals(System.getenv("GITHUB_ACTIONS"))||
      !"1".equals(System.getenv("WWL_DESIGNATED_BUILD"))||
      (w.getSeed()!=123L&&w.getSeed()!=-987654321L)||!w.getPlayers().isEmpty())
    throw new IllegalStateException("square profile requires designated isolated scratch");
   int cx=Integer.parseInt(args[1]),cz=Integer.parseInt(args[2]);
   if(cx< -17||cx>16||cz< -17||cz>16||w.isChunkLoaded(cx,cz)||!profileBusy.compareAndSet(false,true))
    throw new IllegalStateException("bounded single square profile");
   var source=getOrCreateVirtualSource(w);
   profileWorker.execute(()->{
    String success;
    try{
     var id=source.identity();
     java.nio.file.Path path=java.nio.file.Path.of((full?"square-full-":"square-profile-")+cx+"-"+cz+".json");
     if(full){
      var evidence=source.chunk(cx,cz);
      Map<String,Object> doc=new TreeMap<>();
      doc.put("schema","wwl-square-native-full/v1");
      doc.put("world_seed",id.seed());doc.put("settings",id.settingsDigest());
      doc.put("registry",id.registryDigest());doc.put("boundary",id.boundaryRevisionDigest());
      doc.put("terrain_stage",NativeSeedProfile.CARVERS_STAGE);doc.put("physical_chunk_generation",false);
      doc.put("cx",cx);doc.put("cz",cz);doc.put("native_sha256",evidence.digest());
      doc.put("mark_count",evidence.markCount());doc.put("snapshot",evidence.snapshot());
      java.nio.file.Files.writeString(path,new com.google.gson.Gson().toJson(doc),java.nio.file.StandardOpenOption.CREATE_NEW);
     }else NativeSeedProfile.write(source,path,cx*16,cx*16+15,cz*16,cz*16+15);
     success="WWL SQUARE NATIVE "+(full?"FULL":"PROFILE")+" DONE "+cx+","+cz+" "+id.seed()+" "+
        id.settingsDigest()+" "+id.registryDigest()+" "+id.boundaryRevisionDigest();
    }catch(Exception|LinkageError ex){getLogger().log(java.util.logging.Level.SEVERE,"WWL SQUARE NATIVE PROFILE FAILED",ex);return;}
    finally{profileBusy.set(false);}
    getLogger().info(success);
   });return true;
  }
  if(args.length!=2)return true;
  int x=Integer.parseInt(args[0]),z=Integer.parseInt(args[1]);Target t=new Target(x,z);World w=getServer().getWorld(NAME);
  if(w==null||!TARGETS.contains(t)||!w.getPlayers().isEmpty())throw new IllegalStateException("scratch native reference only");
  w.getChunkAtAsync(x,z,true).whenComplete((chunk,error)->{
   if(error!=null||chunk==null||!results.containsKey(t))getLogger().log(java.util.logging.Level.SEVERE,"WWL DETACHED FAILED "+x+","+z,error);
   else getLogger().info("WWL DETACHED FULL "+x+","+z+" native prefeature proof passed");
  });return true;
 }
 // No physical world requests in this command. Main thread captures immutable
 // native delegate/identity once, one bounded asynchronous analytical task.
 private boolean profile(String[] args){
  if(args.length<1||args.length>8||args.length%2!=0)throw new IllegalArgumentException("wwlvirtualprofile <block x> <block z> [up to four pairs]");
  World world=getServer().getWorld(NAME);
  if(!(world instanceof CraftWorld w)||!Boolean.getBoolean("wwl.virtual.scratch")||w.getSeed()!=SEED||!w.getPlayers().isEmpty())
   throw new IllegalStateException("scratch identity");
  var options=w.getHandle().getServer().getWorldData().worldGenOptions();
  if(options.generateStructures()||options.generateBonusChest()||w.getHandle().paperConfig().environment.generateFlatBedrock)throw new IllegalStateException("unsupported native settings");
  if(!profileBusy.compareAndSet(false,true))throw new IllegalStateException("one detached profile task at a time");
  try{
   int[] coords=Arrays.stream(args).mapToInt(Integer::parseInt).toArray();
   var source=getOrCreateVirtualSource(w);
   profileWorker.execute(()->{
    try{
     for(int i=0;i<coords.length;i+=2){
      int x=coords[i],z=coords[i+1];
      var chunk=source.chunk(Math.floorDiv(x,16),Math.floorDiv(z,16));
      var col=source.sample(x,z).orElseThrow(()->new IllegalArgumentException("unqualified top substrate"));
      getLogger().info("WWL VIRTUAL PROFILE x="+x+" z="+z+" ground="+col.groundY()+" state="+col.state(col.groundY())+
       " biome="+col.biome(col.groundY())+" runs="+col.runs().size()+" quarts="+col.biomeQuarts().size()+
       " marks="+chunk.markCount()+" fluid="+chunk.nonAirFluidCells()+" dry="+chunk.dryReplayEligible()+" source="+chunk.digest()+
       " cache="+source.cachedChunks()+" builds="+source.constructions());
     }
     getLogger().info("WWL VIRTUAL PROFILE DONE pairs="+coords.length/2);
    }catch(RuntimeException|Error ex){getLogger().log(java.util.logging.Level.SEVERE,"WWL VIRTUAL PROFILE FAILED",ex);}
    finally{profileBusy.set(false);}
   });
  }catch(RuntimeException|Error ex){profileBusy.set(false);throw ex;}
  return true;
 }

 private boolean directCommand(String[] args){
  if(!directMode||playerMode||args.length!=2)throw new IllegalArgumentException("direct fixture only: wwlvirtualdirect <chunk x> <chunk z>");
  int x=Integer.parseInt(args[0]),z=Integer.parseInt(args[1]);Target t=new Target(x,z);
  World world=getServer().getWorld(NAME);
  if(!(world instanceof CraftWorld w)||!directTargets.contains(t)||!w.getPlayers().isEmpty())throw new IllegalStateException("direct scratch domain");
  if(!directBusy.compareAndSet(false,true))throw new IllegalStateException("one direct request at a time");
  if(!Objects.equals(w.getGameRuleValue(GameRule.RANDOM_TICK_SPEED),0)){directBusy.set(false);throw new IllegalStateException("set randomTickSpeed 0 before trial");}
  try{
   w.getChunkAtAsync(x,z,true).whenComplete((chunk,error)->{
    // Bukkit main thread owns full chunk digest and ticket lifecycle.
    getServer().getScheduler().runTask(this,()->{
     try{
      if(error!=null||chunk==null||!directValidated.contains(t))throw new IllegalStateException("direct full callback without prefeature proof",error);
      // Keep only requested (already FULL) target chunks loaded for temporal check.
      if(!w.addPluginChunkTicket(x,z,this)&&!fullInitial.containsKey(t))throw new IllegalStateException("could not retain full target");
      var level=w.getHandle();
      var nms=level.getChunkSource().moonrise$getFullChunkIfLoaded(x,z);
      if(nms==null)throw new IllegalStateException("requested FULL target unavailable");
      String digest=DirectVirtualEmission.fullDigest(nms);
      String prior=fullInitial.putIfAbsent(t,digest);
      if(prior!=null&&!prior.equals(digest))throw new IllegalStateException("previous FULL target changed "+t);
      for(var e:fullInitial.entrySet()){
       var old=level.getChunkSource().moonrise$getFullChunkIfLoaded(e.getKey().x,e.getKey().z);
       if(old==null||!DirectVirtualEmission.fullDigest(old).equals(e.getValue()))throw new IllegalStateException("earlier FULL target changed or unloaded "+e.getKey());
       getLogger().info("WWL VIRTUAL DIRECT FULL STABLE "+e.getKey().x+","+e.getKey().z+" semantic="+e.getValue());
      }
      getLogger().info("WWL VIRTUAL DIRECT REQUEST DONE "+x+","+z+" full="+digest+" priorCount="+fullInitial.size());
     }catch(RuntimeException|Error ex){getLogger().log(java.util.logging.Level.SEVERE,"WWL VIRTUAL DIRECT FULL FAILED",ex);}
     finally{directBusy.set(false);}
    });
   });
  }catch(RuntimeException|Error ex){directBusy.set(false);throw ex;}
  return true;
 }

 private boolean featureProbe(String[] args){
  if(args.length>1||(args.length==1&&!args[0].equals("spruce"))||playerMode)throw new IllegalArgumentException("wwlvirtualfeature [spruce] isolated analytical probe only");
  World world=getServer().getWorld(NAME);
  if(!(world instanceof CraftWorld w)||!Boolean.getBoolean("wwl.virtual.scratch")||w.getSeed()!=SEED||!w.getPlayers().isEmpty())
   throw new IllegalStateException("scratch identity");
  if(!profileBusy.compareAndSet(false,true))throw new IllegalStateException("one detached task at a time");
  try{
   var source=getOrCreateVirtualSource(w);boolean spruce=args.length==1;
   var nativeFeature=spruce?null:getOrCreateSampler(w).configuredMushroom();
   var detached=getOrCreateSampler(w);
   var nativeTree=spruce?detached.configuredSpruce():null;
   profileWorker.execute(()->{
    try{if(spruce)NativeTreeFixture.run(source,nativeTree,detached,getLogger()::info);else NativeFeatureFixture.run(source,nativeFeature,getLogger()::info);}
    catch(RuntimeException|Error ex){getLogger().log(java.util.logging.Level.SEVERE,"WWL NATIVE FEATURE FAILED",ex);}
    finally{profileBusy.set(false);}
   });
  }catch(RuntimeException|Error ex){profileBusy.set(false);throw ex;}
  return true;
 }

}
