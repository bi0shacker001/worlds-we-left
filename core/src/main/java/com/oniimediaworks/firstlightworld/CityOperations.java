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
 public record ChunkPlan(List<Mask> gradeMask,List<Op> operations){public ChunkPlan{gradeMask=List.copyOf(gradeMask);operations=List.copyOf(operations);}}
 private final Map<Chunk,ChunkPlan> plans;
 CityOperations(Map<Chunk,ChunkPlan> plans){this.plans=Map.copyOf(plans);}
 public ChunkPlan chunk(int cx,int cz){return plans.get(new Chunk(cx,cz));}
 public Set<Chunk> chunks(){return plans.keySet();}
 public static CityOperations read(Path path,WorldManifest m)throws IOException {
  if(Files.size(path)>64L*1024*1024)throw new IllegalArgumentException("city operation file too large");
  byte[] bytes=Files.readAllBytes(path);
  if(!WorldManifest.sha(bytes).equals(m.cityOperationsDigest()))throw new IllegalArgumentException("city operations digest mismatch");
  JsonObject root=JsonParser.parseString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
  if(root.get("schema_version").getAsInt()!=1||root.get("world_seed").getAsBigDecimal().longValueExact()!=m.worldSeed()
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
   if(plans.put(new Chunk(cx,cz),new ChunkPlan(masks,ops))!=null)throw new IllegalArgumentException("duplicate chunk");
  }
  return new CityOperations(plans);
 }
 private static int i(JsonArray a,int i){return a.get(i).getAsBigDecimal().intValueExact();}
 private static void validateRect(WorldManifest m,int cx,int cz,int x0,int z0,int x1,int z1) {
  if(x0<0||x1>15||z0<0||z1>15||x0>x1||z0>z1||
      m.zone(cx*16+x0,cz*16+z0)!=WorldManifest.Zone.CITY||
      m.zone(cx*16+x1,cz*16+z1)!=WorldManifest.Zone.CITY)
      throw new IllegalArgumentException("operation outside central city chunk");
 }
}
