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
  if(!Bukkit.getVersion().startsWith("1.21.1-133-ver/1.21.1@3cb8529")){sender.sendMessage("Exact Paper build133 required; inventory declined.");return true;}
  var w=Bukkit.getWorld(args[0]);if(!(w instanceof CraftWorld cw)){sender.sendMessage("Loaded world unavailable.");return true;}
  try{
   var result=Paper133RegistryInventory.capture(cw.getHandle());Path dir=getDataFolder().toPath();Files.createDirectories(dir);
   String hash=result.get("inventory_sha256").getAsString();Path p=dir.resolve("registry-inventory-"+hash+".json");String data=new GsonBuilder().setPrettyPrinting().create().toJson(result)+"\n";
   if(Files.exists(p)){if(!Files.readString(p).equals(data))throw new IllegalStateException("inventory output digest collision");}
   else Files.writeString(p,data,StandardOpenOption.CREATE_NEW);
   sender.sendMessage("Read-only WWL native registry inventory: "+p.getFileName()+" (no effects certified, seed omitted)");
  }catch(Exception ex){getLogger().warning("Registry inventory declined: "+ex.getClass().getSimpleName());sender.sendMessage("Inventory failed closed; no world edits.");}
  return true;
 }
}
