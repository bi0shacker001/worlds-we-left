package com.oniimediaworks.wwlboundary.detached;

import com.google.gson.Gson;
import java.nio.file.*;
import java.util.*;

/** This native scout provides estimated landform constraints only. The exact
 * CARVERS witness for the spawn square is separate; all other native geometry
 * is qualified before a virgin chunk slice is physically published. */
final class CoarseOriginSurvey {
 static void write(VirtualTerrainSource source,Path target,int radius,int step)throws Exception{
  var samples=source.coarseGrid(radius,step);
  Map<String,Object> sourceIdentity=new TreeMap<>();
  sourceIdentity.put("seed",source.identity().seed());
  sourceIdentity.put("dimension",source.identity().dimension());
  sourceIdentity.put("settings_sha256",source.identity().settingsDigest());
  sourceIdentity.put("registry_sha256",source.identity().registryDigest());
  Map<String,Object> doc=new TreeMap<>();
  doc.put("schema_version",1);
  doc.put("world_seed",source.identity().seed());
  doc.put("profile_kind","native-noise-coarse-v1");
  doc.put("step",step);
  doc.put("bounds",new int[]{-radius,radius,-radius,radius});
  doc.put("samples",samples);
  doc.put("source_identity",sourceIdentity);
  Files.writeString(target,new Gson().toJson(doc),StandardOpenOption.CREATE_NEW);
 }
 /** Reuse the very same exact immutable native snapshots for the spawn
  * profile and local preflight, rather than sampling all 16 chunks twice. */
 static void writeSpawn(VirtualTerrainSource source,Path target)throws Exception{
  Map<String,Object> doc=new TreeMap<>(),chunks=new TreeMap<>();
  doc.put("schema_version",1);doc.put("world_seed",source.identity().seed());
  doc.put("profile_kind","exact-spawn-carvers-v1");doc.put("profile_bounds",new int[]{-32,31,-32,31});
  for(int cz=-2;cz<=1;cz++)for(int cx=-2;cx<=1;cx++){
   var evidence=source.chunk(cx,cz);var rows=new ArrayList<List<Object>>();
   var wet=new ArrayList<String>();
   for(int z=0;z<16;z++)for(int x=0;x<16;x++){
    var c=NativeSeedProfile.column(evidence.snapshot(),cx,cz,x,z);
    rows.add(Arrays.asList(c.lx(),c.lz(),c.ground(),c.groundState(),c.top(),c.water(),c.support()));
    wet.add(c.wetState());
   }
   Map<String,Object> item=new TreeMap<>();item.put("columns",rows);item.put("surface_wet_states",wet);item.put("native_sha256",evidence.digest());
   chunks.put(cx+","+cz,item);
  }
  doc.put("chunks",chunks);Files.writeString(target,new Gson().toJson(doc),StandardOpenOption.CREATE_NEW);
 }

}
