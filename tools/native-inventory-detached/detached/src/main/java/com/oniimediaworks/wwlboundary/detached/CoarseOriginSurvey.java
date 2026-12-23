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
}
