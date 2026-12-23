package com.oniimediaworks.firstlightworld;
import java.nio.file.*;
import java.io.IOException;
import java.util.*;
/** Frozen global measured native donor height -> target height, not per-chunk derivation. */
final class ApronPlan{
 record Column(int nativeY,int targetY,double distance){}
 private record Key(int x,int z){
   @Override public int hashCode(){long v=((long)x<<32)|(z&0xffffffffL);v=(v^(v>>>33))*0xff51afd7ed558ccdL;v=(v^(v>>>33))*0xc4ceb9fe1a85ec53L;return (int)(v^(v>>>33));}
 }
 private final Map<Key,Column> columns;
 private final Set<CityOperations.Chunk> chunks;
 private ApronPlan(Map<Key,Column> columns,Set<CityOperations.Chunk> chunks){this.columns=Collections.unmodifiableMap(new HashMap<>(columns));this.chunks=Set.copyOf(chunks);}
 static ApronPlan read(Path path,WorldManifest m,CityOperations ops)throws IOException{
  var root=ShorelineOperations.pinned(path,m.apron().digest());
  int schema=ShorelineOperations.i(root,"schema_version");
  if((schema!=1&&schema!=2)||root.get("world_seed").getAsBigDecimal().longValueExact()!=m.worldSeed()
     ||ShorelineOperations.i(root,"transition_width")!=m.transitionWidth()||!root.get("city_ops_sha256").getAsString().equals(m.cityOperationsDigest())
     ||!root.get("donor_profile_sha256").getAsString().equals(m.apron().profileDigest()))throw new IllegalArgumentException("apron source provenance mismatch");
  ShorelineOperations.requireBounds(root.getAsJsonArray("city_bounds"),m.minX(),m.maxX(),m.minZ(),m.maxZ());
  var shore=root.get("shoreline_chunks_sha256");
  if(m.shoreline()==null?shore==null||!shore.isJsonNull():shore==null||shore.isJsonNull()||!shore.getAsString().equals(m.shoreline().chunksDigest()))throw new IllegalArgumentException("apron shoreline pin mismatch");
  if(schema==2&&m.shoreline()!=null){
   var sh=m.shoreline();ShorelineOperations.requireBounds(root.getAsJsonArray("shoreline_bounds"),sh.minX(),sh.maxX(),sh.minZ(),sh.maxZ());
   if(!root.has("shoreline_resolved_sha256")||!root.get("shoreline_resolved_sha256").getAsString().equals(sh.resolvedDigest()))throw new IllegalArgumentException("apron shoreline resolved pin mismatch");
  }
  if(!root.getAsJsonArray("column_schema").asList().stream().map(e->e.getAsString()).toList().equals(List.of("x","z","native_ground_y","final_ground_y","distance_to_city_anchor")))throw new IllegalArgumentException("apron column schema");
  // Existing exact city-distance raster verifies only approved exterior columns, including protected shoreline.
  var shape=new TransitionMask(m,ops);
  var out=new HashMap<Key,Column>();var chunks=new HashSet<CityOperations.Chunk>();
  if(root.getAsJsonArray("columns").size()>4_000_000)throw new IllegalArgumentException("apron column cap");
  for(var e:root.getAsJsonArray("columns")){var a=e.getAsJsonArray();if(a.size()!=5)throw new IllegalArgumentException("apron column shape");
   int x=ShorelineOperations.i(a,0),z=ShorelineOperations.i(a,1),ny=ShorelineOperations.i(a,2),y=ShorelineOperations.i(a,3);
   double distance=a.get(4).getAsDouble();
   boolean original=shape.eligible(x,z), shoreline=m.shoreline()!=null&&m.shoreline().contains(x,z)&&(m.reserve()==null||!m.reserve().contains(x,z));
   if(ops.ownsColumn(x,z)||(!original&&!shoreline)||!Double.isFinite(distance)||distance<0||distance>2048
      ||ny< -59||ny>311||y< -59||y>311||Math.abs(y-ny)>128||out.put(key(x,z),new Column(ny,y,distance))!=null)
      throw new IllegalArgumentException("invalid/overlapping apron column "+x+","+z);
   chunks.add(new CityOperations.Chunk(Math.floorDiv(x,16),Math.floorDiv(z,16)));
  }
  if(out.isEmpty()&&shape.eligibleCount()>0)throw new IllegalArgumentException("frozen apron unexpectedly empty");
  return new ApronPlan(out,chunks);
 }
 private static Key key(int x,int z){return new Key(x,z);}
 Column get(int x,int z){return columns.get(key(x,z));}
 Set<CityOperations.Chunk> chunks(){return chunks;}
}
