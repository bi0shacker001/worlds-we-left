package com.oniimediaworks.firstlightworld;
import java.util.*;
/** Pure future chunk-visibility admission contract. Not yet wired to Paper packets. */
final class LazyAdmission {
 enum Mode { FULL, SPAWN_BOOTSTRAP, ON_DEMAND }
 enum State { ABSENT, GENERATING, NATIVE_FULL, FINALIZED, AUDITED, PLAYER_MODIFIED }
 record Evidence(State state,String planDigest,boolean immutableFinalizedOrigin){}
 record Decision(boolean allowVisibility,Set<CityOperations.Chunk> missingNativeHalo,
                 Set<CityOperations.Chunk> missingAuditedVisible,Set<CityOperations.Chunk> uncertainOrigin){
  Decision{missingNativeHalo=Set.copyOf(missingNativeHalo);missingAuditedVisible=Set.copyOf(missingAuditedVisible);uncertainOrigin=Set.copyOf(uncertainOrigin);}
 }
 static Decision check(CityOperations.Chunk center,int viewRadius,int featureHalo,Set<CityOperations.Chunk> planned,
              String planDigest,Map<CityOperations.Chunk,Evidence> evidence){
  if(viewRadius<0||viewRadius>32||featureHalo<0||featureHalo>8||planDigest==null||!planDigest.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("bounded pinned visibility proof required");
  var missingHalo=new HashSet<CityOperations.Chunk>();var missingAudited=new HashSet<CityOperations.Chunk>();var uncertain=new HashSet<CityOperations.Chunk>();
  for(int dx=-viewRadius;dx<=viewRadius;dx++)for(int dz=-viewRadius;dz<=viewRadius;dz++){
   var c=new CityOperations.Chunk(center.x()+dx,center.z()+dz);if(!planned.contains(c))continue;
   var e=evidence.get(c);
   if(e==null||e.state!=State.AUDITED&&e.state!=State.PLAYER_MODIFIED)missingAudited.add(c);
   else if(!e.immutableFinalizedOrigin||!planDigest.equals(e.planDigest))uncertain.add(c);
   // Once an explicitly audited chunk has been exposed/player-modified, do not schedule
   // any further rewrite. Future native neighbor generation must already be safe.
   for(int hx=-featureHalo;hx<=featureHalo;hx++)for(int hz=-featureHalo;hz<=featureHalo;hz++){
    var h=new CityOperations.Chunk(c.x()+hx,c.z()+hz);var he=evidence.get(h);
    if(he==null||he.state==State.ABSENT||he.state==State.GENERATING)missingHalo.add(h);
    else if(he.state==State.PLAYER_MODIFIED&&(!he.immutableFinalizedOrigin||!planDigest.equals(he.planDigest)))uncertain.add(h);
   }
  }
  return new Decision(missingHalo.isEmpty()&&missingAudited.isEmpty()&&uncertain.isEmpty(),missingHalo,missingAudited,uncertain);
 }
 /** Existing Paper population cannot gate actual packets; reject unsupported lazy mode. */
 static void requireCurrentAdapter(Mode mode){
  if(mode!=Mode.FULL)throw new IllegalArgumentException("lazy visibility gate and boundary-first writer not qualified; use full preparation");
 }
}
