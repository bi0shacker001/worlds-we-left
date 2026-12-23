package com.oniimediaworks.wwlboundary.detached;

import com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.Pos;
import com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.Candidate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.ticks.*;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.block.data.CraftBlockData;
import java.lang.reflect.Field;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;

/** Native Paper133 exact leaf scheduling normalization and detached queue proof.
 * No physical chunk changes, no tick execution, no publication authorization. */
public final class LeafTickReplay {
 private static final Map<String,String> PINS=Map.ofEntries(
  Map.entry("net/minecraft/world/level/LevelAccessor.class","4d92d703817d03c3b8bf2d6684c41c1b2c6bd2a0a784ebadbdea0f733d06b2bb"),
  Map.entry("net/minecraft/server/level/WorldGenRegion.class","541faf0feb9694ff88af78f014e1364633b8c794db0d818bf3b480766fc7a663"),
  Map.entry("net/minecraft/world/ticks/WorldGenTickAccess.class","000abb1b36dc039d3e0333ff32e5d538e377bac89fad3865526c73cdb414f6a3"),
  Map.entry("net/minecraft/world/ticks/ProtoChunkTicks.class","4adf984392b7a65d097db9c9e9ae2645d5e81cf2eb0e2981365de2ee9d97440f"),
  Map.entry("net/minecraft/world/ticks/LevelChunkTicks.class","20b61dc9ebe9699c1c658b4cad8bc93cb619b5059f400dcbcab54d48827a35ee"),
  Map.entry("net/minecraft/world/ticks/SavedTick.class","160233735048c2a42c48484e0714bd8fd2b593c6b84972d0824f39715c118fce"),
  Map.entry("net/minecraft/world/ticks/SavedTick$1.class","a0d6b9747727b66f3e9d39cdb02171f5d1972c891114013ac38ffdead9dced0d"),
  Map.entry("net/minecraft/world/ticks/ScheduledTick.class","358baa2a5564dcb8fb86ce0ef64a334bfa0941d93d35a81ca7fc5639a7b42c80"),
  Map.entry("net/minecraft/world/ticks/ScheduledTick$1.class","798e5adaa3801d62389a48134f6dd2203559c68e54d15bed4c3dd9793ffef1ae"),
  Map.entry("net/minecraft/world/ticks/TickPriority.class","5e4243d778ee74b1f73e2f70ad3ecaa90c5d436850aebed0b585623c9646e1e3"),
  Map.entry("net/minecraft/world/level/chunk/ProtoChunk.class","8e6279342be74dc53ce4871ded32cf4995033d840bb77a70f7a702e305fc18b3"),
  Map.entry("net/minecraft/world/level/chunk/LevelChunk.class","db5f752d2665bf1ba762e0d6b903aa03c1f0290acf1e6c5ea7b0b70e7dde4eec"),
  Map.entry("net/minecraft/server/level/ServerLevel.class","762c7eb482ae81616d885c73c4dbec64c2b735553101865e93eb39ac6046bd5b"));
 public record Saved(Pos pos,String block,int delay,String priority){}
 public record Partition(int cx,int cz,List<Saved> saved,int attempted,String digest){
  public Partition{saved=List.copyOf(saved);}
 }
 private final Field pending;
 public LeafTickReplay(){
  for(var pin:PINS.entrySet())try(InputStream in=NoiseBasedChunkGenerator.class.getClassLoader().getResourceAsStream(pin.getKey())){
   if(in==null||!RegistryFingerprint.sha(in.readAllBytes()).equals(pin.getValue()))throw new IllegalArgumentException("native tick class drift "+pin.getKey());
  }catch(java.io.IOException ex){throw new IllegalStateException(ex);}
  try{pending=LevelChunkTicks.class.getDeclaredField("pendingTicks");pending.setAccessible(true);}
  catch(ReflectiveOperationException ex){throw new IllegalStateException("native pending queue inaccessible",ex);}
 }
 private static String sha(String s){return RegistryFingerprint.sha(s.getBytes(StandardCharsets.UTF_8));}
 static boolean in(Pos p,int cx,int cz){return Math.floorDiv(p.x(),16)==cx&&Math.floorDiv(p.z(),16)==cz;}
 private static BlockPos nativePos(Pos p){return new BlockPos(p.x(),p.y(),p.z());}
 private static Pos portable(BlockPos p){return new Pos(p.getX(),p.getY(),p.getZ());}
 private static String digest(int cx,int cz,List<Saved> entries){
  return sha("paper133-native-pending-leaf-ticks/v1:"+cx+","+cz+":"+entries);
 }
 /** Native ProtoChunkTicks drops relative delay, preserves first per position+type
  * insertion priority/order. Preserve raw call digest separately in feature plan. */
 public Partition normalize(int cx,int cz,List<VirtualSpruceTransaction.TickIntent> calls,Candidate confirmed){
  if(calls.size()>8192)throw new IllegalArgumentException("bounded tick call count");
  Map<Pos,Saved> unique=new LinkedHashMap<>();int attempted=0;
  for(var call:calls){
   Pos p=call.pos();String finalState=confirmed.footprint().get(p);
   if(!call.block().equals("minecraft:spruce_leaves")||call.delay()!=1||finalState==null||!finalState.startsWith("minecraft:spruce_leaves[")||p.y()< -64||p.y()>319)
    throw new IllegalArgumentException("unqualified native leaf effect");
   if(!in(p,cx,cz))continue;
   attempted++;
   unique.putIfAbsent(p,new Saved(p,call.block(),0,"NORMAL"));
  }
  List<Saved> data=List.copyOf(unique.values());
  return new Partition(cx,cz,data,attempted,digest(cx,cz,data));
 }
 private List<Saved> normalizeNative(List<?> values,int cx,int cz){
  List<Saved> out=new ArrayList<>();Set<Pos> seen=new HashSet<>();
  for(Object o:values){
   if(!(o instanceof SavedTick<?> s)||s.type()!=Blocks.SPRUCE_LEAVES||s.delay()!=0||s.priority()!=TickPriority.NORMAL)
    throw new IllegalStateException("foreign native saved tick");
   Pos p=portable(s.pos());
   if(!in(p,cx,cz)||!seen.add(p))throw new IllegalStateException("foreign/duplicate native position");
   out.add(new Saved(p,"minecraft:spruce_leaves",0,"NORMAL"));
  }
  return List.copyOf(out);
 }
 /** Before FULL receipt: do not call save() (it mutates native lastSaved).
  * FULL-only capped chunk must still have identical pending list and no active
  * scheduled queue. Count includes pending; getAll enumerates active queue only.
  * This verifier itself never unpacks or dispatches any tick. */
 public String verifyPending(LevelChunkTicks<?> ticks,Partition expected){
  try{
   Object value=pending.get(ticks);
   List<?> list=value==null?List.of():(List<?>)value;
   List<Saved> actual=normalizeNative(list,expected.cx(),expected.cz());
   if(!actual.equals(expected.saved())||ticks.count()!=actual.size()||ticks.getAll().findAny().isPresent())
    throw new IllegalStateException("native pending tick retention/order mismatch");
   return digest(expected.cx(),expected.cz(),actual);
  }catch(IllegalAccessException e){throw new IllegalStateException("pending queue read unavailable",e);}
 }
 /** Compose exact FULL block/quart/BE semantic digest with exact retained tick
  * evidence; ledger remains unchanged but expected semantics no longer omit ticks. */
 public static String receiptDigest(String semanticHash,String tickHash){
  if(!semanticHash.matches("[0-9a-f]{64}")||!tickHash.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("digest identity");
  return sha("wwl-full-semantic-plus-pending-leaf-ticks/v1:"+semanticHash+":"+tickHash);
 }

 /** Scratch physical target only: caller has independently PREPARED this exact
  * virgin owner and validated its complete block/biome/carving phases. No
  * direct Level scheduler call; native ProtoChunkTicks keeps effects pending. */
 void stageOwnedProto(ProtoChunk proto,Partition expected,Candidate feature,List<VirtualSpruceTransaction.TickIntent> calls){
  if(proto.getPos().x!=expected.cx()||proto.getPos().z!=expected.cz()||proto.getBlockTicks().count()!=0||proto.getFluidTicks().count()!=0||
     !normalize(expected.cx(),expected.cz(),calls,feature).equals(expected))throw new IllegalArgumentException("unqualified physical pending queue preimage");
  // Validate every destination before staging the first physical intent.
  for(var call:calls){
   if(!in(call.pos(),expected.cx(),expected.cz()))continue;
   BlockPos pos=nativePos(call.pos());
   String actual=CraftBlockData.fromData(proto.getBlockState(pos)).getAsString();
   if(!Objects.equals(actual,feature.footprint().get(call.pos()))||!proto.getBlockState(pos).is(Blocks.SPRUCE_LEAVES))
    throw new IllegalArgumentException("pending physical leaf state differs plan");
  }
  long order=0,gameTime=0L; // native ProtoChunkTicks discards both; exact class pinned.
  for(var call:calls){
   long sub=order++;
   if(!in(call.pos(),expected.cx(),expected.cz()))continue;
   proto.getBlockTicks().schedule(new ScheduledTick<Block>(Blocks.SPRUCE_LEAVES,nativePos(call.pos()),gameTime+call.delay(),TickPriority.NORMAL,sub));
  }
  if(!(proto.getBlockTicks() instanceof ProtoChunkTicks<?> container)||!normalizeNative(container.scheduledTicks(),expected.cx(),expected.cz()).equals(expected.saved())||
     container.count()!=expected.saved().size())throw new IllegalStateException("native physical pending tick normalization mismatch");
 }
 /** Detached object only; reproduce exact native schedule(), proto promotion
  * queue conversion, pre-release pending retention, isolated queue unpack/order.
  * No real LevelChunk, no holder, no native tick execution. */
 void proveDetached(DetachedTerrain sampler,Candidate feature,List<VirtualSpruceTransaction.TickIntent> calls,Consumer<String> log){
  if(calls.isEmpty())throw new IllegalArgumentException("need actual native leaf tick evidence");
  Set<Long> owners=new TreeSet<>();for(var c:calls){Pos p=c.pos();owners.add(((long)Math.floorDiv(p.x(),16)<<32)|(Math.floorDiv(p.z(),16)&0xffffffffL));}
  if(owners.size()!=2)throw new IllegalArgumentException("need exact two-owner native tick footprint");
  for(long owner:owners){
   int cx=(int)(owner>>32),cz=(int)owner;
   Partition expected=normalize(cx,cz,calls,feature);
   // This factory returns a newly allocated detached ProtoChunk (no Level).
   ProtoChunk proto=sampler.emptyProtoForTickProof(cx,cz);
   for(var e:feature.footprint().entrySet())if(in(e.getKey(),cx,cz)){
    var data=(CraftBlockData)Bukkit.createBlockData(e.getValue());
    if(data.getState().hasBlockEntity()||!data.getAsString().equals(e.getValue()))throw new IllegalArgumentException("invalid feature preimage");
    proto.setBlockState(nativePos(e.getKey()),data.getState(),false);
   }
   long order=0,nativeGameTime=123456L;
   // Replay original call sequence, including duplicates, through native ProtoChunkTicks.schedule.
   // Native world gen constructs NORMAL/gameTime+delay/subTick; ProtoChunkTicks normalization
   // intentionally saves delay 0 and discards absolute/subtick values.
   for(var call:calls){
    long sub=order++;
    if(!in(call.pos(),cx,cz))continue;
    if(!proto.getBlockState(nativePos(call.pos())).is(Blocks.SPRUCE_LEAVES))throw new IllegalStateException("tick target not exact leaf");
    proto.getBlockTicks().schedule(new ScheduledTick<Block>(Blocks.SPRUCE_LEAVES,nativePos(call.pos()),nativeGameTime+call.delay(),TickPriority.NORMAL,sub));
   }
   if(!(proto.getBlockTicks() instanceof ProtoChunkTicks<?> p))throw new IllegalStateException("not proto queue");
   if(!normalizeNative(p.scheduledTicks(),cx,cz).equals(expected.saved())||p.count()!=expected.saved().size())
    throw new IllegalStateException("native ProtoChunkTicks normalization mismatch");
   // This is the actual method called by LevelChunk(proto) constructor.
   LevelChunkTicks<Block> detachedFull=proto.unpackBlockTicks();
   if(!verifyPending(detachedFull,expected).equals(expected.digest()))throw new IllegalStateException("FULL pending digest mismatch");
   log.accept("WWL LEAF QUEUE PENDING "+cx+","+cz+" attempted="+expected.attempted()+" unique="+expected.saved().size()+" digest="+expected.digest()+" active=0");
   long release=654321L;
   // Explicitly isolated detached queue transition, not live ticking: assigns
   // relative trigger tick and negative subtick order as ServerLevel.startTickingChunk does.
   detachedFull.unpack(release);
   if(detachedFull.count()!=expected.saved().size()||detachedFull.getAll().count()!=expected.saved().size())
    throw new IllegalStateException("native unpack queue size mismatch");
   for(int i=0;i<expected.saved().size();i++){
    ScheduledTick<Block> actual=detachedFull.poll();Saved want=expected.saved().get(i);
    if(actual==null||actual.type()!=Blocks.SPRUCE_LEAVES||!portable(actual.pos()).equals(want.pos())||
       actual.triggerTick()!=release||actual.priority()!=TickPriority.NORMAL||actual.subTickOrder()!=i-expected.saved().size())
     throw new IllegalStateException("native release delay or ordering mismatch");
   }
   if(detachedFull.count()!=0)throw new IllegalStateException("detached queue did not drain");
   log.accept("WWL LEAF QUEUE RELEASE "+cx+","+cz+" native-unpack=exact order=exact no tick function invoked");
  }
  log.accept("WWL LEAF QUEUE ROUNDTRIP PASS nativeProtoToPendingToActive owners=2 publicationStillQuarantined=true");
 }
}
