package com.oniimediaworks.wwlboundary.detached;

import com.oniimediaworks.wwlboundary.*;
import com.oniimediaworks.wwlboundary.context.*;
import com.google.gson.*;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.generator.*;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.generator.CraftChunkData;
import org.bukkit.craftbukkit.generator.CustomChunkGenerator;
import org.bukkit.plugin.java.JavaPlugin;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Exact two disposable public-seed worlds, no player access. */
public final class PhysicalContextProbe extends JavaPlugin {
 static final int X=64,Z=152;
 static final String OLD="wwl-old-context-scratch",NEW="wwl-context-physical-scratch";
 private boolean oldMode,once;
 private volatile DetachedTerrain.Snapshot expected;
 private volatile boolean emitted,carvers;
 private Map<String,ColdSections.Evidence> old=Map.of();
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 @Override public void onDisable(){worker.shutdownNow();}
 @Override public ChunkGenerator getDefaultWorldGenerator(String name,String id){
  need(Boolean.getBoolean("wwl.context.physical.disposable")&&Set.of("old","target").contains(id),"explicit disposable fixture required");
  oldMode=id.equals("old");need(name.equals(oldMode?OLD:NEW),"fixture world name");
  return new ChunkGenerator(){
   @Override public Location getFixedSpawnLocation(World w,Random r){return new Location(w,0.5,90,0.5);}
   boolean direct(int x,int z){return !oldMode&&x==X&&z==Z;}
   @Override public boolean shouldGenerateNoise(WorldInfo i,Random r,int x,int z){return !direct(x,z);}
   @Override public boolean shouldGenerateSurface(WorldInfo i,Random r,int x,int z){return !direct(x,z);}
   @Override public boolean shouldGenerateCaves(WorldInfo i,Random r,int x,int z){return !direct(x,z);}
   @Override public boolean shouldGenerateDecorations(WorldInfo i,Random r,int x,int z){return false;}
   @Override public boolean shouldGenerateStructures(WorldInfo i,Random r,int x,int z){return false;}
   @Override public boolean shouldGenerateMobs(WorldInfo i,Random r,int x,int z){return false;}
   @Override public void generateNoise(WorldInfo i,Random r,int x,int z,ChunkData data){
    if(!direct(x,z))return;
    need(expected!=null&&!emitted&&i.getSeed()==ContextPlan.TARGET_SEED&&data instanceof CraftChunkData,"virgin target without frozen context");
    var p=((CraftChunkData)data).getHandle();need(p instanceof ProtoChunk,"not target proto");
    DirectVirtualEmission.emit((ProtoChunk)p,expected);emitted=true;
   }
   @Override public void generateCaves(WorldInfo i,Random r,int x,int z,ChunkData data){
    if(!direct(x,z))return;
    need(emitted&&!carvers&&data instanceof CraftChunkData,"missing prior emission");
    DirectVirtualEmission.transferCarverIntents((ProtoChunk)((CraftChunkData)data).getHandle(),expected);carvers=true;
    getLogger().info("WWL PHYSICAL CONTEXT CARVERS PASS");
   }
  };
 }
 @Override public boolean onCommand(CommandSender sender,Command cmd,String label,String[] args){
  if(!(sender instanceof ConsoleCommandSender)||args.length!=1)return true;
  need(Bukkit.isPrimaryThread()&&Bukkit.getMinecraftVersion().equals("1.21.1")&&Boolean.getBoolean("wwl.context.physical.disposable"),"pinned fixture");
  var w=(CraftWorld)Bukkit.getWorld(oldMode?OLD:NEW);
  need(w!=null&&w.getSeed()==(oldMode?ContextPlan.OLD_SEED:ContextPlan.TARGET_SEED)&&Bukkit.getOnlinePlayers().isEmpty()&&Objects.equals(w.getGameRuleValue(GameRule.RANDOM_TICK_SPEED),0),"exact no-player scratch world; set randomTickSpeed 0");
  var lvl=w.getHandle();var options=lvl.getServer().getWorldData().worldGenOptions();
  need(!options.generateStructures()&&!options.generateBonusChest()&&!lvl.paperConfig().environment.generateFlatBedrock,"stock structured-disabled fixture");
  try{
   if(args[0].equals("verify")&&!oldMode){verifyCold(w);return true;}
   need(args[0].equals("run")&&!once,"one run");once=true;
   if(oldMode){var coords=new ArrayList<BoundaryConditioner.Side>(List.of(BoundaryConditioner.Side.values()));sourceNext(w,coords,0);return true;}
   Path pins=Path.of("physical-context-pins.json");var doc=JsonParser.parseString(Files.readString(pins)).getAsJsonObject();need(doc.get("old_seed").getAsLong()==42&&doc.get("target_seed").getAsLong()==20261223&&doc.getAsJsonObject("slots").size()==8,"exact import pins");
   assertVirgin(w);
   var captures=new ArrayList<ContextPlan.NeighborCapture>();var source=new LinkedHashMap<String,ColdSections.Evidence>();
   for(var side:BoundaryConditioner.Side.values()){
    int x=X+side.dx,z=Z+side.dz;String key=x+","+z;
    need(lvl.getChunkIfLoadedImmediately(x,z)==null,"loaded old context before plan");
    var pin=doc.getAsJsonObject("slots").get(key).getAsString();
    var v=ColdSections.read(region(w),x,z,pin);source.put(key,v);
    var c=new ContextPlan.Capture(42,x,z,v.rawSha(),ContextPlan.REGISTRY,ContextPlan.SourceProvenance.PHYSICAL_FULL_COLD_IMPORTED_STRUCTURE_DISABLED,v.snapshot());
    captures.add(new ContextPlan.NeighborCapture(side,ExteriorAudit.Availability.CAPTURED,c));
   }
   old=Map.copyOf(source);
   var gen=lvl.getChunkSource().getGenerator();if(gen instanceof CustomChunkGenerator wrapper)gen=wrapper.getDelegate();
   need(gen instanceof NoiseBasedChunkGenerator,"native generator delegate");
   var nativeSource=new DetachedTerrain((NoiseBasedChunkGenerator)gen,lvl.registryAccess(),w.getSeed(),false,false,false,ContextPlan.REGISTRY);
   worker.execute(()->{
    try{
     var target=ContextPlan.capture(new VirtualTerrainSource(nativeSource,1,64,152,64,152),X,Z);
     var plan=ContextPlan.plan(target,captures);Collections.reverse(captures);
     need(plan.equals(ContextPlan.plan(target,captures))&&!plan.writeAuthorized()&&plan.qualifiedCaveBoundaryMismatches()==0,"exact simultaneous physical-boundary plan");
     var result=apply(target.nativeSections(),plan);
     Bukkit.getScheduler().runTask(this,()->{
      try{
       assertVirgin(w);for(var e:old.entrySet()){
        var xy=e.getKey().split(",");int x=Integer.parseInt(xy[0]),z=Integer.parseInt(xy[1]);
        need(lvl.getChunkIfLoadedImmediately(x,z)==null,"old context physically requested during plan");
        ColdSections.read(region(w),x,z,e.getValue().rawSha());
       }
       expected=result;
       var proof=new GsonBuilder().setPrettyPrinting().create().toJson(plan);
       Files.writeString(Path.of("physical-context-plan.json"),proof,StandardOpenOption.CREATE_NEW);
       getLogger().info("WWL PHYSICAL CONTEXT PLAN PASS surface="+plan.surfaceEdits()+" cave="+plan.caveEdits()+" original old8 cold raw exact; target absent");
       w.getChunkAtAsync(X,Z,true).whenComplete((chunk,err)->Bukkit.getScheduler().runTask(this,()->{
        need(err==null&&chunk!=null&&emitted&&carvers,"target FULL promotion failed "+err);
        var full=lvl.getChunkSource().moonrise$getFullChunkIfLoaded(X,Z);need(full!=null,"FULL missing");
        // Retain the already-FULL virgin target for normal clean-stop persistence; no old ticket.
        need(w.addPluginChunkTicket(X,Z,this),"scratch target ticket not retained");
        // Do not call native postprocessing or make old chunks tick.
        getLogger().info("WWL PHYSICAL CONTEXT TARGET FULL "+DirectVirtualEmission.fullDigest(full)+"; save-all flush then wwlphysical verify");
       }));
      }catch(Exception ex){throw new IllegalStateException(ex);}
     });
    }catch(Exception ex){getLogger().severe("WWL PHYSICAL CONTEXT FAIL "+ex);}
   });
  }catch(Exception ex){throw new IllegalStateException(ex);}
  return true;
 }
 void sourceNext(CraftWorld w,List<BoundaryConditioner.Side> sides,int at){
  if(at==sides.size()){getLogger().info("WWL PHYSICAL OLD 8 FULL; stop cleanly before slot export");return;}
  var s=sides.get(at);w.getChunkAtAsync(X+s.dx,Z+s.dz,true).whenComplete((c,e)->Bukkit.getScheduler().runTask(this,()->{
   need(c!=null&&e==null,"old source FULL failed");sourceNext(w,sides,at+1);
  }));
 }
 static DetachedTerrain.Snapshot apply(DetachedTerrain.Snapshot donor,ContextPlan.Result p){
  var states=new ArrayList<>(donor.blocks());long[] nativeMask=donor.airCarvingMask().stream().mapToLong(Long::longValue).toArray();
  var mask=BitSet.valueOf(nativeMask);var markSet=new HashSet<Integer>();
  for(int section=0;section<24;section++)for(int pack:donor.postprocess().get(section))markSet.add(section*4096+(pack&15)+16*((pack>>>8)&15)+256*((pack>>>4)&15));
  // Mark packing used by ProtoChunk: x low nibble, y next, z high.
  int edits=0;
  for(var d:p.ordered()){
   int index=d.x()+16*d.z()+256*(d.y()+64);
   need(states.get(index).equals(d.before())&&!markSet.contains(index),"modified cell/mark conflict");
   states.set(index,d.after());
   if(d.stage().equals("cave")){
    boolean air=Set.of("minecraft:air","minecraft:cave_air").contains(d.after());
    mask.set(index,air);edits++;
   }else need(d.stage().equals("surface"),"unknown edit stage");
  }
  need(edits==p.caveEdits(),"carver delta coverage");
  // Surface edits never change mask. For cave edits explicitly add carve bit
  // on newly open voxel and clear when filled; unaffected native bits exact.
  return new DetachedTerrain.Snapshot(List.copyOf(states),donor.biomes(),donor.postprocess(),Arrays.stream(mask.toLongArray()).boxed().toList(),0,0,0,0);
 }
 void verifyCold(CraftWorld w)throws Exception{
  need(expected!=null&&carvers&&old.size()==8,"FULL proof missing");
  var t=ColdSections.read(region(w),X,Z,null);
  need(t.snapshot().blocks().equals(expected.blocks())&&t.snapshot().biomes().equals(expected.biomes()),"target FULL persisted semantics changed");
  int rawEqual=0;
  for(var e:old.entrySet()){
   var xy=e.getKey().split(",");var cold=ColdSections.read(region(w),Integer.parseInt(xy[0]),Integer.parseInt(xy[1]),null);
   need(cold.snapshot().blocks().equals(e.getValue().snapshot().blocks())&&cold.snapshot().biomes().equals(e.getValue().snapshot().biomes()),"old cold semantic drift "+e.getKey());
   if(cold.rawSha().equals(e.getValue().rawSha()))rawEqual++;
  }
  getLogger().info("WWL PHYSICAL CONTEXT COLD PASS old8=786432 blocks/12288 biomes exact; target=98304 blocks/1536 biomes exact; old raw equal="+rawEqual+"/8");
 }
 static Path region(CraftWorld w){return w.getWorldFolder().toPath().resolve("region");}
 static void assertVirgin(CraftWorld w)throws Exception{
  need(w.getHandle().getChunkIfLoadedImmediately(X,Z)==null,"target physically resident");
  Path f=region(w).resolve("r."+Math.floorDiv(X,32)+"."+Math.floorDiv(Z,32)+".mca");
  if(Files.exists(f))try(var r=new RandomAccessFile(f.toFile(),"r")){r.seek(4L*(Math.floorMod(X,32)+32*Math.floorMod(Z,32)));need(r.readInt()==0,"target slot exists");}
 }
 static void need(boolean b,String why){if(!b)throw new IllegalStateException(why);}
}
