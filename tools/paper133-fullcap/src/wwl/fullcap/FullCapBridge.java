package wwl.fullcap;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.LongPredicate;
/** Bootstrap-visible proof bridge. Source only. Trusted scratch authority, not a receipt verifier. */
public final class FullCapBridge {
 private record Scope(LongPredicate managed,LongPredicate verifiedDurableReceipt){}
 private static final Map<Object,Scope> SCOPES=Collections.synchronizedMap(new IdentityHashMap<>());
 private static volatile boolean hookActive;
 public static void markHookActive(){hookActive=true;}
 public static boolean hookActive(){return hookActive;}
 private static final String OWNER="ca.spottedleaf.moonrise.patches.chunk_system.scheduling.NewChunkHolder";
 public static long key(int x,int z){return (x&0xffffffffL)|((long)z<<32);}
 /** Must happen before any managed FULL/ticking request. Adapter supplies exact durable ledger authority. */
 public static void arm(Object alreadyLoadedNativeWorld,LongPredicate managed,LongPredicate durableReceipt){
  if(!hookActive)throw new IllegalStateException("exact native cap hook inactive");
  Objects.requireNonNull(alreadyLoadedNativeWorld);Objects.requireNonNull(managed);Objects.requireNonNull(durableReceipt);
  synchronized(SCOPES){if(SCOPES.containsKey(alreadyLoadedNativeWorld))throw new IllegalStateException("scope already armed");SCOPES.put(alreadyLoadedNativeWorld,new Scope(managed,durableReceipt));}
 }
 public static String capName(String desired,boolean managed,boolean receipt){
  if(!Set.of("INACCESSIBLE","FULL","BLOCK_TICKING","ENTITY_TICKING").contains(desired))throw new IllegalArgumentException("unknown native full status");
  return managed&&!receipt&&(desired.equals("BLOCK_TICKING")||desired.equals("ENTITY_TICKING"))?"FULL":desired;
 }
 static Object read(Object instance,String field)throws ReflectiveOperationException{return instance.getClass().getField(field).get(instance);}
 static Object invoke(Method m,Object instance,Object... args)throws ReflectiveOperationException{
  try{return m.invoke(instance,args);}catch(InvocationTargetException ex){throw new IllegalStateException("native status call failed closed",ex.getCause());}
 }
 public static String nativeReadiness(Object world,int x,int z){
  try{
   Object scheduler=invoke(world.getClass().getMethod("moonrise$getChunkTaskScheduler"),world);
   Object manager=read(scheduler,"chunkHolderManager");
   Object holder=invoke(manager.getClass().getMethod("getChunkHolder",int.class,int.class),manager,x,z);
   if(holder==null)return "missing";
   return "full="+invoke(holder.getClass().getMethod("isFullChunkReady"),holder)+" block="+invoke(holder.getClass().getMethod("isTickingReady"),holder)+" entity="+invoke(holder.getClass().getMethod("isEntityTickingReady"),holder);
  }catch(ReflectiveOperationException ex){throw new IllegalStateException("native readiness unavailable",ex);}
 }
 static boolean receipt(Scope scope,long key){try{return scope.verifiedDurableReceipt().test(key);}catch(RuntimeException ex){return false;}}
 /** Called before vanilla compares/stores pendingFullChunkStatus. Preserve original request when unmanaged. */
 @SuppressWarnings({"rawtypes","unchecked"})
 public static Object cap(Object holder,Object desired){
  try{
   if(!holder.getClass().getName().equals(OWNER)||!(desired instanceof Enum<?> status)||!status.getDeclaringClass().getName().equals("net.minecraft.server.level.FullChunkStatus"))throw new IllegalStateException("unexpected native types");
   Object world=read(holder,"world");Scope s=SCOPES.get(world);if(s==null)return desired;
   long k=key((int)read(holder,"chunkX"),(int)read(holder,"chunkZ"));boolean managed,proved=false;
   try{managed=s.managed().test(k);proved=managed&&receipt(s,k);}catch(RuntimeException ex){managed=true;proved=false;}
   String name=capName(status.name(),managed,proved);
   return name.equals(status.name())?desired:Enum.valueOf((Class)status.getDeclaringClass(),name);
  }catch(ReflectiveOperationException ex){throw new IllegalStateException("native cap unavailable; no unchecked promotion",ex);}
 }
 /**
  * Candidate explicit recomputation: only the native tick thread, native scheduling
  * lock, no ticket mutation, no handleFullStatusChange call; manager queues it.
  * Requires independent verified receipt and native runtime qualification before use.
  * No local build/run performed. The inexact/failed route leaves the chunk capped.
  */
 public static boolean refreshAfterReceipt(Object world,int x,int z){
  Scope s=SCOPES.get(world);long k=key(x,z);
  if(s==null||!s.managed().test(k)||!receipt(s,k))throw new IllegalStateException("no verified managed durable receipt");
  try{
   ClassLoader loader=world.getClass().getClassLoader();
   Class<?> thread=Class.forName("ca.spottedleaf.moonrise.common.util.TickThread",false,loader);
   if(!(boolean)invoke(thread.getMethod("isTickThread"),null))throw new IllegalStateException("native tick thread required");
   Object scheduler=invoke(world.getClass().getMethod("moonrise$getChunkTaskScheduler"),world);
   Object manager=read(scheduler,"chunkHolderManager"),lock=read(scheduler,"schedulingLockArea");
   Method get=manager.getClass().getMethod("getChunkHolder",int.class,int.class);
   Method lockAt=lock.getClass().getMethod("lock",int.class,int.class,int.class);
   // Match scheduler's native onFullChunkLoadChange radius-two lock.
   Object token=invoke(lockAt,lock,x,z,2);
   Object holder=null;boolean changed=false;
   try{
    holder=invoke(get,manager,x,z);
    if(holder==null)return false; // no force-load, later request recomputes naturally
    if(!holder.getClass().getName().equals(OWNER)||!receipt(s,k))throw new IllegalStateException("receipt or native holder drift");
    Method refresh=holder.getClass().getDeclaredMethod("updatePendingStatus");refresh.setAccessible(true);
    changed=(boolean)invoke(refresh,holder);
   }finally{
    Method unlock=lock.getClass().getMethod("unlock",token.getClass());invoke(unlock,lock,token);
   }
   if(changed){
    Method add=manager.getClass().getDeclaredMethod("addChangedStatuses",List.class);add.setAccessible(true);invoke(add,manager,List.of(holder));
   }
   return changed;
  }catch(ReflectiveOperationException ex){throw new IllegalStateException("native refresh unqualified; no direct promotion",ex);}
 }
}
