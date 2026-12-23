package com.oniimediaworks.wwlboundary.detached;
import java.util.*;
/** Configured recipe capability evidence. Captured effects are not necessarily
 * admitted for publication; caller must have a separately qualified replay path. */
public record FeatureEffectCertificate(String registryId,String configDigest,Map<String,String> nativeClassPins,
 Set<String> allowedApis,Set<Integer> allowedWriteFlags,Set<String> captureEffects,Set<String> publishableEffects,String ownershipPolicy){
 public FeatureEffectCertificate{
  if(!registryId.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||!configDigest.matches("[0-9a-f]{64}")||ownershipPolicy.isBlank())throw new IllegalArgumentException("invalid effect certificate");
  nativeClassPins=Map.copyOf(nativeClassPins);allowedApis=Set.copyOf(allowedApis);allowedWriteFlags=Set.copyOf(allowedWriteFlags);
  captureEffects=Set.copyOf(captureEffects);publishableEffects=Set.copyOf(publishableEffects);
  if(!captureEffects.containsAll(publishableEffects)||nativeClassPins.isEmpty())throw new IllegalArgumentException("unqualified effects/class pins");
 }
 public boolean admits(Set<String> effects){return publishableEffects.containsAll(effects);}
}
