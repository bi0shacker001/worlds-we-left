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
 static final long SEED=Boolean.getBoolean("wwl.virtual.scout")?Long.getLong("wwl.virtual.seed",20261223L):20261223L;
 record Target(int x,int z){}
 private static final Set<Target> TARGETS=Set.of(new Target(-32,31),new Target(37,-29));
 private final Map<Target,DetachedTerrain.Comparison> results=new ConcurrentHashMap<>();
 private volatile DetachedTerrain sampler;
 private volatile VirtualTerrainSource virtualSource;
 private final java.util.concurrent.ExecutorService profileWorker=java.util.concurrent.Executors.newSingleThreadExecutor(r->{
  Thread t=new Thread(r,"wwl-detached-profile");t.setDaemon(true);return t;
 });
 private final java.util.concurrent.atomic.AtomicBoolean profileBusy=new java.util.concurrent.atomic.AtomicBoolean();
 @Override public void onDisable(){profileWorker.shutdownNow();}
 private synchronized VirtualTerrainSource getOrCreateVirtualSource(CraftWorld w){
  if(virtualSource==null)virtualSource=new VirtualTerrainSource(getOrCreateSampler(w),4,-512,-512,512,512);
  return virtualSource;
 }
 @Override public ChunkGenerator getDefaultWorldGenerator(String name,String id){
  if(!NAME.equals(name)||!"detached-reference".equals(id)||!Boolean.getBoolean("wwl.virtual.scratch"))throw new IllegalArgumentException("explicit isolated native reference only");
  return new ChunkGenerator(){
   @Override public Location getFixedSpawnLocation(World w,Random ignored){return new Location(w,0.5,90,0.5);}
   @Override public boolean shouldGenerateNoise(WorldInfo i,Random r,int x,int z){return true;}
   @Override public boolean shouldGenerateSurface(WorldInfo i,Random r,int x,int z){return true;}
   @Override public boolean shouldGenerateCaves(WorldInfo i,Random r,int x,int z){return true;}
   @Override public boolean shouldGenerateDecorations(WorldInfo i,Random r,int x,int z){return false;}
   @Override public boolean shouldGenerateStructures(WorldInfo i,Random r,int x,int z){return false;}
   @Override public boolean shouldGenerateMobs(WorldInfo i,Random r,int x,int z){return false;}
   @Override public void generateCaves(WorldInfo info,Random ignored,int cx,int cz,ChunkData data){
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
  if(c.getName().equalsIgnoreCase("wwlvirtualscout"))return scout(args);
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

 private boolean scout(String[] args){
  if(!Boolean.getBoolean("wwl.virtual.scout")||args.length!=4)throw new IllegalArgumentException("explicit isolated sparse scout required");
  int minCx=Integer.parseInt(args[0]),maxCx=Integer.parseInt(args[1]),minCz=Integer.parseInt(args[2]),maxCz=Integer.parseInt(args[3]);
  if(minCx>maxCx||minCz>maxCz||(long)(maxCx-minCx+1)*(maxCz-minCz+1)>3072||Math.max(Math.abs(minCx),Math.abs(maxCx))>512||Math.max(Math.abs(minCz),Math.abs(maxCz))>512)throw new IllegalArgumentException("bounded dense lattice");
  World world=getServer().getWorld(NAME);
  if(!(world instanceof CraftWorld w)||w.getSeed()!=SEED||!w.getPlayers().isEmpty()||!Set.of(42L,8675309L,20261223L).contains(SEED))throw new IllegalArgumentException("public scout identity");
  if(!profileBusy.compareAndSet(false,true))throw new IllegalStateException("one analytical task");
  var source=getOrCreateVirtualSource(w);
  profileWorker.execute(()->{
   try{
    var rows=new ArrayList<Map<String,Object>>();
    for(int zchunk=minCz;zchunk<=maxCz;zchunk++)for(int xchunk=minCx;xchunk<=maxCx;xchunk++){
     var evidence=source.chunk(xchunk,zchunk);
     var cols=new ArrayList<List<Object>>();int missing=0;
     for(int lz=2;lz<16;lz+=4)for(int lx=2;lx<16;lx+=4){
      int x=xchunk*16+lx,z=zchunk*16+lz;
      var candidate=source.sample(x,z);
      if(candidate.isEmpty()){missing++;continue;}
      var c=candidate.orElseThrow();int y=c.groundY();
      Integer water=null;
      for(var run:c.runs())if(run.maxY()>=y&&(run.state().startsWith("minecraft:water")||run.state().startsWith("minecraft:ice")||run.state().startsWith("minecraft:packed_ice")||run.state().startsWith("minecraft:blue_ice")))water=water==null?run.maxY():Math.max(water,run.maxY());
      cols.add(Arrays.asList(x,z,y,water,c.biome(y)));
     }
     var row=new LinkedHashMap<String,Object>();row.put("cx",xchunk);row.put("cz",zchunk);row.put("source_sha256",evidence.digest());row.put("unknown_columns",missing);row.put("marks",evidence.markCount());row.put("fluid_cells",evidence.nonAirFluidCells());row.put("columns",cols);rows.add(row);
     if(rows.size()%64==0)getLogger().info("WWL VIRTUAL SCOUT "+rows.size()+" samples");
    }
    Map<String,Object> doc=new LinkedHashMap<>();doc.put("schema_version",1);doc.put("world_seed",SEED);doc.put("stage","SURFACE_AND_CARVERS");doc.put("provenance","exact Paper133 detached native virtual denser four-block analytical lattice columns; NOT physical/complete/final terrain");
    doc.put("registry_sha256",source.identity().registryDigest());doc.put("sampler_version",source.identity().samplerVersion());doc.put("settings_sha256",source.identity().settingsDigest());doc.put("chunk_bounds",List.of(minCx,maxCx,minCz,maxCz));doc.put("profile_bounds",List.of(minCx*16,maxCx*16+15,minCz*16,maxCz*16+15));doc.put("stride_chunks",1);doc.put("sample_local",List.of(2,6,10,14));doc.put("column_format",List.of("x","z","ground_y","water_or_ice_top_y","surface_biome"));doc.put("chunks",rows);
    java.nio.file.Path dir=getDataFolder().toPath();java.nio.file.Files.createDirectories(dir);
    var path=dir.resolve("dense-native-scout.json");java.nio.file.Files.writeString(path,new com.google.gson.Gson().toJson(doc)+"\n",java.nio.file.StandardOpenOption.CREATE_NEW);
    getLogger().info("WWL VIRTUAL SCOUT DONE chunks="+rows.size());
   }catch(Exception|LinkageError ex){getLogger().log(java.util.logging.Level.SEVERE,"WWL VIRTUAL SCOUT FAILED",ex);}
   finally{profileBusy.set(false);}
  });return true;
 }

}
