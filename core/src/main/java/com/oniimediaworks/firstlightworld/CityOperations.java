package com.oniimediaworks.firstlightworld;
import java.nio.file.*;
import java.io.IOException;
import java.util.*;
import com.google.gson.*;
/** Pure portable chunk-indexed city stage operations. Exact input bytes must match manifest. */
public final class CityOperations {
 public record Chunk(int x,int z){}
 public record Mask(int x0,int z0,int x1,int z1){}
 public record Op(int x0,int y0,int z0,int x1,int y1,int z1,String state){}
 public record BlockEntitySpec(String id,int x,int y,int z,String blockState,String lootTable,Long lootSeed){}
 public record ChunkPlan(List<Mask> gradeMask,List<Op> operations,Map<Integer,Integer> gradeColumns,List<Op> belowgroundOperations,List<Op> surfaceApertureOperations,List<BlockEntitySpec> blockEntities){
  public ChunkPlan{gradeMask=List.copyOf(gradeMask);operations=List.copyOf(operations);gradeColumns=Map.copyOf(gradeColumns);belowgroundOperations=List.copyOf(belowgroundOperations);surfaceApertureOperations=List.copyOf(surfaceApertureOperations);blockEntities=List.copyOf(blockEntities);}
  public ChunkPlan(List<Mask> gradeMask,List<Op> operations){this(gradeMask,operations,Map.of(),List.of(),List.of(),List.of());}
  public ChunkPlan(List<Mask> gradeMask,List<Op> operations,Map<Integer,Integer> gradeColumns,List<Op> belowgroundOperations){this(gradeMask,operations,gradeColumns,belowgroundOperations,List.of(),List.of());}
  public int groundY(int lx,int lz,int nominal){return gradeColumns.getOrDefault(lz*16+lx,nominal);}
 }
 private final Map<Chunk,ChunkPlan> plans;
 CityOperations(Map<Chunk,ChunkPlan> plans){this.plans=Map.copyOf(plans);}
 public ChunkPlan chunk(int cx,int cz){return plans.get(new Chunk(cx,cz));}
 public Set<Chunk> chunks(){return plans.keySet();}
 public static CityOperations read(Path path,WorldManifest m)throws IOException {
  if(Files.size(path)>64L*1024*1024)throw new IllegalArgumentException("city operation file too large");
  byte[] bytes=Files.readAllBytes(path);
  if(!WorldManifest.sha(bytes).equals(m.cityOperationsDigest()))throw new IllegalArgumentException("city operations digest mismatch");
  JsonObject root=JsonParser.parseString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
  if((root.get("schema_version").getAsInt()!=1&&root.get("schema_version").getAsInt()!=2)||root.get("world_seed").getAsBigDecimal().longValueExact()!=m.worldSeed()
      ||root.get("ground_block_y").getAsInt()!=m.cityGradeY()||!root.get("generator_version").getAsString().equals(m.generatorVersion())
      ||!root.get("city_layout_sha256").getAsString().equals(m.layoutDigest()))throw new IllegalArgumentException("operation provenance mismatch");
  var bounds=root.getAsJsonArray("bounds");
  if(bounds.size()!=4||bounds.get(0).getAsInt()!=m.minX()||bounds.get(1).getAsInt()!=m.maxX()
      ||bounds.get(2).getAsInt()!=m.minZ()||bounds.get(3).getAsInt()!=m.maxZ())throw new IllegalArgumentException("operation bounds mismatch");
  var plans=new HashMap<Chunk,ChunkPlan>();
  for(var entry:root.getAsJsonObject("chunks").entrySet()) {
   var key=entry.getKey().split(",",-1);
   if(key.length!=2)throw new IllegalArgumentException("bad chunk key");
   int cx=Integer.parseInt(key[0]),cz=Integer.parseInt(key[1]);m.chunkZone(cx,cz);
   var chunk=entry.getValue().getAsJsonObject();
   var masks=new ArrayList<Mask>();var ops=new ArrayList<Op>();long volume=0;
   for(var e:chunk.getAsJsonArray("grade_mask")) {
     var a=e.getAsJsonArray();if(a.size()!=4)throw new IllegalArgumentException("grade mask shape");
     int x0=i(a,0),z0=i(a,1),x1=i(a,2),z1=i(a,3);
     validateRect(m,cx,cz,x0,z0,x1,z1);if(masks.size()>=4096)throw new IllegalArgumentException("mask count cap exceeded");masks.add(new Mask(x0,z0,x1,z1));
   }
   var covered=new BitSet(256);
   for(var mask:masks)for(int lx=mask.x0();lx<=mask.x1();lx++)for(int lz=mask.z0();lz<=mask.z1();lz++)covered.set(lz*16+lx);
   Map<Integer,Integer> targets=new HashMap<>();
   if(chunk.has("grade_columns")&&chunk.has("grade_targets"))throw new IllegalArgumentException("ambiguous grade field aliases");
   JsonArray grades=chunk.has("grade_columns")?chunk.getAsJsonArray("grade_columns"):chunk.has("grade_targets")?chunk.getAsJsonArray("grade_targets"):null;
   if(grades!=null){
     for(var e:grades){
       var a=e.getAsJsonArray();if(a.size()!=5)throw new IllegalArgumentException("grade rectangle shape");
       int x0=i(a,0),z0=i(a,1),x1=i(a,2),z1=i(a,3),y=i(a,4);
       validateRect(m,cx,cz,x0,z0,x1,z1);
       if(y< -59||y>311)throw new IllegalArgumentException("grade target outside bounded build altitude");
       for(int lx=x0;lx<=x1;lx++)for(int lz=z0;lz<=z1;lz++){
        int index=lz*16+lx;
        if(!covered.get(index)||targets.put(index,y)!=null)throw new IllegalArgumentException("overlapping or outside-mask grade column");
       }
     }
   }
   if((grades!=null||"shared-graded-field-v1".equals(m.elevationPolicy()))&&targets.size()!=covered.cardinality())
      throw new IllegalArgumentException("grade_columns must exactly cover each mask column");

   for(var e:chunk.getAsJsonArray("operations")){
     var a=e.getAsJsonArray();if(a.size()!=7)throw new IllegalArgumentException("block operation shape");
     int x0=i(a,0),y0=i(a,1),z0=i(a,2),x1=i(a,3),y1=i(a,4),z1=i(a,5);
     String state=a.get(6).getAsString();
     validateRect(m,cx,cz,x0,z0,x1,z1);
     if(y0>y1||y0< -64||y1>319||!state.startsWith("minecraft:")||state.length()>512)
        throw new IllegalArgumentException("invalid operation vertical extent or block state");
     volume+=(long)(x1-x0+1)*(y1-y0+1)*(z1-z0+1);
     if(volume>65536||ops.size()>=4096||masks.size()>4096)throw new IllegalArgumentException("chunk operation limit exceeded");
     ops.add(new Op(x0,y0,z0,x1,y1,z1,state));
   }
   var below=new ArrayList<Op>();
   if(chunk.has("belowground_operations")){
     if(!m.basements().enabled())throw new IllegalArgumentException("belowground operations not explicitly authorized");
     for(var e:chunk.getAsJsonArray("belowground_operations")){
       var a=e.getAsJsonArray();if(a.size()!=7)throw new IllegalArgumentException("belowground operation shape");
       int x0=i(a,0),y0=i(a,1),z0=i(a,2),x1=i(a,3),y1=i(a,4),z1=i(a,5);
       String state=a.get(6).getAsString();validateRect(m,cx,cz,x0,z0,x1,z1);
       if(y0>y1||y0<m.basements().minY()||!state.startsWith("minecraft:")||state.length()>512)throw new IllegalArgumentException("belowground operation bounds");
       for(int lx=x0;lx<=x1;lx++)for(int lz=z0;lz<=z1;lz++) {
         int g=targets.getOrDefault(lz*16+lx,m.cityGradeY());
         if(!covered.get(lz*16+lx)||y1>=g)throw new IllegalArgumentException("belowground must remain under prepared local grade");
       }
       volume+=(long)(x1-x0+1)*(y1-y0+1)*(z1-z0+1);
       if(volume>65536||ops.size()+below.size()>=4096)throw new IllegalArgumentException("chunk operation limit exceeded");
       below.add(new Op(x0,y0,z0,x1,y1,z1,state));
     }
   }
   var apertures=new ArrayList<Op>();
   if(chunk.has("surface_aperture_operations")){
    if(!m.basements().enabled())throw new IllegalArgumentException("surface aperture stage not authorized");
    for(var e:chunk.getAsJsonArray("surface_aperture_operations")){
      var a=e.getAsJsonArray();if(a.size()!=7)throw new IllegalArgumentException("aperture operation shape");
      int x0=i(a,0),y0=i(a,1),z0=i(a,2),x1=i(a,3),y1=i(a,4),z1=i(a,5);String state=a.get(6).getAsString();
      validateRect(m,cx,cz,x0,z0,x1,z1);
      if(y0!=y1||!state.startsWith("minecraft:")||state.length()>512)throw new IllegalArgumentException("aperture must be at local grade");
      for(int lx=x0;lx<=x1;lx++)for(int lz=z0;lz<=z1;lz++)
        if(!covered.get(lz*16+lx)||y0!=targets.getOrDefault(lz*16+lx,m.cityGradeY()))throw new IllegalArgumentException("aperture outside exact grade");
      volume+=(long)(x1-x0+1)*(z1-z0+1);if(volume>65536)throw new IllegalArgumentException("chunk operation limit exceeded");
      apertures.add(new Op(x0,y0,z0,x1,y1,z1,state));
    }
   }
   var merged=new ArrayList<Op>(ops);merged.addAll(below);merged.addAll(apertures);
   var blockEntities=new ArrayList<BlockEntitySpec>();var bePositions=new HashSet<String>();
   if(chunk.has("block_entities")){
    if(!m.basements().enabled()||!"fresh-test".equals(m.cityGenerationPolicy()))throw new IllegalArgumentException("typed tile stage not authorized");
    for(var e:chunk.getAsJsonArray("block_entities")){
     var a=e.getAsJsonObject();String id=a.get("id").getAsString(),state=a.get("block_state").getAsString();
     int x=a.get("x").getAsBigDecimal().intValueExact(),y=a.get("y").getAsBigDecimal().intValueExact(),z=a.get("z").getAsBigDecimal().intValueExact();
     int lx=Math.floorMod(x,16),lz=Math.floorMod(z,16);var lp=a.getAsJsonArray("local_pos");
     if(lp.size()!=3||i(lp,0)!=lx||i(lp,1)!=y||i(lp,2)!=lz||Math.floorDiv(x,16)!=cx||Math.floorDiv(z,16)!=cz
         ||m.zone(x,z)!=WorldManifest.Zone.CITY||y<m.basements().minY()||!bePositions.add(lx+","+y+","+lz))
         throw new IllegalArgumentException("invalid or duplicate typed tile position");
     String last=finalState(merged,lx,y,lz);
     if(!state.equals(last)||!state.startsWith(id+"["))throw new IllegalArgumentException("typed tile not matched by final block operation");
     JsonObject nbt=a.getAsJsonObject("nbt");String loot=null;Long seed=null;
     if("minecraft:chest".equals(id)){
       if(!state.contains("type=single")||!state.contains("waterlogged=false")||nbt.size()!=2)throw new IllegalArgumentException("only dry single loot chest supported");
       loot=nbt.get("LootTable").getAsString();seed=nbt.get("LootTableSeed").getAsBigDecimal().longValueExact();
       if(!loot.matches("minecraft:[a-z0-9_./]+"))throw new IllegalArgumentException("loot key not canonical vanilla");
     }else if(Set.of("minecraft:barrel","minecraft:hopper","minecraft:furnace").contains(id)){
       if(nbt.size()!=1||!nbt.has("Items")||nbt.getAsJsonArray("Items").size()!=0)throw new IllegalArgumentException("utility inventory must be explicitly empty");
     }else throw new IllegalArgumentException("unsupported typed destination");
     blockEntities.add(new BlockEntitySpec(id,x,y,z,state,loot,seed));
    }
   }
   // No operation can create an untyped chest, barrel, hopper or furnace in final image.
   for(var op:merged)if(isTyped(op.state()))for(int lx=op.x0();lx<=op.x1();lx++)for(int lz=op.z0();lz<=op.z1();lz++)for(int y=op.y0();y<=op.y1();y++)
    if(isTyped(finalState(merged,lx,y,lz))&&!bePositions.contains(lx+","+y+","+lz))throw new IllegalArgumentException("untyped tile destination");
   if(plans.put(new Chunk(cx,cz),new ChunkPlan(masks,ops,targets,below,apertures,blockEntities))!=null)throw new IllegalArgumentException("duplicate chunk");
  }
  return new CityOperations(plans);
 }
 private static boolean isTyped(String state){
  if(state==null)return false;
  return Set.of("minecraft:chest","minecraft:barrel","minecraft:hopper","minecraft:furnace").contains(state.split("\\[",2)[0]);
 }
 private static String finalState(List<Op> ops,int x,int y,int z){
   for(int i=ops.size()-1;i>=0;i--){var a=ops.get(i);if(x>=a.x0()&&x<=a.x1()&&y>=a.y0()&&y<=a.y1()&&z>=a.z0()&&z<=a.z1())return a.state();}
   return null;
 }
 private static int i(JsonArray a,int i){return a.get(i).getAsBigDecimal().intValueExact();}
 private static void validateRect(WorldManifest m,int cx,int cz,int x0,int z0,int x1,int z1) {
  if(x0<0||x1>15||z0<0||z1>15||x0>x1||z0>z1||
      m.zone(cx*16+x0,cz*16+z0)!=WorldManifest.Zone.CITY||
      m.zone(cx*16+x1,cz*16+z1)!=WorldManifest.Zone.CITY)
      throw new IllegalArgumentException("operation outside central city chunk");
 }
}
