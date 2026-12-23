package com.oniimediaworks.firstlightworld;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/**
 * Read-only, exact pinned plan source. No Paper calls and no world mutation.
 * A slice is the immutable output contract for one requested chunk; callers
 * must establish fresh-world authorization, qualify the donor and all native
 * features, and resolve every block/BE against the runtime registry.
 */
public final class DirectPlan {
 public enum Ownership { CITY, SHORELINE, APRON }
 /** Ground block Y; donorGroundY non-null ONLY for pinned apron. */
 public record Column(Ownership ownership,int groundY,Integer donorGroundY,Double apronDistance){}
 /**
  * Column keys are local z*16+x. Operations use local x/z, absolute Y.
  * Ordered operations run AFTER the terrain stage: surface, basement,
  * aperture. Block entities are delayed until all final states exist.
  * cityBiomeQuarts is a horizontal 16-bit mask (qz*4+qx) for full depth.
  */
 public record Slice(int cx,int cz,Map<Integer,Column> columns,
     List<CityOperations.Op> operations,List<CityOperations.BlockEntitySpec> blockEntities,
     int cityBiomeQuarts,String cityBiome) {
  public Slice {
   columns=Map.copyOf(columns);operations=List.copyOf(operations);blockEntities=List.copyOf(blockEntities);
   if((cityBiomeQuarts&~0xffff)!=0)throw new IllegalArgumentException("quart mask");
  }
  public boolean planned(){return !columns.isEmpty();}
  public Column column(int lx,int lz){
   if(lx<0||lx>15||lz<0||lz>15)throw new IllegalArgumentException("local coordinate");
   return columns.get(lz*16+lx);
  }
 }
 private final WorldManifest manifest;
 private final CityOperations ops;
 private final ApronPlan apron;
 private final Set<CityOperations.Chunk> chunks;
 private DirectPlan(WorldManifest m,CityOperations o,ApronPlan a){
  manifest=m;ops=o;apron=a;
  var keys=new HashSet<>(o.chunks());keys.addAll(a.chunks());chunks=Set.copyOf(keys);
 }
 /** External exact source and aggregate manifest pins, never self-authorized by bundle contents. */
 public static DirectPlan read(Path dir,String sourceSha,String bundleSha)throws IOException{
  exactSmall(dir.resolve("source-manifest.json"),sourceSha);
  exactSmall(dir.resolve("manifest.json"),bundleSha);
  var source=com.google.gson.JsonParser.parseString(Files.readString(dir.resolve("source-manifest.json"))).getAsJsonObject();
  var bundle=com.google.gson.JsonParser.parseString(Files.readString(dir.resolve("manifest.json"))).getAsJsonObject();
  if(source.getAsJsonObject("rules").has("shoreline")||source.getAsJsonObject("rules").has("apron"))throw new IllegalArgumentException("source manifest already augmented");
  var rules=bundle.getAsJsonObject("rules");
  rules.remove("shoreline");rules.remove("apron");
  if(!source.equals(bundle))throw new IllegalArgumentException("aggregate altered source manifest");
  WorldManifest m=WorldManifest.read(dir.resolve("manifest.json"),dir.resolve("city-layout.json"));
  if(m.shoreline()==null||m.apron()==null||!m.cityGenerationPolicy().equals("fresh-test"))
   throw new IllegalArgumentException("not a pinned scratch plan");
  m.lifecycle().requirePaperSafe();
  CityOperations c=CityOperations.read(dir.resolve("city-operations.json"),m);
  ApronPlan a=ApronPlan.read(dir.resolve("apron.json"),m,c);
  if(!com.google.gson.JsonParser.parseString(Files.readString(dir.resolve("apron.json"))).getAsJsonObject().get("manifest_sha256").getAsString().equals(sourceSha))
   throw new IllegalArgumentException("apron source manifest pin mismatch");
  DirectPlan reader=new DirectPlan(m,c,a);
  for(var key:reader.chunks())for(var op:reader.slice(key.x(),key.z()).operations())DirectPalette.require(op.state());
  return reader;
 }
 private static void exactSmall(Path p,String sha)throws IOException{
  if(!sha.matches("[a-f0-9]{64}")||Files.size(p)>1048576||!WorldManifest.sha(Files.readAllBytes(p)).equals(sha))
   throw new IllegalArgumentException("manifest byte pin mismatch: "+p.getFileName());
 }
 public WorldManifest manifest(){return manifest;}
 public Set<CityOperations.Chunk> chunks(){return chunks;}
 public Slice slice(int cx,int cz){
  var city=ops.cityChunk(cx,cz);var shore=ops.shoreChunk(cx,cz);
  var p=ops.chunk(cx,cz);var grades=new HashMap<Integer,Column>();
  add(grades,city,Ownership.CITY);add(grades,shore,Ownership.SHORELINE);
  int quartMask=0;
  if(city!=null){
   BitSet cityOwned=CityOperations.ownedColumns(city);
   for(int i=cityOwned.nextSetBit(0);i>=0;i=cityOwned.nextSetBit(i+1))
    quartMask|=1<<(((i/16)/4)*4+(i%16)/4);
  }
  if(apron.chunks().contains(new CityOperations.Chunk(cx,cz)))for(int z=0;z<16;z++)for(int x=0;x<16;x++){
   var q=apron.get(Math.addExact(Math.multiplyExact(cx,16),x),Math.addExact(Math.multiplyExact(cz,16),z));
   if(q!=null&&grades.put(z*16+x,new Column(Ownership.APRON,q.targetY(),q.nativeY(),q.distance()))!=null)
    throw new IllegalStateException("apron ownership overlap");
  }
  var ordered=new ArrayList<CityOperations.Op>();var bes=List.<CityOperations.BlockEntitySpec>of();
  if(p!=null){ordered.addAll(p.operations());ordered.addAll(p.belowgroundOperations());ordered.addAll(p.surfaceApertureOperations());bes=p.blockEntities();}
  return new Slice(cx,cz,grades,ordered,bes,quartMask,manifest.cityBiome());
 }
 private void add(Map<Integer,Column> out,CityOperations.ChunkPlan p,Ownership owner){
  if(p==null)return;
  var mask=CityOperations.ownedColumns(p);
  for(int i=mask.nextSetBit(0);i>=0;i=mask.nextSetBit(i+1)){
   Integer target=p.gradeColumns().get(i);
   if(target==null)throw new IllegalArgumentException("owned column lacks explicit final grade");
   if(out.put(i,new Column(owner,target,null,null))!=null)throw new IllegalArgumentException("duplicate column ownership");
  }
 }
}
