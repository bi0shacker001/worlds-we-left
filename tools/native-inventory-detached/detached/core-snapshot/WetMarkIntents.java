package com.oniimediaworks.wwlboundary.detached;
import java.util.*;
/**
 * Read-only, loader-neutral postprocess intent classifier. Not a fluid
 * simulator, no world authority, no native admission, no mark clearing.
 */
public final class WetMarkIntents {
 public record Pos(int x,int y,int z){
  public Pos add(int dx,int dy,int dz){return new Pos(Math.addExact(x,dx),Math.addExact(y,dy),Math.addExact(z,dz));}
 }
 public enum Ownership { NEW_PLAN_UNPUBLISHED, OLD_IMMUTABLE, OTHER_UNPUBLISHED, UNKNOWN }
 /** Captured actual BlockState + FluidState facts from immutable detached evidence.
  * Native class identity must be collected, not inferred from name substrings. */
 public record Cell(String blockState,String blockClass,String fluidId,boolean fluidEmpty,boolean fluidSource,int fluidAmount,
                    boolean liquidBlock,boolean blockEntity,Ownership ownership){}
 public interface Evidence{Cell at(Pos p);}
 public record PackedMark(int sectionY,int packedOffset){
  public PackedMark{if(packedOffset<0||packedOffset>0xfff)throw new IllegalArgumentException("noncanonical packed offset");}
  public Pos decode(int cx,int cz){
   return new Pos(Math.addExact(Math.multiplyExact(cx,16),packedOffset&15),
     Math.addExact(Math.multiplyExact(sectionY,16),(packedOffset>>>4)&15),
     Math.addExact(Math.multiplyExact(cz,16),(packedOffset>>>8)&15));
  }
 }
 public enum Kind{
  SEALED_SOURCE_WATER_NOOP_CANDIDATE, STATIONARY_SOURCE_WATER_NOOP_CANDIDATE, WATER_SOURCE_OPEN_OR_UNKNOWN_REACH,
  WATER_FLOWING, LAVA, WATERLOGGED_OR_COMBINED_SHAPE, DRY_SHAPE,
  UNCLASSIFIED_FLUID, UNKNOWN_PREIMAGE, IMMUTABLE_OR_UNOWNED_MARK,
  DUPLICATE_NATIVE_MARK
 }
 public record Intent(int ordinal,PackedMark packed,Pos pos,Cell source,Kind kind,
                      boolean fluidInvocation,boolean shapeInvocation,boolean nativeWriteAuthorized){}
 public record Plan(List<Intent> marks,Map<Kind,Integer> counts,boolean nativeWriteAuthorized){
  public Plan{marks=List.copyOf(marks);counts=Map.copyOf(counts);if(nativeWriteAuthorized)throw new IllegalArgumentException("read-only intent classifier");}
 }
 private static final String LIQUID="net.minecraft.world.level.block.LiquidBlock";
 private static final String SOLID="net.minecraft.world.level.block.Block";
 private static final Set<String> QUALIFIED_CANDIDATE_SOLID=Set.of("minecraft:stone","minecraft:bedrock","minecraft:deepslate[axis=x]","minecraft:deepslate[axis=y]","minecraft:deepslate[axis=z]");
 /** A narrow fixture candidate, NOT a native no-op certificate.
  * Radius-two exact stone/bedrock/deepslate shell; no unknown context.
  * Intentionally excludes naturally open streams, mixed liquids, waterlogged blocks,
  * saplings, beds, fences, torches, farmland, aquatic plants etc.
  */
 static boolean sealedFixture(Pos p,Evidence e){
  for(int dz=-2;dz<=2;dz++)for(int dy=-2;dy<=2;dy++)for(int dx=-2;dx<=2;dx++){
   if(dx==0&&dy==0&&dz==0)continue;
   Cell n=e.at(p.add(dx,dy,dz));if(n==null||n.ownership()==null||n.ownership()==Ownership.UNKNOWN||n.blockState()==null||n.blockClass()==null||n.blockEntity()||!n.fluidEmpty()||n.liquidBlock()||
      !QUALIFIED_CANDIDATE_SOLID.contains(n.blockState())||
      !(SOLID.equals(n.blockClass())||"net.minecraft.world.level.block.RotatedPillarBlock".equals(n.blockClass())))return false;
  }
  return true;
 }
 private static boolean sourceWater(Cell n){
  return n!=null&&"minecraft:water[level=0]".equals(n.blockState())&&LIQUID.equals(n.blockClass())&&
   "minecraft:water".equals(n.fluidId())&&!n.fluidEmpty()&&n.fluidSource()&&n.fluidAmount()==8&&n.liquidBlock()&&!n.blockEntity();
 }
 private static boolean inert(Cell n){
  return n!=null&&n.blockState()!=null&&n.fluidEmpty()&&!n.liquidBlock()&&!n.blockEntity()&&
   QUALIFIED_CANDIDATE_SOLID.contains(n.blockState())&&
   (SOLID.equals(n.blockClass())||"net.minecraft.world.level.block.RotatedPillarBlock".equals(n.blockClass()));
 }
 static boolean stationaryFixture(Pos p,Evidence e){
  for(int dz=-2;dz<=2;dz++)for(int dy=-2;dy<=2;dy++)for(int dx=-2;dx<=2;dx++){
   if(dx==0&&dy==0&&dz==0)continue;
   Cell n=e.at(p.add(dx,dy,dz));if(n==null||n.ownership()==null||n.ownership()==Ownership.UNKNOWN)return false;
   boolean airAbove=dy>0&&"minecraft:air".equals(n.blockState())&&"net.minecraft.world.level.block.AirBlock".equals(n.blockClass())&&n.fluidEmpty()&&!n.liquidBlock()&&!n.blockEntity();
   if(!sourceWater(n)&&!inert(n)&&!airAbove)return false;
  }
  return true;
 }
 public static Plan classify(int cx,int cz,List<PackedMark> nativeOrder,Evidence evidence){
  Objects.requireNonNull(evidence);if(nativeOrder.size()>98304)throw new IllegalArgumentException("bounded mark count");
  var out=new ArrayList<Intent>();var counts=new EnumMap<Kind,Integer>(Kind.class);var seen=new HashSet<Pos>();
  int prevSection=Integer.MIN_VALUE;
  for(int i=0;i<nativeOrder.size();i++){
   var raw=nativeOrder.get(i);if(raw.sectionY()<prevSection)throw new IllegalArgumentException("not native section/list order");prevSection=raw.sectionY();
   Pos p=raw.decode(cx,cz);Cell c=evidence.at(p);Kind kind;
   boolean fluid=c!=null&&!c.fluidEmpty(),shape=c!=null&&!c.liquidBlock();
   if(!seen.add(p))kind=Kind.DUPLICATE_NATIVE_MARK;
   else if(c==null||c.blockState()==null||c.blockClass()==null||c.fluidId()==null||c.ownership()==null||c.ownership()==Ownership.UNKNOWN)kind=Kind.UNKNOWN_PREIMAGE;
   else if(c.ownership()!=Ownership.NEW_PLAN_UNPUBLISHED)kind=Kind.IMMUTABLE_OR_UNOWNED_MARK;
   else if(fluid&&shape)kind=Kind.WATERLOGGED_OR_COMBINED_SHAPE;
   else if(!fluid&&shape)kind=Kind.DRY_SHAPE;
   else if(fluid&&c.liquidBlock()&&LIQUID.equals(c.blockClass())){
    if("minecraft:lava".equals(c.fluidId())||"minecraft:flowing_lava".equals(c.fluidId()))kind=Kind.LAVA;
    else if("minecraft:flowing_water".equals(c.fluidId())||"minecraft:water".equals(c.fluidId())&&!c.fluidSource())kind=Kind.WATER_FLOWING;
    else if("minecraft:water".equals(c.fluidId())&&c.fluidSource()&&c.fluidAmount()==8&&"minecraft:water[level=0]".equals(c.blockState())&&!c.blockEntity())
     kind=sealedFixture(p,evidence)?Kind.SEALED_SOURCE_WATER_NOOP_CANDIDATE:stationaryFixture(p,evidence)?Kind.STATIONARY_SOURCE_WATER_NOOP_CANDIDATE:Kind.WATER_SOURCE_OPEN_OR_UNKNOWN_REACH;
    else kind=Kind.UNCLASSIFIED_FLUID;
   }else kind=Kind.UNCLASSIFIED_FLUID;
   out.add(new Intent(i,raw,p,c,kind,fluid,shape,false));counts.merge(kind,1,Integer::sum);
  }
  // A whole native ordered mark list is not admitted by individually
  // plausible cells: neighboring effects and tick scheduling must be
  // resolved together; even a list of all candidates needs native proof.
  return new Plan(out,counts,false);
 }
}
