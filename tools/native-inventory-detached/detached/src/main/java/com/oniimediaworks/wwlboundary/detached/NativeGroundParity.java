package com.oniimediaworks.wwlboundary.detached;

import java.util.*;
import java.util.function.Consumer;

/** Hosted parity: same actual detached evidence for writer and exhaustive
 * survey; separately native direct projection parity. Synthetic edge states
 * are explicit contract tests, not claims about actual frozen terrain. */
public final class NativeGroundParity {
 private NativeGroundParity(){}
 private static final List<String> FROZEN=List.of("snow_block","packed_ice","blue_ice");
 private static final List<String> OTHER=List.of("obsidian","magma_block","magenta_terracotta","nether_quartz_ore","deepslate_diamond_ore");
 public static void run(VirtualTerrainSource source,List<int[]> coords,Consumer<String> log){
  if(coords.isEmpty()||coords.size()>16)throw new IllegalArgumentException("bounded fixture");
  Map<String,Integer> seen=new TreeMap<>();
  int checked=0;
  VirtualTerrainSource.ChunkEvidence fixture=null;
  for(int[] c:coords){
   if(c.length!=2)throw new IllegalArgumentException("chunk coordinate");
   var e=source.chunk(c[0],c[1]);
   if(fixture==null)fixture=e;
   var exhaustive=NativeSeedProfile.legacy(source,c[0],c[1]);
   for(var row:exhaustive.columns()){
    var w=VirtualTerrainSource.groundY(e,row.lx(),row.lz());
    if(w.isEmpty()||w.getAsInt()!=row.ground())throw new IllegalStateException("writer/survey ground disagreement");
    String ground=NativeGround.base(row.groundState());
    seen.merge(ground,1,Integer::sum);checked++;
   }
   var direct=source.profileChunk(c[0],c[1]);
   if(!direct.columns().equals(exhaustive.columns()))throw new IllegalStateException("direct/exhaustive survey rows differ");
  }
  List<String> test=new ArrayList<>(FROZEN);test.addAll(OTHER);
  int synthetic=0;
  for(String ground:test){
   var evidence=withTop(fixture,"minecraft:"+ground);
   var row=NativeSeedProfile.column(evidence.snapshot(),evidence.cx(),evidence.cz(),0,0);
   if(row.ground()!=319||VirtualTerrainSource.groundY(evidence,0,0).orElseThrow()!=319)
    throw new IllegalStateException("explicit ground edge fixture "+ground);
   synthetic++;
  }
  for(String unknown:List.of("minecraft:oak_log[axis=y]","minecraft:oak_leaves[distance=7,persistent=false,waterlogged=false]","minecraft:oak_leaves[distance=7,persistent=false,waterlogged=true]","minecraft:fictional_ore","minecraft:fictional_terracotta")){
   var e=withTop(fixture,unknown);
   if(VirtualTerrainSource.groundY(e,0,0).isPresent())throw new IllegalStateException("writer accepted unknown surface "+unknown);
   boolean rejected=false;
   try{NativeSeedProfile.column(e.snapshot(),e.cx(),e.cz(),0,0);}
   catch(IllegalArgumentException expected){rejected=true;}
   if(!rejected)throw new IllegalStateException("survey accepted unknown surface "+unknown);
  }
  var frozenWater=withTop(fixture,"minecraft:ice","minecraft:gravel");
  var iceRow=NativeSeedProfile.column(frozenWater.snapshot(),frozenWater.cx(),frozenWater.cz(),0,0);
  if(iceRow.ground()!=318||iceRow.top()!=319||!Integer.valueOf(319).equals(iceRow.water())||!"minecraft:ice".equals(iceRow.wetState())||
     VirtualTerrainSource.groundY(frozenWater,0,0).orElseThrow()!=318)
   throw new IllegalStateException("ordinary ice must flag frozen water above substrate");
  var frost=withTop(fixture,"minecraft:frosted_ice[age=0]","minecraft:gravel");
  var frostRow=NativeSeedProfile.column(frost.snapshot(),frost.cx(),frost.cz(),0,0);
  if(frostRow.ground()!=318||!Integer.valueOf(319).equals(frostRow.water())||!"minecraft:frosted_ice[age=0]".equals(frostRow.wetState())||VirtualTerrainSource.groundY(frost,0,0).orElseThrow()!=318)
   throw new IllegalStateException("frosted ice must flag frozen water above substrate");
  var lava=withTop(fixture,"minecraft:lava[level=0]");
  boolean rejected=false;
  try{NativeSeedProfile.column(lava.snapshot(),lava.cx(),lava.cz(),0,0);}
  catch(IllegalArgumentException expected){rejected=true;}
  if(!rejected)throw new IllegalStateException("survey accepted exposed lava");
  log.accept("WWL NATIVE GROUND CLASSIFIER PASS nativeColumns="+checked+" grounds="+seen+" syntheticKnown="+synthetic+" syntheticUnknown=5 frozenWaterHazard=true exposedLavaSurveyRejected=true");
 }
 private static VirtualTerrainSource.ChunkEvidence withTop(VirtualTerrainSource.ChunkEvidence e,String state){
  return withTop(e,state,null);
 }
 private static VirtualTerrainSource.ChunkEvidence withTop(VirtualTerrainSource.ChunkEvidence e,String state,String below){
  var s=e.snapshot();var blocks=new ArrayList<>(s.blocks());blocks.set((319+64)*256,state);if(below!=null)blocks.set((318+64)*256,below);
  var fixture=new DetachedTerrain.Snapshot(List.copyOf(blocks),s.biomes(),s.postprocess(),s.airCarvingMask(),s.blockTicks(),s.fluidTicks(),s.nativeBlockEntities(),s.nativeEntities());
  // This construct is only the local projection fixture; its sentinel digest must never be accepted as actual native evidence.
  return new VirtualTerrainSource.ChunkEvidence(e.cx(),e.cz(),"0".repeat(64),fixture,e.markCount(),e.nonAirFluidCells());
 }
}
