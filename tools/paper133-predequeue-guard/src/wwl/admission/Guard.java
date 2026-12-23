package wwl.admission;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/** Bootstrap-visible, dependency-free admission bridge.
 * Scoped exact world names fail closed until a UUID-bound readiness predicate
 * is registered. Readiness must be a fast, monotonic durable admission lookup;
 * no IO, sleeps, loading chunks, tickets, scheduler mutation, or world calls.
 */
public final class Guard {
 @FunctionalInterface public interface Ready { boolean isDurablyAdmitted(int chunkX,int chunkZ); }
 private record Registration(UUID world,Ready ready){}
 private static volatile Set<String> managed;
 private static volatile boolean hookActive;
 private static final ConcurrentHashMap<String,Registration> registered=new ConcurrentHashMap<>();
 private static final LongAdder denied=new LongAdder(),predicateErrors=new LongAdder();
 private Guard(){}
 public static synchronized void configure() {
  if(managed!=null)throw new IllegalStateException("admission scope already configured");
  String raw=System.getProperty("wwl.admission.managed-worlds");
  if(raw==null||raw.isBlank())throw new IllegalArgumentException("wwl.admission.managed-worlds must name exact managed Bukkit worlds");
  var names=new HashSet<String>();
  for(String name:raw.split(",",-1)){
   if(name.isBlank()||!name.equals(name.trim())||name.equals("*")||!names.add(name)||name.contains("/")||name.contains("\\"))
    throw new IllegalArgumentException("invalid/duplicate managed world name");
  }
  managed=Set.copyOf(names);
 }
 public static AutoCloseable register(String exactWorldName,UUID expectedWorldUuid,Ready readiness){
  if(managed==null||!managed.contains(exactWorldName))throw new IllegalArgumentException("not preconfigured managed world");
  var binding=new Registration(Objects.requireNonNull(expectedWorldUuid),Objects.requireNonNull(readiness));
  if(registered.putIfAbsent(exactWorldName,binding)!=null)throw new IllegalStateException("admission predicate already registered");
  // Unregistration returns managed world to blocked state, never enables fallback.
  return ()->registered.remove(exactWorldName,binding);
 }
 public static boolean canSend(String exactWorldName,UUID actualWorldUuid,int cx,int cz){
  Set<String> scope=managed;
  if(scope==null||exactWorldName==null||actualWorldUuid==null)throw new IllegalStateException("startup admission bridge identity unavailable");
  if(!scope.contains(exactWorldName))return true;
  Registration r=registered.get(exactWorldName);
  if(r==null||!r.world.equals(actualWorldUuid)){denied.increment();return false;}
  try{
   boolean allowed=r.ready.isDurablyAdmitted(cx,cz);
   if(!allowed)denied.increment();
   return allowed;
  }catch(RuntimeException|LinkageError ex){predicateErrors.increment();denied.increment();return false;}
 }
 /** Agent sets only after exact target transformation; adapter should attest before login. */
 public static void markHookActive(){hookActive=true;}
 public static boolean hookActive(){return hookActive;}
 public static long deniedChecks(){return denied.sum();}
 public static long readinessErrors(){return predicateErrors.sum();}
}
