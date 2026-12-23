package com.oniimediaworks.wwlboundary.context;

import com.oniimediaworks.wwlboundary.*;
import com.oniimediaworks.wwlboundary.detached.*;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.plugin.java.JavaPlugin;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.server.level.ServerLevel;
import java.util.*;
import java.nio.file.*;
import java.io.*;
import java.util.concurrent.*;

/** Isolated virtual proof: no old or target physical chunk requests. */
public final class ContextProbePlugin extends JavaPlugin {
 private static final String NAME="wwl-context-scratch";
 private static final int[][] CANDIDATES={{-32,31},{-21,22},{200,120},{208,104},{184,216},{256,216},{216,112},{192,80},{208,240},{88,128},{64,152},{96,160},{224,96},{216,96},{64,184},{216,232},{120,112},{232,232},{232,104},{232,216},{136,160},{72,176},{184,248},{248,72},{88,200},{104,200},{168,216},{72,104},{232,96},{184,88},{120,192},{112,120},{240,216},{72,216},{88,224},{176,232},{80,64},{88,248},{248,240},{224,104},{96,192},{136,232},{88,104},{128,160},{216,216},{192,96},{88,120},{232,208},{152,256},{200,88}};
 private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"wwl-context-detached-proof");t.setDaemon(true);return t;});
 private boolean once;
 @Override public org.bukkit.generator.ChunkGenerator getDefaultWorldGenerator(String name,String id){
  if(!NAME.equals(name)||!"virtual-context-scratch".equals(id))throw new IllegalArgumentException("exact context fixture only");
  return new org.bukkit.generator.ChunkGenerator(){
   @Override public Location getFixedSpawnLocation(World w,Random r){return new Location(w,0.5,90,0.5);}
   @Override public boolean shouldGenerateNoise(org.bukkit.generator.WorldInfo w,Random r,int x,int z){return true;}
   @Override public boolean shouldGenerateSurface(org.bukkit.generator.WorldInfo w,Random r,int x,int z){return true;}
   @Override public boolean shouldGenerateCaves(org.bukkit.generator.WorldInfo w,Random r,int x,int z){return true;}
   @Override public boolean shouldGenerateDecorations(org.bukkit.generator.WorldInfo w,Random r,int x,int z){return false;}
   @Override public boolean shouldGenerateStructures(org.bukkit.generator.WorldInfo w,Random r,int x,int z){return false;}
   @Override public boolean shouldGenerateMobs(org.bukkit.generator.WorldInfo w,Random r,int x,int z){return false;}
  };
 }
 @Override public void onDisable(){worker.shutdownNow();}
 @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
  if(!(sender instanceof ConsoleCommandSender)||args.length!=0||once||!Boolean.getBoolean("wwl.context.disposableVirtual")||
     !Bukkit.getMinecraftVersion().equals("1.21.1"))return true;
  World w=Bukkit.getWorld(NAME);
  if(!(w instanceof CraftWorld cw)||!w.getPlayers().isEmpty()||w.getSeed()!=ContextPlan.TARGET_SEED||!Bukkit.isPrimaryThread())throw new IllegalStateException("exact disposable world/seed required");
  ServerLevel level=cw.getHandle();var options=level.getServer().getWorldData().worldGenOptions();
  var nativeGen=level.getChunkSource().getGenerator();if(nativeGen instanceof org.bukkit.craftbukkit.generator.CustomChunkGenerator wrapper)nativeGen=wrapper.getDelegate();
  if(options.generateStructures()||options.generateBonusChest()||level.paperConfig().environment.generateFlatBedrock||!(nativeGen instanceof NoiseBasedChunkGenerator n))throw new IllegalStateException("unsupported native fixture settings");
  var before=physicalAbsence(cw);
  // Capture registry/generator on native main thread. Detached samplers accept
  // actual generator+registry+public seed and never call world/chunk source.
  var target=new DetachedTerrain(n,level.registryAccess(),level.getSeed(),false,false,false,ContextPlan.REGISTRY);
  var old=new DetachedTerrain(n,level.registryAccess(),ContextPlan.OLD_SEED,false,false,false,ContextPlan.REGISTRY);
  once=true;
  worker.submit(()->{
   try{
    var targetSource=new VirtualTerrainSource(target,2,-256,-256,256,256);
    var oldSource=new VirtualTerrainSource(old,8,-257,-257,257,257);
    var failures=new ArrayList<String>();ContextPlan.Result winner=null;
    for(int[] pair:CANDIDATES){
     int x=pair[0],z=pair[1];
     try{
      var t=ContextPlan.capture(targetSource,x,z);
      // Test target dry surface first; skip obviously ineligible locations
      // before sampling all eight expensive virtual neighbors.
      ContextPlan.profile(t);
      // Public scout candidate qualification checks old native center before eight old neighbors.
      var oldCenter=ContextPlan.capture(oldSource,x,z);ContextPlan.profile(oldCenter);
      var neighbors=new ArrayList<ContextPlan.NeighborCapture>();
      for(var side:BoundaryConditioner.Side.values()){
       var c=ContextPlan.capture(oldSource,x+side.dx,z+side.dz);
       // Complete immutable actual native old-side snapshot, seed42. This
       // is virtual authority for fixture only, not an approved imported save.
       neighbors.add(new ContextPlan.NeighborCapture(side,ExteriorAudit.Availability.CAPTURED,c));
      }
      var a=ContextPlan.plan(t,neighbors);
      Collections.reverse(neighbors);
      var b=ContextPlan.plan(t,neighbors);
      if(!a.equals(b)||a.writeAuthorized())throw new IllegalStateException("repeat/reverse plan mismatch");
      var missing=new ArrayList<>(neighbors);var q=missing.get(0);missing.set(0,new ContextPlan.NeighborCapture(q.side(),ExteriorAudit.Availability.UNAVAILABLE,null));
      try{ContextPlan.plan(t,missing);throw new IllegalStateException("unknown authority accepted");}catch(IllegalArgumentException expected){}
      var wrong=new ArrayList<>(neighbors);var v=wrong.get(0);wrong.set(0,new ContextPlan.NeighborCapture(v.side(),ExteriorAudit.Availability.CAPTURED,t));
      try{ContextPlan.plan(t,wrong);throw new IllegalStateException("wrong native seed/coords accepted");}catch(IllegalArgumentException expected){}
      winner=a;break;
     }catch(IllegalArgumentException ex){failures.add(x+","+z+": "+ex.getMessage());}
    }
    final ContextPlan.Result result=winner;
    final List<String> rejected=List.copyOf(failures);
    final long targetCount=targetSource.constructions(),oldCount=oldSource.constructions();
    Bukkit.getScheduler().runTask(this,()->{
     try{
      var after=physicalAbsence(cw);
      if(!before.equals(after)||result==null)throw new IllegalStateException("no qualifying actual native pair or physical absence changed: "+rejected);
      if(result.surfaceEdits()<1||result.caveEdits()<1||result.qualifiedCaveBoundaryMismatches()!=0||result.writeAuthorized())throw new IllegalStateException("nonzero exact proof not satisfied");
      var doc=new com.google.gson.JsonObject();doc.addProperty("old_source_seed",ContextPlan.OLD_SEED);doc.addProperty("actual_target_seed",ContextPlan.TARGET_SEED);doc.addProperty("source_stage",DetachedTerrain.STAGE);
      doc.addProperty("provenance","actual native detached old sections, virtual fixture authority only; no physical old import");
      doc.addProperty("write_authorized",false);doc.addProperty("target_physical_requests",0);doc.addProperty("physical_absent_chunks",after.size());doc.addProperty("target_detached_samples",targetCount);doc.addProperty("old_detached_samples",oldCount);
      var gson=new com.google.gson.GsonBuilder().setPrettyPrinting().create();doc.add("rejected",gson.toJsonTree(rejected));doc.add("plan",gson.toJsonTree(result));
      Files.createDirectories(getDataFolder().toPath());Files.writeString(getDataFolder().toPath().resolve("context-virtual-proof.json"),gson.toJson(doc),StandardOpenOption.CREATE_NEW);
      getLogger().info("WWL_CONTEXT_NATIVE_VIRTUAL_PASS target="+result.cx()+","+result.cz()+" surfaceEdits="+result.surfaceEdits()+" caveEdits="+result.caveEdits()+" preservedBedrock="+result.protectedBedrock()+" preservedFluids="+result.protectedFluid()+" biomes="+result.preservedBiomeQuarts()+" physicalAbsent="+after.size());
     }catch(Exception e){getLogger().severe("WWL_CONTEXT_FAIL "+e);throw new IllegalStateException(e);}
    });
   }catch(Exception e){getLogger().severe("WWL_CONTEXT_FAIL "+e);}
  });return true;
 }
 private static SortedSet<String> physicalAbsence(CraftWorld world){
  var out=new TreeSet<String>();var level=world.getHandle();
  try{
   for(int[] q:CANDIDATES)for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++){
    int cx=q[0]+dx,cz=q[1]+dz;
    if(level.getChunkSource().moonrise$getFullChunkIfLoaded(cx,cz)!=null)throw new IllegalStateException("physical context chunk already resident "+cx+","+cz);
    Path file=world.getWorldFolder().toPath().resolve("region").resolve("r."+Math.floorDiv(cx,32)+"."+Math.floorDiv(cz,32)+".mca");
    if(Files.exists(file)){try(var r=new RandomAccessFile(file.toFile(),"r")){
     if(r.length()<8192)throw new IllegalStateException("unknown region header");
     r.seek(4L*(Math.floorMod(cx,32)+32*Math.floorMod(cz,32)));
     if(r.readInt()!=0)throw new IllegalStateException("physical context source exists "+cx+","+cz);
    }}
    out.add(cx+","+cz);
   }
  }catch(IOException e){throw new IllegalStateException("physical absent proof unavailable",e);}
  return out;
 }
}
