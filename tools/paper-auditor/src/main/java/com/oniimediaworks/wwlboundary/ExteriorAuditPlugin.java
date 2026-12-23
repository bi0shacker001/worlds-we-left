package com.oniimediaworks.wwlboundary;
import org.bukkit.*;
import org.bukkit.event.*;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.BlockData;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import com.google.gson.Gson;
import static com.oniimediaworks.wwlboundary.ExteriorAudit.*;
/** Separate opt-in read-only observer. It never asks the world to load a chunk. */
public final class ExteriorAuditPlugin extends JavaPlugin implements Listener {
 private String worldName;private long expectedSeed;private int threshold,stride;private int[] excluded;
 private String rulesDigest;private StructurePolicy policy; private final AtomicBoolean busy=new AtomicBoolean();private int suppressed;
 record Captured(int dx,int dz,ChunkSnapshot snapshot){}
 @Override public void onEnable(){
  saveDefaultConfig();if(!getConfig().getBoolean("enabled",false)){getLogger().info("Wild terrain audit disabled by default");return;}
  try{
   worldName=getConfig().getString("world","");if(worldName.isBlank()||!getConfig().contains("expected-seed"))throw new IllegalArgumentException("explicit world/seed required");
   expectedSeed=getConfig().getLong("expected-seed");threshold=getConfig().getInt("steep-face-threshold",8);stride=getConfig().getInt("sample-every",32);
   if(threshold<1||threshold>64||stride<1||stride>4096)throw new IllegalArgumentException("unsafe audit sample settings");
   var b=getConfig().getIntegerList("excluded-bounds");if(b.size()!=0&&b.size()!=4)throw new IllegalArgumentException("excluded-bounds is empty or [minX,maxX,minZ,maxZ]");
   if(b.size()==4){excluded=b.stream().mapToInt(Integer::intValue).toArray();if(excluded[0]>excluded[1]||excluded[2]>excluded[3])throw new IllegalArgumentException("invalid exclusions");}
   policy=new StructurePolicy(Set.copyOf(getConfig().getStringList("intentional-floating-structure-types")),List.of());
   byte[] policyBytes=Files.readAllBytes(getDataFolder().toPath().resolve("config.yml"));rulesDigest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(policyBytes));
   getServer().getPluginManager().registerEvents(this,this);
   getLogger().info("Read-only new-chunk observer armed; config SHA "+rulesDigest+"; unloaded neighbors UNKNOWN, structure/player provenance not inferred.");
  }catch(Exception e){getLogger().severe("Audit disabled: "+e.getMessage());}
 }
 @EventHandler(priority=EventPriority.MONITOR)
 public void load(ChunkLoadEvent event){
  if(!event.isNewChunk())return;Chunk t=event.getChunk();World w=t.getWorld();
  if(!w.getName().equals(worldName)||w.getSeed()!=expectedSeed||w.getEnvironment()!=World.Environment.NORMAL||excluded(t.getX(),t.getZ()))return;
  if(Math.floorMod(31*t.getX()+t.getZ(),stride)!=0)return;
  if(!busy.compareAndSet(false,true)){suppressed++;return;}
  try{
   // Only already-loaded chunk references from one main-thread enumeration; no getChunkAt calls.
   Map<Coordinates,Chunk> loaded=new HashMap<>();int x=t.getX(),z=t.getZ();
   for(Chunk c:w.getLoadedChunks())if(Math.abs(c.getX()-x)<=1&&Math.abs(c.getZ()-z)<=1)loaded.put(new Coordinates(c.getX(),c.getZ()),c);
   var captures=new ArrayList<Captured>();
   ChunkSnapshot snapshot=t.getChunkSnapshot(true,true,false);
   for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)if(dx!=0||dz!=0){
    Chunk c=loaded.get(new Coordinates(x+dx,z+dz));captures.add(new Captured(dx,dz,c==null?null:c.getChunkSnapshot(true,true,false)));
   }
   Pin pin=new Pin(w.getUID(),w.getSeed(),getServer().getVersion(),rulesDigest);int min=w.getMinHeight(),height=w.getMaxHeight()-min;
   int dropped=suppressed;suppressed=0;
   getServer().getScheduler().runTaskAsynchronously(this,()->{
    try {
     Volume v=volume(snapshot,pin,min,height);var ns=new ArrayList<Neighbor>();
     for(Captured c:captures)ns.add(new Neighbor(c.dx,c.dz,c.snapshot==null?Availability.UNAVAILABLE:Availability.CAPTURED,c.snapshot==null?null:volume(c.snapshot,pin,min,height)));
     Result report=audit(v,ns,threshold,policy);
     getLogger().info("WWL_WILD_AUDIT "+new Gson().toJson(report)+" suppressed_busy_samples="+dropped+" structure_evidence=UNKNOWN; generation/player provenance=UNKNOWN");
    }catch(Throwable e){getLogger().warning("Wild audit observation failed: "+e.getMessage());}
    finally{busy.set(false);}
   });
  }catch(RuntimeException ex){busy.set(false);getLogger().warning("Wild snapshot unavailable: "+ex.getMessage());}
 }
 private boolean excluded(int cx,int cz){if(excluded==null)return false;int x=cx*16,z=cz*16;return x<=excluded[1]&&x+15>=excluded[0]&&z<=excluded[3]&&z+15>=excluded[2];}
 private static Volume volume(ChunkSnapshot c,Pin pin,int min,int height){
  Cell[] cells=new Cell[height*256];
  // Intern identical immutable observations per snapshot to limit allocation.
  var states=new HashMap<String,Cell>();
  for(int y=min;y<min+height;y++)for(int x=0;x<16;x++)for(int z=0;z<16;z++){
   BlockData d=c.getBlockData(x,y,z);String state=d.getAsString(),biome=c.getBiome(x,y,z).getKey().toString();String key=state+"|"+biome;
   cells[((y-min)*16+z)*16+x]=states.computeIfAbsent(key,k->new Cell(state,kind(d),biome,false));
  }
  return new Volume(pin,new Coordinates(c.getX(),c.getZ()),min,height,Evidence.UNKNOWN,cells);
 }
 private static Kind kind(BlockData d){
  Material m=d.getMaterial();String n=m.name();if(m.isAir())return Kind.AIR;
  if(m==Material.WATER||n.equals("KELP")||n.equals("KELP_PLANT")||n.endsWith("SEAGRASS")||d instanceof Waterlogged w&&w.isWaterlogged())return Kind.WATER;
  if(m==Material.LAVA)return Kind.LAVA;
  if(Set.of("STONE","DEEPSLATE","GRANITE","DIORITE","ANDESITE","TUFF","CALCITE","DRIPSTONE_BLOCK","DIRT","GRASS_BLOCK","COARSE_DIRT","ROOTED_DIRT","PODZOL","SAND","RED_SAND","SANDSTONE","RED_SANDSTONE","GRAVEL","CLAY","MUD","BEDROCK","MOSS_BLOCK","MYCELIUM","NETHERRACK","SMOOTH_BASALT","BASALT","BLACKSTONE").contains(n)||n.endsWith("_ORE")||n.endsWith("_TERRACOTTA"))return Kind.GEOLOGY;
  return Kind.OTHER;
 }
}
