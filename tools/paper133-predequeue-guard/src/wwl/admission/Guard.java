package wwl.admission;

import java.util.*;
import java.lang.reflect.*;
import java.security.*;
import java.io.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/** Bootstrap-visible, dependency-free admission bridge.
 * Scoped exact world names fail closed until a UUID-bound readiness predicate
 * is registered. Readiness must be a fast, monotonic durable admission lookup;
 * no IO, sleeps, loading chunks, tickets, scheduler mutation, or world calls.
 */
public final class Guard {
 @FunctionalInterface public interface Ready { boolean isDurablyAdmitted(int chunkX,int chunkZ); }
 @FunctionalInterface public interface NativeIntent { boolean qualifies(int chunkX,int chunkZ,Object fullChunk); }
 private record Registration(UUID world,Ready ready,Ready drySample,Ready durable,Ready nativePassThrough,DryNative proof,NativeIntent nativeIntent){}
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
  var binding=new Registration(Objects.requireNonNull(expectedWorldUuid),Objects.requireNonNull(readiness),null,null,null,null,null);
  if(registered.putIfAbsent(exactWorldName,binding)!=null)throw new IllegalStateException("admission predicate already registered");
  // Unregistration returns managed world to blocked state, never enables fallback.
  return ()->registered.remove(exactWorldName,binding);
 }
 /** Exact explicit disposable dry sample scope; prepare reflection/class pins outside native queue. */
 public static AutoCloseable registerDry(String exactWorldName,UUID expectedWorldUuid,Ready readiness,Ready drySample,Ready durable,Ready nativePassThrough,Class<?> levelChunkClass)throws Exception{
  if(managed==null||!managed.contains(exactWorldName))throw new IllegalArgumentException("not preconfigured managed world");
  var proof=new DryNative(levelChunkClass);
  var binding=new Registration(Objects.requireNonNull(expectedWorldUuid),Objects.requireNonNull(readiness),Objects.requireNonNull(drySample),Objects.requireNonNull(durable),Objects.requireNonNull(nativePassThrough),proof,null);
  if(registered.putIfAbsent(exactWorldName,binding)!=null)throw new IllegalStateException("admission predicate already registered");
  return ()->registered.remove(exactWorldName,binding);
 }
 /** Explicit exact native-intent authority, separate from unmanaged passthrough.
  * The callback must match actual FULL block/biome and ordered mark source pins.
  * DryNative still rejects pending block entities, upgrade work and fixer queue.
  */
 public static AutoCloseable registerNativeIntents(String exactWorldName,UUID expectedWorldUuid,Ready readiness,Ready managed,Ready durable,Ready nativePassThrough,Class<?> levelChunkClass,NativeIntent intent)throws Exception{
  if(managedWorldAbsent(exactWorldName))throw new IllegalArgumentException("not preconfigured managed world");
  var proof=new DryNative(levelChunkClass);
  var binding=new Registration(Objects.requireNonNull(expectedWorldUuid),Objects.requireNonNull(readiness),Objects.requireNonNull(managed),Objects.requireNonNull(durable),Objects.requireNonNull(nativePassThrough),proof,Objects.requireNonNull(intent));
  if(registered.putIfAbsent(exactWorldName,binding)!=null)throw new IllegalStateException("admission predicate already registered");
  return ()->registered.remove(exactWorldName,binding);
 }
 private static boolean managedWorldAbsent(String name){return managed==null||!managed.contains(name);}
 /** Called only before native postProcessGeneration, not instead of it. */
 public static boolean canPostprocess(String exactWorldName,UUID actualWorldUuid,int cx,int cz,Object chunk){
  Set<String> scope=managed;
  if(scope==null||exactWorldName==null||actualWorldUuid==null)throw new IllegalStateException("startup admission bridge identity unavailable");
  if(!scope.contains(exactWorldName))return true;
  Registration r=registered.get(exactWorldName);
  if(r==null||!r.world.equals(actualWorldUuid)||r.drySample==null||r.proof==null){denied.increment();return false;}
  try{
   // A durable receipt published before required postprocessing is invalid;
   // do not conceal this ordering error by running postprocess afterwards.
   boolean target=r.drySample.isDurablyAdmitted(cx,cz);
   boolean allowed=target?!r.durable.isDurablyAdmitted(cx,cz)&&(r.proof.empty(chunk,cx,cz)||(r.nativeIntent!=null&&r.proof.metadataEmpty(chunk,cx,cz,false)&&r.nativeIntent.qualifies(cx,cz,chunk))):r.nativePassThrough.isDurablyAdmitted(cx,cz);
   if(!allowed)denied.increment();
   return allowed;
  }catch(ReflectiveOperationException|RuntimeException|LinkageError ex){predicateErrors.increment();denied.increment();return false;}
 }
 /** Native read-only emptiness evidence, not a metadata writer or fixup executor.
  * Resolve reflection once at trusted bootstrap registration, no classfile IO
  * or reflection lookup in the send queue hot path. */
 private static final class DryNative{
  private final Class<?> chunkClass,upgradeClass,leavesClass;
  private final Method getPos,getMarks,getUpgrade,isUpgradeEmpty;
  private final Field pending,posX,posZ,neighborBlock,neighborFluid,fixerSet,leavesField,queue;
  DryNative(Class<?> chunk)throws Exception{
   chunkClass=chunk;
   requirePin(chunk,"net.minecraft.world.level.chunk.LevelChunk","db5f752d2665bf1ba762e0d6b903aa03c1f0290acf1e6c5ea7b0b70e7dde4eec");
   ClassLoader l=chunk.getClassLoader();
   Class<?> access=Class.forName("net.minecraft.world.level.chunk.ChunkAccess",false,l);
   requirePin(access,access.getName(),"9e4dd04a79afe1a69344fdd46c2579f0e1b86c59b1d6c0c248d473eaf6a3387e");
   upgradeClass=Class.forName("net.minecraft.world.level.chunk.UpgradeData",false,l);
   requirePin(upgradeClass,upgradeClass.getName(),"9293dc81bd2db3c23575aae6424c39b67f785cd64726b277bb1083262131a200");
   Class<?> fixers=Class.forName(upgradeClass.getName()+"$BlockFixers",false,l);
   requirePin(fixers,fixers.getName(),"a8b3fb81973ac59642a7e73a47f1c29ee52aa59edc90db4977d9db5cc3b6b64c");
   leavesClass=Class.forName(fixers.getName()+"$4",false,l);
   requirePin(leavesClass,leavesClass.getName(),"343a28a9d84c3102e1c0d4cb9c55bdecec7934da38e6736185462762c9724aab");
   Class<?> fixerInterface=Class.forName(upgradeClass.getName()+"$BlockFixer",false,l);
   requirePin(fixerInterface,fixerInterface.getName(),"5f16b9010c607630c2883edaf28d77dc23b9b9b99f4c4b8f929d634e3e1919b8");
   getPos=chunk.getMethod("getPos");posX=getPos.getReturnType().getField("x");posZ=getPos.getReturnType().getField("z");
   getMarks=access.getMethod("getPostProcessing");getUpgrade=access.getMethod("getUpgradeData");isUpgradeEmpty=upgradeClass.getMethod("isEmpty");
   pending=field(access,"pendingBlockEntities");neighborBlock=field(upgradeClass,"neighborBlockTicks");neighborFluid=field(upgradeClass,"neighborFluidTicks");fixerSet=field(upgradeClass,"CHUNKY_FIXERS");leavesField=field(fixers,"LEAVES");queue=field(leavesClass,"queue");
  }
  static Field field(Class<?> c,String name)throws ReflectiveOperationException{Field f=c.getDeclaredField(name);f.setAccessible(true);return f;}
  static void requirePin(Class<?> c,String expectedName,String expectedSha)throws Exception{
   if(!c.getName().equals(expectedName))throw new IllegalArgumentException("unexpected native class");
   // Resource hashes are exact jar evidence, not attestation of arbitrary
   // competing runtime transformers; those must be excluded by scratch gate.
   try(InputStream in=c.getResourceAsStream("/"+expectedName.replace('.','/')+".class")){
    if(in==null)throw new IllegalArgumentException("native class bytes unavailable");
    String h=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(in.readAllBytes()));
    if(!h.equals(expectedSha))throw new IllegalArgumentException("unqualified native class "+expectedName);
   }
  }
  boolean empty(Object chunk,int cx,int cz)throws ReflectiveOperationException{return metadataEmpty(chunk,cx,cz,true);}
  boolean metadataEmpty(Object chunk,int cx,int cz,boolean requireEmptyMarks)throws ReflectiveOperationException{
   if(chunk==null||chunk.getClass()!=chunkClass)return false;
   Object pos=getPos.invoke(chunk);if(posX.getInt(pos)!=cx||posZ.getInt(pos)!=cz)return false;
   Object marks=getMarks.invoke(chunk);if(!(marks instanceof Object[] sections))return false;
   for(Object section:sections)if(section!=null&&(!(section instanceof Collection<?> c)||(requireEmptyMarks&&!c.isEmpty())))return false;
   if(!(pending.get(chunk) instanceof Map<?,?> p)||!p.isEmpty())return false;
   Object upgrade=getUpgrade.invoke(chunk);
   if(upgrade==null||upgrade.getClass()!=upgradeClass||!Boolean.TRUE.equals(isUpgradeEmpty.invoke(upgrade)))return false;
   if(!(neighborBlock.get(upgrade) instanceof Collection<?> b)||!b.isEmpty()||!(neighborFluid.get(upgrade) instanceof Collection<?> f)||!f.isEmpty())return false;
   Object leaves=leavesField.get(null);
   if(leaves==null||leaves.getClass()!=leavesClass||!(fixerSet.get(null) instanceof Set<?> fixers)||fixers.size()!=1||!fixers.contains(leaves))return false;
   Object threadLocal=queue.get(leaves);if(!(threadLocal instanceof ThreadLocal<?> t))return false;
   // Native caller already checks exact tick thread. Reading ThreadLocal
   // can initialize an empty list, never runs a fixer or alters world state.
   Object value=t.get();if(!(value instanceof List<?> list))return false;
   for(Object o:list)if(!(o instanceof Set<?> q)||!q.isEmpty())return false;
   return true;
  }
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
