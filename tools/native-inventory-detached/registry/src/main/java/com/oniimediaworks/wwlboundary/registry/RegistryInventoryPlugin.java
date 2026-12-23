package com.oniimediaworks.wwlboundary.registry;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.plugin.java.JavaPlugin;
import java.nio.file.*;
import com.google.gson.GsonBuilder;
/** Explicit console-only snapshot of already-loaded world's native registry metadata. */
public final class RegistryInventoryPlugin extends JavaPlugin{
 @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
  if(!(sender instanceof ConsoleCommandSender)||args.length!=1){sender.sendMessage("Console only: wwlregistry <already-loaded world>");return true;}
  if(!exact()){sender.sendMessage("Exact Paper build133 class pins required; inventory declined: "+Bukkit.getVersion());return true;}
  var w=Bukkit.getWorld(args[0]);if(!(w instanceof CraftWorld cw)){sender.sendMessage("Loaded world unavailable.");return true;}
  try{
   var result=Paper133RegistryInventory.capture(cw.getHandle());Path dir=getDataFolder().toPath();Files.createDirectories(dir);
   String hash=result.get("inventory_sha256").getAsString();Path p=dir.resolve("registry-inventory-"+hash+".json");String data=new GsonBuilder().setPrettyPrinting().create().toJson(result)+"\n";
   if(Files.exists(p)){if(!Files.readString(p).equals(data))throw new IllegalStateException("inventory output digest collision");}
   else Files.writeString(p,data,StandardOpenOption.CREATE_NEW);
   sender.sendMessage("Read-only WWL native registry inventory: "+p.getFileName()+" (no effects certified, seed omitted)");
  }catch(Exception ex){getLogger().log(java.util.logging.Level.WARNING,"Registry inventory declined",ex);sender.sendMessage("Inventory failed closed; no world edits.");}
  return true;
 }
 private static boolean exact(){
  if(!Bukkit.getMinecraftVersion().equals("1.21.1"))return false;
  try{
   var pins=java.util.Map.of("net/minecraft/server/level/ServerLevel.class","762c7eb482ae81616d885c73c4dbec64c2b735553101865e93eb39ac6046bd5b",
    "net/minecraft/world/level/levelgen/NoiseBasedChunkGenerator.class","7a3b1c01ef52f4ecfd75b02024c99a74e4fde270c5b7732958b35752eb7f468b",
    "net/minecraft/world/level/biome/BiomeGenerationSettings.class","ef0d0d0d316f51ba4ef8a8408f77d5f212d47891dabdd3c8322a89186bb83782");
   var loader=net.minecraft.server.level.ServerLevel.class.getClassLoader();
   for(var e:pins.entrySet())try(var stream=loader.getResourceAsStream(e.getKey())){
    if(stream==null||!java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(stream.readAllBytes())).equals(e.getValue()))return false;
   }
   return true;
  }catch(Exception e){return false;}
 }
}
