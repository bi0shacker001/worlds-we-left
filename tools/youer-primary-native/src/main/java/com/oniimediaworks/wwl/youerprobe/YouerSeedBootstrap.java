package com.oniimediaworks.wwl.youerprobe;

import com.google.gson.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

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
 static Result fast(Path root,Path cache,Path scratch,Path planner,Path settings,long seed,YouerTerrainSource source,String fingerprint,Validator validator)throws Exception{
  long start=System.nanoTime();Path coarse=scratch.resolve("coarse.json"),spawn=scratch.resolve("spawn-exact.json"),out=scratch.resolve("fast-plan");
  JsonObject d=new JsonObject();d.addProperty("schema_version",1);d.addProperty("world_seed",seed);d.addProperty("profile_kind","native-noise-coarse-v1");d.addProperty("step",64);d.add("bounds",new Gson().toJsonTree(new int[]{-576,576,-576,576}));d.addProperty("source_identity",fingerprint);JsonArray samples=new JsonArray();var heights=source.scoutHeightSource();
  for(int z=-576;z<=576;z+=64)for(int x=-576;x<=576;x+=64){var h=heights.sample(x,z);samples.add(new Gson().toJsonTree(new int[]{x,z,h.surfaceY(),h.oceanFloorY()}));}
  d.add("samples",samples);Files.writeString(coarse,d.toString());YouerSeedProfile.write(source,seed,fingerprint,spawn,-32,31,-32,31,true);
  System.out.println("WWL FAST ORIGIN native coarse + 16 exact spawn survey seconds="+(System.nanoTime()-start)/1e9);long t=System.nanoTime();
  Path log=scratch.resolve("fast.log");var proc=new ProcessBuilder("python3","-B",planner.resolve("seed_city_fast.py").toString(),"--profile",coarse.toString(),"--spawn-profile",spawn.toString(),"--settings",settings.toString(),"--out",out.toString()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
  if(!proc.waitFor(90,TimeUnit.SECONDS)){proc.destroyForcibly();throw new IOException("fast origin planner timed out");}
  need(proc.exitValue()==0,"fast origin planner declined: "+Files.readString(log));Path file=out.resolve("city-plan.json");var result=result(file,seed);need(result.plan.originAnchored&&result.plan.coarseOrigin,"fast reservation must be anchored and explicit");
  System.out.println("WWL FAST ORIGIN regional reservation seconds="+(System.nanoTime()-t)/1e9);t=System.nanoTime();validator.validate(result);
  Path temp=Files.createTempFile(root,"wwl-city-",".json");try{Files.copy(file,temp,StandardCopyOption.REPLACE_EXISTING);Files.move(temp,cache,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(temp);}
  System.out.println("WWL FAST ORIGIN initial admission seconds="+(System.nanoTime()-t)/1e9+" total="+(System.nanoTime()-start)/1e9);return result;
 }
 static Result prepare(Path root,long seed,YouerTerrainSource source,String fingerprint,boolean resume,boolean serverMode,Validator validator)throws Exception{
  Path cache=root.resolve("wwl-generated-city.json");
  if(resume){
   need(Files.isRegularFile(cache,LinkOption.NOFOLLOW_LINKS),"world-generated plan missing; restore world-owned plan from backup");
   Result result=result(cache,seed);if(serverMode&&!result.plan.originAnchored)System.out.println("WWL existing approved legacy site retained; origin applies to new server worlds");validator.validate(result);return result;
  }
  Files.createDirectories(root);
  Path scratch=Files.createTempDirectory(root,"wwl-seed-planning-");
  Path planner=scratch.resolve("planner");unpack(planner);
  Path settings=Path.of("wwl-city","planner.json");
  if(!Files.exists(settings)){settings=scratch.resolve("settings.json");Files.writeString(settings,"{}");}
  else need(Files.isRegularFile(settings,LinkOption.NOFOLLOW_LINKS),"invalid planner settings file");
  // A survey window may be biased around the origin to contain the rural
  // reserve; this never changes the city square anchor.
  if(serverMode&&Boolean.parseBoolean(System.getProperty("wwl.youer.fast-origin","true")))return fast(root,cache,scratch,planner,settings,seed,source,fingerprint,validator);
  int cx=Integer.getInteger("wwl.youer.site-center-x",0),cz=Integer.getInteger("wwl.youer.site-center-z",serverMode?128:0);
  need(!serverMode||(Math.abs(cx)<=256&&Math.abs(cz)<=256),"origin survey bias must remain near square");
  int width=Integer.getInteger("wwl.youer.survey-width",1024),depth=Integer.getInteger("wwl.youer.survey-depth",1024);
  int attempts=Integer.getInteger("wwl.youer.site-attempts",4);
  need(width>=640&&width<=1536&&depth>=640&&depth<=1536&&width%16==0&&depth%16==0&&(long)width*depth<=2_000_000L&&attempts>=1&&attempts<=12,"bounded city survey settings");
  var candidates=new ArrayList<int[]>();candidates.add(new int[]{cx,cz});
  var rng=new SplittableRandom(seed^0x57574c5f63697479L);
  var directions=new ArrayList<>(List.of(0,1,2,3));
  Collections.shuffle(directions,new Random(rng.nextLong()));
  for(int i=1;i<attempts;i++){
   int ring=(i+3)/4,dir=directions.get((i-1)%4);
   int shift=serverMode?128:1536;
   int dx=(dir==0?1:dir==1?-1:0)*ring*shift;
   int dz=(dir==2?1:dir==3?-1:0)*ring*shift;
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
  boolean preliminary=!serverMode&&!Boolean.getBoolean("wwl.youer.exact-survey-only");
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
    var process=new ProcessBuilder("python3","-B",planner.resolve("seed_city_runtime.py").toString(),"--profile",survey.toString(),"--out",output.toString(),"--settings",settings.toString())
       .redirectErrorStream(true).redirectOutput(scratch.resolve("planner-"+attempt+".log").toFile()).start();
    if(!process.waitFor(20,TimeUnit.MINUTES)){process.destroyForcibly();throw new IOException("planner timed out");}
    if(process.exitValue()!=0){
     var lines=Files.readAllLines(scratch.resolve("planner-"+attempt+".log"));
     throw new IllegalStateException("planner declined: "+String.join(" | ",lines.subList(Math.max(0,lines.size()-8),lines.size())));
    }
    Path planFile=output.resolve("city-plan.json");
    if(pre){
     int extra=Integer.getInteger("wwl.youer.native-refinement-extra",1);
     int cap=Integer.getInteger("wwl.youer.native-refinement-max-columns",64);
     need(extra>=0&&extra<=2&&cap>=1&&cap<=64,"bounded local refinement config");
     JsonObject doc=JsonParser.parseString(Files.readString(planFile)).getAsJsonObject();
     JsonObject policy=new JsonObject();policy.addProperty("source_stage","SURFACE_COMPLETE_PRE_CARVERS");
     policy.addProperty("extra_blocks",extra);policy.addProperty("max_columns",cap);
     doc.add("native_refinement",policy);Files.writeString(planFile,doc.toString());
    }
    var generated=result(planFile,seed);planned=true;
    need(!serverMode||generated.plan.originAnchored,"new server city must be origin anchored");
    System.out.println("WWL seed regional planner seconds="+(System.nanoTime()-start)/1e9);
    start=System.nanoTime();validator.validate(generated);
    Path temp=Files.createTempFile(cache.getParent(),"wwl-city-", ".json");
    try{Files.copy(planFile,temp,StandardCopyOption.REPLACE_EXISTING);Files.move(temp,cache,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(temp);}
    System.out.println("WWL seed planner confirmed "+generated.plan.slices.size()+" lazy slices; exact confirmation seconds="+(System.nanoTime()-start)/1e9+"; total planning seconds="+(System.nanoTime()-allStart)/1e9);
    return generated;
   }catch(InterruptedException ex){Thread.currentThread().interrupt();throw ex;}catch(Exception ex){
    refusals.add("candidate "+attempt+": "+ex.getMessage());
    System.err.println("WWL seed candidate declined before physical world writes: "+ex.getMessage());
    ex.printStackTrace(System.err);
    if(pre&&!planned)break;
   }
   }
  }
  throw new IllegalStateException("No valid regional city from "+attempts+" deterministic candidates: "+refusals);
 }
}
