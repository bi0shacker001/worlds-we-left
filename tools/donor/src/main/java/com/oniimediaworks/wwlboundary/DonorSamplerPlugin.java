package com.oniimediaworks.wwlboundary;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;
/** Only requests native chunks from disposable exact-seed donor; no world generator/block/biome writes/tickets. */
public final class DonorSamplerPlugin extends JavaPlugin {
 record Pos(int x,int z){}
 private World world;
 private List<Pos> queue=List.of();
 private int done;
 private String state="IDLE";
 @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
  if(!(sender instanceof ConsoleCommandSender||sender instanceof RemoteConsoleCommandSender)){sender.sendMessage("Console only");return true;}
  if(args.length==1&&args[0].equals("status")){sender.sendMessage(status());return true;}
  if(args.length!=6||!args[0].equals("start")||!state.equals("IDLE")){sender.sendMessage("wwldonor start <world> <minChunkX> <maxChunkX> <minChunkZ> <maxChunkZ>");return true;}
  try{
    world=getServer().getWorld(args[1]);
    if(world==null||!world.getPlayers().isEmpty()||world.getGenerator()!=null||world.canGenerateStructures())
      throw new IllegalArgumentException("Requires native structure-disabled disposable donor, no players");
    saveDefaultConfig();
    if(!getConfig().getBoolean("authorized-disposable-donor",false)||!args[1].equals(getConfig().getString("world"))
       ||world.getSeed()!=getConfig().getLong("seed"))throw new IllegalArgumentException("donor world/seed not explicitly authorized");
    int x0=Integer.parseInt(args[2]),x1=Integer.parseInt(args[3]),z0=Integer.parseInt(args[4]),z1=Integer.parseInt(args[5]);
    if(x0>x1||z0>z1||((long)x1-x0+1)*((long)z1-z0+1)>8192)throw new IllegalArgumentException("bounded queue required");
    var q=new ArrayList<Pos>();for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++)q.add(new Pos(x,z));
    queue=List.copyOf(q);state="RUNNING";getLogger().info(status());getServer().getScheduler().runTaskLater(this,this::next,1);
  }catch(RuntimeException ex){state="FAILED";getLogger().warning(ex.getMessage());}
  sender.sendMessage(status());return true;
 }
 private String status(){return "WWL native donor "+state+" "+done+"/"+queue.size();}
 private void next(){
  if(!state.equals("RUNNING"))return;
  if(!world.getPlayers().isEmpty()){state="FAILED";getLogger().warning(status()+" player activity");return;}
  if(done==queue.size()){state="READY";getLogger().info(status());return;}
  Pos p=queue.get(done);
  world.getChunkAtAsync(p.x,p.z,true).whenComplete((c,error)->{
    if(!isEnabled())return;
    getServer().getScheduler().runTask(this,()->{
      if(error!=null||c==null){state="FAILED";getLogger().warning(status()+" "+p);return;}
      done++;if(done%64==0)getLogger().info(status());getServer().getScheduler().runTaskLater(this,this::next,1);
    });
  });
 }
}
