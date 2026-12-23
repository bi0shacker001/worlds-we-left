package wwl.probe;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.plugin.java.JavaPlugin;
import wwl.admission.Guard;
/** CI-only packet bridge verification, not a real publication ledger or gameplay gate. */
public final class Probe extends JavaPlugin implements Listener{
 private volatile boolean release;
 private AutoCloseable registration;
 @Override public void onEnable(){
  getServer().getPluginManager().registerEvents(this,this);
  try{
   Class.forName("ca.spottedleaf.moonrise.patches.chunk_system.player.RegionizedPlayerChunkLoader$PlayerChunkLoaderData",true,getServer().getClass().getClassLoader());
   if(!Guard.hookActive())throw new IllegalStateException("agent not active");
   World w=getServer().getWorld("seamtest");
   if(w==null||w.getSeed()!=42||!w.getPlayers().isEmpty())throw new IllegalStateException("fixture mismatch");
   w.setSpawnLocation(0,65,0);
   registration=Guard.register("seamtest",w.getUID(),(x,z)->release);
   getLogger().info("WWL_PACKET_PROBE armed managed world and initially closed");
  }catch(Exception e){throw new IllegalStateException("packet probe arm failed",e);}
 }
 @EventHandler(priority=EventPriority.HIGHEST)public void login(PlayerLoginEvent event){
  if(registration==null||!Guard.hookActive()||!event.getAddress().isLoopbackAddress()||!event.getPlayer().getName().equals("WWLCIProbe"))
   event.disallow(PlayerLoginEvent.Result.KICK_OTHER,"CI-only synthetic packet test");
 }
 @EventHandler public void movement(PlayerMoveEvent event){if(!release)event.setCancelled(true);}
 @Override public boolean onCommand(CommandSender sender,Command cmd,String label,String[] args){
  if(!(sender instanceof ConsoleCommandSender)||args.length!=1)return true;
  if(args[0].equals("status"))getLogger().info("WWL_PACKET_PROBE denied="+Guard.deniedChecks()+" errors="+Guard.readinessErrors()+" released="+release);
  else if(args[0].equals("release")&&registration!=null&&Guard.deniedChecks()>0){
   release=true;getLogger().info("WWL_PACKET_PROBE RELEASED denied="+Guard.deniedChecks());
  }
  return true;
 }
 @Override public void onDisable(){if(registration!=null)try{registration.close();}catch(Exception ex){throw new IllegalStateException(ex);}}
}
