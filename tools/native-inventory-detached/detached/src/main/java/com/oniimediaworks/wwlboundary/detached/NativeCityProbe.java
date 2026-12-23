package com.oniimediaworks.wwlboundary.detached;

import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.generator.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.world.WorldInitEvent;
import wwl.fullcap.FullCapBridge;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.generator.*;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;
import java.security.*;
import java.nio.charset.StandardCharsets;

/** Isolated real native city emission, never a user world or player admission. */
public final class NativeCityProbe extends JavaPlugin implements Listener {
 static final String NAME="wwl-city-public-scratch";
 NativeCityPlan plan;
 VirtualTerrainSource source;
 final Map<NativeCityPlan.Key,String> expected=new ConcurrentHashMap<>(),pins=new ConcurrentHashMap<>();
 final Map<NativeCityPlan.Key,Integer> nativeMarks=new ConcurrentHashMap<>();
 final Map<NativeCityPlan.Key,String> protectedHashes=new ConcurrentHashMap<>(),protectedMasks=new ConcurrentHashMap<>();
 record Drift(int blocks,int authored,int biomes,int unsupported){}
 final Map<NativeCityPlan.Key,Drift> drift=new ConcurrentHashMap<>();
 final Map<NativeCityPlan.Key,DetachedTerrain.Snapshot> emitted=new ConcurrentHashMap<>();
 final Set<NativeCityPlan.Key> carvers=ConcurrentHashMap.newKeySet();
 final ExecutorService worker=Executors.newSingleThreadExecutor();
 volatile boolean qualified=false,failed=false;
 boolean busy=false;
 static void need(boolean b,String m){if(!b)throw new IllegalStateException(m);}
 @Override public void onEnable(){
  try{Class.forName("ca.spottedleaf.moonrise.patches.chunk_system.scheduling.NewChunkHolder",true,getServer().getClass().getClassLoader());}catch(ClassNotFoundException ex){throw new IllegalStateException(ex);}
  need(FullCapBridge.hookActive(),"exact offline FULL-only cap unavailable");getServer().getPluginManager().registerEvents(this,this);
 }
 @EventHandler public void init(WorldInitEvent e){if(e.getWorld().getName().equals(NAME)){
  var w=(CraftWorld)e.getWorld();need(plan!=null&&w.getSeed()==plan.seed&&w.getLoadedChunks().length==0,"virgin capped scratch");
  int minX=plan.slices.keySet().stream().mapToInt(NativeCityPlan.Key::x).min().orElseThrow()-2,maxX=plan.slices.keySet().stream().mapToInt(NativeCityPlan.Key::x).max().orElseThrow()+2;
  int minZ=plan.slices.keySet().stream().mapToInt(NativeCityPlan.Key::z).min().orElseThrow()-2,maxZ=plan.slices.keySet().stream().mapToInt(NativeCityPlan.Key::z).max().orElseThrow()+2;
  FullCapBridge.arm(w.getHandle(),k->(int)k>=minX&&(int)k<=maxX&&(int)(k>>>32)>=minZ&&(int)(k>>>32)<=maxZ,k->false);
  getLogger().info("WWL CITY OFFLINE FULL ONLY scope bound; no managed ticking prior to cold map");
 }}
 @Override public void onDisable(){worker.shutdownNow();}
 @EventHandler public void login(PlayerLoginEvent e){e.disallow(PlayerLoginEvent.Result.KICK_OTHER,"Offline public exact city acceptance only");}
 @Override public ChunkGenerator getDefaultWorldGenerator(String name,String id){
  need(Boolean.getBoolean("wwl.city.public-scratch")&&NAME.equals(name)&&"native-city".equals(id),"explicit public scratch");
  try{plan=new NativeCityPlan(Path.of("city-plan.json"));}catch(Exception ex){throw new IllegalStateException(ex);}
  return new ChunkGenerator(){
   @Override public Location getFixedSpawnLocation(World w,Random r){return new Location(w,12000.5,100,12000.5);}
   boolean owns(int x,int z){return plan.slices.containsKey(new NativeCityPlan.Key(x,z));}
   @Override public boolean shouldGenerateNoise(WorldInfo i,Random r,int x,int z){return !owns(x,z);}
   @Override public boolean shouldGenerateSurface(WorldInfo i,Random r,int x,int z){return !owns(x,z);}
   @Override public boolean shouldGenerateCaves(WorldInfo i,Random r,int x,int z){return !owns(x,z);}
   @Override public boolean shouldGenerateDecorations(WorldInfo i,Random r,int x,int z){return false;}
   @Override public boolean shouldGenerateStructures(WorldInfo i,Random r,int x,int z){return false;}
   @Override public boolean shouldGenerateMobs(WorldInfo i,Random r,int x,int z){return false;}
   @Override public void generateNoise(WorldInfo i,Random r,int x,int z,ChunkData d){
    if(!owns(x,z))return;
    var k=new NativeCityPlan.Key(x,z);
    try{
     need(qualified&&!failed&&i.getSeed()==plan.seed&&d instanceof CraftChunkData,"unconfirmed city physical request");
     var entry=plan.resolve(source,k);
     need(Objects.equals(pins.get(k),entry.pin())&&Objects.equals(expected.get(k),digest(x,z,entry.output())),"native city preflight changed");
     var p=((CraftChunkData)d).getHandle();need(p instanceof ProtoChunk,"not virgin proto");
     need(emitted.putIfAbsent(k,entry.output())==null,"duplicate physical city request");
     NativeCityPlan.physical((ProtoChunk)p,entry);
     getLogger().info("WWL CITY PHYSICAL "+x+","+z+" plan="+plan.digest);
    }catch(RuntimeException|Error ex){failed=true;getLogger().log(java.util.logging.Level.SEVERE,"WWL CITY FAIL noise "+k,ex);throw ex;}
   }
   @Override public void generateCaves(WorldInfo i,Random r,int x,int z,ChunkData d){
    if(!owns(x,z))return;var k=new NativeCityPlan.Key(x,z);
    try{
     var e=Objects.requireNonNull(emitted.remove(k),"missing physical snapshot");
     DirectVirtualEmission.transferCarverIntents((ProtoChunk)((CraftChunkData)d).getHandle(),e);
     need(carvers.add(k),"duplicate native city carvers");
    }catch(RuntimeException|Error ex){failed=true;getLogger().log(java.util.logging.Level.SEVERE,"WWL CITY FAIL carvers "+k,ex);throw ex;}
   }
  };
 }
 static String digest(int x,int z,DetachedTerrain.Snapshot s){
  try{
   var h=MessageDigest.getInstance("SHA-256");var d=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),h));
   d.writeInt(x);d.writeInt(z);
   for(String v:s.blocks())put(d,v);for(String v:s.biomes())put(d,v);d.flush();return HexFormat.of().formatHex(h.digest());
  }catch(Exception e){throw new IllegalStateException(e);}
 }
 static void put(DataOutputStream d,String s)throws IOException{byte[] b=s.getBytes(StandardCharsets.UTF_8);d.writeInt(b.length);d.write(b);}
 void assertVirgin(CraftWorld w,NativeCityPlan.Key k)throws Exception{
  need(w.getHandle().getChunkIfLoadedImmediately(k.x(),k.z())==null,"city target already resident");
  var path=w.getWorldFolder().toPath().resolve("region").resolve("r."+Math.floorDiv(k.x(),32)+"."+Math.floorDiv(k.z(),32)+".mca");
  if(Files.exists(path))try(var f=new RandomAccessFile(path.toFile(),"r")){f.seek(4L*(Math.floorMod(k.x(),32)+32*Math.floorMod(k.z(),32)));need(f.readInt()==0,"city target already persisted");}
 }
 @Override public boolean onCommand(CommandSender s,Command c,String l,String[] a){
  if(!(s instanceof ConsoleCommandSender)||a.length!=1)return true;
  var w=(CraftWorld)Bukkit.getWorld(NAME);
  need(w!=null&&w.getSeed()==plan.seed&&Bukkit.getOnlinePlayers().isEmpty()&&Objects.equals(w.getGameRuleValue(GameRule.RANDOM_TICK_SPEED),0)&&!failed,"isolated exact scratch only");
  try{
   if(a[0].equals("qualify")){
    need(source==null&&!qualified&&!busy,"one qualification");
    for(var k:plan.slices.keySet())assertVirgin(w,k);
    var n=w.getHandle();var options=n.getServer().getWorldData().worldGenOptions();var gen=n.getChunkSource().getGenerator();if(gen instanceof CustomChunkGenerator wrapper)gen=wrapper.getDelegate();
    need(gen instanceof NoiseBasedChunkGenerator,"native delegate");
    source=new VirtualTerrainSource(new DetachedTerrain((NoiseBasedChunkGenerator)gen,n.registryAccess(),plan.seed,options.generateStructures(),options.generateBonusChest(),n.paperConfig().environment.generateFlatBedrock,System.getProperty("wwl.virtual.registry.sha256")),4,-1024,-1024,1024,1024);
    worker.execute(()->{
     try{
      List<NativeCityPlan.Key> order=ordered();
      int rejected=0;Map<String,Integer> reasons=new TreeMap<>();List<NativeCityPlan.Support> supports=new ArrayList<>();
      for(var k:order){
       try{var e=plan.resolve(source,k);expected.put(k,digest(k.x(),k.z(),e.output()));pins.put(k,e.pin());nativeMarks.put(k,e.output().postprocess().stream().mapToInt(List::size).sum());supports.addAll(e.support());protectedHashes.put(k,NativeCityPlan.protectedDigest(k.x(),k.z(),e));protectedMasks.put(k,Base64.getEncoder().encodeToString(e.protectedCells().toByteArray()));}
       catch(IllegalArgumentException ex){rejected++;String message=ex.getMessage();String category=message==null?"unknown":message.split(" at | [0-9]+ ",2)[0];reasons.merge(category,1,Integer::sum);if(rejected<=30)getLogger().warning("WWL CITY VIRTUAL REFUSAL "+k+" "+message);}
       if((expected.size()+rejected)%64==0)getLogger().info("WWL CITY VIRTUAL PROGRESS qualified="+expected.size()+" rejected="+rejected+" total="+order.size());
      }
      need(rejected==0,"full city native rejects="+rejected+" reasons="+reasons);
      String supportProof=NativeCityPlan.verifySupport(supports,source);getLogger().info("WWL CITY SUPPORT "+supportProof);
      plan.verifyIrrigation(source);
      Bukkit.getScheduler().runTask(this,()->{
       try{for(var k:order)assertVirgin(w,k);
        var doc=new com.google.gson.JsonObject();doc.addProperty("schema_version",1);doc.addProperty("world_seed",plan.seed);doc.addProperty("plan_sha256",plan.digest);doc.addProperty("native_registry_sha256",source.identity().registryDigest());
        doc.addProperty("support_proof",supportProof);doc.addProperty("mode","offline-only");doc.addProperty("decorations","disabled-for-isolated-geometry-test");
        var chunks=new com.google.gson.JsonObject();for(var k:order){var item=new com.google.gson.JsonObject();item.addProperty("source_pin",pins.get(k));item.addProperty("block_digest",expected.get(k));item.addProperty("native_marks",nativeMarks.get(k));item.addProperty("protected_digest",protectedHashes.get(k));item.addProperty("protected_mask",protectedMasks.get(k));chunks.add(k.x()+","+k.z(),item);}doc.add("chunks",chunks);
        Files.writeString(Path.of("native-city-preflight.json"),new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(doc),StandardOpenOption.CREATE_NEW);
        qualified=true;getLogger().info("WWL CITY QUALIFIED "+order.size()+" virtual slices; zero physical targets; plan="+plan.digest+" native mark chunks="+nativeMarks.values().stream().filter(v->v>0).count());
       }catch(Exception ex){failed=true;getLogger().log(java.util.logging.Level.SEVERE,"WWL CITY FAIL virgin qualification",ex);}
      });
     }catch(Exception|LinkageError ex){failed=true;getLogger().log(java.util.logging.Level.SEVERE,"WWL CITY FAIL virtual qualification",ex);}
    });return true;
   }
   need(a[0].equals("generate")&&qualified&&!busy,"qualify then generate once");
   busy=true;var order=ordered();if(Boolean.getBoolean("wwl.city.reverse"))Collections.reverse(order);
   next(w,order,0,new ArrayDeque<>());return true;
  }catch(Exception ex){failed=true;getLogger().log(java.util.logging.Level.SEVERE,"WWL CITY FAIL command",ex);return true;}
 }
 List<NativeCityPlan.Key> ordered(){var l=new ArrayList<>(plan.slices.keySet());l.sort(Comparator.comparingInt(NativeCityPlan.Key::z).thenComparingInt(NativeCityPlan.Key::x));return l;}
 void next(CraftWorld w,List<NativeCityPlan.Key> order,int i,ArrayDeque<NativeCityPlan.Key> retained){
  if(failed)return;
  if(i==order.size()){
   getLogger().info("WWL CITY FULL COMPLETE "+i+" scoped slices; observed digest drift="+drift.size()+"; begin unowned baseline context for offline map only");
   int minX=order.stream().mapToInt(NativeCityPlan.Key::x).min().orElseThrow(),maxX=order.stream().mapToInt(NativeCityPlan.Key::x).max().orElseThrow();
   int minZ=order.stream().mapToInt(NativeCityPlan.Key::z).min().orElseThrow(),maxZ=order.stream().mapToInt(NativeCityPlan.Key::z).max().orElseThrow();
   need((long)(maxX-minX+1)*(maxZ-minZ+1)<=2304,"offline map bounds");
   List<NativeCityPlan.Key> context=new ArrayList<>();for(int z=minZ;z<=maxZ;z++)for(int x=minX;x<=maxX;x++){var k=new NativeCityPlan.Key(x,z);if(!plan.slices.containsKey(k))context.add(k);}
   nextContext(w,context,0,retained);return;
  }
  var k=order.get(i);
  w.getChunkAtAsync(k.x(),k.z(),true).whenComplete((chunk,error)->Bukkit.getScheduler().runTask(this,()->{
   try{
    need(error==null&&chunk!=null&&carvers.contains(k),"city FULL callback missing exact carvers "+k+" "+error);
    var full=w.getHandle().getChunkSource().moonrise$getFullChunkIfLoaded(k.x(),k.z());
    need(full!=null,"FULL missing "+k);String actual=DirectVirtualEmission.fullDigest(full);
    if(!actual.equals(expected.get(k)))drift.put(k,diagnose(w,k,full,actual));
    var holder=w.getHandle().moonrise$getChunkTaskScheduler().chunkHolderManager.getChunkHolder(k.x(),k.z());need(holder!=null&&!holder.isTickingReady()&&!holder.isEntityTickingReady(),"offline managed chunk ticked");
    need(w.addPluginChunkTicket(k.x(),k.z(),this),"retain FULL ticket failed");
    retained.add(k);
    if(retained.size()>16){var old=retained.remove();w.removePluginChunkTicket(old.x(),old.z(),this);}
    getLogger().info("WWL CITY FULL "+k.x()+","+k.z()+" "+actual+" "+(i+1)+"/"+order.size());
    next(w,order,i+1,retained);
   }catch(Exception|LinkageError ex){failed=true;getLogger().log(java.util.logging.Level.SEVERE,"WWL CITY FAIL full "+k,ex);}
  }));
 }
 Drift diagnose(CraftWorld w,NativeCityPlan.Key k,net.minecraft.world.level.chunk.LevelChunk full,String actual){
  var e=plan.resolve(source,k);var expectedState=e.output();Map<String,Integer> transitions=new TreeMap<>();int changed=0,biomes=0,authored=0,unsupported=0;
  for(int y=-64;y<320;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
   String a=expectedState.blocks().get(NativeCityPlan.idx(x,y,z)),b=org.bukkit.craftbukkit.block.data.CraftBlockData.fromData(full.getBlockState(k.x()*16+x,y,k.z()*16+z)).getAsString();
   if(a.equals(b))continue;changed++;if(e.protectedCells().get(NativeCityPlan.idx(x,y,z)))authored++;if(!ordinaryFluid(a)||!ordinaryFluid(b))unsupported++;transitions.merge(a+" => "+b,1,Integer::sum);
   if(changed<=25)getLogger().warning("WWL CITY FULL DIFF "+(k.x()*16+x)+","+y+","+(k.z()*16+z)+" "+a+" => "+b);
  }
  for(int q=-16;q<=79;q++)for(int z=0;z<4;z++)for(int x=0;x<4;x++)if(!expectedState.biomes().get(((q+16)*4+z)*4+x).equals(full.getNoiseBiome(k.x()*4+x,q,k.z()*4+z).unwrapKey().orElseThrow().location().toString()))biomes++;
  getLogger().warning("WWL CITY FULL DIFF SUMMARY "+k+" expected="+expected.get(k)+" actual="+actual+" changed="+changed+" authored="+authored+" unsupported="+unsupported+" biomes="+biomes+" transitions="+transitions+" nativePostprocessDone="+full.moonrise$isPostProcessingDone()+" remainingMarks="+Arrays.stream(full.getPostProcessing()).filter(Objects::nonNull).mapToInt(List::size).sum()+" blockTicks="+full.getBlockTicks().count()+" fluidTicks="+full.getFluidTicks().count());
  return new Drift(changed,authored,biomes,unsupported);
 }
 static boolean ordinaryFluid(String s){return NativeCityPlan.air(s)||s.startsWith("minecraft:water[")||s.startsWith("minecraft:lava[");}
 void nextContext(CraftWorld w,List<NativeCityPlan.Key> order,int i,ArrayDeque<NativeCityPlan.Key> retained){
  if(failed)return;
  if(i==order.size()){
   try{var doc=new com.google.gson.JsonObject();for(var entry:drift.entrySet()){var v=entry.getValue();var d=new com.google.gson.JsonObject();d.addProperty("blocks",v.blocks);d.addProperty("authored",v.authored);d.addProperty("biomes",v.biomes);d.addProperty("unsupported",v.unsupported);doc.add(entry.getKey().x()+","+entry.getKey().z(),d);}Files.writeString(Path.of("native-city-physical-drift.json"),doc.toString(),StandardOpenOption.CREATE_NEW);}catch(Exception ex){failed=true;getLogger().log(java.util.logging.Level.SEVERE,"WWL CITY FAIL diagnostic record",ex);return;}
   getLogger().info("WWL CITY MAP COMPLETE context="+i+"; actual public scratch, no player admission");return;
  }
  var k=order.get(i);
  w.getChunkAtAsync(k.x(),k.z(),true).whenComplete((chunk,error)->Bukkit.getScheduler().runTask(this,()->{
   try{
    need(error==null&&chunk!=null,"baseline FULL callback");
    var full=w.getHandle().getChunkSource().moonrise$getFullChunkIfLoaded(k.x(),k.z());need(full!=null,"baseline FULL missing");
    need(w.addPluginChunkTicket(k.x(),k.z(),this),"baseline retain");
    retained.add(k);if(retained.size()>16){var old=retained.remove();w.removePluginChunkTicket(old.x(),old.z(),this);}
    if(i%64==0)getLogger().info("WWL CITY BASELINE "+(i+1)+"/"+order.size());
    nextContext(w,order,i+1,retained);
   }catch(Exception|LinkageError ex){failed=true;getLogger().log(java.util.logging.Level.SEVERE,"WWL CITY FAIL baseline "+k,ex);}
  }));
 }
}
