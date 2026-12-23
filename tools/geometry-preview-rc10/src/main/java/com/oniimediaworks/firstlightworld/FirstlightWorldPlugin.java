package com.oniimediaworks.firstlightworld;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.*;
import org.bukkit.event.*;
import org.bukkit.event.world.*;
import org.bukkit.generator.*;
import org.bukkit.plugin.java.JavaPlugin;

/** Generation-only adapter; never edits a loaded world or loads a neighbor. */
public final class FirstlightWorldPlugin extends JavaPlugin implements Listener {
    record Key(int x, int z) {}
    record Existing(long seed, UUID world) {}
    private record Edit(int x, int y, int z, Material before, Material after) {}
    private final Map<UUID, Map<Key, Existing>> existing = new ConcurrentHashMap<>();
    private final Map<UUID, SeamPopulator> installed = new ConcurrentHashMap<>();
    private Set<String> worlds;
    private int width, maxCorrection;
    private boolean requestedApply;
    private WorldManifest manifest;
    private final Map<UUID,FreshPreparation> preparations=new HashMap<>();
    private final Set<UUID> failedPrepareWorlds=new HashSet<>();
    private CityOperations cityOperations;
    private ApronPlan apron;
    private final Set<String> pendingFreshWorlds=new HashSet<>();
    @Override public void onEnable() {
        saveDefaultConfig();
        worlds = Set.copyOf(getConfig().getStringList("worlds"));
        if(worlds.isEmpty())return;
        if(getConfig().getBoolean("acknowledge-disposable-fresh-finalize",false)&&getConfig().getBoolean("block-logins-until-finalized",true))
          for(String w:getConfig().getStringList("disposable-fresh-worlds"))if(worlds.contains(w))pendingFreshWorlds.add(w);
        getServer().getPluginManager().registerEvents(this, this);
        try {
            manifest=WorldManifest.read(getDataFolder().toPath().resolve("manifest.json"),getDataFolder().toPath().resolve("city-layout.json"));
            manifest.lifecycle().requirePaperSafe();
            if(!manifest.cityOperationsDigest().isEmpty())cityOperations=CityOperations.read(getDataFolder().toPath().resolve("city-operations.json"),manifest);
            if(manifest.apron()!=null)apron=ApronPlan.read(getDataFolder().toPath().resolve("apron.json"),manifest,cityOperations);
            width=manifest.bandBlocks(); maxCorrection=manifest.maxDelta();
            requestedApply="apply".equals(manifest.seamPolicy())&&manifest.seams();
        } catch(Exception ex) {
            getLogger().severe("World manifest rejected: "+ex.getMessage()); return;
        }
        for (World w : getServer().getWorlds()) install(w);
    }
    @EventHandler public void init(WorldInitEvent event) { install(event.getWorld()); }
    private void install(World world) {
        if (manifest == null || worlds == null || !worlds.contains(world.getName()) || world.getEnvironment()!=World.Environment.NORMAL
                || installed.containsKey(world.getUID())) return;

        // There is no public authoritative structure/feature provenance in LimitedRegion.
        // Only allow the experimental writer on explicitly opted-in, structure-disabled vanilla generators
        // with no competing installed populators; preview is available even on normal worlds.
        boolean nativeSafe=!world.canGenerateStructures()&&world.getGenerator()==null&&world.getPopulators().isEmpty();
        boolean fresh="fresh-test".equals(manifest.cityGenerationPolicy());
        boolean freshGate=fresh&&nativeSafe&&getConfig().getBoolean("acknowledge-disposable-fresh-city",false)
            &&getConfig().getStringList("disposable-fresh-worlds").contains(world.getName())&&isFresh(world);
        // Unified WWL seam writes are only allowed during the explicitly authorized blank-world test session.
        boolean apply = requestedApply && freshGate && getConfig().getBoolean("acknowledge-experimental-apply",false);
        if(requestedApply&&!apply)getLogger().warning("Seam writes refused outside explicit disposable fresh-test session");
        Map<Key, Existing> observed = new ConcurrentHashMap<>();

        PaperCityStage city=null;
        if(cityOperations!=null) try {
          boolean cityApply=freshGate||"apply".equals(manifest.cityGenerationPolicy())&&nativeSafe&&getConfig().getBoolean("acknowledge-city-generation",false);
          if(fresh&&!freshGate)getLogger().warning("Fresh-test city write rejected: exact world allowlist, explicit acknowledgement, structure-disabled vanilla, and empty region/player stores required");
          boolean transition=freshGate&&getConfig().getBoolean("acknowledge-disposable-fresh-transition",false);
          if(freshGate&&manifest.apron()!=null&&!transition)throw new IllegalArgumentException("frozen apron requires explicit fresh transition acknowledgement");
          org.bukkit.block.Biome biome=Registry.BIOME.get(NamespacedKey.fromString(manifest.cityBiome()));
          if(biome==null)throw new IllegalArgumentException("city biome not registered: "+manifest.cityBiome());
          city=new PaperCityStage(cityOperations,manifest,cityApply,fresh,transition,biome,getLogger(),Bukkit::createBlockData,apron);
          if(freshGate)getLogger().info(world.getName()+": city full-depth biome "+manifest.cityBiome()+" (quart intersects approved city mask, native beyond quantized edge)");
          if(transition)getLogger().info(world.getName()+": DISPOSABLE FRESH-TEST transition apron and smoothstep ring "+manifest.transitionWidth()+" blocks");
          getLogger().info(world.getName()+": city operations "+(cityApply?(fresh?"DISPOSABLE FRESH-TEST apply":"experimental apply"):"preview"));
        }catch(Exception ex){getLogger().severe("City palette rejected; no overlays: "+ex.getMessage());return;}
        try { manifest.bind(world.getWorldFolder().toPath().resolve("wwl").resolve("bindings"),world.getUID(),world.getSeed()); }
        catch(Exception ex) { getLogger().severe("Rules binding rejected for "+world.getName()+": "+ex.getMessage());return; }
        existing.put(world.getUID(), observed);
        SeamPopulator p = new SeamPopulator(observed, world.getUID(), world.getSeed(), apply,width,maxCorrection,getLogger(),manifest,city);
        world.getPopulators().add(p);
        installed.put(world.getUID(), p);
        if(freshGate&&city!=null&&getConfig().getBoolean("acknowledge-disposable-fresh-finalize",false)){
          try{LazyAdmission.requireCurrentAdapter(LazyAdmission.Mode.valueOf(getConfig().getString("fresh-preparation-mode","FULL").toUpperCase(java.util.Locale.ROOT)));preparations.put(world.getUID(),new FreshPreparation(this,world,city,getConfig().getBoolean("block-logins-until-finalized",true),getConfig().getInt("fresh-preparation-concurrency",1),getConfig().getInt("fresh-preparation-tick-budget-ms",10)));
            pendingFreshWorlds.remove(world.getName());getLogger().info("WWL prejoin gate armed; console: wwlprepare start "+world.getName());}
          catch(Exception ex){failedPrepareWorlds.add(world.getUID());getLogger().severe("Fresh prep refused: "+ex.getMessage());}
        }
        getLogger().info(world.getName()+": "+(apply?"experimental apply":"preview")+" (new chunks only)");
        // Do not infer age of chunks already loaded by startup; await a non-new ChunkLoadEvent.
    }
    private boolean isFresh(World w) {
        // No old chunk data may be present, even if a region file only contains one nonzero slot.
        if(!w.getPlayers().isEmpty()||w.getLoadedChunks().length!=0)return false;
        java.nio.file.Path dir=w.getWorldFolder().toPath();
        try {
          for(String folder:java.util.List.of("region","entities","poi","playerdata","advancements","stats")) {
            java.nio.file.Path sub=dir.resolve(folder);
            if(!java.nio.file.Files.isDirectory(sub))continue;
            try(var files=java.nio.file.Files.list(sub)){
              for(var path:files.toList()){
                if(!java.nio.file.Files.isRegularFile(path))return false;
                if(!folder.equals("region")&&!folder.equals("entities")&&!folder.equals("poi"))return false;
                if(!path.getFileName().toString().endsWith(".mca"))return false;
                try(var in=java.nio.file.Files.newInputStream(path)){
                  byte[] header=in.readNBytes(4096);
                  if(header.length!=4096)return false;
                  for(byte b:header)if(b!=0)return false;
                }
              }
            }
          }
          return true;
        }catch(java.io.IOException ex){getLogger().warning("Cannot prove fresh world: "+ex.getMessage());return false;}
    }
    @EventHandler(priority=EventPriority.MONITOR) public void load(ChunkLoadEvent event) {
        if (event.isNewChunk()) return;
        World world=event.getWorld();
        var table = existing.get(world.getUID());
        if (table==null) return;
        Chunk c=event.getChunk();
        if (c.getStructures().isEmpty()) table.put(new Key(c.getX(),c.getZ()),new Existing(world.getSeed(),world.getUID()));
    }
    @EventHandler(priority=EventPriority.MONITOR) public void populated(ChunkPopulateEvent event) {
        // Read-only provenance; this event is never used for generation writes.
        var adapter=installed.get(event.getWorld().getUID());
        if(adapter==null||!adapter.apply)return;
        var table=existing.get(event.getWorld().getUID());if(table==null)return;
        Chunk c=event.getChunk();
        if(c.getStructures().isEmpty())table.put(new Key(c.getX(),c.getZ()),new Existing(event.getWorld().getSeed(),event.getWorld().getUID()));
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void unload(ChunkUnloadEvent event) {
        var table=existing.get(event.getWorld().getUID());
        if (table!=null) table.remove(new Key(event.getChunk().getX(),event.getChunk().getZ()));
    }
    @EventHandler public void worldUnload(WorldUnloadEvent event) {
        if (!event.isCancelled()) {
            var p=installed.remove(event.getWorld().getUID());
            if (p!=null) event.getWorld().getPopulators().remove(p);
            existing.remove(event.getWorld().getUID());
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void login(org.bukkit.event.player.PlayerLoginEvent event){
        if(!pendingFreshWorlds.isEmpty()||!failedPrepareWorlds.isEmpty()||preparations.values().stream().anyMatch(FreshPreparation::locksLogin))
            event.disallow(org.bukkit.event.player.PlayerLoginEvent.Result.KICK_OTHER,"Fresh disposable city preparation pending. Please wait.");
        else if(event.getResult()==org.bukkit.event.player.PlayerLoginEvent.Result.ALLOWED)
            preparations.values().forEach(FreshPreparation::sealOnLogin);
    }
    @EventHandler(priority=EventPriority.MONITOR) public void joined(org.bukkit.event.player.PlayerJoinEvent event){
        preparations.values().forEach(FreshPreparation::sealOnActualJoin);
    }
    @Override public boolean onCommand(org.bukkit.command.CommandSender sender,org.bukkit.command.Command command,String label,String[] args){
        if(!(sender instanceof org.bukkit.command.ConsoleCommandSender||sender instanceof org.bukkit.command.RemoteConsoleCommandSender)){
            sender.sendMessage("Fresh preparation is console/RCON only.");return true;
        }
        if(args.length==1&&args[0].equals("status")){if(!pendingFreshWorlds.isEmpty())sender.sendMessage("WWL fresh preparation blocked/unarmed: "+pendingFreshWorlds);preparations.values().forEach(p->sender.sendMessage(p.status()));return true;}
        if(args.length!=2){sender.sendMessage("wwlprepare start|pregen|finish <world> | wwlprepare status");return true;}
        World world=getServer().getWorld(args[1]);var prep=world==null?null:preparations.get(world.getUID());
        if(prep==null){sender.sendMessage("No armed fresh session.");return true;}
        try{switch(args[0]){
            case "start"->prep.pregen(true);case "pregen"->prep.pregen(false);case "finish"->prep.finish();case "status"->{}
            default->{sender.sendMessage("unknown prep action");return true;}
        }sender.sendMessage(prep.status());}
        catch(IllegalArgumentException ex){sender.sendMessage("WWL refused: "+ex.getMessage());}
        return true;
    }
    @Override public void onDisable() {
        for (World w:getServer().getWorlds()) { var p=installed.get(w.getUID()); if (p!=null) w.getPopulators().remove(p); }
        for(var prep:preparations.values())prep.close();
        installed.clear(); existing.clear(); preparations.clear();
    }

    static final class SeamPopulator extends BlockPopulator {
        private final Map<Key, Existing> observed;
        private final UUID id;
        private final long seed;
        private final boolean apply;
        private final int width,maxCorrection;
        private final java.util.logging.Logger logger;
        private final WorldManifest manifest;
        private final PaperCityStage city;
        SeamPopulator(Map<Key,Existing> observed, UUID id,long seed,boolean apply,int width,int maxCorrection,java.util.logging.Logger logger,WorldManifest manifest,PaperCityStage city) {
            this.observed=observed; this.id=id; this.seed=seed; this.apply=apply; this.width=width; this.maxCorrection=maxCorrection; this.logger=logger;this.manifest=manifest;this.city=city;
        }
        @Override public void populate(WorldInfo info, Random ignored, int cx,int cz, LimitedRegion region) {
            if (info.getSeed()!=seed || !info.getUID().equals(id) || observed.containsKey(new Key(cx,cz))) return;
            var zone=manifest.chunkZone(cx,cz);
            if(city!=null){
                if(city.hasPlan(cx,cz))city.populate(info,cx,cz,region);
                if(city.transitionEnabled())city.populateTransition(info,cx,cz,region);
                if(city.hasPlan(cx,cz)||zone!=WorldManifest.Zone.EXTERIOR)return;
            }
            // Base terrain stays native same-seed in every zone. City/transition require a pinned
            // structure/terrain writer, not an implicit terrain-seam mutation.
            if(zone!=WorldManifest.Zone.EXTERIOR) {
                logger.fine("Manifest zone "+zone+" at "+cx+","+cz+"; native donor retained (no city writer)");
                return;
            }
            if(!manifest.seams()||manifest.reserve()!=null&&manifest.reserve().intersectsChunk(cx,cz))return;
            int x0=cx*16,z0=cz*16;
            Key[] neighbors={new Key(cx-1,cz),new Key(cx+1,cz),new Key(cx,cz-1),new Key(cx,cz+1)};
            boolean[] known=new boolean[4];
            for (int i=0;i<4;i++) known[i]=new Existing(seed,id).equals(observed.get(neighbors[i]));
            if (!known[0]&&!known[1]&&!known[2]&&!known[3]) return;
            try {
                var anchors=new ArrayList<SeamPlanner.Anchor>();
                var heights=new HashMap<SeamPlanner.Point,Integer>();
                for(int i=0;i<4;i++) if(known[i]) for(int j=0;j<16;j++) {
                    int x=i==0?x0-1:i==1?x0+16:x0+j;
                    int z=i==2?z0-1:i==3?z0+16:z0+j;
                    int y=surface(info,region,x,z);
                    heights.put(new SeamPlanner.Point(x,z),y);
                    if(!simpleSurface(info,region,x,y,z)) return;
                    anchors.add(new SeamPlanner.Anchor(new SeamPlanner.Point(x,z),y));
                }
                var columns=new ArrayList<SeamPlanner.Column>();
                for(int dx=0;dx<16;dx++) for(int dz=0;dz<16;dz++) {
                    if (!(known[0] && dx<width || known[1] && dx>=16-width ||
                         known[2] && dz<width || known[3] && dz>=16-width)) continue;
                    if (edgeAllowance(known,dx,dz)==0) continue;
                    int x=x0+dx,z=z0+dz,y=surface(info,region,x,z);
                    var point=new SeamPlanner.Point(x,z); heights.put(point,y);
                    boolean safe=simpleSurface(info,region,x,y,z);
                    columns.add(new SeamPlanner.Column(point,y,false,safe?SeamPlanner.Safety.VERIFIED_SIMPLE_SURFACE:SeamPlanner.Safety.UNKNOWN));
                }
                var plan=SeamPlanner.plan(seed,info.getSeed(),new SeamPlanner.Settings(width,maxCorrection,2,info.getMinHeight()+5,info.getMaxHeight()-3),anchors,columns);
                var edits=new ArrayList<Edit>();
                for(var change:plan.changes()) {
                    int x=change.point().x(),z=change.point().z(), old=change.donorY(),target=change.targetY();
                    // Preserve unknown edges and limit the lateral slope of the correction near them.
                    int dx=x-x0,dz=z-z0;
                    int changeLimit=edgeAllowance(known,dx,dz);
                    target=old+Integer.signum(target-old)*Math.min(Math.abs(target-old),changeLimit);
                    if(target==old)continue;
                    for(int ox=-1;ox<=1;ox++) for(int oz=-1;oz<=1;oz++) {
                        int nx=x+ox,nz=z+oz;
                        int nh=heights.computeIfAbsent(new SeamPlanner.Point(nx,nz), pt->surface(info,region,pt.x(),pt.z()));
                        if(!simpleSurface(info,region,nx,nh,nz)) return;
                        // A lateral support/air halo excludes water, cave air, ores, vegetation, structures.
                        for(int y=Math.min(old,target)-2;y<=Math.max(old,target)+2;y++){
                            if(!region.isInRegion(nx,y,nz)) return;
                            Material m=region.getType(nx,y,nz);
                            if(y>nh ? m!=Material.AIR : y==nh ? m!=Material.GRASS_BLOCK :
                                !(m==Material.DIRT || m==Material.STONE)) return;
                        }
                    }
                    for(int y=Math.min(old,target);y<=Math.max(old,target);y++) {
                        Material before=region.getType(x,y,z);
                        // Require full natural dirt in the removed layer, never stone, ores or special blocks.
                        if(y<old && before!=Material.DIRT || y==old && before!=Material.GRASS_BLOCK || y>old && before!=Material.AIR) return;
                        Material after=y==target?Material.GRASS_BLOCK:y<target?Material.DIRT:Material.AIR;
                        if(before!=after) edits.add(new Edit(x,y,z,before,after));
                    }
                }
                if(edits.isEmpty() || edits.size()>1280) return;
                // Revalidate observed anchor membership and all edit targets before the first write.
                for(int i=0;i<4;i++) if(known[i]&&!new Existing(seed,id).equals(observed.get(neighbors[i])))return;
                for(var anchor:anchors) if(surface(info,region,anchor.point().x(),anchor.point().z())!=anchor.surfaceY())return;
                for(var e:edits) if(Math.floorDiv(e.x(),16)!=cx || Math.floorDiv(e.z(),16)!=cz
                     || region.getType(e.x(),e.y(),e.z())!=e.before())return;
                if(apply) {
                    // LimitedRegion is generation-stage; no use of World setters or existing chunks.
                    int done=0;
                    try {
                        for(var e:edits) { region.setType(e.x(),e.y(),e.z(),e.after()); done++; }
                    } catch(RuntimeException ex) {
                        for(int i=done-1;i>=0;i--){ var e=edits.get(i); region.setType(e.x(),e.y(),e.z(),e.before()); }
                        throw ex;
                    }
                }
                logger.info((apply?"Applied ":"Preview ")+edits.size()+" terrain cells at "+cx+","+cz);
            } catch(IllegalArgumentException ex) {
                // Unsafe, excessive, or incompatible correction: leave untouched.
                logger.fine("Seam skipped at "+cx+","+cz+": "+ex.getMessage());
            }
        }
    }
    static int edgeAllowance(boolean[] known,int dx,int dz) {
        int limit=16;
        if(!known[0]) limit=Math.min(limit,dx);
        if(!known[1]) limit=Math.min(limit,15-dx);
        if(!known[2]) limit=Math.min(limit,dz);
        if(!known[3]) limit=Math.min(limit,15-dz);
        return limit;
    }
    private static int surface(WorldInfo info,LimitedRegion r,int x,int z) {
        if(!r.isInRegion(x,info.getMaxHeight()-1,z))throw new IllegalArgumentException("halo unavailable");
        for(int y=info.getMaxHeight()-1;y>=info.getMinHeight();y--) if(r.getType(x,y,z)!=Material.AIR) return y;
        throw new IllegalArgumentException("empty column");
    }
    private static boolean simpleSurface(WorldInfo info,LimitedRegion r,int x,int y,int z) {
        if(y<info.getMinHeight()+5 || y>info.getMaxHeight()-3)return false;
        if(!r.isInRegion(x,y,z)||r.getType(x,y,z)!=Material.GRASS_BLOCK)return false;
        for(int dy=1;dy<=4;dy++) {
            Material m=r.getType(x,y-dy,z);
            if(m!=Material.DIRT&&m!=Material.STONE)return false;
        }
        return r.getType(x,y+1,z)==Material.AIR && r.getType(x,y+2,z)==Material.AIR;
    }
}
