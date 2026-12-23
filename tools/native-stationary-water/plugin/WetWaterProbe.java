import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.world.WorldInitEvent;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;
import net.minecraft.world.ticks.SavedTick;
import org.bukkit.plugin.java.JavaPlugin;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;
import java.util.*;
import java.util.concurrent.*;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import wwl.fullcap.FullCapBridge;

/** Fresh isolated scratch native dry-run of one exact FluidState.tick only. */
public final class WetWaterProbe extends JavaPlugin implements Listener{
 private static final int CX=100,CZ=100,Y=70;
 private static final long SEED=20261223L;
 private static final BlockPos POSITIVE=new BlockPos(1604,Y,1604),NEGATIVE=new BlockPos(1611,Y,1611);
 private boolean freshArmed,ran,measuring;
 private int events;
 @Override public void onEnable(){
  if(!Boolean.getBoolean("wwl.wetprobe.disposable")||!Bukkit.getMinecraftVersion().equals("1.21.1"))throw new IllegalStateException("exact isolated opt-in required");
  try{Class.forName("ca.spottedleaf.moonrise.patches.chunk_system.scheduling.NewChunkHolder",true,getServer().getClass().getClassLoader());}catch(ClassNotFoundException ex){throw new IllegalStateException(ex);}
  if(!FullCapBridge.hookActive())throw new IllegalStateException("native FULL cap inactive");
  Bukkit.getPluginManager().registerEvents(this,this);
 }
 @Override public void onDisable(){World w=Bukkit.getWorld("seamtest");if(w!=null)w.removePluginChunkTickets(this);}
 @Override public ChunkGenerator getDefaultWorldGenerator(String name,String id){
  if(!"seamtest".equals(name)||!"wet-water-scratch".equals(id))throw new IllegalArgumentException("new exact scratch fixture only");
  return new Fixture();
 }
 @EventHandler public void worldInit(WorldInitEvent e){
  World w=e.getWorld();if(!w.getName().equals("seamtest"))return;
  if(!(w.getGenerator() instanceof Fixture)||w.getSeed()!=SEED||w.getLoadedChunks().length!=0||!w.getPlayers().isEmpty()||!w.getEnvironment().equals(World.Environment.NORMAL))throw new IllegalStateException("not fresh pinned world");
  try{for(String f:List.of("region","entities","poi","playerdata","advancements","stats")){
   Path p=w.getWorldFolder().toPath().resolve(f);if(Files.exists(p))try(var entries=Files.list(p)){if(entries.findAny().isPresent())throw new IllegalStateException("existing world data");}
  }}catch(java.io.IOException ex){throw new IllegalStateException("fresh proof missing",ex);}
  FullCapBridge.arm(((CraftWorld)w).getHandle(),k->Math.abs((int)k-CX)<=1&&Math.abs((int)(k>>>32)-CZ)<=1,k->false);
  freshArmed=true;
 }
 private static final class Fixture extends ChunkGenerator{
  private static void check(WorldInfo i){if(!"seamtest".equals(i.getName())||i.getSeed()!=SEED)throw new IllegalStateException("fixture identity");}
  @Override public boolean shouldGenerateNoise(WorldInfo i,Random r,int x,int z){check(i);return false;}
  @Override public boolean shouldGenerateSurface(WorldInfo i,Random r,int x,int z){return false;}
  @Override public boolean shouldGenerateCaves(WorldInfo i,Random r,int x,int z){return false;}
  @Override public boolean shouldGenerateDecorations(WorldInfo i,Random r,int x,int z){return false;}
  @Override public boolean shouldGenerateMobs(WorldInfo i,Random r,int x,int z){return false;}
  @Override public boolean shouldGenerateStructures(WorldInfo i,Random r,int x,int z){return false;}
  @Override public void generateNoise(WorldInfo i,Random r,int cx,int cz,ChunkData d){
   check(i);d.setRegion(0,d.getMinHeight(),0,16,64,16,Material.STONE);
   if(cx!=CX||cz!=CZ)return;
   for(int[] pair:new int[][]{{4,4},{11,11}}){int x=pair[0],z=pair[1];
    d.setRegion(x-2,Y-2,z-2,x+3,Y+1,z+3,Material.STONE);
    d.setRegion(x-1,Y-1,z-1,x+2,Y+1,z+2,Bukkit.createBlockData("minecraft:water[level=0]"));
   }
   // Positive is a two-deep 3x3 source pool with inert full-cube sides
   // and air above. Negative has a same-level open channel.
   d.setBlock(12,Y,11,Material.AIR);
  }
 }
 @EventHandler public void fromTo(BlockFromToEvent e){if(measuring)events++;}
 @EventHandler public void levelChange(FluidLevelChangeEvent e){if(measuring)events++;}
 @EventHandler public void form(BlockFormEvent e){if(measuring)events++;}
 @EventHandler public void physics(BlockPhysicsEvent e){if(measuring)events++;}
 @EventHandler public void drop(BlockDropItemEvent e){if(measuring)events++;}
 @EventHandler public void spawn(EntitySpawnEvent e){if(measuring)events++;}
 @EventHandler public void item(ItemSpawnEvent e){if(measuring)events++;}
 @Override public boolean onCommand(CommandSender sender,Command cmd,String name,String[] args){
  if(!(sender instanceof ConsoleCommandSender)||args.length!=0||ran||!freshArmed){sender.sendMessage("fresh console-only single probe");return true;}
  World world=Bukkit.getWorld("seamtest");
  if(world==null||!world.getPlayers().isEmpty()||!Bukkit.isPrimaryThread())throw new IllegalStateException("fresh isolated world required");
  ran=true;
  var futures=new ArrayList<CompletableFuture<org.bukkit.Chunk>>();
  for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++){
   int x=CX+dx,z=CZ+dz;var retained=new CompletableFuture<org.bukkit.Chunk>();futures.add(retained);
   world.getChunkAtAsync(x,z,true).whenComplete((chunk,error)->{
    if(error!=null){retained.completeExceptionally(error);return;}
    Bukkit.getScheduler().runTask(this,()->{try{if(chunk==null||!world.addPluginChunkTicket(x,z,this))throw new IllegalStateException("could not retain halo");retained.complete(chunk);}catch(Exception ex){retained.completeExceptionally(ex);}});
   });
  }
  CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).whenComplete((v,error)->{
   if(error!=null){getLogger().severe("WWL_WET_FAIL chunk load");return;}
   Bukkit.getScheduler().runTask(this,()->{try{probe((CraftWorld)world);}catch(Exception e){getLogger().severe("WWL_WET_FAIL "+e);throw new IllegalStateException(e);}});
  });return true;
 }
 private static String digest(List<String> values)throws Exception{
  var h=MessageDigest.getInstance("SHA-256");for(String v:values){byte[] b=v.getBytes(StandardCharsets.UTF_8);h.update(java.nio.ByteBuffer.allocate(4).putInt(b.length).array());h.update(b);}return HexFormat.of().formatHex(h.digest());
 }
 private static String state(BlockState s){
  String base=BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
  var values=new TreeMap<String,String>();
  for(var e:s.getValues().entrySet())values.put(e.getKey().getName(),property(e.getKey(),e.getValue()));
  if(values.isEmpty())return base;
  var j=new StringJoiner(",",base+"[","]");values.forEach((k,v)->j.add(k+"="+v));return j.toString();
 }
 @SuppressWarnings({"rawtypes","unchecked"}) private static String property(net.minecraft.world.level.block.state.properties.Property p,Comparable v){return p.getName(v);}
 private static LevelChunk chunk(ServerLevel w,int x,int z){
  LevelChunk c=w.getChunkSource().moonrise$getFullChunkIfLoaded(x,z);
  var holder=w.moonrise$getChunkTaskScheduler().chunkHolderManager.getChunkHolder(x,z);
  if(c==null||holder==null||!holder.isFullChunkReady()||holder.isTickingReady()||holder.isEntityTickingReady())throw new IllegalStateException("halo not retained FULL-only "+x+","+z);
  return c;
 }
 private static WetMarkIntents.Cell cell(ServerLevel w,WetMarkIntents.Pos p){
  var c=chunk(w,Math.floorDiv(p.x(),16),Math.floorDiv(p.z(),16));var s=c.getBlockState(new BlockPos(p.x(),p.y(),p.z()));var f=s.getFluidState();
  return new WetMarkIntents.Cell(state(s),s.getBlock().getClass().getName(),BuiltInRegistries.FLUID.getKey(f.getType()).toString(),f.isEmpty(),f.isSource(),f.getAmount(),s.getBlock() instanceof LiquidBlock,s.hasBlockEntity(),WetMarkIntents.Ownership.NEW_PLAN_UNPUBLISHED);
 }
 private static WetMarkIntents.PackedMark mark(BlockPos p){return new WetMarkIntents.PackedMark(Math.floorDiv(p.getY(),16),ProtoChunk.packOffsetCoordinates(p)&0xffff);}
 private record Snapshot(String blocks,String activeTicks,String pendingTicks,String metadata,String marks,String loadedChunks,long time){}
 @SuppressWarnings("unchecked") private static Snapshot snap(CraftWorld bw)throws Exception{
  ServerLevel w=bw.getHandle();var blocks=MessageDigest.getInstance("SHA-256");var active=new ArrayList<String>();var pending=new ArrayList<String>();var meta=new ArrayList<String>();var marks=new ArrayList<String>();
  for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++){
   int cx=CX+dx,cz=CZ+dz;var c=chunk(w,cx,cz);
   for(int y=w.getMinBuildHeight();y<w.getMaxBuildHeight();y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
    byte[] b=state(c.getBlockState(new BlockPos(cx*16+x,y,cz*16+z))).getBytes(StandardCharsets.UTF_8);blocks.update((byte)b.length);blocks.update(b);
   }
   var bt=(LevelChunkTicks<Block>)c.getBlockTicks();var ft=(LevelChunkTicks<Fluid>)c.getFluidTicks();
   bt.getAll().forEach(t->active.add("B:"+BuiltInRegistries.BLOCK.getKey(t.type())+":"+t.pos()+":"+t.triggerTick()+":"+t.priority()+":"+t.subTickOrder()));
   ft.getAll().forEach(t->active.add("F:"+BuiltInRegistries.FLUID.getKey(t.type())+":"+t.pos()+":"+t.triggerTick()+":"+t.priority()+":"+t.subTickOrder()));
   // save() writes lastSaved; do not call it during pre/post evidence.
   var pendingField=LevelChunkTicks.class.getDeclaredField("pendingTicks");pendingField.setAccessible(true);
   Object bp=pendingField.get(bt),fp=pendingField.get(ft);
   pending.add(cx+","+cz+":B:"+(bp==null?"null":"list")+" count="+bt.count());
   pending.add(cx+","+cz+":F:"+(fp==null?"null":"list")+" count="+ft.count());
   if(bp instanceof List<?> list)for(Object o:list){var t=(SavedTick<?>)o;pending.add("B:"+BuiltInRegistries.BLOCK.getKey((Block)t.type())+":"+t.pos()+":"+t.delay()+":"+t.priority());}
   else if(bp!=null)throw new IllegalStateException("unexpected block pending queue");
   if(fp instanceof List<?> list)for(Object o:list){var t=(SavedTick<?>)o;pending.add("F:"+BuiltInRegistries.FLUID.getKey((Fluid)t.type())+":"+t.pos()+":"+t.delay()+":"+t.priority());}
   else if(fp!=null)throw new IllegalStateException("unexpected fluid pending queue");
   // Fixture has no BEs anywhere; refuse any before or after rather than promote/read pending metadata.
   if(!c.getBlockEntitiesPos().isEmpty()||!c.getBlockEntities().isEmpty())throw new IllegalStateException("unexpected metadata in halo");
   meta.add(cx+","+cz+":noBE");
   for(var e:w.getAllEntities())if(Math.floorDiv(e.blockPosition().getX(),16)==cx&&Math.floorDiv(e.blockPosition().getZ(),16)==cz)throw new IllegalStateException("unexpected entity in halo");
   for(var list:c.getPostProcessing())marks.add(list==null?"null":list.toString());
   marks.add("done="+c.moonrise$isPostProcessingDone());
  }
  Collections.sort(active);
  var loaded=new ArrayList<String>();for(org.bukkit.Chunk c:bw.getLoadedChunks())loaded.add(c.getX()+","+c.getZ());Collections.sort(loaded);
  return new Snapshot(HexFormat.of().formatHex(blocks.digest()),digest(active),digest(pending),digest(meta),digest(marks),digest(loaded),w.getGameTime());
 }
 private void probe(CraftWorld bw)throws Exception{
  if(!Bukkit.isPrimaryThread()||!bw.getPlayers().isEmpty()||Bukkit.getPluginManager().getPlugins().length!=1)throw new IllegalStateException("only isolated single-plugin tick thread");
  var w=bw.getHandle();for(int z=-1;z<=1;z++)for(int x=-1;x<=1;x++)chunk(w,CX+x,CZ+z);
  var c=chunk(w,CX,CZ);for(var l:c.getPostProcessing())if(l!=null&&!l.isEmpty())throw new IllegalStateException("unexpected native marks");
  if(c.moonrise$isPostProcessingDone())throw new IllegalStateException("postprocess already ran");
  var yes=mark(POSITIVE);var no=mark(NEGATIVE);
  c.addPackedPostProcess((short)yes.packedOffset(),Math.floorDiv(Y-w.getMinBuildHeight(),16));
  c.addPackedPostProcess((short)no.packedOffset(),Math.floorDiv(Y-w.getMinBuildHeight(),16));
  var intent=WetMarkIntents.classify(CX,CZ,List.of(yes,no),p->cell(w,p));
  if(intent.marks().get(0).kind()!=WetMarkIntents.Kind.STATIONARY_SOURCE_WATER_NOOP_CANDIDATE||
     intent.marks().get(1).kind()!=WetMarkIntents.Kind.WATER_SOURCE_OPEN_OR_UNKNOWN_REACH||intent.nativeWriteAuthorized())throw new IllegalStateException("candidate/refusal result");
  Snapshot before=snap(bw);
  events=0;measuring=true;
  try{
   // Only exact source positive, in disposable isolated synthetic world.
   // Negative source intentionally NEVER invokes Fluid.tick.
   c.getBlockState(POSITIVE).getFluidState().tick(w,POSITIVE);
  }finally{measuring=false;}
  Snapshot after=snap(bw);
  if(!before.equals(after)||events!=0)throw new IllegalStateException("native wet effect diff before="+before+" after="+after+" events="+events);
  getLogger().info("WWL_WET_NATIVE_SOURCE_NOOP_PASS before="+before+" after="+after+" events=0 negative_refused=true marks_unchanged=true cells=884736");
 }
}
