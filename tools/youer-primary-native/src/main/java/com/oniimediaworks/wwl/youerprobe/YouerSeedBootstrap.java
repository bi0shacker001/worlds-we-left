package com.oniimediaworks.wwl.youerprobe;

import com.google.gson.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import net.minecraft.server.MinecraftServer;

/** Production bootstrap: actual world seed -> unsaved terrain survey -> regional plan.
 * Only this service creates the local plan. Restart uses the world-owned plan
 * (not an external acceptance certificate) so already-played geometry stays immutable.
 */
final class YouerSeedBootstrap {
 record Result(YouerCityPlan plan,int x,int y,int z){}
 static void need(boolean c,String m){if(!c)throw new IllegalStateException(m);}
 static Result result(Path file,long seed)throws Exception{
  var plan=new YouerCityPlan(file);
  need(plan.seed==seed,"generated plan does not match actual world seed");
  var doc=JsonParser.parseString(Files.readString(file)).getAsJsonObject();
  var spawn=doc.getAsJsonArray("spawn");
  need(spawn!=null&&spawn.size()==3,"city planner must reserve valid spawn");
  int x=spawn.get(0).getAsInt(),y=spawn.get(1).getAsInt(),z=spawn.get(2).getAsInt();
  need(y>-63&&y<319&&plan.slices.containsKey(new YouerCityPlan.Key(x>>4,z>>4)),"spawn must be inside generated city");
  return new Result(plan,x,y,z);
 }
 static void unpack(Path target)throws Exception{
  Files.createDirectories(target);
  try(var input=Objects.requireNonNull(YouerSeedBootstrap.class.getClassLoader().getResourceAsStream("seed-planner/files.txt"),"bundled planner manifest absent")){
   for(String name:new String(input.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).split("\\R")){
    if(name.isBlank())continue;
    need(name.matches("[a-zA-Z0-9_]+[.]py"),"invalid planner member");
    try(var src=Objects.requireNonNull(YouerSeedBootstrap.class.getClassLoader().getResourceAsStream("seed-planner/"+name),"missing planner member "+name)){
     Files.copy(src,target.resolve(name));
    }
   }
  }
 }
 @FunctionalInterface interface Validator {void validate(Result candidate)throws Exception;}
 /** Respond only to requests from this ordinary private child process,
  * reporting actual geometry envelope; Cycle owns proposal policy. */
 static Map<String,String> waitPlanner(Process process,Path exchange,YouerCycleBridge bridge,MinecraftServer server,long seed)throws Exception{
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
      need(doc.get("schema_version").getAsInt()==1&&doc.get("request_id").getAsString().equals(id)&&doc.get("world_seed").getAsLong()==seed,"invalid actual geometry proposal request");
      var b=doc.getAsJsonArray("geometry_chunk_bounds");need(b.size()==4,"geometry interval");
      int[] bounds=new int[4];for(int k=0;k<4;k++)bounds[k]=b.get(k).getAsInt();
      String reply=bridge.propose(server,bounds);var snapshot=JsonParser.parseString(reply).getAsJsonObject();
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
 static Result prepare(Path root,long seed,YouerTerrainSource source,String fingerprint,boolean resume,String activeCycleSnapshot,YouerCycleBridge protection,MinecraftServer server,Validator validator)throws Exception{
  Path cache=root.resolve("wwl-generated-city.json");
  if(resume){
   need(Files.isRegularFile(cache,LinkOption.NOFOLLOW_LINKS),"world-generated plan missing; restore world-owned plan from backup");
   Result result=result(cache,seed);
   need((activeCycleSnapshot!=null)==(result.plan.cycleAuthorityBinding!=null),"existing perimeter scope changed; migration required");
   if(activeCycleSnapshot!=null)result.plan.verifyActiveCycle(activeCycleSnapshot);
   validator.validate(result);return result;
  }
  Files.createDirectories(root);
  Path scratch=Files.createTempDirectory(root,"wwl-seed-planning-");
  Path planner=scratch.resolve("planner");unpack(planner);
  Path settings=Path.of("wwl-city","planner.json");
  if(!Files.exists(settings)){settings=scratch.resolve("settings.json");Files.writeString(settings,"{}");}
  else need(Files.isRegularFile(settings,LinkOption.NOFOLLOW_LINKS),"invalid planner settings file");
  Path authorityFile=scratch.resolve("cycle-active-snapshot.json");
  if(activeCycleSnapshot!=null)Files.writeString(authorityFile,activeCycleSnapshot,StandardOpenOption.CREATE_NEW);
  boolean automatic=protection!=null&&activeCycleSnapshot==null;
  int margin=automatic?((protection.padding(server)+15)/16)*16+64:0;
  int cx=Integer.getInteger("wwl.youer.site-center-x",0),cz=Integer.getInteger("wwl.youer.site-center-z",0);
  int width=Integer.getInteger("wwl.youer.survey-width",1024),depth=Integer.getInteger("wwl.youer.survey-depth",1024);
  int attempts=Integer.getInteger("wwl.youer.site-attempts",4);
  if(automatic){
   var config=JsonParser.parseString(Files.readString(settings)).getAsJsonObject();
   int cw=config.has("width")?config.get("width").getAsInt():500;
   int ch=config.has("length")?config.get("length").getAsInt():750;
   width=Math.max(width,((cw+margin*2+15)/16)*16);
   depth=Math.max(depth,((ch+margin*2+15)/16)*16);
  }
  need(width>=640&&width<=1536&&depth>=640&&depth<=1536&&width%16==0&&depth%16==0&&(long)width*depth<=2_000_000L&&attempts>=1&&attempts<=12,"bounded city survey settings");
  var candidates=new ArrayList<int[]>();candidates.add(new int[]{cx,cz});
  var rng=new SplittableRandom(seed^0x57574c5f63697479L);
  var directions=new ArrayList<>(List.of(0,1,2,3));
  Collections.shuffle(directions,new Random(rng.nextLong()));
  for(int i=1;i<attempts;i++){
   int ring=(i+3)/4,dir=directions.get((i-1)%4);
   int dx=(dir==0?1:dir==1?-1:0)*ring*1536;
   int dz=(dir==2?1:dir==3?-1:0)*ring*1536;
   candidates.add(new int[]{cx+dx,cz+dz});
  }
  var ranked=new ArrayList<Map.Entry<int[],YouerSeedScout.Window>>();
  for(int[] pt:candidates)try{
   int x=Math.floorDiv(pt[0]-width/2,16)*16,z=Math.floorDiv(pt[1]-depth/2,16)*16;
   var choices=YouerSeedScout.rank(source,seed,x,x+width-1,z,z+depth-1,width,depth,0,64,128,1).ranked();
   if(!choices.isEmpty())ranked.add(Map.entry(pt,choices.getFirst()));
  }catch(RuntimeException ex){System.err.println("WWL seed sparse scout unavailable "+ex.getMessage());}
  if(ranked.size()==candidates.size()){
   ranked.sort(Comparator.<Map.Entry<int[],YouerSeedScout.Window>>comparingLong(v->v.getValue().score()).thenComparing(v->v.getValue().tie()));
   candidates.clear();for(var v:ranked)candidates.add(v.getKey());
  }
  List<String> refusals=new ArrayList<>();
  long allStart=System.nanoTime();
  boolean preliminary=!Boolean.getBoolean("wwl.youer.exact-survey-only");
  for(int i=0;i<candidates.size();i++){
   int[] pt=candidates.get(i);int x0=Math.floorDiv(pt[0]-width/2,16)*16,z0=Math.floorDiv(pt[1]-depth/2,16)*16;
   for(int stage=preliminary?0:1;stage<=1;stage++){
   boolean pre=stage==0,planned=false;
   String attempt=i+"-"+stage;
   Path survey=scratch.resolve("survey-"+attempt+".json"),output=scratch.resolve("plan-"+attempt);
   System.out.println("WWL seed "+seed+" planning "+(pre?"preliminary surface":"exact carvers")+" virtual survey "+attempt+" around "+pt[0]+","+pt[1]+"; no world chunks created");
   long start=System.nanoTime();
   try{
    YouerSeedProfile.write(source,seed,fingerprint,survey,x0,x0+width-1,z0,z0+depth-1,!pre);
    System.out.println("WWL seed virtual survey seconds="+(System.nanoTime()-start)/1e9);
    start=System.nanoTime();
    var command=new ArrayList<>(List.of("python3","-B",planner.resolve("seed_city_runtime.py").toString(),"--profile",survey.toString(),"--out",output.toString(),"--settings",settings.toString()));
    if(activeCycleSnapshot!=null){command.add("--active-cycle-snapshot");command.add(authorityFile.toString());}
    Path exchange=automatic?output.resolve("cycle-proposal-exchange"):null;
    if(automatic){
     command.add("--cycle-proposal-exchange");command.add(exchange.toString());
     command.add("--cycle-survey-margin");command.add(Integer.toString(margin));
    }
    var process=new ProcessBuilder(command)
       .redirectErrorStream(true).redirectOutput(scratch.resolve("planner-"+attempt+".log").toFile()).start();
    var proposals=waitPlanner(process,exchange,protection,server,seed);
    if(process.exitValue()!=0){
     var lines=Files.readAllLines(scratch.resolve("planner-"+attempt+".log"));
     throw new IllegalStateException("planner declined: "+String.join(" | ",lines.subList(Math.max(0,lines.size()-8),lines.size())));
    }
    Path planFile=output.resolve("city-plan.json");var generated=result(planFile,seed);planned=true;
    need((activeCycleSnapshot!=null||automatic)==(generated.plan.cycleAuthorityBinding!=null),"perimeter scope mismatch");
    if(activeCycleSnapshot!=null)generated.plan.verifyActiveCycle(activeCycleSnapshot);
    String proposalDigest=null;
    if(automatic){
     proposalDigest=generated.plan.cycleAuthorityBinding.get("cycle_region_revision_sha256").getAsString();
     generated.plan.verifyCycleSnapshot(Objects.requireNonNull(proposals.get(proposalDigest),"same-run Cycle proposal missing"),"proposed-runtime");
    }
    System.out.println("WWL seed regional planner seconds="+(System.nanoTime()-start)/1e9);
    start=System.nanoTime();validator.validate(generated);
    if(automatic){
     String active=protection.adopt(server,proposalDigest);
     generated.plan.verifyActiveCycle(active);
     System.out.println("WWL native plan confirmed and Cycle protection durably adopted "+proposalDigest);
    }
    Path temp=Files.createTempFile(cache.getParent(),"wwl-city-", ".json");
    try{Files.copy(planFile,temp,StandardCopyOption.REPLACE_EXISTING);Files.move(temp,cache,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(temp);}
    System.out.println("WWL seed planner confirmed "+generated.plan.slices.size()+" lazy slices; exact confirmation seconds="+(System.nanoTime()-start)/1e9+"; total planning seconds="+(System.nanoTime()-allStart)/1e9);
    return generated;
   }catch(InterruptedException ex){Thread.currentThread().interrupt();throw ex;}catch(Exception ex){
    refusals.add("candidate "+attempt+": "+ex.getMessage());
    System.err.println("WWL seed candidate declined before physical world writes: "+ex.getMessage());
    if(pre&&!planned)break;
   }
   }
  }
  throw new IllegalStateException("No valid regional city from "+attempts+" deterministic candidates: "+refusals);
 }
}
