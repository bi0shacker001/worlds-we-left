package com.oniimediaworks.wwl.youerprobe;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/** Optional bridge to actual persistent Cycle mod API. No synthetic provider,
 * no external fixture; reflection keeps ordinary WWL surface-only compatible
 * when Cycle is not requested or installed. */
final class YouerCycleBridge {
 private final Class<?> cycle;
 private final Method reserve,lease;
 final String rulesSha;
 private YouerCycleBridge(Class<?> cycle,String rules)throws ReflectiveOperationException{
  this.cycle=cycle;rulesSha=rules;
  reserve=cycle.getMethod("reserveConfiguredStartupProtection",MinecraftServer.class,String.class);
  lease=cycle.getMethod("acquireProtectedChunkLease",ServerLevel.class,String.class);
 }
 static YouerCycleBridge start()throws Exception{
  Path settings=Path.of("wwl-city","planner.json");
  String planRules=Files.exists(settings)?Files.readString(settings):"{}";
  // Identity actual loaded world rules, native generation policy and
  // deterministic site policy. Extent is separate versioned Cycle policy.
  String basis="wwl-runtime41-perimeter\n"+OverworldPolicy.digest+"\n"+planRules;
  for(String key:List.of("site-center-x","site-center-z","survey-width","survey-depth","site-attempts","exact-survey-only"))
   basis+="\n"+key+"="+System.getProperty("wwl.youer."+key,"default");
  String rules=RegistryFingerprint.sha(basis.getBytes(StandardCharsets.UTF_8));
  return new YouerCycleBridge(Class.forName("com.oniimediaworks.worldcycle.WorldCycle"),rules);
 }
 String startup(MinecraftServer server)throws Exception{return (String)invoke(reserve,null,server,rulesSha);}
 int padding(MinecraftServer server)throws Exception{return (int)invoke(cycle.getMethod("startupProtectionPaddingBlocks",MinecraftServer.class,String.class),null,server,rulesSha);}
 String propose(MinecraftServer server,int[] bounds)throws Exception{
  return (String)invoke(cycle.getMethod("proposeStartupProtection",MinecraftServer.class,String.class,int[].class),null,server,rulesSha,bounds);
 }
 String adopt(MinecraftServer server,String digest)throws Exception{
  return (String)invoke(cycle.getMethod("adoptStartupProtection",MinecraftServer.class,String.class,String.class),null,server,rulesSha,digest);
 }
 Lease acquire(ServerLevel level){
  try{return new Lease(invoke(lease,null,level,rulesSha));}
  catch(Exception ex){throw new IllegalStateException("WWL Cycle authority lease refused",ex);}
 }
 private static Object invoke(Method m,Object target,Object... args)throws Exception{
  try{return m.invoke(target,args);}catch(InvocationTargetException e){
   Throwable c=e.getCause();if(c instanceof Exception ex)throw ex;throw new IllegalStateException(c);
  }
 }
 static final class Lease implements AutoCloseable{
  private final AutoCloseable nativeLease;private final Method snapshot;
  Lease(Object actual)throws Exception{nativeLease=(AutoCloseable)actual;snapshot=actual.getClass().getMethod("activeSnapshotJson");}
  String snapshot(){try{return (String)invoke(snapshot,nativeLease);}catch(Exception ex){throw new IllegalStateException(ex);}}
  @Override public void close(){try{nativeLease.close();}catch(Exception ex){throw new IllegalStateException(ex);}}
 }
}
