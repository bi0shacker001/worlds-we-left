package com.oniimediaworks.wwlboundary.directrc6;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.generator.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.command.*;
import org.bukkit.loot.*;
import com.google.gson.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.nio.file.*;
import java.security.*;
import com.oniimediaworks.firstlightworld.*;
import com.oniimediaworks.wwlboundary.RegionalFeaturePlanner;
import com.oniimediaworks.wwlboundary.ChunkPublicationLedger;
import com.oniimediaworks.wwlboundary.ChunkSemanticDigest;
import com.oniimediaworks.wwlboundary.DirectGenerationScheduler;
import com.oniimediaworks.wwlboundary.OrganicApronPolicy;
import com.oniimediaworks.wwlboundary.StructureConfirmation;
import static com.oniimediaworks.wwlboundary.ChunkPublicationLedger.*;
import com.oniimediaworks.wwlboundary.ChunkPublicationLedger.Key;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.world.WorldInitEvent;
import wwl.admission.Guard;
import wwl.fullcap.FullCapBridge;
import java.util.concurrent.ConcurrentLinkedQueue;
import com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.*;
import com.oniimediaworks.wwlboundary.SeededVanillaFeatureCandidates;
import com.oniimediaworks.wwlboundary.SeededVanillaFeatureCandidates.*;
/** RC8 bounded direct synthetic scratch integration, never authorize existing worlds. */
public final class DirectRC6 extends JavaPlugin implements Listener {
 static final String SOURCE_RC8=FixturePins.SOURCE,BUNDLE_RC8=FixturePins.BUNDLE;
 private Writer active;private World managed;private AutoCloseable guardRegistration;
 private volatile boolean gateAttested;
 private final Set<Chunk> pendingSet=ConcurrentHashMap.newKeySet();
 private final ConcurrentLinkedQueue<Chunk> pending=new ConcurrentLinkedQueue<>();
 private final Set<Chunk> committed=ConcurrentHashMap.newKeySet();
 private final Set<Chunk> failed=ConcurrentHashMap.newKeySet();
 private boolean verifying;
 private Object nativeWorld;
 private final Set<Chunk> tickingAttested=ConcurrentHashMap.newKeySet();
 @Override public void onEnable(){
  getServer().getPluginManager().registerEvents(this,this);
  try{
   Class.forName("ca.spottedleaf.moonrise.patches.chunk_system.player.RegionizedPlayerChunkLoader$PlayerChunkLoaderData",true,getServer().getClass().getClassLoader());
   Class.forName("ca.spottedleaf.moonrise.patches.chunk_system.scheduling.NewChunkHolder",true,getServer().getClass().getClassLoader());
   gateAttested=Guard.hookActive()&&FullCapBridge.hookActive();if(!gateAttested)throw new IllegalStateException("admission agent absent");
  }catch(Exception|LinkageError e){getLogger().severe("DIRECT RC6 packet gate unavailable: "+e);}
  getServer().getScheduler().runTaskTimer(this,this::drain,1,1);
 }
 @EventHandler public void init(WorldInitEvent event){
  World w=event.getWorld();
  if(!gateAttested||!(w.getGenerator() instanceof Writer p)||!w.getName().equals("seamtest"))return;
  active=p;managed=w;
  try{nativeWorld=w.getClass().getMethod("getHandle").invoke(w);}catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}
  FullCapBridge.arm(nativeWorld,k->p.targets.containsKey(new Chunk((int)k,(int)(k>>>32))),k->committed.contains(new Chunk((int)k,(int)(k>>>32))));
  try{guardRegistration=Guard.registerDry(w.getName(),w.getUID(),(x,z)->{
   Chunk c=new Chunk(x,z);
   if(p.targets.containsKey(c)){
    if(committed.contains(c))return true;
    // Only enqueue an existing native send-queue candidate. No I/O or world calls.
    if(!failed.contains(c)&&pendingSet.add(c))pending.add(c);
    return false;
   }
   // Synthetic fixture only: explicit frozen guard or separate safe native spawn.
   return p.chunks.containsKey(c)||(Math.abs(x)<=8&&Math.abs(z)<=8);
  },(x,z)->p.targets.containsKey(new Chunk(x,z)),(x,z)->committed.contains(new Chunk(x,z)),
   (x,z)->p.chunks.containsKey(new Chunk(x,z))||(Math.abs(x)<=8&&Math.abs(z)<=8),
   Class.forName("net.minecraft.world.level.chunk.LevelChunk",false,getServer().getClass().getClassLoader()));
  }catch(Exception ex){throw new IllegalStateException("dry postprocess qualification unavailable",ex);}
  getLogger().info("DIRECT RC6 PACKET GATE bound exact disposable world");
 }
 @EventHandler(priority=EventPriority.HIGHEST) public void rejectUnqualifiedLogins(PlayerLoginEvent e){
  if(!gateAttested||guardRegistration==null||!e.getAddress().isLoopbackAddress()||!e.getPlayer().getName().equals("WWLCIProbe"))
   e.disallow(PlayerLoginEvent.Result.KICK_OTHER,"Isolated disposable WWL packet/ledger probe");
 }
 private boolean safeDestination(Location l){
  if(l==null||l.getWorld()!=managed||active==null)return false;
  Chunk c=new Chunk(l.getBlockX()>>4,l.getBlockZ()>>4);
  return active.targets.containsKey(c)?committed.contains(c):active.chunks.containsKey(c)||(Math.abs(c.x)<=8&&Math.abs(c.z)<=8);
 }
 @EventHandler(priority=EventPriority.HIGHEST) public void move(PlayerMoveEvent e){if(!safeDestination(e.getTo()))e.setCancelled(true);}
 @EventHandler(priority=EventPriority.HIGHEST) public void teleport(PlayerTeleportEvent e){if(!safeDestination(e.getTo()))e.setCancelled(true);}
 private boolean testPlayersOnly(World w){return w.getPlayers().stream().allMatch(p->p.getName().equals("WWLCIProbe"));}
 private void drain(){
  if(managed==null||active==null)return;
  for(Chunk released:committed){if(!tickingAttested.contains(released)&&FullCapBridge.nativeReadiness(nativeWorld,released.x,released.z).equals("full=true block=true entity=true")){tickingAttested.add(released);getLogger().info("DIRECT RC6 TICKING RELEASE "+released.x+","+released.z);}}
  if(verifying)return;
  Chunk c=pending.poll();if(c==null)return;
  if(committed.contains(c)||failed.contains(c))return;
  verifying=true;Writer p=active;
  // Normal pre-dequeue native gate runs after postProcessGeneration on a
  // loaded FULL chunk. Request only an existing chunk, never generate one.
  managed.getChunkAtAsync(c.x,c.z,false).whenComplete((chunk,error)->Bukkit.getScheduler().runTask(this,()->{
   try{
    if(error!=null||chunk==null||!testPlayersOnly(managed))throw new IllegalStateException("unqualified native pending FULL",error);
    String readiness=FullCapBridge.nativeReadiness(nativeWorld,c.x,c.z);
    if(!readiness.equals("full=true block=false entity=false"))throw new IllegalStateException("FULL cap failed "+readiness);
    getLogger().info("DIRECT RC6 FULL ONLY "+c.x+","+c.z);
    p.verify(chunk);
    committed.add(c);FullCapBridge.refreshAfterReceipt(nativeWorld,c.x,c.z);getLogger().info("DIRECT RC6 PACKET RELEASE "+c.x+","+c.z);
   }catch(Exception e){
    failed.add(c);getLogger().severe("DIRECT RC6 FAILED "+e);
    for(var player:managed.getPlayers())player.kickPlayer("CI chunk publication failed");
   }finally{verifying=false;}
  }));
 }
 @Override public void onDisable(){if(guardRegistration!=null)try{guardRegistration.close();}catch(Exception e){throw new IllegalStateException(e);}}
 record Chunk(int x,int z){}
 record Section(String[] block,List<Biome> biomes,List<String> names,int[] quart){}
 record Column(int y,String state,Integer water){}
 record Donor(List<Section> sections,Column[] ground){}
 record Image(String[] terrain,String[] states,BitSet authored,DirectPlan.Slice plan){}
 record Output(String[] states,BitSet phase,int analytic,Set<String> accepted){}
 static int[] arr(JsonArray a){return a.asList().stream().mapToInt(v->v.getAsBigDecimal().intValueExact()).toArray();}
 static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static int idx(int x,int y,int z){return x+16*z+256*(y+64);}
 static String base(String s){return s.split("\\[",2)[0].substring(10);}
 static boolean geo(String s){String n=base(s);return Set.of("stone","deepslate","granite","diorite","andesite","tuff","calcite","dripstone_block","dirt","grass_block","coarse_dirt","rooted_dirt","podzol","mycelium","sand","red_sand","sandstone","red_sandstone","gravel","clay","mud","packed_mud","moss_block","bedrock","netherrack","basalt","blackstone","magma_block","smooth_basalt","mossy_cobblestone","raw_iron_block","raw_copper_block").contains(n)||n.endsWith("_ore")||n.endsWith("_terracotta");}
 static boolean vegetation(String s){String n=base(s);return n.endsWith("_log")||n.endsWith("_wood")||n.endsWith("_leaves")||Set.of("mushroom_stem","red_mushroom_block","brown_mushroom_block","poppy","dandelion","blue_orchid","allium","azure_bluet","red_tulip","orange_tulip","white_tulip","pink_tulip","oxeye_daisy","cornflower","lily_of_the_valley","short_grass","tall_grass","fern","large_fern","dead_bush","sweet_berry_bush","sunflower","lilac","rose_bush","peony","brown_mushroom","red_mushroom","cactus","sugar_cane","bamboo","bamboo_sapling","vine","lily_pad","pink_petals","mangrove_roots","muddy_mangrove_roots","azalea","flowering_azalea","azalea_leaves","flowering_azalea_leaves","kelp","kelp_plant","seagrass","tall_seagrass","wheat","carrots","potatoes","beetroots","pumpkin_stem","melon_stem").contains(n);}
 static boolean authoredFlora(String s){String n=base(s);return vegetation(s)&&!n.endsWith("_log")&&!n.endsWith("_wood");}
 @Override public boolean onCommand(CommandSender sender,Command cmd,String l,String[] args){
  if(!(sender instanceof ConsoleCommandSender))return true;
  boolean recheck=args.length==3&&args[0].equals("recheck");if(!recheck&&args.length!=2)return true;
  int x=Integer.parseInt(args[recheck?1:0]),z=Integer.parseInt(args[recheck?2:1]);World w=getServer().getWorld("seamtest");
  if(w==null||!(w.getGenerator() instanceof Writer p)||!p.targets.containsKey(new Chunk(x,z))||!w.getPlayers().isEmpty())throw new IllegalStateException("disposable targets only");
  w.getChunkAtAsync(x,z,!recheck).whenComplete((c,e)->{
    Runnable verify=()->{try{if(e!=null||c==null)throw new IllegalStateException("native load failed",e);if(recheck)p.recheck(c);else{p.verify(c);getLogger().info("DIRECT RC6 FULL "+x+","+z);}}catch(Exception failure){getLogger().severe("DIRECT RC6 FAILED "+failure);throw new IllegalStateException(failure);}};
    if(Bukkit.isPrimaryThread())verify.run();else Bukkit.getScheduler().runTask(this,verify);
  });return true;
 }
 @Override public ChunkGenerator getDefaultWorldGenerator(String name,String id){
  if(!"disposable-direct-rc8-ledger".equals(id))throw new IllegalArgumentException("explicit scratch configuration");
  try{
   Path f=getDataFolder().toPath().resolve("fixture.json");byte[] raw=Files.readAllBytes(f);String hash=sha(raw);if(!hash.equals(FixturePins.FIXTURE)||!hash.equals(Files.readString(f.resolveSibling("fixture.sha256")).trim()))throw new IllegalArgumentException("fixture digest");
   var doc=JsonParser.parseString(new String(raw,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
   if(!doc.get("authorized_disposable_test").getAsBoolean()||!name.equals(doc.get("world_name").getAsString())||doc.getAsJsonObject("chunks").size()!=FixturePins.GUARD_COUNT)throw new IllegalArgumentException("closed fresh fixture");
   long seed=doc.get("world_seed").getAsBigDecimal().longValueExact();DirectPlan plan=DirectPlan.read(getDataFolder().toPath().resolve("plan"),SOURCE_RC8,BUNDLE_RC8);
   if(seed!=plan.manifest().worldSeed()||!doc.getAsJsonObject("source_hashes").get("city-operations.json").getAsString().equals(plan.manifest().cityOperationsDigest())||!doc.getAsJsonObject("source_hashes").get("04-rc8-unified-apron-pinned.json").getAsString().equals(plan.manifest().apron().digest()))throw new IllegalArgumentException("plan/donor source mismatch");
   var targets=new HashMap<Chunk,String>();for(var en:doc.getAsJsonObject("targets").entrySet()){var k=en.getKey().split(",");targets.put(new Chunk(Integer.parseInt(k[0]),Integer.parseInt(k[1])),en.getValue().getAsString());}
   var chunks=new HashMap<Chunk,Donor>();
   for(var en:doc.getAsJsonObject("chunks").entrySet()){
    var k=en.getKey().split(",");var c=new Chunk(Integer.parseInt(k[0]),Integer.parseInt(k[1]));var j=en.getValue().getAsJsonObject();var ss=new ArrayList<Section>();
    for(var so:j.getAsJsonArray("sections")){
     var s=so.getAsJsonObject();if(s.get("y").getAsInt()!=ss.size()-4)throw new IllegalArgumentException("section coverage");
     var st=s.getAsJsonArray("palette").asList().stream().map(JsonElement::getAsString).toList();int[] runs=arr(s.getAsJsonArray("runs"));String[] block=new String[4096];int at=0;
     if(runs.length%2!=0)throw new IllegalArgumentException("runs");for(int a=0;a<runs.length;a+=2){int x=runs[a],n=runs[a+1];if(x<0||x>=st.size()||n<=0||at+n>4096)throw new IllegalArgumentException("run bounds");Arrays.fill(block,at,at+n,st.get(x));at+=n;}if(at!=4096)throw new IllegalArgumentException("incomplete section");
     var bn=s.getAsJsonArray("biome_palette").asList().stream().map(JsonElement::getAsString).toList();var bp=bn.stream().map(v->Registry.BIOME.get(NamespacedKey.fromString(v))).toList();int[] bi=arr(s.getAsJsonArray("biomes"));if(bp.stream().anyMatch(Objects::isNull)||bi.length!=64||Arrays.stream(bi).anyMatch(v->v<0||v>=bp.size()))throw new IllegalArgumentException("biome coverage");
     ss.add(new Section(block,bp,bn,bi));
    }if(ss.size()!=24)throw new IllegalArgumentException("full Y evidence");
    Column[] cols=new Column[256];for(var q:j.getAsJsonArray("ground")){var v=q.getAsJsonArray();int x=v.get(0).getAsInt(),z=v.get(1).getAsInt(),y=v.get(2).getAsInt();if(x<0||x>15||z<0||z>15||y< -64||y>319||cols[x+16*z]!=null)throw new IllegalArgumentException("bad surface");cols[x+16*z]=new Column(y,v.get(3).getAsString(),v.get(5).isJsonNull()?null:v.get(5).getAsInt());}
    if(Arrays.stream(cols).anyMatch(Objects::isNull))throw new IllegalArgumentException("column coverage");
    chunks.put(c,new Donor(List.copyOf(ss),cols));
   }
   var pin=new Pin(seed,"wwl-rc8-direct-ledger-probe/0.1.0",hash,sha("paper-1.21.1-133-vanilla".getBytes()),sha(("rc8-"+BUNDLE_RC8+"-seeded-features-v1").getBytes()));
   getLogger().info("DIRECT RC6 pinned "+hash+" plan "+BUNDLE_RC8+" targets "+targets);
   Path region=getServer().getWorldContainer().toPath().resolve(name).resolve("region");
   if(Files.isDirectory(region)){try(var files=Files.list(region)){if(files.anyMatch(v->v.getFileName().toString().endsWith(".mca")))throw new IllegalArgumentException("existing saved region; ledger probe will never resume");}}
   Writer writer=new Writer(name,seed,pin,Map.copyOf(chunks),Map.copyOf(targets),plan);
   writer.openFreshFixture();return writer;
  }catch(Exception e){throw new IllegalStateException("refuse fixture",e);}
 }
 private final class Writer extends ChunkGenerator implements Terrain,Context{
  final String name;final long seed;final Pin pin;final Map<Chunk,Donor> chunks;final Map<Chunk,String> targets;final DirectPlan reader;
  final Map<Chunk,Image> images=new ConcurrentHashMap<>(); final Map<Chunk,DirectPlan.Slice> slices=new ConcurrentHashMap<>();
  final Map<Chunk,Output> outputCache=new ConcurrentHashMap<>();
  final Map<Key,Observation> observations=new ConcurrentHashMap<>();
  final Map<Key,ChunkPublicationLedger.Slice> publicationSlices=new ConcurrentHashMap<>();
  ChunkPublicationLedger journal; DirectGenerationScheduler scheduler;
  Key journalKey(Chunk c){return new Key(c.x,c.z);}
  String worldPlan;
  void openFreshFixture()throws Exception{
   worldPlan=sha((BUNDLE_RC8+"|"+pin.terrainDigest()+"|lazy-phased-publication-v1").getBytes(java.nio.charset.StandardCharsets.UTF_8));
   journal=new ChunkPublicationLedger(getDataFolder().toPath().resolve("publication-ledger"),worldPlan);
   // Frozen global plan/virtual support context exists, but NO physical request
   // or write claim is made until the native generator reaches a target callback.
   scheduler=new DirectGenerationScheduler(journal,k->{
     var slice=publicationSlices.get(k);return slice==null?List.of():List.of(slice);
   },k->observations.getOrDefault(k,new Observation(ActualStatus.UNKNOWN,null)),1);
   getLogger().info("DIRECT RC6 LAZY OPEN targets="+targets.size()+" claims=0");
  }
  final Map<Integer,StructureConfirmation.Confirmed> confirmations=new HashMap<>();
  StructureConfirmation.Confirmed confirmRegion(Chunk c)throws Exception{
   int group=c.x>=90?96:32;var cached=confirmations.get(group);if(cached!=null)return cached;
   List<Chunk> region=targets.keySet().stream().filter(k->(k.x>=90?96:32)==group)
       .sorted(java.util.Comparator.comparingInt(Chunk::x).thenComparingInt(Chunk::z)).toList();
   int min=region.getFirst().x*16,max=region.getLast().x*16+15;
   Rect envelope=new Rect(min,0,max,15);
   var virtual=new HashMap<Chunk,Image>();MessageDigest td=MessageDigest.getInstance("SHA-256");
   for(Chunk k:region){
    var im=image(k);virtual.put(k,im);
    td.update((k.x+","+k.z+"|").getBytes(java.nio.charset.StandardCharsets.UTF_8));
    for(String state:im.terrain){
     byte[] data=state.getBytes(java.nio.charset.StandardCharsets.UTF_8);
     td.update(java.nio.ByteBuffer.allocate(4).putInt(data.length).array());td.update(data);
    }
   }
   String terrainSha=HexFormat.of().formatHex(td.digest());
   // Synthetic fixture supplies two whole structure origins: the adjoining
   // city slices are ONE origin, and shore is another. No physical neighbor loads.
   var proposals=new ArrayList<StructureConfirmation.Proposal>();
   var typedStates=new HashMap<Pos,String>();var typedDigests=new HashMap<Pos,String>();
   for(String kind:List.of("city","shore")){
    var writes=new HashMap<Pos,String>();var supports=new HashMap<Pos,Set<String>>();var clearance=new HashSet<Pos>();var metadata=new HashMap<Pos,String>();
    for(Chunk k:region)if(kind.equals(targets.get(k))){
     var im=virtual.get(k);
     for(var op:im.plan.operations())for(int y=op.y0();y<=op.y1();y++)for(int z=op.z0();z<=op.z1();z++)for(int x=op.x0();x<=op.x1();x++)
       writes.put(new Pos(k.x*16+x,y,k.z*16+z),im.states[idx(x,y,z)]);
     for(var tile:im.plan.blockEntities()){
      Pos pos=new Pos(tile.x(),tile.y(),tile.z());int x=Math.floorMod(pos.x(),16),z=Math.floorMod(pos.z(),16);
      String before=im.terrain[idx(x,pos.y()-1,z)],after=im.states[idx(x,pos.y()-1,z)];
      if(!Bukkit.createBlockData(before).getMaterial().isSolid()||!Bukkit.createBlockData(after).getMaterial().isSolid())
        throw new IllegalStateException("whole structure typed destination lacks support");
      supports.put(new Pos(pos.x(),pos.y()-1,pos.z()),new HashSet<>(List.of(before,after)));
      clearance.add(new Pos(pos.x(),pos.y()+1,pos.z()));
      String md=sha(metadata(tile));
      metadata.put(pos,md);typedStates.put(pos,tile.blockState());typedDigests.put(pos,md);
     }
    }
    if(!writes.isEmpty())proposals.add(new StructureConfirmation.Proposal("synthetic:"+group+":"+kind,true,
      List.of(new StructureConfirmation.Alternative("qualified-plan",0,writes,supports,clearance,metadata))));
   }
   String preliminary=StructureConfirmation.contentDigest(envelope,proposals);
   var identity=new StructureConfirmation.Identity(seed,"minecraft:overworld",pin.rulesDigest(),pin.registryDigest(),preliminary);
   var plan=new StructureConfirmation.Preliminary(identity,envelope,proposals);
   // All registry/metadata checks derive from the exact frozen plan + actual
   // Paper registry, never from an untrusted structure callback.
   var knownTyped=new HashSet<String>();
   for(String state:typedStates.values())knownTyped.add(state);
   var terrain=new StructureConfirmation.Terrain(){
    public StructureConfirmation.Identity identity(){return identity;}
    public StructureConfirmation.Stage stage(){return StructureConfirmation.Stage.FINAL_TERRAIN;}
    public String terrainDigest(){return terrainSha;}
    public boolean complete(Rect r){return envelope.equals(r)&&virtual.size()==(max-min+1)/16;}
    public String state(Pos pos){var im=virtual.get(key(pos.x(),pos.z()));return im==null?null:im.terrain[idx(Math.floorMod(pos.x(),16),pos.y(),Math.floorMod(pos.z(),16))];}
    public StructureConfirmation.Owner owner(Pos pos){return virtual.containsKey(key(pos.x(),pos.z()))?StructureConfirmation.Owner.FRESH:StructureConfirmation.Owner.UNKNOWN;}
    public boolean registeredState(String state){try{Bukkit.createBlockData(state);return true;}catch(IllegalArgumentException e){return false;}}
    public boolean requiresTypedMetadata(String state){return Set.of(Material.CHEST,Material.BARREL,Material.FURNACE,Material.HOPPER,Material.SMOKER,Material.BLAST_FURNACE,Material.LECTERN).contains(Bukkit.createBlockData(state).getMaterial());}
    public boolean typedMetadataQualified(Pos pos,String state,String digest){return digest.equals(typedDigests.get(pos))&&state.equals(typedStates.get(pos));}
   };
   var confirmed=StructureConfirmation.confirm(plan,terrain,64,500000);
   for(var e:confirmed.writes().entrySet()){
    Pos pos=e.getKey();var im=virtual.get(key(pos.x(),pos.z()));
    if(!e.getValue().equals(im.states[idx(Math.floorMod(pos.x(),16),pos.y(),Math.floorMod(pos.z(),16))]))throw new IllegalStateException("confirmed structure disagrees with emitted image");
   }
   confirmations.put(group,confirmed);
   getLogger().info("DIRECT RC6 PLAN CONFIRMED region="+group+" terrain="+terrainSha+" plan="+confirmed.confirmationDigest());
   return confirmed;
  }
  synchronized void prepareChunk(Chunk c)throws Exception{
   if(!targets.containsKey(c))throw new IllegalArgumentException("not managed");
   Key k=journalKey(c);
   if(!publicationSlices.containsKey(k)){
    // Only this explicit, initially empty fixture and an actual native
    // generation callback establish eligibility. Never infer absence from unload.
    var confirmed=confirmRegion(c);
    var out=output(c);String expected=ChunkSemanticDigest.hash(expectedSnapshot(c,out));
    String sliceHash=sha((worldPlan+"|"+confirmed.confirmationDigest()+"|"+c.x+","+c.z+"|"+expected).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    publicationSlices.put(k,new ChunkPublicationLedger.Slice(k,worldPlan,pin.terrainDigest(),sliceHash,expected));
    observations.put(k,Observation.absent());
   }
   var admitted=scheduler.prepare(k);
   if(!admitted.reserved().equals(Set.of(k))||!admitted.alreadyPublished().isEmpty())
     throw new IllegalStateException("no single fresh native generation claim");
   getLogger().info("DIRECT RC6 LAZY CLAIM "+c.x+","+c.z);
  }
  void verify(org.bukkit.Chunk chunk)throws Exception{
    Chunk c=new Chunk(chunk.getX(),chunk.getZ());Key k=journalKey(c);
    if(!targets.containsKey(c)||!chunk.isLoaded()||!testPlayersOnly(chunk.getWorld())||!Bukkit.isPrimaryThread())throw new IllegalStateException("invalid publication observation");
    var actual=actualSnapshot(c,chunk);var committed=scheduler.verifyBeforePublish(k,actual);
    observations.put(k,Observation.full(committed.slice().expectedFullDigest()));
    if(!scheduler.mayReadPublished(publicationSlices.get(k)))throw new IllegalStateException("publication receipt invalid");
    getLogger().info("DIRECT RC6 LEDGER COMMITTED "+c.x+","+c.z+" "+committed.slice().expectedFullDigest());
  }
  void recheck(org.bukkit.Chunk chunk)throws Exception{
    Chunk c=new Chunk(chunk.getX(),chunk.getZ());Key k=journalKey(c);
    if(!targets.containsKey(c)||!chunk.isLoaded()||!testPlayersOnly(chunk.getWorld())||!Bukkit.isPrimaryThread()
       ||!scheduler.mayReadPublished(publicationSlices.get(k)))throw new IllegalStateException("not published");
    String actual=ChunkSemanticDigest.hash(actualSnapshot(c,chunk));
    if(!actual.equals(publicationSlices.get(k).expectedFullDigest()))throw new IllegalStateException("published chunk changed after neighbor generation");
    getLogger().info("DIRECT RC6 RECHECK "+c.x+","+c.z+" "+actual);
  }
  DirectPlan.Slice slice(Chunk c){return slices.computeIfAbsent(c,k->reader.slice(k.x,k.z));}
  Writer(String n,long s,Pin p,Map<Chunk,Donor> c,Map<Chunk,String> t,DirectPlan r){name=n;seed=s;pin=p;chunks=c;targets=t;reader=r;}
  void check(WorldInfo i){if(!name.equals(i.getName())||i.getSeed()!=seed||i.getEnvironment()!=World.Environment.NORMAL)throw new IllegalStateException("outside pinned scratch world");}
  Chunk key(int x,int z){return new Chunk(Math.floorDiv(x,16),Math.floorDiv(z,16));}
  boolean replay(WorldInfo i,int x,int z){check(i);return chunks.containsKey(new Chunk(x,z));}
  @Override public Location getFixedSpawnLocation(World world,Random random){return new Location(world,0.5,90,0.5);}
  @Override public boolean shouldGenerateNoise(WorldInfo i,Random r,int x,int z){return !replay(i,x,z);}
  @Override public boolean shouldGenerateSurface(WorldInfo i,Random r,int x,int z){return !replay(i,x,z);}
  @Override public boolean shouldGenerateCaves(WorldInfo i,Random r,int x,int z){return !replay(i,x,z);}
  @Override public boolean shouldGenerateDecorations(WorldInfo i,Random r,int x,int z){return !replay(i,x,z);}
  @Override public boolean shouldGenerateMobs(WorldInfo i,Random r,int x,int z){return !replay(i,x,z);}
  @Override public boolean shouldGenerateStructures(WorldInfo i,Random r,int x,int z){return true;}
  String[] baseImage(Chunk c){Donor d=chunks.get(c);if(d==null)throw new IllegalArgumentException("donor unknown");String[] out=new String[98304];for(int i=0;i<24;i++)System.arraycopy(d.sections.get(i).block,0,out,i*4096,4096);return out;}
  String nativeState(Chunk c,int x,int y,int z){return chunks.get(c).sections.get(Math.floorDiv(y,16)+4).block[x+16*z+256*Math.floorMod(y,16)];}
  Image image(Chunk c){return images.computeIfAbsent(c,cl->{
    String[] a=baseImage(cl);var authored=new BitSet(a.length);var s=slice(cl);
    String kind=targets.get(cl);if(kind==null)return new Image(a,a,authored,s);if(s.columns().size()!=256)throw new IllegalStateException("selected target must have full owned grade");
    for(var en:s.columns().entrySet()){
     int col=en.getKey(),x=col%16,z=col/16;var target=en.getValue();int y=target.groundY();var donor=chunks.get(cl).ground[col];
     int support=y-4,min=Math.max(-62,y-128);while(support>=min&&!(geo(nativeState(cl,x,support,z))&&geo(nativeState(cl,x,support-1,z))&&geo(nativeState(cl,x,support-2,z))))support--;
     if(support<min)throw new IllegalArgumentException("unqualified support "+cl+" "+x+","+z);
     String cap="minecraft:grass_block";int water=-2048;
     if(target.ownership()==DirectPlan.Ownership.APRON){
      if(!kind.equals("apron")||target.donorGroundY()!=donor.y||!geo(nativeState(cl,x,donor.y,z)))throw new IllegalStateException("exact donor grade mismatch");
      water=donor.water==null?-2048:donor.water;
      if(y<=water||target.apronDistance()>reader.manifest().transitionWidth()*0.65){
       cap=switch(base(donor.state)){case "sand","sandstone"->"minecraft:sand";case "red_sand","red_sandstone"->"minecraft:red_sand";case "gravel","magma_block"->"minecraft:gravel";case "clay"->"minecraft:clay";case "stone","deepslate","andesite","granite","diorite","tuff"->y<=water?"minecraft:gravel":"minecraft:stone";default->y<=water?"minecraft:sand":"minecraft:grass_block";};
      }
     }else if(kind.equals("apron"))throw new IllegalStateException("mixed ownership in sampled apron");
     for(int yy=support+1;yy<=y-4;yy++)a[idx(x,yy,z)]="minecraft:stone";
     for(int yy=y-3;yy<y;yy++)a[idx(x,yy,z)]=cap.equals("minecraft:stone")?cap:"minecraft:dirt";
     a[idx(x,y,z)]=cap;
     for(int yy=y+1;yy<=319;yy++)a[idx(x,yy,z)]=yy<=water?"minecraft:water[level=0]":"minecraft:air";
    }
    String[] terrain=a.clone();
    for(var op:s.operations())for(int y=op.y0();y<=op.y1();y++)for(int z=op.z0();z<=op.z1();z++)for(int x=op.x0();x<=op.x1();x++){int j=idx(x,y,z);a[j]=op.state();authored.set(j,authoredFlora(op.state()));}
    for(var tile:s.blockEntities()){int ix=idx(Math.floorMod(tile.x(),16),tile.y(),Math.floorMod(tile.z(),16));if(!Bukkit.createBlockData(a[ix]).equals(Bukkit.createBlockData(tile.blockState())))throw new IllegalStateException("typed final mismatch");}
    return new Image(terrain,a,authored,s);
  });}
  @Override public Pin pin(){return pin;}
  @Override public int minY(){return -64;}
  @Override public int maxY(){return 319;}
  @Override public boolean complete(Rect r){for(int x=Math.floorDiv(r.minX(),16);x<=Math.floorDiv(r.maxX(),16);x++)for(int z=Math.floorDiv(r.minZ(),16);z<=Math.floorDiv(r.maxZ(),16);z++)if(!chunks.containsKey(new Chunk(x,z)))return false;return true;}
  @Override public String state(Pos p){Chunk c=key(p.x(),p.z());int x=Math.floorMod(p.x(),16),z=Math.floorMod(p.z(),16);String s=image(c).states[idx(x,p.y(),z)];return !targets.containsKey(c)&&vegetation(s)?"minecraft:air":s;}
  int quart(int x,int y,int z){return Math.floorMod(x,16)/4+4*(Math.floorMod(z,16)/4)+16*(Math.floorMod(y,16)/4);}
  String nativeBiome(Chunk c,int x,int y,int z){var s=chunks.get(c).sections.get(Math.floorDiv(y,16)+4);return s.names.get(s.quart[quart(x,y,z)]);}
  @Override public Surface surface(int x,int z){
   Chunk c=key(x,z);int lx=Math.floorMod(x,16),lz=Math.floorMod(z,16),col=lx+16*lz;var donor=chunks.get(c).ground[col];var im=image(c);var q=im.plan.columns().get(col);
   if(!"apron".equals(targets.get(c)))return new Surface(donor.y,nativeBiome(c,x,donor.y,z),donor.state,0);
   int y=q.groundY();var large=OrganicApronPolicy.limits(seed,x,z,q.apronDistance(),reader.manifest().transitionWidth(),true);
   var small=OrganicApronPolicy.limits(seed,x,z,q.apronDistance(),reader.manifest().transitionWidth(),false);
   return new Surface(y,nativeBiome(c,x,y,z),im.states[idx(lx,y,lz)],large.densityPermille(),small.densityPermille(),large.maxHeight(),large.maxRadius());
  }
  @Override public Ownership ownership(Pos p,String expected){return "apron".equals(targets.get(key(p.x(),p.z())))?Ownership.AVAILABLE:Ownership.RESERVED;}
  @Override public Emission emission(Pos p,String expected){return Emission.UNPUBLISHED;}
  @Override public Collection<Candidate> enumerate(Rect r){return SeededVanillaFeatureCandidates.enumerate(this,r);}
  @Override public BiomeProvider getDefaultBiomeProvider(WorldInfo info){check(info);var vanilla=info.vanillaBiomeProvider();return new BiomeProvider(){
   @Override public Biome getBiome(WorldInfo i,int x,int y,int z){check(i);Chunk c=key(x,z);if(!chunks.containsKey(c)||y< -64||y>319)return vanilla.getBiome(i,x,y,z);
    if(targets.containsKey(c)){var plan=slice(c);int q=Math.floorMod(x,16)/4+4*(Math.floorMod(z,16)/4);if(((plan.cityBiomeQuarts()>>>q)&1)!=0)return Registry.BIOME.get(NamespacedKey.fromString(plan.cityBiome()));}
    var s=chunks.get(c).sections.get(Math.floorDiv(y,16)+4);return s.biomes.get(s.quart[quart(x,y,z)]);}
   @Override public List<Biome> getBiomes(WorldInfo i){var a=new LinkedHashSet<>(vanilla.getBiomes(i));a.add(Biome.PLAINS);for(var c:chunks.values())for(var s:c.sections)a.addAll(s.biomes);return List.copyOf(a);}
  };}
  Output output(Chunk c){return outputCache.computeIfAbsent(c,k->{
   Image im=image(c);String[] states=im.states.clone();BitSet phase=(BitSet)im.authored.clone();int analytic=0;Set<String> accepted=Set.of();
   if("apron".equals(targets.get(c))){
    Rect r=new Rect(c.x*16,c.z*16,c.x*16+15,c.z*16+15);var f=RegionalFeaturePlanner.plan(this,r,SeededVanillaFeatureCandidates.MAX_RADIUS,4096,200000);analytic=f.writes().size();accepted=f.acceptedIds();
    for(var e:f.writes().entrySet()){
     Pos p=e.getKey();int j=idx(Math.floorMod(p.x(),16),p.y(),Math.floorMod(p.z(),16));if(!key(p.x(),p.z()).equals(c)||!states[j].equals("minecraft:air"))throw new IllegalStateException("invalid feature target");states[j]=e.getValue();phase.set(j);
    }
   }
   return new Output(states,phase,analytic,accepted);
  });}
  void emit(Chunk c,ChunkData data){
   Image im=image(c);Output o=output(c);String[] states=o.states;BitSet phase=o.phase;int analytic=o.analytic;Set<String> accepted=o.accepted;
   int cx=c.x,cz=c.z;
   var blockCache=new HashMap<String,BlockData>();
   // Phase 1: final terrain, computed before any structure placement.
   for(int j=0;j<states.length;j++)if(!im.terrain[j].equals("minecraft:air"))
    data.setBlock(j%16,j/256-64,j/16%16,blockCache.computeIfAbsent(im.terrain[j],Bukkit::createBlockData));
   // Phase 2: emit only confirmed non-ecology structure deltas; air carving is explicit.
   for(int j=0;j<states.length;j++)if(!phase.get(j)&&!states[j].equals(im.terrain[j]))
    data.setBlock(j%16,j/256-64,j/16%16,blockCache.computeIfAbsent(states[j],Bukkit::createBlockData));
   for(int j=phase.nextSetBit(0);j>=0;j=phase.nextSetBit(j+1))data.setBlock(j%16,j/256-64,j/16%16,blockCache.computeIfAbsent(states[j],Bukkit::createBlockData));
   if(targets.containsKey(c)){
    export(c,states,phase,analytic,accepted);
    getLogger().info("DIRECT RC6 PLAN "+cx+","+cz+" "+targets.get(c)+" columns="+im.plan.columns().size()+" ops="+im.plan.operations().size()+" typed="+im.plan.blockEntities().size()+" features="+phase.cardinality()+" analytic="+analytic+" ids="+new TreeSet<>(accepted));
   }
  }
  @Override public void generateNoise(WorldInfo i,Random ignored,int cx,int cz,ChunkData data){
   check(i);Chunk c=new Chunk(cx,cz);if(!chunks.containsKey(c))return;
   if(!targets.containsKey(c)){emit(c,data);return;}
   try{prepareChunk(c);scheduler.writeTerrainAndFeatures(journalKey(c),ignoredSlice->emit(c,data));}
   catch(Exception failure){throw new IllegalStateException("unqualified direct terrain write",failure);}
  }
  String outputBiome(Chunk c,int x,int y,int z){int q=x/4+4*(z/4);
    var pl=slice(c);if(((pl.cityBiomeQuarts()>>>q)&1)!=0)return pl.cityBiome();
    return nativeBiome(c,c.x*16+x,y,c.z*16+z);
  }
  byte[] metadata(CityOperations.BlockEntitySpec t){
    String v=t.lootTable()==null?"empty-v1":"loot-v1|"+t.lootTable()+"|"+t.lootSeed();
    return v.getBytes(java.nio.charset.StandardCharsets.UTF_8);
  }
  ChunkSemanticDigest.Tile tile(CityOperations.BlockEntitySpec t){
    return new ChunkSemanticDigest.Tile(Math.floorMod(t.x(),16),t.y(),Math.floorMod(t.z(),16),t.id(),metadata(t));
  }
  ChunkSemanticDigest.Snapshot expectedSnapshot(Chunk c,Output o){
    Map<String,String> cache=new HashMap<>();
    return new ChunkSemanticDigest.Snapshot(){
      public String dimension(){return "minecraft:overworld";}public int chunkX(){return c.x;}public int chunkZ(){return c.z;}
      public int minY(){return -64;}public int maxY(){return 319;}
      public String block(int x,int y,int z){return cache.computeIfAbsent(o.states[idx(x,y,z)],v->Bukkit.createBlockData(v).getAsString());}
      public String biome(int x,int y,int z){return outputBiome(c,x*4,y*4,z*4);}
      public Collection<ChunkSemanticDigest.Tile> tiles(){return slice(c).blockEntities().stream().map(Writer.this::tile).toList();}
    };
  }
  ChunkSemanticDigest.Snapshot actualSnapshot(Chunk c,org.bukkit.Chunk chunk){
    org.bukkit.ChunkSnapshot snapshot=chunk.getChunkSnapshot(true,true,false);
    Map<String,CityOperations.BlockEntitySpec> expected=new HashMap<>();
    for(var t:slice(c).blockEntities())expected.put(t.x()+","+t.y()+","+t.z(),t);
    List<ChunkSemanticDigest.Tile> tiles=new ArrayList<>();
    for(BlockState state:chunk.getTileEntities()){
      var t=expected.remove(state.getX()+","+state.getY()+","+state.getZ());
      if(t==null||!state.getBlockData().equals(Bukkit.createBlockData(t.blockState())))throw new IllegalStateException("unexpected actual BE");
      if(state instanceof Lectern l){
        if(!(l.getPage()==0||l.getPage()==-1)||!empty(l.getSnapshotInventory())||!l.getPersistentDataContainer().isEmpty())throw new IllegalStateException("actual lectern not empty");
      }else if(state instanceof Container container){
        if(!empty(container.getSnapshotInventory())||!container.getPersistentDataContainer().isEmpty())throw new IllegalStateException("actual container not empty");
        if(state instanceof Furnace f&&(f.getBurnTime()!=0||f.getCookTime()!=0))throw new IllegalStateException("actual furnace not empty");
        if(t.lootTable()!=null){
          if(!(container instanceof Lootable loot)||loot.getLootTable()==null||!loot.getLootTable().getKey().toString().equals(t.lootTable())||loot.getSeed()!=t.lootSeed())throw new IllegalStateException("actual loot metadata mismatch");
        }else if(container instanceof Lootable loot&&loot.getLootTable()!=null)throw new IllegalStateException("unexpected loot metadata");
      }else throw new IllegalStateException("unqualified actual BE");
      tiles.add(tile(t));
    }
    if(!expected.isEmpty())throw new IllegalStateException("missing actual BE");
    return new ChunkSemanticDigest.Snapshot(){
      public String dimension(){return "minecraft:overworld";}public int chunkX(){return c.x;}public int chunkZ(){return c.z;}
      public int minY(){return -64;}public int maxY(){return 319;}
      public String block(int x,int y,int z){return snapshot.getBlockData(x,y,z).getAsString();}
      public String biome(int x,int y,int z){return snapshot.getBiome(x*4,y*4,z*4).getKey().toString();}
      public Collection<ChunkSemanticDigest.Tile> tiles(){return tiles;}
    };
  }
  void export(Chunk c,String[] states,BitSet phase,int analytic,Set<String> accepted){
   try{
    var p=new ArrayList<String>();var map=new HashMap<String,Integer>();var runs=new JsonArray();int last=-1,n=0;
    for(String s:states){Integer id=map.get(s);if(id==null){id=p.size();p.add(s);map.put(s,id);}if(id!=last){if(n>0){runs.add(last);runs.add(n);}last=id;n=1;}else n++;}runs.add(last);runs.add(n);
    JsonObject d=new JsonObject();d.add("palette",new Gson().toJsonTree(p));d.add("runs",runs);d.addProperty("feature_count",phase.cardinality());d.addProperty("analytic_count",analytic);d.add("accepted",new Gson().toJsonTree(new TreeSet<>(accepted)));
    Path out=getDataFolder().toPath().resolve("expected");Files.createDirectories(out);Files.writeString(out.resolve(c.x+","+c.z+".json"),new Gson().toJson(d));
   }catch(Exception e){throw new IllegalStateException("scratch audit export failed",e);}
  }
  @Override public List<BlockPopulator> getDefaultPopulators(World w){return List.of(new BlockPopulator(){@Override public void populate(WorldInfo info,Random random,int cx,int cz,LimitedRegion region){
    check(info);Chunk c=new Chunk(cx,cz);if(!targets.containsKey(c))return;
    try{scheduler.writeTypedMetadata(journalKey(c),ignoredSlice->{
      for(var t:slice(c).blockEntities())typed(region,t);
      if(!slice(c).blockEntities().isEmpty())getLogger().info("DIRECT RC6 METADATA "+cx+","+cz+" "+slice(c).blockEntities().size());
    });}catch(Exception failure){throw new IllegalStateException("unqualified typed metadata write",failure);}
  }});}
 }
 static boolean empty(org.bukkit.inventory.Inventory i){return Arrays.stream(i.getContents()).allMatch(x->x==null||x.getType()==Material.AIR);}
 static void typed(LimitedRegion r,CityOperations.BlockEntitySpec t){
  int x=t.x(),y=t.y(),z=t.z();var s=r.getBlockState(x,y,z);if(!s.getBlockData().equals(Bukkit.createBlockData(t.blockState())))throw new IllegalStateException("typed source "+t.id());
  if(s instanceof Lectern l){if(!l.isSnapshot()||!(l.getPage()==0||l.getPage()==-1)||!empty(l.getSnapshotInventory())||!l.getPersistentDataContainer().isEmpty())throw new IllegalStateException("lectern not empty");return;}
  if(!(s instanceof Container c)||!c.isSnapshot()||!empty(c.getSnapshotInventory())||!c.getPersistentDataContainer().isEmpty())throw new IllegalStateException("container not empty");
  if(s instanceof Furnace f&&(f.getBurnTime()!=0||f.getCookTime()!=0))throw new IllegalStateException("furnace not empty");
  if(t.lootTable()!=null){if(!(c instanceof Lootable l)||l.getLootTable()!=null||t.lootSeed()==null)throw new IllegalStateException("loot target");var table=Bukkit.getLootTable(NamespacedKey.fromString(t.lootTable()));if(table==null)throw new IllegalStateException("missing loot registry");l.setLootTable(table);l.setSeed(t.lootSeed());r.setBlockState(x,y,z,c);
   if(!(r.getBlockState(x,y,z) instanceof Lootable v)||v.getLootTable()==null||!v.getLootTable().getKey().toString().equals(t.lootTable())||v.getSeed()!=t.lootSeed())throw new IllegalStateException("loot metadata failed");}
 }
}
