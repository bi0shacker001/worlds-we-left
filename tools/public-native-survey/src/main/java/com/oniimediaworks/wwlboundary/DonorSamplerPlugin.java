package com.oniimediaworks.wwlboundary;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;
/** Explicit public-seed CI native donor only; no block writes or world generator. */
public final class DonorSamplerPlugin extends JavaPlugin implements Listener {
 record Pos(int x,int z){}
 private World world; private List<Pos> queue=List.of();
 private int issued,done,inFlight;private String state="IDLE";private static final int WINDOW=4;
 @Override public void onEnable(){saveDefaultConfig();getServer().getPluginManager().registerEvents(this,this);}
 @EventHandler public void login(PlayerLoginEvent event){event.disallow(PlayerLoginEvent.Result.KICK_OTHER,"Isolated native survey only");}
 @Override public boolean onCommand(CommandSender sender,Command cmd,String label,String[] args){
  if(!(sender instanceof ConsoleCommandSender))return true;
  if(args.length==1&&args[0].equals("status")){sender.sendMessage(status());return true;}
  if(args.length!=6||!args[0].equals("start")||!state.equals("IDLE"))return true;
  try {
   world=getServer().getWorld(args[1]);
   if(world==null||!world.getPlayers().isEmpty()||world.getGenerator()!=null||world.canGenerateStructures()
      ||!getConfig().getBoolean("authorized-disposable-donor",false)||!args[1].equals(getConfig().getString("world"))
      ||world.getSeed()!=getConfig().getLong("seed"))throw new IllegalArgumentException("not exact authorized native donor");
   int x0=Integer.parseInt(args[2]),x1=Integer.parseInt(args[3]),z0=Integer.parseInt(args[4]),z1=Integer.parseInt(args[5]);
   if(x0>x1||z0>z1||((long)x1-x0+1)*((long)z1-z0+1)>8192)throw new IllegalArgumentException("bounded queue");
   var q=new ArrayList<Pos>();for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++)q.add(new Pos(x,z));
   queue=List.copyOf(q);state="RUNNING";getLogger().info(status());next();
  }catch(Exception e){state="FAILED";getLogger().warning("WWL native donor FAILED "+e);}
  sender.sendMessage(status());return true;
 }
 private String status(){return "WWL native donor "+state+" "+done+"/"+queue.size();}
 private void next(){
  if(!state.equals("RUNNING"))return;
  if(!world.getPlayers().isEmpty()){state="FAILED";getLogger().warning(status());return;}
  if(done==queue.size()){state="READY";getLogger().info(status());return;}
  while(inFlight<WINDOW&&issued<queue.size()){
   Pos p=queue.get(issued++);inFlight++;
   world.getChunkAtAsync(p.x,p.z,true).whenComplete((c,error)->{
    if(!isEnabled())return;
    getServer().getScheduler().runTask(this,()->{
     if(!state.equals("RUNNING"))return;
     if(error!=null||c==null){state="FAILED";getLogger().warning(status()+" "+p);return;}
     inFlight--;done++;if(done%128==0)getLogger().info(status());next();
    });
   });
  }
 }
}
