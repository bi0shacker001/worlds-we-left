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
 static Result result(Path file,long seed,boolean anchored)throws Exception{
  var plan=new NativeCityPlan(file,false);
  need(plan.seed==seed,"generated plan does not match actual world seed");
  var doc=JsonParser.parseString(Files.readString(file)).getAsJsonObject();
  var spawn=doc.getAsJsonArray("spawn");
  need(spawn!=null&&spawn.size()==3,"city planner must reserve valid spawn");
  int x=spawn.get(0).getAsInt(),y=spawn.get(1).getAsInt(),z=spawn.get(2).getAsInt();
  need(!anchored||x==0&&z==0&&plan.originAnchored,"seed-derived first city must center square and spawn at (0,0); existing non-origin worlds require explicit migration");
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
 static Result prepare(JavaPlugin plugin,CraftWorld world,VirtualTerrainSource source,boolean resume)throws Exception{
  boolean anchored=plugin.getConfig().getBoolean("server-mode",true);
  Path cache=world.getWorldFolder().toPath().resolve("wwl-generated-city.json");
  if(resume&&Files.isRegularFile(cache,LinkOption.NOFOLLOW_LINKS))return result(cache,world.getSeed(),anchored);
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
  var plannerSettings=new TreeMap<String,Object>(section==null?Map.of():yaml(section));
  plannerSettings.put("server_mode",anchored);plannerSettings.put("spawn_gen",true);
  Files.writeString(settings,new Gson().toJson(plannerSettings));
  if(anchored&&c.getBoolean("city.fast-origin",false))return prepareFast(plugin,world,source,cache,scratch,planner,settings);
  int cx=anchored?0:c.getInt("city.site-center-x",0),cz=anchored?0:c.getInt("city.site-center-z",0);
  int width=c.getInt("city.survey-width",anchored?1152:1024),depth=c.getInt("city.survey-depth",anchored?1152:1024);
  int attempts=anchored?1:c.getInt("city.site-attempts",4);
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
  boolean patchScout=!anchored&&c.getBoolean("city.site-patch-scout",true);
  int limit="true".equals(System.getenv("GITHUB_ACTIONS"))?2:4;
  int workers=c.getInt("city.planning-workers",Math.max(1,Math.min(limit,Runtime.getRuntime().availableProcessors()-1)));
  need(workers>=1&&workers<=limit,"bounded preliminary planning worker count");
  int cityWidth=section==null?500:section.getInt("width",500),cityLength=section==null?750:section.getInt("length",750),ring=section==null?48:section.getInt("transition_width",48);
  int ruralDepth=section==null?250:section.getInt("rural_depth",250);
  var hints=new IdentityHashMap<int[],NativeSitePatchScout.Focus>();
  if(patchScout){
   var surveyWindows=new ArrayList<NativeSitePatchScout.SurveyWindow>();
   for(int i=0;i<candidates.size();i++){
    int[] pt=candidates.get(i);
    int x0=Math.floorDiv(pt[0]-width/2,16)*16,z0=Math.floorDiv(pt[1]-depth/2,16)*16;
    surveyWindows.add(new NativeSitePatchScout.SurveyWindow(i,x0,x0+width-1,z0,z0+depth-1));
   }
   long timingGoal=c.getLong("city.site-patch-budget-ms",180000L);
   var ranked=NativeSitePatchScout.rank(source,surveyWindows,cityWidth,cityLength,ruralDepth,ring,8,64,workers,timingGoal);
   plugin.getLogger().info("WWL seed actual patch scout stage="+ranked.stage()+" patches="+ranked.sampledPatches()+" elapsedMs="+ranked.elapsedMillis()+" budgetExpired="+ranked.timeBudgetExpired());
   // Fixed sample count, regardless of hardware speed. Wall time is an
   // advisory target, never an excuse to decline or reorder a valid seed.
   if(ranked.elapsedMillis()>timingGoal)plugin.getLogger().warning("WWL seed actual patch scout exceeded advisory timing goal; all bounded samples completed");
   var ordering=new ArrayList<int[]>();var seen=new HashSet<Integer>();
   for(var hit:ranked.ranked()){
    int id=hit.window().id();int[] pt=candidates.get(id);
    plugin.getLogger().info("WWL seed patch candidate "+id+" center="+pt[0]+","+pt[1]+" priority="+NativeSitePatchScout.surveyPriority(hit.focus())+" focus="+hit.focus()+" evidence="+hit.patchDigest());
    ordering.add(pt);seen.add(id);hints.put(pt,hit.focus());
   }
   for(var unknown:ranked.unscouted())plugin.getLogger().warning("WWL seed patch candidate unknown "+unknown.window().id()+": "+unknown.reason());
   for(int i=0;i<candidates.size();i++)if(!seen.contains(i))ordering.add(candidates.get(i));
   candidates=ordering;
  }
  if(!anchored&&!patchScout&&c.getBoolean("city.sparse-scout",true)){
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
  boolean preliminary=!anchored&&c.getBoolean("city.preliminary-surface-survey",false);
  record Survey(int minX,int maxX,int minZ,int maxZ){}
  long totalStart=System.nanoTime();
  for(int i=0;i<candidates.size();i++){
   int[] pt=candidates.get(i);int x0=Math.floorDiv(pt[0]-width/2,16)*16,z0=Math.floorDiv(pt[1]-depth/2,16)*16;
   var full=new Survey(x0,x0+width-1,z0,z0+depth-1);
   var windows=new ArrayList<Survey>();
   var hint=hints.get(pt);
   if(preliminary&&hint!=null){
    int ww=hint.orientation()%180==0?cityWidth:cityLength,hh=hint.orientation()%180==0?cityLength:cityWidth;
    int pad=ring+64;
    int fx=Math.max(full.minX,Math.floorDiv(hint.x()-pad,16)*16),fz=Math.max(full.minZ,Math.floorDiv(hint.z()-pad,16)*16);
    int fX=Math.min(full.maxX,Math.floorDiv(hint.x()+ww+pad+15,16)*16-1),fZ=Math.min(full.maxZ,Math.floorDiv(hint.z()+hh+pad+15,16)*16-1);
    var focus=new Survey(fx,fX,fz,fZ);if(!focus.equals(full))windows.add(focus);
   }
   else if(preliminary)try{
    var ranked=NativeSeedScout.rank(source,full.minX,full.maxX,full.minZ,full.maxZ,cityWidth+128,cityLength+128,ring,64,128,1).ranked();
    for(var r:ranked){var focus=new Survey(r.minX(),r.maxX(),r.minZ(),r.maxZ());if(!focus.equals(full)&&!windows.contains(focus))windows.add(focus);}
   }catch(RuntimeException ex){plugin.getLogger().warning("WWL seed focus scout unavailable: "+ex.getMessage());}
   windows.add(full);
   for(int wi=0;wi<windows.size();wi++){
   var window=windows.get(wi);
   for(int stage=preliminary?0:1;stage<=1;stage++){
   boolean pre=stage==0,planned=false,profileReady=false;
   String attempt=i+"-"+wi+"-"+stage;
   Path survey=scratch.resolve("survey-"+attempt+".json"),output=scratch.resolve("plan-"+attempt);
   plugin.getLogger().info("WWL seed "+world.getSeed()+" planning "+(pre?"preliminary surface":"exact carvers")+" virtual survey "+attempt+" bounds="+window+"; no world chunks created");
   long start=System.nanoTime();
   try{
    if(pre)NativeSeedProfile.writePreliminary(source,survey,window.minX,window.maxX,window.minZ,window.maxZ,workers);
    else NativeSeedProfile.write(source,survey,window.minX,window.maxX,window.minZ,window.maxZ);
    profileReady=true;
    plugin.getLogger().info("WWL seed virtual survey seconds="+(System.nanoTime()-start)/1e9);
    start=System.nanoTime();
    var process=new ProcessBuilder("python3","-B",planner.resolve("seed_city_runtime.py").toString(),"--profile",survey.toString(),"--out",output.toString(),"--settings",settings.toString())
       .redirectErrorStream(true).redirectOutput(scratch.resolve("planner-"+attempt+".log").toFile()).start();
    int exit;
    try{exit=process.waitFor();}catch(InterruptedException ex){process.destroyForcibly();throw ex;}
    if(exit!=0){
     Path log=scratch.resolve("planner-"+attempt+".log");
     var lines=Files.readAllLines(log);
     String details=String.join(" | ",lines.subList(Math.max(0,lines.size()-8),lines.size()));
     throw new IllegalStateException("planner declined native candidate: "+details);
    }
    Path planFile=output.resolve("city-plan.json");var generated=result(planFile,world.getSeed(),anchored);planned=true;
    if(anchored){
     var actualDoc=JsonParser.parseString(Files.readString(planFile)).getAsJsonObject();
     var actualSource=actualDoc.getAsJsonObject("origin_policy").get("actual_source_profile_sha256").getAsString();
     // Verify origin plan is actually bound to the just-produced native
     // survey, not merely a correctly formatted digest or transformed donor.
     try(var input=Files.newInputStream(survey)){
      var md=java.security.MessageDigest.getInstance("SHA-256");
      input.transferTo(new java.security.DigestOutputStream(java.io.OutputStream.nullOutputStream(),md));
      need(actualSource.equals(HexFormat.of().formatHex(md.digest())),"origin plan native survey identity mismatch");
     }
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
    Path temp=Files.createTempFile(cache.getParent(),"wwl-city-", ".json");
    try{Files.copy(planFile,temp,StandardCopyOption.REPLACE_EXISTING);Files.move(temp,cache,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(temp);}
    plugin.getLogger().info("WWL seed planner confirmed "+ordered.size()+" lazy slices; "+proof+"; exact confirmation seconds="+(System.nanoTime()-start)/1e9+"; total planning seconds="+(System.nanoTime()-totalStart)/1e9);
    return generated;
   }catch(InterruptedException ex){Thread.currentThread().interrupt();throw ex;}catch(Exception ex){
    refusals.add("candidate "+attempt+": "+ex.getMessage());
    plugin.getLogger().warning("WWL seed candidate declined before physical world writes: "+ex.getMessage());
    // If a preliminary plan was structurally feasible but the exact CARVERS
    // confirmation rejected it, retry the same full native source once.
    // If no layout was viable, move directly to the next bounded window.
    if(!NativeSeedProfile.preliminaryWorkersQuiescent(ex))throw ex;
    if(pre&&profileReady&&!planned)break;
   }
   }
   }
  }
  throw new IllegalStateException("No valid regional city from "+attempts+" deterministic candidates: "+refusals);
 }
 static String fileDigest(Path path)throws Exception{
  try(var input=Files.newInputStream(path)){
   var md=java.security.MessageDigest.getInstance("SHA-256");
   input.transferTo(new java.security.DigestOutputStream(java.io.OutputStream.nullOutputStream(),md));
   return HexFormat.of().formatHex(md.digest());
  }
 }
 static Result prepareFast(JavaPlugin plugin,CraftWorld world,VirtualTerrainSource source,Path cache,Path scratch,Path planner,Path settings)throws Exception{
  long began=System.nanoTime();Path coarse=scratch.resolve("coarse-origin.json"),local=scratch.resolve("spawn-exact.json"),output=scratch.resolve("fast-output");
  CoarseOriginSurvey.write(source,coarse,640,128);
  plugin.getLogger().info("WWL fast origin coarse seconds="+(System.nanoTime()-began)/1e9);
  long step=System.nanoTime();
  // Exactly 16 detached chunks, sufficient to cover the entire 49x45 square;
  // no physical generation or tickets. Normal view requests are resolved lazily.
  CoarseOriginSurvey.writeSpawn(source,local);
  plugin.getLogger().info("WWL fast origin exact spawn survey seconds="+(System.nanoTime()-step)/1e9);
  step=System.nanoTime();
  Path log=scratch.resolve("fast-planner.log");
  var worker=new ProcessBuilder("python3","-B",planner.resolve("seed_city_fast.py").toString(),"--profile",coarse.toString(),"--spawn-profile",local.toString(),"--settings",settings.toString(),"--out",output.toString()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
  int exit;try{exit=worker.waitFor();}catch(InterruptedException ex){worker.destroyForcibly();throw ex;}
  need(exit==0,"coarse planner declined: "+Files.readString(log));
  Path planFile=output.resolve("city-plan.json");var generated=result(planFile,world.getSeed(),true);
  need(generated.plan.coarseOrigin,"fast path cannot use unqualified normal plan");
  var identity=JsonParser.parseString(Files.readString(planFile)).getAsJsonObject().getAsJsonObject("origin_policy");
  need(identity.get("actual_source_profile_sha256").getAsString().equals(fileDigest(coarse))&&identity.get("spawn_source_sha256").getAsString().equals(fileDigest(local)),"coarse reservation or actual spawn source changed");
  plugin.getLogger().info("WWL fast origin reservation seconds="+(System.nanoTime()-step)/1e9);
  // Reproduce exact known public failure columns in the disposable native
  // fixture before any new preparation. No live world/change or region load.
  if(generated.plan.wetSpanRepair&&world.getSeed()==123L&&Boolean.getBoolean("wwl.engine.loopback-ci")&&"true".equals(System.getenv("GITHUB_ACTIONS")))
   for(int[] witness:new int[][]{{170,-177},{171,-176},{-109,234},{-109,235},{223,-215},{223,-214}})
    plugin.getLogger().info("WWL fast origin span diagnostic "+generated.plan.spanDiagnostic(source,witness[0],witness[1]));
  if(generated.plan.smoothRepair&&world.getSeed()==-987654321L&&Boolean.getBoolean("wwl.engine.loopback-ci")&&"true".equals(System.getenv("GITHUB_ACTIONS")))
   for(int[] witness:new int[][]{{21,264},{22,264},{11,270},{11,271},{23,264},{24,264}})
    plugin.getLogger().info("WWL fast origin span diagnostic "+generated.plan.spanDiagnostic(source,witness[0],witness[1]));
  if(generated.plan.commonFit&&Boolean.getBoolean("wwl.engine.loopback-ci")&&"true".equals(System.getenv("GITHUB_ACTIONS"))){
   int[][] witnesses=world.getSeed()==123L?new int[][]{{171,-241},{172,-241},{172,-248},{-108,235},{-107,235},{-237,147},{-237,149}}:
      world.getSeed()==-987654321L?new int[][]{{21,264},{22,264},{23,264},{24,264},{24,266}}:new int[0][];
   for(var witness:witnesses)plugin.getLogger().info("WWL common immutable fit diagnostic "+generated.plan.fitDiagnostic(source,witness[0],witness[1]));
  }
  step=System.nanoTime();var confirmed=new ArrayList<NativeCityPlan.Support>();int count=0;
  for(int z=-2;z<=1;z++)for(int x=-2;x<=1;x++){
   var k=new NativeCityPlan.Key(x,z);
   if(generated.plan.slices.containsKey(k)){
    var entry=generated.plan.resolve(source,k);
    if(generated.plan.coastRepair&&count==0){
     long before=source.constructions();
     need(generated.plan.resolve(source,k)==entry&&source.constructions()==before&&generated.plan.supportFor(source,k).equals(entry.support()),"exact prepared/support cache identity");
     plugin.getLogger().info("WWL exact prepared cache reused source-bound native proof");
    }
    generated.plan.rememberStartup(k,entry);confirmed.addAll(entry.support());count++;
   }
  }
  need(count>0,"no verified spawn footprint");
  String support=NativeCityPlan.verifySupport(confirmed,source);generated.plan.markStartupSupportQualified();
  var spawn=generated.plan.resolve(source,new NativeCityPlan.Key(0,0));
  var blocks=spawn.output().blocks();
  need(NativeCityPlan.air(blocks.get(NativeCityPlan.idx(0,generated.y,0)))&&NativeCityPlan.air(blocks.get(NativeCityPlan.idx(0,generated.y+1,0)))&&NativeCityPlan.solid(blocks.get(NativeCityPlan.idx(0,generated.y-1,0))),"origin spawn clearance/support");
  Path temp=Files.createTempFile(cache.getParent(),"wwl-fast-origin-", ".json");
  try{Files.copy(planFile,temp,StandardCopyOption.REPLACE_EXISTING);Files.move(temp,cache,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(temp);}
  plugin.getLogger().info("WWL fast origin immutable reservation "+generated.plan.slices.size()+" chunks; locally verified "+count+" spawn slices; "+support+"; confirmation seconds="+(System.nanoTime()-step)/1e9+"; total seconds="+(System.nanoTime()-began)/1e9+"; remaining slices exact-qualified only on demand");
  return generated;
 }

}
