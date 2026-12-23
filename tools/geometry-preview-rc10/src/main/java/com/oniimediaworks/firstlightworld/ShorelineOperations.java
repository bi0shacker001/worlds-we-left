package com.oniimediaworks.firstlightworld;
import java.nio.file.*;
import java.io.IOException;
import java.util.*;
import com.google.gson.*;
/** Explicit authorized fresh shoreline, never city biome ownership or arbitrary exterior rewrite. */
final class ShorelineOperations {
 record Column(int x,int z){}
 record Cell(int x,int y,int z){}
 static Map<CityOperations.Chunk,CityOperations.ChunkPlan> read(Path resolved,Path chunks,WorldManifest m)throws IOException{
  var sh=Objects.requireNonNull(m.shoreline());
  JsonObject root=pinned(resolved,sh.resolvedDigest()),chunkRoot=pinned(chunks,sh.chunksDigest());
  if(i(root,"schema_version")!=1||root.get("world_seed").getAsBigDecimal().longValueExact()!=m.worldSeed()||i(root,"water_y")!=sh.waterLevel()
      ||!root.get("donor_profile_sha256").getAsString().equals(sh.profileDigest())
      ||!root.get("source_city_layout_sha256").getAsString().equals(m.layoutDigest())
      ||!root.get("source_city_ops_sha256").getAsString().equals(m.cityOperationsDigest()))throw new IllegalArgumentException("shoreline source provenance mismatch");
  requireBounds(root.getAsJsonArray("city_bounds"),m.minX(),m.maxX(),m.minZ(),m.maxZ());
  requireBounds(root.getAsJsonArray("shoreline_bounds"),sh.minX(),sh.maxX(),sh.minZ(),sh.maxZ());
  if(m.reserve()!=null){var r=m.reserve();requireBounds(root.getAsJsonArray("natural_reserve_bounds"),r.minX(),r.maxX(),r.minZ(),r.maxZ());}
  // Independently verify the compact chunk form exactly matches the resolved grade and ordered final image.
  Map<Column,Integer> resolvedGrades=new HashMap<>(),parsedGrades=new HashMap<>();
  Map<Cell,String> resolvedStates=new HashMap<>(),parsedStates=new HashMap<>();
  for(var e:root.getAsJsonArray("grade_columns")){var a=e.getAsJsonArray();if(a.size()!=3)throw new IllegalArgumentException("resolved shoreline grade shape");
    int x=i(a,0),z=i(a,1),y=i(a,2);allowed(m,x,z);if(y< -59||y>311||resolvedGrades.put(new Column(x,z),y)!=null)throw new IllegalArgumentException("invalid resolved shoreline grade");}
  long volume=0;
  for(var e:root.getAsJsonArray("volume_operations")){var a=e.getAsJsonArray();if(a.size()!=7)throw new IllegalArgumentException("resolved shoreline operation shape");
    int x0=i(a,0),y0=i(a,1),z0=i(a,2),x1=i(a,3),y1=i(a,4),z1=i(a,5);allowed(m,x0,z0);allowed(m,x1,z1);
    volume+=dimensions(x0,y0,z0,x1,y1,z1);
    if(volume>4_000_000)throw new IllegalArgumentException("shoreline operation volume");
    String state=a.get(6).getAsString();for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++){
     if(!resolvedGrades.containsKey(new Column(x,z)))throw new IllegalArgumentException("shoreline operation not in exact grade field");
     for(int y=y0;y<=y1;y++)resolvedStates.put(new Cell(x,y,z),state);}
  }
  var plans=new HashMap<CityOperations.Chunk,CityOperations.ChunkPlan>();
  if(chunkRoot.size()>4096)throw new IllegalArgumentException("shoreline chunk cap");
  for(var e:chunkRoot.entrySet()){
   String[] k=e.getKey().split(",",-1);if(k.length!=2)throw new IllegalArgumentException("shoreline chunk key");
   int cx=Integer.parseInt(k[0]),cz=Integer.parseInt(k[1]);m.chunkZone(cx,cz);
   var rootChunk=e.getValue().getAsJsonObject();
   if(!rootChunk.keySet().equals(Set.of("grade_mask","grade_columns","operations")))throw new IllegalArgumentException("unrecognized shoreline chunk fields");
   var masks=new ArrayList<CityOperations.Mask>();var ops=new ArrayList<CityOperations.Op>();var grades=new HashMap<Integer,Integer>();var mask=new BitSet(256);
   for(var item:rootChunk.getAsJsonArray("grade_mask")){var a=item.getAsJsonArray();if(a.size()!=4)throw new IllegalArgumentException("shore mask shape");
    int x0=i(a,0),z0=i(a,1),x1=i(a,2),z1=i(a,3);rect(m,cx,cz,x0,z0,x1,z1);
    for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++){int index=z*16+x;if(mask.get(index))throw new IllegalArgumentException("duplicate shoreline mask");mask.set(index);}
    masks.add(new CityOperations.Mask(x0,z0,x1,z1));
   }
   for(var item:rootChunk.getAsJsonArray("grade_columns")){var a=item.getAsJsonArray();if(a.size()!=5)throw new IllegalArgumentException("shore grade shape");
    int x0=i(a,0),z0=i(a,1),x1=i(a,2),z1=i(a,3),y=i(a,4);rect(m,cx,cz,x0,z0,x1,z1);
    if(y< -59||y>311)throw new IllegalArgumentException("shore y");
    for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++){
     int index=z*16+x;
     if(!mask.get(index)||grades.put(index,y)!=null||parsedGrades.put(new Column(cx*16+x,cz*16+z),y)!=null)throw new IllegalArgumentException("duplicate/unmasked shoreline grade");
    }
   }
   if(mask.cardinality()!=grades.size()||mask.isEmpty())throw new IllegalArgumentException("shoreline mask not exact grade set");
   long partVolume=0;
   for(var item:rootChunk.getAsJsonArray("operations")){var a=item.getAsJsonArray();if(a.size()!=7)throw new IllegalArgumentException("shore op shape");
    int x0=i(a,0),y0=i(a,1),z0=i(a,2),x1=i(a,3),y1=i(a,4),z1=i(a,5);rect(m,cx,cz,x0,z0,x1,z1);
    partVolume+=dimensions(x0,y0,z0,x1,y1,z1);if(partVolume>65536||ops.size()>=4096)throw new IllegalArgumentException("shore chunk operation cap");
    String state=a.get(6).getAsString();
    if(!stateAllowed(state))throw new IllegalArgumentException("unqualified shore material "+state);
    for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++){
      Integer g=grades.get(z*16+x);if(g==null||y0<g-16||y1>g+96)throw new IllegalArgumentException("shore operation outside exact local band");
      if(state.startsWith("minecraft:water")&&y1>sh.waterLevel())throw new IllegalArgumentException("shore water above pinned water level");
      for(int y=y0;y<=y1;y++)parsedStates.put(new Cell(cx*16+x,y,cz*16+z),state);
    }
    ops.add(new CityOperations.Op(x0,y0,z0,x1,y1,z1,state));
   }
   if(plans.put(new CityOperations.Chunk(cx,cz),new CityOperations.ChunkPlan(masks,ops,grades,List.of()))!=null)throw new IllegalArgumentException("duplicate shoreline chunk");
  }
  if(!resolvedGrades.equals(parsedGrades)||!resolvedStates.equals(parsedStates))throw new IllegalArgumentException("compact shore differs from resolved exact image");
  return Map.copyOf(plans);
 }
 static JsonObject pinned(Path path,String sha)throws IOException{
  if(Files.size(path)>64L*1024*1024)throw new IllegalArgumentException("shore/apron document too large");
  byte[] b=Files.readAllBytes(path);if(!WorldManifest.sha(b).equals(sha))throw new IllegalArgumentException("shore/apron digest mismatch");
  return JsonParser.parseString(new String(b,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
 }
 private static boolean stateAllowed(String s){
  return Set.of("minecraft:stone_bricks","minecraft:dirt","minecraft:sand","minecraft:spruce_planks","minecraft:grass_block","minecraft:gravel","minecraft:polished_andesite","minecraft:water","minecraft:stripped_oak_log[axis=y]","minecraft:stone_brick_stairs[facing=south,half=bottom,shape=straight,waterlogged=false]","minecraft:stone_brick_stairs[facing=west,half=bottom,shape=straight,waterlogged=false]").contains(s);
 }
 static void requireBounds(JsonArray b,int x0,int x1,int z0,int z1){if(b==null||b.size()!=4||i(b,0)!=x0||i(b,1)!=x1||i(b,2)!=z0||i(b,3)!=z1)throw new IllegalArgumentException("shore/apron bounds mismatch");}
 private static long dimensions(int x0,int y0,int z0,int x1,int y1,int z1){
  if(x0>x1||y0>y1||z0>z1||y0< -64||y1>319)throw new IllegalArgumentException("shore op dimensions");
  return (long)(x1-x0+1)*(y1-y0+1)*(z1-z0+1);
 }
 private static void rect(WorldManifest m,int cx,int cz,int x0,int z0,int x1,int z1){
  if(x0<0||z0<0||x1>15||z1>15||x0>x1||z0>z1)throw new IllegalArgumentException("shore outside local chunk");
  for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++)allowed(m,cx*16+x,cz*16+z);
 }
 private static void allowed(WorldManifest m,int x,int z){
  if(!m.shoreline().contains(x,z)||m.reserve()!=null&&m.reserve().contains(x,z))throw new IllegalArgumentException("shoreline outside envelope / overlaps reserve");
 }
 static int i(JsonArray a,int n){return a.get(n).getAsBigDecimal().intValueExact();}
 static int i(JsonObject a,String n){return a.get(n).getAsBigDecimal().intValueExact();}
}
