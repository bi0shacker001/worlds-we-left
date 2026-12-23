package com.oniimediaworks.wwlboundary.registry;
import java.util.*;
/** Reports facts of direct native registration usage, not a generation effects certificate. */
public final class ObservedStages{
 public enum Classification { DIRECT_SINGLE_STAGE,DIRECT_MULTIPLE_STAGES,NO_DIRECT_USAGE_OBSERVED,UNKNOWN_UNKEYED_OR_INCOMPLETE }
 public static Classification classify(Collection<String> stages,boolean incomplete){
  if(incomplete)return Classification.UNKNOWN_UNKEYED_OR_INCOMPLETE;
  int n=new HashSet<>(stages).size();
  return n==0?Classification.NO_DIRECT_USAGE_OBSERVED:n==1?Classification.DIRECT_SINGLE_STAGE:Classification.DIRECT_MULTIPLE_STAGES;
 }
}
