package wwl.fullcap.smoke;
import wwl.fullcap.FullCapBridge;
import java.nio.channels.FileChannel;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.event.*;
import org.bukkit.event.world.WorldInitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import net.minecraft.server.level.ServerLevel;
import ca.spottedleaf.moonrise.patches.chunk_system.scheduling.NewChunkHolder;
/** Disposable proof only, synthetic receipt does not represent production ledger verification. */
public final class FullCapSmokePlugin extends JavaPlugin implements Listener {
 static final int X=100,Z=100;
 private final AtomicBoolean receipt=new AtomicBoolean();
 private volatile ServerLevel world;
 @Override public void onEnable(){
  if(!Boolean.getBoolean("wwl.fullcap.disposableSmoke")||!Bukkit.getMinecraftVersion().equals("1.21.1"))throw new IllegalStateException("exact isolated smoke opt-in required");
  // Class fingerprint is attested by version-pinned startup transform; display
  // version is not an identity gate. Force class load before arming WorldInit.
  try{Class.forName("ca.spottedleaf.moonrise.patches.chunk_system.scheduling.NewChunkHolder",true,getServer().getClass().getClassLoader());}
  catch(ClassNotFoundException e){throw new IllegalStateException("native holder unavailable",e);}
  if(!FullCapBridge.hookActive())throw new IllegalStateException("exact native FULL cap not activated");
  Bukkit.getPluginManager().registerEvents(this,this);
 }
 @EventHandler public void init(WorldInitEvent e){
  if(!e.getWorld().getName().equals("seamtest"))return;
  if(world!=null||!e.getWorld().getPlayers().isEmpty()||e.getWorld().getLoadedChunks().length!=0)throw new IllegalStateException("requires empty, fresh scratch world");
  try{
   for(String name:java.util.List.of("region","entities","poi","playerdata","advancements","stats")){
    Path dir=e.getWorld().getWorldFolder().toPath().resolve(name);
    if(Files.exists(dir)){try(var entries=Files.list(dir)){if(entries.findAny().isPresent())throw new IllegalStateException("existing scratch world data");}}
   }
  }catch(java.io.IOException ex){throw new IllegalStateException("fresh world proof unavailable",ex);}
  world=((CraftWorld)e.getWorld()).getHandle();
  FullCapBridge.arm(world,k->k==FullCapBridge.key(X,Z),k->k==FullCapBridge.key(X,Z)&&receipt.get());
  getLogger().info("WWLCAP smoke scope armed at "+X+","+Z);
 }
 private NewChunkHolder holder(){return world==null?null:world.moonrise$getChunkTaskScheduler().chunkHolderManager.getChunkHolder(X,Z);}
 @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
  if(!(sender instanceof ConsoleCommandSender)||args.length!=1){sender.sendMessage("smoke console only");return true;}
  var h=holder();if(h==null){sender.sendMessage("WWLCAP target unavailable");return true;}
  if(args[0].equals("status")){sender.sendMessage("WWLCAP full="+h.isFullChunkReady()+" block="+h.isTickingReady()+" entity="+h.isEntityTickingReady()+" receipt="+receipt.get());return true;}
  if(args[0].equals("release"))try{
   if(!h.isFullChunkReady()||h.isTickingReady()||h.isEntityTickingReady()||receipt.get())throw new IllegalStateException("before stage did not hold");
   Path p=getDataFolder().toPath().resolve("synthetic-smoke-receipt");Files.createDirectories(p.getParent());
   byte[] marker="TEST_ONLY simulated receipt for exact fresh target 100,100\n".getBytes(StandardCharsets.UTF_8);
   try(var f=FileChannel.open(p,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){var buffer=ByteBuffer.wrap(marker);while(buffer.hasRemaining())f.write(buffer);f.force(true);}
   try(var dir=FileChannel.open(p.getParent(),StandardOpenOption.READ)){dir.force(true);}
   if(!java.util.Arrays.equals(marker,Files.readAllBytes(p)))throw new IllegalStateException("synthetic durable marker mismatch");
   receipt.set(true);boolean changed=FullCapBridge.refreshAfterReceipt(world,X,Z);
   sender.sendMessage("WWLCAP synthetic marker durable; native recompute changed="+changed);
  }catch(Exception ex){sender.sendMessage("WWLCAP smoke failed closed: "+ex);throw new IllegalStateException(ex);}
  return true;
 }
}
