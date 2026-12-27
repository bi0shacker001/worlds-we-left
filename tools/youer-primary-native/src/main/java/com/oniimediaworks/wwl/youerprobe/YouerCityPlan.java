package com.oniimediaworks.wwl.youerprobe;

import com.google.gson.*;
import com.oniimediaworks.wwlboundary.NativeEdgeAdmission;
import com.oniimediaworks.wwlboundary.NativeFenceAdmission;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import java.nio.file.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

/** Bounded exact surface city import for public CI: virtual qualify before
 * any physical write. Not a player admission or typed metadata adapter. */
final class YouerCityPlan {
 record Key(int x,int z){}
 record Op(int x0,int y0,int z0,int x1,int y1,int z1,String state){}
 record Engineered(int ground,Integer water,int target,String kind){}
 record Slice(int[] grade,List<Op> structure,List<Op> ecology,List<Op> bridge,Map<Integer,Engineered> engineered){}
 record Support(int x,int z,int bottom,int top,boolean anchored){}
 record Refinement(int x,int z,int actualY,int plannedY,int excess){}
 record Entry(YouerDetachedTerrain.Snapshot nativePreimage,YouerDetachedTerrain.Snapshot terrain,YouerDetachedTerrain.Snapshot structure,YouerDetachedTerrain.Snapshot output,String pin,List<Support> support,List<Refinement> refinements,BitSet protectedCells){}
 final long seed;
 final String digest;
 final Map<Key,Slice> slices;
 final int maxCutFill,refinementExtra,refinementMaxColumns;
 final boolean originAnchored,engineeredOrigin,coarseOrigin;
 static boolean refinementAllowed(int nominal,int extra,int actualDelta){return nominal>=0&&nominal<=32&&extra>=0&&extra<=2&&actualDelta>=0&&actualDelta<=Math.min(32,nominal+extra);}
 static int refinementColumnBudget(int support,int cap){return Math.min(cap,Math.max(1,support/1000));}
 static String semanticDigest(int x,int z,YouerDetachedTerrain.Snapshot snapshot){
  return digest(x,z,snapshot,null);
 }
 static String protectedDigest(int x,int z,Entry e){return digest(x,z,e.output,e.protectedCells);}
 private static String digest(int x,int z,YouerDetachedTerrain.Snapshot snapshot,BitSet only){
  try{
   var h=java.security.MessageDigest.getInstance("SHA-256");var d=new java.io.DataOutputStream(new java.security.DigestOutputStream(java.io.OutputStream.nullOutputStream(),h));
   d.writeInt(x);d.writeInt(z);
   for(int i=0;i<snapshot.blocks().size();i++)if(only==null||only.get(i)){if(only!=null)d.writeInt(i);put(d,snapshot.blocks().get(i));}
   for(String v:snapshot.biomes())put(d,v);d.flush();return HexFormat.of().formatHex(h.digest());
  }catch(Exception ex){throw new IllegalStateException(ex);}
 }
 private static void put(java.io.DataOutputStream d,String s)throws java.io.IOException{byte[] b=s.getBytes(StandardCharsets.UTF_8);d.writeInt(b.length);d.write(b);}
 static void need(boolean ok,String why){if(!ok)throw new IllegalArgumentException(why);}
 static int integer(JsonElement e){String s=e.getAsString();need(s.matches("-?[0-9]+"),"integer required");return Integer.parseInt(s);}
 static int idx(int x,int y,int z){return (y+64)*256+z*16+x;}
 static boolean air(String s){return Set.of("minecraft:air","minecraft:cave_air","minecraft:void_air").contains(s);}
 private static final Map<String,Boolean> SOLID=new java.util.concurrent.ConcurrentHashMap<>();
 static boolean solid(String s){return SOLID.computeIfAbsent(s,k->decode(k).isSolid());}
 static boolean fluid(String s){return s.startsWith("minecraft:water")||s.startsWith("minecraft:lava")||s.contains("waterlogged=true");}
 private static final Map<String,BlockState> PALETTE=new java.util.concurrent.ConcurrentHashMap<>();
 static BlockState decode(String s){return PALETTE.computeIfAbsent(s,YouerCityPlan::parse);}
 static BlockState parse(String s){
  try{return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(),s,false).blockState();}
  catch(com.mojang.brigadier.exceptions.CommandSyntaxException e){throw new IllegalArgumentException("invalid native block state "+s,e);}
 }
 static String canonical(String s){
  need(s.startsWith("minecraft:"),"only exact vanilla registry");
  BlockState state=decode(s);String exact=BlockStateParser.serialize(state);
  need(!state.hasBlockEntity()&&(!fluid(exact)||exact.equals("minecraft:water[level=0]")),"unsupported BE/fluid op "+s);
  return exact;
 }
 static List<Op> ops(JsonObject c,String field,int[] grades){
  if(!c.has(field))return List.of();
  ArrayList<Op> list=new ArrayList<>();long volume=0;
  for(var raw:c.getAsJsonArray(field)){
   var a=raw.getAsJsonArray();need(a.size()==7,"operation length");
   int x=integer(a.get(0)),y=integer(a.get(1)),z=integer(a.get(2)),xx=integer(a.get(3)),yy=integer(a.get(4)),zz=integer(a.get(5));
   need(x>=0&&xx<=15&&xx>=x&&z>=0&&zz<=15&&zz>=z&&y>=-63&&yy<320&&yy>=y,"invalid local op");
   for(int iz=z;iz<=zz;iz++)for(int ix=x;ix<=xx;ix++){
    int g=grades[ix+16*iz];need((g!=Integer.MIN_VALUE&&y>=g)||(field.equals("bridge_operations")&&g==Integer.MIN_VALUE&&y>=63&&yy<=68),"op outside owned grade or bridge permit");
   }
   volume+=(long)(xx-x+1)*(yy-y+1)*(zz-z+1);need(volume<=400000,"slice volume bound");
   list.add(new Op(x,y,z,xx,yy,zz,canonical(a.get(6).getAsString())));
  }
  return List.copyOf(list);
 }
 YouerCityPlan(Path p)throws Exception{
  byte[] raw=Files.readAllBytes(p);need(raw.length<80_000_000,"plan size bound");
  digest=RegistryFingerprint.sha(raw);
  var d=JsonParser.parseString(new String(raw,StandardCharsets.UTF_8)).getAsJsonObject();
  need(integer(d.get("schema_version"))==1&&Set.of("terrain-confirmed","coarse-reserved").contains(d.get("stage").getAsString()),"confirmed or explicit coarse world-local plan required");
  originAnchored=d.has("origin_anchored")&&d.get("origin_anchored").getAsBoolean();
  if(originAnchored){
   var policy=d.getAsJsonObject("origin_policy");need(policy!=null,"origin policy missing");
   var anchor=policy.getAsJsonArray("anchor");var plaza=policy.getAsJsonArray("plaza_bounds");var spawn=d.getAsJsonArray("spawn");
   need(anchor!=null&&anchor.size()==2&&integer(anchor.get(0))==0&&integer(anchor.get(1))==0,"origin anchor must be exact");
   need(plaza!=null&&plaza.size()==4&&integer(plaza.get(0))==-24&&integer(plaza.get(1))==24&&integer(plaza.get(2))==-22&&integer(plaza.get(3))==22,"origin plaza must be centered");
   need(spawn!=null&&spawn.size()==3&&integer(spawn.get(0))==0&&integer(spawn.get(2))==0,"origin spawn must be exact");
   need(Set.of("native-fit","engineered-core-v1","coarse-native-v1").contains(policy.get("terrain_mode").getAsString()),"unknown origin terrain mode");
   need(policy.get("actual_source_profile_sha256").getAsString().equals(d.get("source_profile_sha256").getAsString()),"origin native source identity");
  }
  engineeredOrigin=originAnchored&&d.getAsJsonObject("origin_policy").get("terrain_mode").getAsString().equals("engineered-core-v1");
  coarseOrigin=originAnchored&&d.getAsJsonObject("origin_policy").get("terrain_mode").getAsString().equals("coarse-native-v1");
  need(coarseOrigin==d.get("stage").getAsString().equals("coarse-reserved"),"coarse mode must be explicitly reserved");
  if(coarseOrigin)need(d.getAsJsonObject("origin_policy").get("spawn_source_sha256").getAsString().matches("[0-9a-f]{64}"),"exact spawn source identity");
  if(engineeredOrigin||coarseOrigin)need(integer(d.getAsJsonObject("origin_policy").get("max_engineered_cut_fill"))==64,"explicit engineered native bound");
  maxCutFill=d.has("max_cut_fill")?integer(d.get("max_cut_fill")):12;need(maxCutFill>=0&&maxCutFill<=32,"explicit bounded cut/fill");
  if(d.has("native_refinement")){
   var policy=d.getAsJsonObject("native_refinement");
   need(policy.get("source_stage").getAsString().equals("SURFACE_COMPLETE_PRE_CARVERS"),"local refinement only for preliminary surface source");
   refinementExtra=integer(policy.get("extra_blocks"));refinementMaxColumns=integer(policy.get("max_columns"));
   need(refinementExtra>=0&&refinementExtra<=2&&refinementMaxColumns>=1&&refinementMaxColumns<=64,"bounded native refinement policy");
  }else{refinementExtra=0;refinementMaxColumns=0;}
  seed=d.get("world_seed").getAsLong();
  var chunks=d.getAsJsonObject("chunks");need(chunks.size()>0&&chunks.size()<=(originAnchored?4096:1600),"bounded city");
  Map<Key,Slice> result=new LinkedHashMap<>();
  for(var e:chunks.entrySet()){
   String[] xy=e.getKey().split(",",-1);need(xy.length==2,"key");
   Key k=new Key(Integer.parseInt(xy[0]),Integer.parseInt(xy[1]));
   need(Math.abs((long)k.x)<=1874999&&Math.abs((long)k.z)<=1874999&&!result.containsKey(k),"coordinate scope");
   var c=e.getValue().getAsJsonObject();int[] grades=new int[256];Arrays.fill(grades,Integer.MIN_VALUE);
   need(!c.has("block_entities")||c.getAsJsonArray("block_entities").isEmpty(),"typed BE not in surface qualification");
   for(var r:c.getAsJsonArray("grade_columns")){
    var a=r.getAsJsonArray();need(a.size()==5,"grade record");
    int x=integer(a.get(0)),z=integer(a.get(1)),xx=integer(a.get(2)),zz=integer(a.get(3)),y=integer(a.get(4));
    need(x>=0&&xx<=15&&xx>=x&&z>=0&&zz<=15&&zz>=z&&y>=-32&&y<=200,"grade rectangle");
    for(int iz=z;iz<=zz;iz++)for(int ix=x;ix<=xx;ix++){int i=ix+16*iz;need(grades[i]==Integer.MIN_VALUE,"duplicate grade");grades[i]=y;}
   }
   var bridge=ops(c,"bridge_operations",grades);
   Map<Integer,Engineered> engineering=new HashMap<>();
   if(c.has("engineered_terrain_columns")){
    need(engineeredOrigin,"engineered origin terrain requires explicit policy");
    for(var rawColumn:c.getAsJsonArray("engineered_terrain_columns")){
     var a=rawColumn.getAsJsonArray();need(a.size()==7,"engineered column record");
     int x=integer(a.get(0)),z=integer(a.get(1)),bed=integer(a.get(2)),target=integer(a.get(4)),fill=integer(a.get(5));
     Integer wet=a.get(3).isJsonNull()?null:integer(a.get(3));String kind=a.get(6).getAsString();
     need(x>=0&&x<16&&z>=0&&z<16&&bed>=-63&&bed<320&&target==fill&&Math.abs(target-bed)<=64,"engineered column bounds or grade disagreement");
     boolean submerged=kind.equals("submerged-bank");
     need(submerged?grades[x+16*z]==Integer.MIN_VALUE:grades[x+16*z]==target,"engineered column dry ownership disagreement");
     need(Set.of("dry-core","retaining-grade","reclaimed-bank","submerged-bank").contains(kind),"unknown engineered terrain kind");
     need(submerged?wet!=null&&bed<target&&target<wet:wet==null&&!kind.equals("reclaimed-bank")||wet!=null&&kind.equals("reclaimed-bank")&&wet>bed&&wet<target,"reclaimed land or submerged bank must preserve qualified wet extent");
     need(engineering.putIfAbsent(x+16*z,new Engineered(bed,wet,target,kind))==null,"duplicate engineered column");
    }
   }
   need(Arrays.stream(grades).anyMatch(v->v!=Integer.MIN_VALUE)||!bridge.isEmpty()||!engineering.isEmpty(),"empty slice");
   result.put(k,new Slice(grades,ops(c,"operations",grades),ops(c,"ecology_operations",grades),bridge,Map.copyOf(engineering)));
  }
  if(originAnchored){
   int gy=integer(d.getAsJsonArray("spawn").get(1))-1;
   for(int z=-22;z<=22;z++)for(int x=-24;x<=24;x++){
    var part=result.get(new Key(Math.floorDiv(x,16),Math.floorDiv(z,16)));
    need(part!=null&&part.grade()[Math.floorMod(x,16)+16*Math.floorMod(z,16)]==gy,"origin plaza unowned grade "+x+","+z);
   }
  }
  slices=Map.copyOf(result);
 }
 static YouerDetachedTerrain.Snapshot blocks(YouerDetachedTerrain.Snapshot s,List<String> b,BitSet mask){return blocks(s,b,mask,Set.of());}
 static int markIndex(int section,int p){return section*4096+(p&15)+16*((p>>>8)&15)+256*((p>>>4)&15);}
 static YouerDetachedTerrain.Snapshot blocks(YouerDetachedTerrain.Snapshot s,List<String> b,BitSet mask,Set<Integer> obsolete){
  var marks=new ArrayList<List<Integer>>();
  for(int section=0;section<s.postprocess().size();section++){
   var row=new ArrayList<Integer>();for(int p:s.postprocess().get(section))if(!obsolete.contains(markIndex(section,p)))row.add(p);marks.add(List.copyOf(row));
  }
  return new YouerDetachedTerrain.Snapshot(List.copyOf(b),s.biomes(),List.copyOf(marks),Arrays.stream(mask.toLongArray()).boxed().toList(),0,0,0,0);
 }
 static boolean carver(YouerDetachedTerrain.Snapshot s,int i){return i/64<s.airCarvingMask().size()&&(s.airCarvingMask().get(i/64)&(1L<<(i%64)))!=0;}
 static void edit(List<String> b,YouerDetachedTerrain.Snapshot s,Set<Integer> marks,BitSet mask,int i,String next,boolean terrain){
  if(b.get(i).equals(next))return;
  need(!marks.contains(i),"write intersects native postprocess intent "+i+" "+b.get(i)+" -> "+next);
  // Native AIR carvers already ran in the detached source. An exact authored
  // replacement supersedes this historical bit only at its own changed voxel.
  need(!fluid(b.get(i)),"write intersects native fluid "+i);
  b.set(i,next);mask.clear(i);
 }
 Entry resolve(YouerTerrainSource source,Key k){
  Slice slice=Objects.requireNonNull(slices.get(k),"unowned city slice");
  var e=source.chunk(k.x,k.z);var old=e.snapshot();var list=new ArrayList<>(old.blocks());
  List<Support> supports=new ArrayList<>();List<Refinement> refinements=new ArrayList<>();Set<Integer> marks=new HashSet<>(),obsolete=new HashSet<>();var mask=BitSet.valueOf(old.airCarvingMask().stream().mapToLong(Long::longValue).toArray());
  for(int section=0;section<24;section++)for(int p:old.postprocess().get(section))marks.add(section*4096+(p&15)+16*((p>>>8)&15)+256*((p>>>4)&15));
  for(int z=0;z<16;z++)for(int x=0;x<16;x++){
   int grade=slice.grade[x+16*z];
   var design=slice.engineered.get(x+16*z);
   if(grade==Integer.MIN_VALUE&&design==null)continue;
   int ground=YouerTerrainSource.groundY(old,x,z).orElseThrow(()->new IllegalArgumentException("unknown terrain substrate"));
   if(coarseOrigin){
    Integer water=null;for(int y=ground+1;y<320;y++){
     String state=old.blocks().get(idx(x,y,z));if(state.equals("minecraft:water[level=0]"))water=y;else if(fluid(state))throw new IllegalArgumentException("coarse local nonordinary fluid "+k+" "+x+","+z);
    }
    need(water==null||grade>water,"coarse authored dry grade would drown local water");
    design=new Engineered(ground,water,grade,water==null?"dry-core":"reclaimed-bank");
   }
   if(design!=null&&design.kind.equals("submerged-bank")){
    need(design.ground==ground&&grade==Integer.MIN_VALUE,"submerged bank native bed disagreement");
    need(solid(old.blocks().get(idx(x,ground,z)))&&ground>-64&&solid(old.blocks().get(idx(x,ground-1,z))),"submerged bank requires exact solid bed support");
    for(int y=ground+1;y<320;y++){
     String actual=old.blocks().get(idx(x,y,z));
     need(y<=design.water?actual.equals("minecraft:water[level=0]"):air(actual),"submerged bank requires exact ordinary surface water at "+k+" "+x+","+y+","+z);
     if(y<=design.target){
      int i=idx(x,y,z);if(marks.remove(i))obsolete.add(i);
      list.set(i,"minecraft:stone");mask.clear(i);
     }
    }
    continue;
   }
   int delta=Math.abs(grade-ground);
   need(design!=null?delta<=64:refinementAllowed(maxCutFill,refinementExtra,delta),"grade exceeds explicit city cut/fill bound at "+k+" "+x+","+z+" actual="+ground+" planned="+grade);
   if(design==null&&delta>maxCutFill)refinements.add(new Refinement(k.x*16+x,k.z*16+z,ground,grade,delta-maxCutFill));
   if(design!=null){
    need(design.ground==ground&&design.target==grade,"engineered native ground/target drift at "+k+" "+x+","+z);
    for(int y=ground+1;y<320;y++){
     String actual=old.blocks().get(idx(x,y,z));
     if(design.water!=null&&y<=design.water)need(actual.equals("minecraft:water[level=0]"),"reclamation needs contiguous actual ordinary source water at "+k+" "+x+","+y+","+z+" found "+actual);
     else need(air(actual)||actual.startsWith("minecraft:snow["),"engineered surface obstruction "+actual+" at "+k+" "+x+","+y+","+z);
    }
    if(design.water!=null){
     // Only exact obsolete *surface water* intents at explicitly reclaimed
     // voxels are superseded. Cave/fluid marks anywhere else remain native.
     for(int y=ground+1;y<=design.water;y++){
      int i=idx(x,y,z);
      if(marks.remove(i))obsolete.add(i);
      list.set(i,y<grade-2?"minecraft:stone":"minecraft:dirt");mask.clear(i);
     }
    }
   }
   int sy=Math.min(grade,ground)-1,base=sy;
   int bottom=Math.max(-64,sy-32);
   while(base>=bottom&&air(list.get(idx(x,base,z))))base--;
   String anchor=base>=bottom?list.get(idx(x,base,z)):"minecraft:air";
   boolean anchored=base>=bottom&&!fluid(anchor)&&!air(anchor)&&solid(anchor);
   // Deep cavity/water is NOT filled to force a vertical pillar. For this
   // owned dry column reserve a shallow dry slab and qualify its actual
   // connected lateral support against the entire resolved grade domain.
   int start=anchored?base+1:Math.max(base+1,sy-1);
   for(int y=start;y<=sy;y++)if(air(list.get(idx(x,y,z))))edit(list,old,marks,mask,idx(x,y,z),"minecraft:stone",true);
   for(int y=Math.min(grade,ground);y<grade;y++)edit(list,old,marks,mask,idx(x,y,z),design!=null&&y<grade-2?"minecraft:stone":"minecraft:dirt",true);
   edit(list,old,marks,mask,idx(x,grade,z),"minecraft:grass_block[snowy=false]",true);
   for(int y=grade+1;y<320;y++){
    String a=list.get(idx(x,y,z));if(air(a))continue;
    need(y<=ground||a.startsWith("minecraft:snow["),"unknown surface obstruction "+a);
    edit(list,old,marks,mask,idx(x,y,z),"minecraft:air",true);
   }
   int low=grade;
   while(low>Math.max(-64,grade-34)){
    String q=list.get(idx(x,low-1,z));if(air(q)||fluid(q)||!solid(q))break;low--;
   }
   supports.add(new Support(k.x*16+x,k.z*16+z,low,grade,anchored));
  }
  var terrain=blocks(old,list,mask,obsolete);
  for(var op:slice.structure)apply(op,list,old,marks,mask);
  for(var op:slice.bridge){
   for(int z=op.z0;z<=op.z1;z++)for(int x=op.x0;x<=op.x1;x++)if(slice.grade[x+16*z]==Integer.MIN_VALUE){
    need(old.blocks().get(idx(x,62,z)).equals("minecraft:water[level=0]"),"bridge wet column missing exact native source water");
    for(int y=op.y0;y<=op.y1;y++)need(air(old.blocks().get(idx(x,y,z))),"bridge upper native obstruction");
   }
   apply(op,list,old,marks,mask);
  }
  var structure=blocks(old,list,mask,obsolete);
  for(var op:slice.ecology)apply(op,list,old,marks,mask);
  var finalSlice=blocks(old,list,mask,obsolete);
  verifyFences(source,k,slice,terrain,finalSlice);
  String pin=RegistryFingerprint.sha((digest+":"+e.digest()+":"+k).getBytes(StandardCharsets.UTF_8));
  BitSet protectedCells=new BitSet(98304);
  for(int i=0;i<list.size();i++)if(!old.blocks().get(i).equals(list.get(i)))protectedCells.set(i);

  // A fill-only slope below sea level may sit in a naturally draining hollow.
  // Protect the new ground and every authored voxel. Only previously open,
  // unoccupied air over that slope is native drainage, never walking space.
  BitSet occupied=new BitSet(256);
  for(var ops:List.of(slice.structure,slice.ecology,slice.bridge))for(var op:ops)
   for(int z=op.z0;z<=op.z1;z++)for(int x=op.x0;x<=op.x1;x++)occupied.set(x+z*16);
  for(var c:supports){
   int x=Math.floorMod(c.x,16),z=Math.floorMod(c.z,16);
   boolean drainage=c.top<62&&!occupied.get(x+z*16)&&air(old.blocks().get(idx(x,c.top,z)));
   for(int y=Math.max(c.bottom,c.top-2);y<=Math.min(319,c.top+2);y++){
    int index=idx(x,y,z);
    if(!drainage||y<=c.top||!air(old.blocks().get(index))||!air(list.get(index)))protectedCells.set(index);
   }
  }
  for(var ops:List.of(slice.structure,slice.ecology,slice.bridge))for(var op:ops)
   for(int y=op.y0;y<=op.y1;y++)for(int z=op.z0;z<=op.z1;z++)for(int x=op.x0;x<=op.x1;x++)protectedCells.set(idx(x,y,z));
  return new Entry(old,terrain,structure,finalSlice,pin,List.copyOf(supports),List.copyOf(refinements),protectedCells);
 }
 /** Verify final authored fences in the virtual slice before the native
  * predecessor/terrain/structure application. Exact external terrain is
  * sampled only if no fixed grade owns that neighbor. A submerged engineered
  * bank retains the upper native water. */
 void verifyFences(YouerTerrainSource source,Key k,Slice slice,YouerDetachedTerrain.Snapshot terrain,YouerDetachedTerrain.Snapshot output){
  BitSet fences=new BitSet(98304);
  for(var ops:List.of(slice.structure,slice.bridge,slice.ecology))for(var op:ops)
   NativeFenceAdmission.markFence(fences,op.x0,op.y0,op.z0,op.x1,op.y1,op.z1,op.state);
  if(fences.isEmpty())return;
  Map<Key,YouerTerrainSource.ChunkEvidence> nearby=new HashMap<>();
  NativeFenceAdmission.verifyFences(k.x,k.z,terrain.blocks(),output.blocks(),fences,(wx,wz)->{
   Integer fixed=gradeAt(wx,wz);if(fixed!=null)return fixed;
   var nk=new Key(wx>>4,wz>>4);
   var nativeChunk=nearby.computeIfAbsent(nk,q->source.chunk(q.x,q.z));
   return NativeFenceAdmission.terrainTop(nativeChunk.snapshot().blocks(),wx&15,wz&15);
  });
 }
 static long columnKey(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
 static String verifySupport(Collection<Support> support,YouerTerrainSource source){return verifySupport(support,source,(x,z)->false);}
 static String verifySupport(Collection<Support> support,YouerTerrainSource source,java.util.function.BiPredicate<Integer,Integer> otherOwned){
  Map<Long,Support> by=new HashMap<>();Map<Long,Integer> dist=new HashMap<>();ArrayDeque<Long> queue=new ArrayDeque<>();
  for(var c:support){
   long key=columnKey(c.x,c.z);need(by.putIfAbsent(key,c)==null,"duplicate support proof");
   if(c.anchored){dist.put(key,0);queue.add(key);}
  }
  int max=0,unanchored=0,nativeBankAnchors=0;
  for(var c:support)if(!c.anchored){
   unanchored++;long k=columnKey(c.x,c.z);
   boolean connected=false;
   for(int[] m:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
    int x=c.x+m[0],z=c.z+m[1];if(by.containsKey(columnKey(x,z))||otherOwned.test(x,z))continue;
    var bank=source.sample(x,z);if(bank.isEmpty())continue;
    var v=bank.get();if(v.groundY()<c.bottom||v.groundY()>=319||fluid(v.state(v.groundY()+1)))continue;
    for(int y=Math.min(c.top,v.groundY());y>=c.bottom;y--){
     String top=v.state(y),below=v.state(y-1);if(!fluid(top)&&!fluid(below)&&solid(top)&&solid(below)){connected=true;break;}
    }
    if(connected)break;
   }
   if(connected){dist.put(k,0);queue.add(k);nativeBankAnchors++;}
  }
  while(!queue.isEmpty()){
   long k=queue.remove();Support a=by.get(k);int d=dist.get(k);
   for(int[] m:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
    long next=columnKey(a.x+m[0],a.z+m[1]);Support b=by.get(next);
    if(b!=null&&!dist.containsKey(next)&&Math.max(a.bottom,b.bottom)<=Math.min(a.top,b.top)){
     dist.put(next,d+1);max=Math.max(max,d+1);queue.add(next);
    }
   }
  }
  List<String> detached=by.entrySet().stream().filter(e->!dist.containsKey(e.getKey())).limit(15).map(e->e.getValue().toString()).toList();
  need(by.size()==dist.size(),"unanchored detached terrain support columns "+(by.size()-dist.size())+" examples="+detached);
  return "support="+by.size()+" laterally-supported="+unanchored+" untouched-native-bank anchors="+nativeBankAnchors+" max graph span="+max;
 }
 record WorldPos(int x,int y,int z){}
 Integer gradeAt(int x,int z){var s=slices.get(new Key(Math.floorDiv(x,16),Math.floorDiv(z,16)));if(s==null)return null;int g=s.grade[Math.floorMod(x,16)+16*Math.floorMod(z,16)];return g==Integer.MIN_VALUE?null:g;}
 void verifyCoarseEdges(YouerTerrainSource source,Key key){
  Map<Long,NativeEdgeAdmission.Column> columns=new HashMap<>();
  var slice=slices.get(key);for(int z=0;z<16;z++)for(int x=0;x<16;x++){
   int g=slice.grade[x+16*z];if(g==Integer.MIN_VALUE)continue;int wx=key.x*16+x,wz=key.z*16+z;
   for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
    int a=wx+d[0],b=wz+d[1];Integer target=gradeAt(a,b);String edge=wx+","+wz+" -> "+a+","+b;
    if(target!=null){NativeEdgeAdmission.verifyFixed(g,target,edge);continue;}
    var authored=columns.computeIfAbsent(columnKey(wx,wz),q->{
     var nativeA=source.sample(wx,wz).orElseThrow();
     return NativeEdgeAdmission.dryColumn(visible(nativeA),g);
    });
    var retained=columns.computeIfAbsent(columnKey(a,b),q->{
     var nativeB=source.sample(a,b).orElseThrow();int outer=visible(nativeB);
     return NativeEdgeAdmission.nativeColumn(outer,YouerTerrainSource.MIN_Y,nativeB::state);
    });
    NativeEdgeAdmission.verify(authored,retained,edge+" "+authored+" / "+retained);
   }
  }
 }
 static int visible(YouerTerrainSource.Column c){for(int y=319;y>c.groundY();y--)if(fluid(c.state(y)))return y;return c.groundY();}
 void verifyIrrigation(YouerTerrainSource source){verifyIrrigation(source,null);}
 void verifyIrrigation(YouerTerrainSource source,Key only){
  Set<WorldPos> water=new HashSet<>();
  for(var e:slices.entrySet())if(only==null||only.equals(e.getKey()))for(var ops:List.of(e.getValue().structure,e.getValue().ecology))for(var op:ops)if(op.state.equals("minecraft:water[level=0]"))
   for(int y=op.y0;y<=op.y1;y++)for(int z=op.z0;z<=op.z1;z++)for(int x=op.x0;x<=op.x1;x++)water.add(new WorldPos(e.getKey().x*16+x,y,e.getKey().z*16+z));
  need(water.size()<=128,"bounded authored irrigation");
  Map<Key,Entry> cache=new HashMap<>();
  java.util.function.Function<WorldPos,String> at=p->{
   Key k=new Key(Math.floorDiv(p.x,16),Math.floorDiv(p.z,16));
   need(slices.containsKey(k),"irrigation edge unowned");
   return cache.computeIfAbsent(k,x->resolve(source,x)).output.blocks().get(idx(Math.floorMod(p.x,16),p.y,Math.floorMod(p.z,16)));
  };
  for(var p:water){
   need(at.apply(p).equals("minecraft:water[level=0]"),"authored water overridden");
   for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
    String a=at.apply(new WorldPos(p.x+d[0],p.y,p.z+d[1]));
    need(a.equals("minecraft:stone_bricks")||a.equals("minecraft:farmland[moisture=7]"),"authored irrigation side unsupported "+a);
   }
   String below=at.apply(new WorldPos(p.x,p.y-1,p.z));
   need(!fluid(below)&&!air(below)&&solid(below),"authored irrigation substrate");
  }
 }
 static void apply(Op op,List<String> list,YouerDetachedTerrain.Snapshot nativeStates,Set<Integer> marks,BitSet mask){
  for(int y=op.y0;y<=op.y1;y++)for(int z=op.z0;z<=op.z1;z++)for(int x=op.x0;x<=op.x1;x++){
   int i=idx(x,y,z);edit(list,nativeStates,marks,mask,i,op.state,false);
  }
 }
}

