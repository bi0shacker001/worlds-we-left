package com.oniimediaworks.wwl.youertest;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.generator.*;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;
import java.security.*;

/** Bare exact Youer contract discovery. No city mutations or admission claims. */
public final class YouerNativeContractProbe extends JavaPlugin {
 static final String NAME="wwl-youer-public-scratch";static final int X=-21,Z=22;
 private volatile boolean carvers;
 static void need(boolean b,String m){if(!b)throw new IllegalStateException(m);}
 void inspect(Class<?> c,String label){
  String name=c.getName();
  try(var in=c.getResourceAsStream("/"+name.replace('.','/')+".class")){
   String hash=in==null?"unavailable":HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(in.readAllBytes()));
   getLogger().info("WWL YOUER CLASS "+label+" "+name+" resource_sha256="+hash);
  }catch(Exception ex){getLogger().info("WWL YOUER CLASS "+label+" "+name+" resource unavailable "+ex.getClass().getSimpleName());}
 }
 void candidate(String name){
  try{Class<?> c=Class.forName(name,false,getClass().getClassLoader());inspect(c,name);}
  catch(LinkageError|ClassNotFoundException ex){getLogger().info("WWL YOUER CLASS ABSENT "+name);}
 }
 @Override public void onEnable(){
  need(Boolean.getBoolean("wwl.youer.public-scratch"),"exact disposable fixture");
  getLogger().info("WWL YOUER IDENTITY "+Bukkit.getVersion()+" minecraft="+Bukkit.getMinecraftVersion());
  for(String n:List.of("net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator","net.minecraft.world.level.chunk.ProtoChunk","net.minecraft.world.level.chunk.LevelChunk","net.minecraft.world.level.levelgen.SurfaceSystem","net.minecraft.world.level.levelgen.carver.WorldCarver","net.minecraft.world.level.levelgen.carver.CaveWorldCarver","net.minecraft.world.level.levelgen.carver.CanyonWorldCarver","net.minecraft.world.level.levelgen.SurfaceRules$VerticalGradientConditionSource",
    "io.papermc.paper.world.worldgen.OptionallyFlatBedrockConditionSource","ca.spottedleaf.moonrise.patches.chunk_system.player.RegionizedPlayerChunkLoader$PlayerChunkLoaderData","ca.spottedleaf.moonrise.patches.chunk_system.scheduling.NewChunkHolder","net.minecraft.server.level.ChunkMap","net.minecraft.server.level.ChunkHolder"))candidate(n);
 }
 @Override public ChunkGenerator getDefaultWorldGenerator(String name,String id){
  need(NAME.equals(name)&&"contract".equals(id)&&Boolean.getBoolean("wwl.youer.public-scratch"),"fixture only");
  return new ChunkGenerator(){
   @Override public Location getFixedSpawnLocation(World w,Random r){return new Location(w,0.5,90,0.5);}
   @Override public boolean shouldGenerateDecorations(WorldInfo i,Random r,int x,int z){return false;}
   @Override public boolean shouldGenerateStructures(WorldInfo i,Random r,int x,int z){return false;}
   @Override public boolean shouldGenerateMobs(WorldInfo i,Random r,int x,int z){return false;}
   @Override public void generateCaves(WorldInfo i,Random r,int x,int z,ChunkData d){
    if(x!=X||z!=Z)return;
    need(i.getSeed()==20261223L&&i.getName().equals(NAME),"exact public scratch seed");
    inspect(d.getClass(),"CraftChunkData");
    try{
     var method=d.getClass().getMethod("getHandle");Object handle=method.invoke(d);inspect(handle.getClass(),"actual prefeature handle");
     var names=Arrays.stream(handle.getClass().getMethods()).map(java.lang.reflect.Method::getName).filter(s->s.contains("Carv")||s.equals("getPersistedStatus")||s.equals("setBlockState")||s.contains("PostProcess")||s.contains("Ticks")).distinct().sorted().toList();
     getLogger().info("WWL YOUER HANDLE API "+names);
    }catch(Exception e){getLogger().info("WWL YOUER HANDLE unavailable "+e.getClass().getSimpleName()+" "+e.getMessage());}
    carvers=true;getLogger().info("WWL YOUER ACTUAL CARVERS CALLBACK "+x+","+z);
   }
  };
 }
 @Override public boolean onCommand(CommandSender s,Command cmd,String label,String[] a){
  if(!(s instanceof ConsoleCommandSender)||a.length!=1||!a[0].equals("run"))return true;
  World w=Bukkit.getWorld(NAME);need(w!=null&&w.getSeed()==20261223L&&Bukkit.getOnlinePlayers().isEmpty(),"scratch only");
  inspect(w.getClass(),"CraftWorld");
  try{
   Object l=w.getClass().getMethod("getHandle").invoke(w);inspect(l.getClass(),"native level");
   Object source=l.getClass().getMethod("getChunkSource").invoke(l);inspect(source.getClass(),"native source");
   Object gen=source.getClass().getMethod("getGenerator").invoke(source);inspect(gen.getClass(),"native generator wrapper");
   try{Object delegate=gen.getClass().getMethod("getDelegate").invoke(gen);inspect(delegate.getClass(),"native delegate");}catch(ReflectiveOperationException ex){getLogger().info("WWL YOUER generator delegate method absent");}
  }catch(Exception ex){getLogger().info("WWL YOUER world internals unavailable "+ex);}
  w.getChunkAtAsync(X,Z,true).whenComplete((c,e)->getServer().getScheduler().runTask(this,()->{
   if(c==null||e!=null||!carvers){getLogger().severe("WWL YOUER CONTRACT FAIL "+e);return;}
   inspect(c.getClass(),"actual FULL Bukkit chunk");getLogger().info("WWL YOUER CONTRACT PASS native actual pre-feature callback and FULL, no city writes");
  }));return true;
 }
}
