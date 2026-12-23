package com.oniimediaworks.wwlboundary.detached;

import com.google.gson.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.plugin.java.JavaPlugin;

/** Production bootstrap: actual world seed -> unsaved terrain survey -> regional plan.
 * Only this service creates the local plan. Restart uses the world-owned plan
 * (not an external acceptance certificate) so already-played geometry stays immutable.
 */
final class SeedCityBootstrap {
 record Result(NativeCityPlan plan,int x,int y,int z){}
 static void need(boolean c,String m){if(!c)throw new IllegalStateException(m);}
 static Result result(Path file,long seed)throws Exception{
  var plan=new NativeCityPlan(file,false);
  need(plan.seed==seed,"generated plan does not match actual world seed");
  var doc=JsonParser.parseString(Files.readString(file)).getAsJsonObject();
  var spawn=doc.getAsJsonArray("spawn");
  need(spawn!=null&&spawn.size()==3,"city planner must reserve valid spawn");
  int x=spawn.get(0).getAsInt(),y=spawn.get(1).getAsInt(),z=spawn.get(2).getAsInt();
  need(y>-63&&y<319&&plan.slices.containsKey(new NativeCityPlan.Key(x>>4,z>>4)),"spawn must be inside generated city");
  return new Result(plan,x,y,z);
 }
 static void unpack(JavaPlugin plugin,Path target)throws Exception{
  Files.createDirectories(target);
  try(var input=Objects.requireNonNull(plugin.getResource("seed-planner/files.txt"),"bundled planner manifest absent")){
   for(String name:new String(input.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).split("\\R")){
    if(name.isBlank())continue;
    need(name.matches("[a-zA-Z0-9_]+[.]py"),"invalid planner member");
    try(var src=Objects.requireNonNull(plugin.getResource("seed-planner/"+name),"missing planner member "+name)){
     Files.copy(src,target.resolve(name));
    }
   }
  }
 }
 static Map<String,Object> yaml(org.bukkit.configuration.ConfigurationSection s){
  var m=new TreeMap<String,Object>();
  for(String key:s.getKeys(false)){Object v=s.get(key);m.put(key,v instanceof org.bukkit.configuration.ConfigurationSection child?yaml(child):v);}
  return m;
 }
 static Map<String,String> waitPlanner(Process process,Path exchange,CycleAuthorityProvider provider,CraftWorld world)throws Exception{
  Set<Path> seen=new HashSet<>();Map<String,String> proposals=new HashMap<>();
  long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(20);
  while(process.isAlive()){
   if(System.nanoTime()>deadline){process.destroyForcibly();throw new IOException("planner timed out");}
   if(exchange!=null&&Files.isDirectory(exchange))try(var files=Files.list(exchange)){
    for(Path request:files.filter(v->v.getFileName().toString().matches("[0-9]{4}\\.request\\.json")).sorted().toList()){
     if(!seen.add(request))continue;
     String id=request.getFileName().toString().substring(0,4);JsonObject answer=new JsonObject();answer.addProperty("request_id",id);
     try{
      var doc=JsonParser.parseString(Files.readString(request)).getAsJsonObject();
      need(doc.get("schema_version").getAsInt()==1&&doc.get("request_id").getAsString().equals(id)&&doc.get("world_seed").getAsLong()==world.getSeed(),"invalid actual geometry proposal request");
      var b=doc.getAsJsonArray("geometry_chunk_bounds");need(b.size()==4,"geometry interval");
      int[] bounds=new int[4];for(int k=0;k<4;k++)bounds[k]=b.get(k).getAsInt();
      String reply=provider.propose(world,bounds);var snapshot=JsonParser.parseString(reply).getAsJsonObject();
      need(snapshot.get("authority_status").getAsString().equals("proposed-runtime"),"active mask not allowed before proposal acceptance");
      proposals.put(snapshot.get("cycle_region_revision_sha256").getAsString(),reply);
      answer.add("snapshot",snapshot);
     }catch(Exception ex){answer.addProperty("error",String.valueOf(ex.getMessage()));}
     Path temp=exchange.resolve(id+".response.tmp");Files.writeString(temp,answer.toString(),StandardOpenOption.CREATE_NEW);
     Files.move(temp,exchange.resolve(id+".response.json"),StandardCopyOption.ATOMIC_MOVE);
    }
   }
   process.waitFor(100,TimeUnit.MILLISECONDS);
  }
  return proposals;
 }
 static Result prepare(JavaPlugin plugin,CraftWorld world,VirtualTerrainSource source,boolean resume,CycleAuthorityProvider provider)throws Exception{
  Path cache=world.getWorldFolder().toPath().resolve("wwl-generated-city.json");
  if(resume&&Files.isRegularFile(cache,LinkOption.NOFOLLOW_LINKS)){
   Result cached=result(cache,world.getSeed());
   if(cached.plan.cycleAuthorityBinding!=null){
    need(provider!=null,"persistent city perimeter requires active Cycle provider");
    try(var lease=Objects.requireNonNull(provider.acquire(world))){cached.plan.verifyActiveCycle(lease.activeSnapshotJson());}
   }else need(provider==null,"cannot add perimeter to existing generated cache without migration");
   return cached;
  }
  // Cache loss is recoverable by same seed/settings; existing journal identity
  // still prevents changed plan publication across already existing chunks.
  if(resume)plugin.getLogger().warning("World plan cache missing; deriving again from same seed/settings before admission");
  need(world.getLoadedChunks().length==0,"seed planner must run before world chunk publication");
  Files.createDirectories(plugin.getDataFolder().toPath());
  Path scratch=Files.createTempDirectory(plugin.getDataFolder().toPath(),"seed-planning-");
  Path planner=scratch.resolve("planner");unpack(plugin,planner);
  var c=plugin.getConfig();
  Path settings=scratch.resolve("settings.json");
  var section=c.getConfigurationSection("city.planner");
  Files.writeString(settings,new Gson().toJson(section==null?Map.of():yaml(section)));
  Path authorityFile=scratch.resolve("cycle-active-snapshot.json");
  boolean automatic=provider!=null&&!resume&&!c.getBoolean("city.explicit-cycle-region",false);
  int margin=automatic?((provider.paddingBlocks(world)+15)/16)*16+64:0;
  if(provider!=null&&!automatic)try(var lease=Objects.requireNonNull(provider.acquire(world))){
   Files.writeString(authorityFile,lease.activeSnapshotJson(),StandardOpenOption.CREATE_NEW);
  }
  int cx=c.getInt("city.site-center-x",0),cz=c.getInt("city.site-center-z",0);
  int width=c.getInt("city.survey-width",1024),depth=c.getInt("city.survey-depth",1024);
  int attempts=c.getInt("city.site-attempts",4);
  if(automatic){
   int cw=section==null?500:section.getInt("width",500),ch=section==null?750:section.getInt("length",750);
   width=Math.max(width,((cw+margin*2+15)/16)*16);depth=Math.max(depth,((ch+margin*2+15)/16)*16);
  }
  need(width>=640&&width<=1536&&depth>=640&&depth<=1536&&width%16==0&&depth%16==0&&(long)width*depth<=2_000_000L&&attempts>=1&&attempts<=12,"bounded city survey settings");
  var candidates=new ArrayList<int[]>();candidates.add(new int[]{cx,cz});
  var rng=new SplittableRandom(world.getSeed()^0x57574c5f63697479L);
  var directions=new ArrayList<>(List.of(0,1,2,3));
  Collections.shuffle(directions,new Random(rng.nextLong()));
  for(int i=1;i<attempts;i++){
   int ring=(i+3)/4,dir=directions.get((i-1)%4);
   int dx=(dir==0?1:dir==1?-1:0)*ring*1536;
   int dz=(dir==2?1:dir==3?-1:0)*ring*1536;
   candidates.add(new int[]{cx+dx,cz+dz});
  }
  if(c.getBoolean("city.sparse-scout",true)){
   record Ranked(int[] pt,long score,String tie){}
   var rank=new ArrayList<Ranked>();
   try{
    for(int[] pt:candidates){
     int x0=Math.floorDiv(pt[0]-width/2,16)*16,z0=Math.floorDiv(pt[1]-depth/2,16)*16;
     var shortlist=NativeSeedScout.rank(source,x0,x0+width-1,z0,z0+depth-1,width,depth,0,64,128,1).ranked();
     if(!shortlist.isEmpty())rank.add(new Ranked(pt,shortlist.getFirst().score(),shortlist.getFirst().tie()));
    }
    if(rank.size()==candidates.size()){
     rank.sort(Comparator.comparingLong(Ranked::score).thenComparing(Ranked::tie));
     candidates.clear();for(var r:rank)candidates.add(r.pt());
     plugin.getLogger().info("WWL seed scout ranked "+rank.size()+" candidate windows before exact native terrain survey");
    }
   }catch(RuntimeException ex){plugin.getLogger().warning("WWL seed sparse scout unavailable; using original exact candidate order: "+ex.getMessage());}
  }
  List<String> refusals=new ArrayList<>();
  boolean preliminary=c.getBoolean("city.preliminary-surface-survey",true);
  int cityWidth=section==null?500:section.getInt("width",500),cityLength=section==null?750:section.getInt("length",750),ring=section==null?48:section.getInt("transition_width",48);
  record Survey(int minX,int maxX,int minZ,int maxZ){}
  long totalStart=System.nanoTime();
  for(int i=0;i<candidates.size();i++){
   int[] pt=candidates.get(i);int x0=Math.floorDiv(pt[0]-width/2,16)*16,z0=Math.floorDiv(pt[1]-depth/2,16)*16;
   var full=new Survey(x0,x0+width-1,z0,z0+depth-1);
   var windows=new ArrayList<Survey>();
   if(preliminary&&!automatic)try{
    var ranked=NativeSeedScout.rank(source,full.minX,full.maxX,full.minZ,full.maxZ,cityWidth+128,cityLength+128,ring,64,128,1).ranked();
    for(var r:ranked){var focus=new Survey(r.minX(),r.maxX(),r.minZ(),r.maxZ());if(!focus.equals(full)&&!windows.contains(focus))windows.add(focus);}
   }catch(RuntimeException ex){plugin.getLogger().warning("WWL seed focus scout unavailable: "+ex.getMessage());}
   windows.add(full);
   for(int wi=0;wi<windows.size();wi++){
   var window=windows.get(wi);
   for(int stage=preliminary?0:1;stage<=1;stage++){
   boolean pre=stage==0,planned=false;
   String attempt=i+"-"+wi+"-"+stage;
   Path survey=scratch.resolve("survey-"+attempt+".json"),output=scratch.resolve("plan-"+attempt);
   plugin.getLogger().info("WWL seed "+world.getSeed()+" planning "+(pre?"preliminary surface":"exact carvers")+" virtual survey "+attempt+" bounds="+window+"; no world chunks created");
   long start=System.nanoTime();
   try{
    if(pre)NativeSeedProfile.writePreliminary(source,survey,window.minX,window.maxX,window.minZ,window.maxZ);
    else NativeSeedProfile.write(source,survey,window.minX,window.maxX,window.minZ,window.maxZ);
    plugin.getLogger().info("WWL seed virtual survey seconds="+(System.nanoTime()-start)/1e9);
    start=System.nanoTime();
    var command=new ArrayList<>(List.of("python3","-B",planner.resolve("seed_city_runtime.py").toString(),"--profile",survey.toString(),"--out",output.toString(),"--settings",settings.toString()));
    if(provider!=null&&!automatic){command.add("--active-cycle-snapshot");command.add(authorityFile.toString());}
    Path exchange=automatic?output.resolve("cycle-proposal-exchange"):null;
    if(automatic){command.add("--cycle-proposal-exchange");command.add(exchange.toString());command.add("--cycle-survey-margin");command.add(Integer.toString(margin));}
    var process=new ProcessBuilder(command)
       .redirectErrorStream(true).redirectOutput(scratch.resolve("planner-"+attempt+".log").toFile()).start();
    var proposals=waitPlanner(process,exchange,provider,world);
    if(process.exitValue()!=0){
     Path log=scratch.resolve("planner-"+attempt+".log");
     var lines=Files.readAllLines(log);
     String details=String.join(" | ",lines.subList(Math.max(0,lines.size()-8),lines.size()));
     throw new IllegalStateException("planner declined native candidate: "+details);
    }
    Path planFile=output.resolve("city-plan.json");var generated=result(planFile,world.getSeed());planned=true;
    need((provider!=null)==(generated.plan.cycleAuthorityBinding!=null),"Cycle perimeter missing or unexpected");
    if(provider!=null&&!automatic)try(var lease=Objects.requireNonNull(provider.acquire(world))){generated.plan.verifyActiveCycle(lease.activeSnapshotJson());}
    String proposalDigest=null;
    if(automatic){
     proposalDigest=generated.plan.cycleAuthorityBinding.get("cycle_region_revision_sha256").getAsString();
     generated.plan.verifyCycleSnapshot(Objects.requireNonNull(proposals.get(proposalDigest),"same-run Cycle proposal missing"),"proposed-runtime");
    }
    plugin.getLogger().info("WWL seed regional planner seconds="+(System.nanoTime()-start)/1e9);
    start=System.nanoTime();
    // Resolve terrain and structure in memory, including all lateral support.
    // We never create tickets, write region records, or render physical chunks.
    // The ordinary generator resolves each requested slice again as needed.
    var supports=new ArrayList<NativeCityPlan.Support>();
    var ordered=new ArrayList<>(generated.plan.slices.keySet());
    ordered.sort(Comparator.comparingInt(NativeCityPlan.Key::x).thenComparingInt(NativeCityPlan.Key::z));
    for(var key:ordered){
     var entry=generated.plan.resolve(source,key);
     supports.addAll(entry.support());
    }
    String proof=NativeCityPlan.verifySupport(supports,source);
    var spawnEntry=generated.plan.resolve(source,new NativeCityPlan.Key(generated.x>>4,generated.z>>4));
    var blocks=spawnEntry.output().blocks();int lx=generated.x&15,lz=generated.z&15;
    need(NativeCityPlan.air(blocks.get(NativeCityPlan.idx(lx,generated.y,lz)))&&NativeCityPlan.air(blocks.get(NativeCityPlan.idx(lx,generated.y+1,lz)))&&NativeCityPlan.solid(blocks.get(NativeCityPlan.idx(lx,generated.y-1,lz))),"spawn clearance/support failed");
    if(automatic)generated.plan.verifyActiveCycle(provider.adopt(world,proposalDigest));
    try(var lease=provider==null?null:Objects.requireNonNull(provider.acquire(world))){
     if(lease!=null)generated.plan.verifyActiveCycle(lease.activeSnapshotJson());
     Path temp=Files.createTempFile(cache.getParent(),"wwl-city-", ".json");
     try{Files.copy(planFile,temp,StandardCopyOption.REPLACE_EXISTING);Files.move(temp,cache,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(temp);}
    }
    plugin.getLogger().info("WWL seed planner confirmed "+ordered.size()+" lazy slices; "+proof+"; exact confirmation seconds="+(System.nanoTime()-start)/1e9+"; total planning seconds="+(System.nanoTime()-totalStart)/1e9);
    return generated;
   }catch(InterruptedException ex){Thread.currentThread().interrupt();throw ex;}catch(Exception ex){
    refusals.add("candidate "+attempt+": "+ex.getMessage());
    plugin.getLogger().warning("WWL seed candidate declined before physical world writes: "+ex.getMessage());
    // If a preliminary plan was structurally feasible but the exact CARVERS
    // confirmation rejected it, retry the same full native source once.
    // If no layout was viable, move directly to the next bounded window.
    if(pre&&!planned)break;
   }
   }
   }
  }
  throw new IllegalStateException("No valid regional city from "+attempts+" deterministic candidates: "+refusals);
 }
}
