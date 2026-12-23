package com.oniimediaworks.firstlightworld;

import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;
import java.util.function.Consumer;

/** Explicit one-session test prep; bounded asynchronous loading and deterministic main-thread writes. */
final class FreshPreparation {
 enum State { WAITING, PREGEN, PREPARED, FINALIZE, AUDIT, READY, FAILED, SEALED }
 record Cell(int lx,int y,int lz){}
 record Edit(Block block,BlockData before,BlockData after){}
 record Ready(CityOperations.Chunk pos,Chunk chunk,boolean ownedTicket){}
 private final JavaPlugin plugin;
 private final World world;
 private final PaperCityStage stage;
 private final boolean blockBefore;
 private final List<CityOperations.Chunk> cityOrder,transitionOrder,pregenOrder,auditOrder;
 private final Set<CityOperations.Chunk> independent;private final int window,tickBudgetMs;
 private final boolean contextSensitive;private final TreeMap<Integer,Ready> ready=new TreeMap<>();
 private State state=State.WAITING;
 private int cursor,issued,inFlight,peakInFlight,repairCount,remainingMismatches;
 private boolean scheduled,serialInFlight;
 private String detail="";
 private boolean fullAutomatic;
 FreshPreparation(JavaPlugin plugin,World world,PaperCityStage stage,boolean blockBefore){this(plugin,world,stage,blockBefore,1,10);}
 FreshPreparation(JavaPlugin plugin,World world,PaperCityStage stage,boolean blockBefore,int window,int tickBudgetMs){
  this.plugin=plugin;this.world=world;this.stage=stage;this.blockBefore=blockBefore;
  if(window<1||window>8||tickBudgetMs<1||tickBudgetMs>25)throw new IllegalArgumentException("fresh preparation limits: concurrency 1–8 and tick budget 1–25ms");
  this.window=window;this.tickBudgetMs=tickBudgetMs;
  contextSensitive=stage.worldManifest().seams()&&"apply".equals(stage.worldManifest().seamPolicy());
  if(!stage.freshApply())throw new IllegalArgumentException("not a fresh writable city session");
  java.util.Comparator<CityOperations.Chunk> order=java.util.Comparator.comparingInt(CityOperations.Chunk::x).thenComparingInt(CityOperations.Chunk::z);
  cityOrder=stage.plannedChunks().stream().sorted(order).toList();
  transitionOrder=stage.requiredTransitionChunks().stream().sorted(order).toList();
  var halo=new HashSet<CityOperations.Chunk>();
  for(var base:List.of(cityOrder,transitionOrder))for(var c:base)
   for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++)halo.add(new CityOperations.Chunk(c.x()+dx,c.z()+dz));
  if(halo.size()>8192)throw new IllegalArgumentException("pregen queue exceeds bound 8192 chunks");
  pregenOrder=halo.stream().sorted(order).toList();
  var auditChunks=new HashSet<>(cityOrder);if(stage.frozenApron())auditChunks.addAll(transitionOrder);auditOrder=auditChunks.stream().sorted(order).toList();
  var independentSet=new HashSet<>(cityOrder);independentSet.addAll(transitionOrder);independent=Set.copyOf(independentSet);
 }
 boolean locksLogin(){return state==State.PREGEN||state==State.FINALIZE||state==State.AUDIT||
   blockBefore&&state!=State.READY&&state!=State.SEALED;}
 void sealOnLogin(){if(!locksLogin()&&state!=State.READY)state=State.SEALED;}
 void sealOnActualJoin(){if(state!=State.READY)state=State.SEALED;}
 String status(){return "WWL "+world.getName()+": "+state+" "+cursor+"/"+(state==State.PREGEN?pregenOrder.size():state==State.AUDIT?auditOrder.size():cityOrder.size())
    +" repairs="+repairCount+" audit mismatches="+remainingMismatches+" inFlight="+inFlight+" peakInFlight="+peakInFlight+" window="+window+(detail.isEmpty()?"":" ("+detail+")");}
 void pregen(boolean automatic){
  if(state!=State.WAITING||!world.getPlayers().isEmpty())throw new IllegalArgumentException("not an untouched waiting fresh session");
  fullAutomatic=automatic;state=State.PREGEN;resetPhase();plugin.getLogger().info(status());scheduleNext();
 }
 void finish(){
  if(state!=State.PREPARED||!world.getPlayers().isEmpty())throw new IllegalArgumentException("must pre-generate fully, with no players");
  if(!stage.successfulCities().containsAll(cityOrder)||!stage.successfulTransitions().containsAll(transitionOrder))
    throw new IllegalArgumentException("city/transition chunks incomplete");
  state=State.FINALIZE;resetPhase();scheduleNext();
 }
 private void resetPhase(){
  if(inFlight!=0||!ready.isEmpty())throw new IllegalStateException("prior phase still has outstanding chunks");
  cursor=0;issued=0;serialInFlight=false;
 }
 private void scheduleNext(){
  if(scheduled||state==State.FAILED||state==State.SEALED||state==State.READY)return;
  scheduled=true;plugin.getServer().getScheduler().runTaskLater(plugin,()->{scheduled=false;next();},1);
 }
 void close(){for(var r:ready.values())if(r.ownedTicket())r.chunk().removePluginChunkTicket(plugin);ready.clear();}
 private void fail(String why){state=State.FAILED;detail=why;close();plugin.getLogger().warning(status());}
 private void next(){
  if(state==State.FAILED||state==State.SEALED||state==State.READY)return;
  if(!world.getPlayers().isEmpty()){fail("player login detected; no further repair");return;}
  if(state==State.PREGEN){
   if(cursor>=pregenOrder.size()&&inFlight==0){
    Set<CityOperations.Chunk> missing=new HashSet<>(cityOrder);missing.removeAll(stage.successfulCities());
    Set<CityOperations.Chunk> missingTransition=new HashSet<>(transitionOrder);missingTransition.removeAll(stage.successfulTransitions());
    if(!missing.isEmpty()||!missingTransition.isEmpty()){fail("missing city "+missing.size()+", transition "+missingTransition.size()+"; reset disposable map");return;}
    state=State.PREPARED;plugin.getLogger().info(status());if(fullAutomatic)finish();return;
   }
   while(issued<pregenOrder.size()&&inFlight<window&&!serialInFlight){
    var pos=pregenOrder.get(issued);
    // Existing seam-aware exterior context is order-sensitive. Do not overlap deliberate
    // requests for it with any other request. Native Paper internal halo dependencies still run.
    boolean serial=contextSensitive&&!independent.contains(pos);
    if(serial&&inFlight>0)break;
    issued++;inFlight++;peakInFlight=Math.max(peakInFlight,inFlight);if(serial)serialInFlight=true;
    fetch(pos,true,chunk->{inFlight--;if(serial)serialInFlight=false;cursor++;if(cursor%64==0)plugin.getLogger().info(status());scheduleNext();});
    if(state==State.FAILED||serial)break;
   }
   return;
  }
  if(state!=State.FINALIZE&&state!=State.AUDIT)return;
  var phaseOrder=state==State.AUDIT?auditOrder:cityOrder;
  // Deterministic plan order, regardless of asynchronous load completion order.
  long deadline=System.nanoTime()+tickBudgetMs*1_000_000L;
  while(ready.containsKey(cursor)){
   Ready r=ready.remove(cursor);
   try{
    int n=0;if(stage.chunkPlan(r.pos())!=null){
     if(!stage.successfulCities().contains(r.pos()))throw new IllegalArgumentException("chunk not generated by exact fresh session");
     n=reconcile(r.chunk(),r.pos(),state==State.FINALIZE);
    }
    if(state==State.AUDIT&&stage.frozenApron()&&stage.requiredTransitionChunks().contains(r.pos()))n+=stage.auditApron(r.chunk());
    if(state==State.FINALIZE)repairCount+=n;else remainingMismatches+=n;
   }catch(RuntimeException ex){fail(r.pos()+": "+ex.getMessage());return;}
   finally{if(r.ownedTicket())r.chunk().removePluginChunkTicket(plugin);inFlight--;}
   cursor++;if(cursor%64==0)plugin.getLogger().info(status());
   if(System.nanoTime()>=deadline)break; // Single reconcile may exceed budget; no further one starts.
  }
  if(cursor>=phaseOrder.size()&&inFlight==0){
   if(state==State.FINALIZE){state=State.AUDIT;resetPhase();plugin.getLogger().info(status());scheduleNext();return;}
   if(remainingMismatches>0){fail("cold-equivalent loaded audit mismatches "+remainingMismatches+"; reset or inspect");return;}
   state=State.READY;detail="native plan reconciliation and independent audit complete; login unlocked";plugin.getLogger().info(status());return;
  }
  while(issued<phaseOrder.size()&&inFlight<window){
   int index=issued++;var pos=phaseOrder.get(index);inFlight++;peakInFlight=Math.max(peakInFlight,inFlight);
   fetch(pos,false,chunk->{
    // Retain at most window temporary loaded references until their ordered main-thread turn.
    boolean own=chunk.addPluginChunkTicket(plugin);ready.put(index,new Ready(pos,chunk,own));scheduleNext();
   });
   if(state==State.FAILED)break;
  }
  if(ready.containsKey(cursor))scheduleNext();
 }
 private void fetch(CityOperations.Chunk pos,boolean generate,Consumer<Chunk> action){
  if(!generate&&!world.isChunkGenerated(pos.x(),pos.z())){fail("missing FULL native chunk "+pos);return;}
  world.getChunkAtAsync(pos.x(),pos.z(),generate).whenComplete((chunk,error)->{
   if(!plugin.isEnabled())return;
   plugin.getServer().getScheduler().runTask(plugin,()->{
    if(state==State.SEALED||state==State.FAILED)return;
    if(error!=null||chunk==null){fail("chunk request failed "+pos);return;}
    if(!world.getPlayers().isEmpty()){fail("player activity detected");return;}
    if(!generate&&!world.isChunkLoaded(pos.x(),pos.z())){fail("previously generated chunk unloaded before audit "+pos);return;}
    try{action.accept(chunk);}catch(RuntimeException ex){fail(pos+": "+ex.getMessage());}
   });
  });
 }
 private int reconcile(Chunk chunk,CityOperations.Chunk pos,boolean apply){
  var plan=stage.chunkPlan(pos);var manifest=stage.worldManifest();int grade=manifest.cityGradeY();
  var expected=new LinkedHashMap<Cell,BlockData>();var graded=new BitSet(256);
  for(var mask:plan.gradeMask())for(int lx=mask.x0();lx<=mask.x1();lx++)for(int lz=mask.z0();lz<=mask.z1();lz++){
   graded.set(lz*16+lx);
   int g=plan.groundY(lx,lz,grade);
   for(int y=g-3;y<g;y++)expected.put(new Cell(lx,y,lz),stage.intended("minecraft:dirt")); 
   expected.put(new Cell(lx,g,lz),stage.intended("minecraft:grass_block"));
  }
  for(var op:plan.operations())for(int lx=op.x0();lx<=op.x1();lx++)for(int lz=op.z0();lz<=op.z1();lz++)for(int y=op.y0();y<=op.y1();y++)
   expected.put(new Cell(lx,y,lz),stage.intended(op.state()));
  for(var op:plan.belowgroundOperations())for(int lx=op.x0();lx<=op.x1();lx++)for(int lz=op.z0();lz<=op.z1();lz++)for(int y=op.y0();y<=op.y1();y++)
   expected.put(new Cell(lx,y,lz),stage.intended(op.state()));
  for(var op:plan.surfaceApertureOperations())for(int lx=op.x0();lx<=op.x1();lx++)for(int lz=op.z0();lz<=op.z1();lz++)for(int y=op.y0();y<=op.y1();y++)
   expected.put(new Cell(lx,y,lz),stage.intended(op.state()));
  // Coherent under-pad support from native generation. Never fill an intentional explicit belowground
  // cavity: its air/structural states already appear in the approved expected volume.
  for(int i=graded.nextSetBit(0);i>=0;i=graded.nextSetBit(i+1)){
    int lx=i%16,lz=i/16,g=plan.groundY(lx,lz,grade);
    for(int y=g-6;y<=g-4;y++){
      if(y<world.getMinHeight())throw new IllegalArgumentException("grade support outside dimension");
      Cell cell=new Cell(lx,y,lz);
      if(!expected.containsKey(cell)&&!PaperCityStage.geo(chunk.getBlock(lx,y,lz).getType()))
        expected.put(cell,stage.intended("minecraft:stone"));
    }
  }
  // Native cross-chunk foliage/logs can intrude above grade in protected road/grass cells.
  // Only grade-mask columns and explicit operations; no broad unplanned terrain sweep.
  for(int i=graded.nextSetBit(0);i>=0;i=graded.nextSetBit(i+1)){
   int lx=i%16,lz=i/16,x=pos.x()*16+lx,z=pos.z()*16+lz;
   int top=Math.min(world.getMaxHeight()-1,world.getHighestBlockYAt(x,z,HeightMap.WORLD_SURFACE));
   for(int y=plan.groundY(lx,lz,grade)+1;y<=top;y++)expected.putIfAbsent(new Cell(lx,y,lz),stage.intended("minecraft:air"));
  }
  if(expected.size()>98304)throw new IllegalArgumentException("repair stage too large");
  var edits=new ArrayList<Edit>();
  for(var e:expected.entrySet()){
   var c=e.getKey();Block b=chunk.getBlock(c.lx(),c.y(),c.lz());
   if(!stage.ownsColumn(b.getX(),b.getZ()))throw new IllegalArgumentException("repair outside city");
   BlockData actual=b.getBlockData(),wanted=e.getValue();
   if(actual.equals(wanted))continue;
   if(actual instanceof org.bukkit.block.data.type.Leaves a&&wanted instanceof org.bukkit.block.data.type.Leaves w
       &&a.getMaterial()==w.getMaterial()&&a.isPersistent()==w.isPersistent()&&a.isWaterlogged()==w.isWaterlogged())continue;
   if(apply){
    // Not a general overwrite. Refuse any foreign player/architectural/BE state.
    if(b.getState() instanceof TileState||!(PaperCityStage.nativeFresh(actual.getMaterial())||actual.getMaterial()==wanted.getMaterial()))
      throw new IllegalArgumentException("unqualified late state "+actual.getMaterial()+" at "+b.getX()+","+b.getY()+","+b.getZ());
    edits.add(new Edit(b,actual.clone(),wanted.clone()));
   }else edits.add(new Edit(b,actual,wanted));
  }
  if(!apply){
   int biomeDiff=0,tileDiff=0;
   for(var tile:plan.blockEntities())if(!PaperCityStage.typedTileMatches(chunk.getBlock(Math.floorMod(tile.x(),16),tile.y(),Math.floorMod(tile.z(),16)).getState(),tile))tileDiff++;
   BitSet quarts=stage.cityBiomeQuarts(pos);
   for(int i=quarts.nextSetBit(0);i>=0;i=quarts.nextSetBit(i+1))for(int y=world.getMinHeight();y<world.getMaxHeight();y+=4)
    if(world.getBiome(pos.x()*16+4*(i%4),y,pos.z()*16+4*(i/4))!=stage.selectedBiome())biomeDiff++;
   return edits.size()+biomeDiff+tileDiff;
  }
  for(var e:edits)if(!e.block().getBlockData().equals(e.before()))throw new IllegalArgumentException("late preimage changed");
  int done=0;
  try{for(var e:edits){done++;e.block().setBlockData(e.after(),false);}}
  catch(RuntimeException ex){for(int i=done-1;i>=0;i--){var e=edits.get(i);e.block().setBlockData(e.before(),false);}throw ex;}
  return edits.size();
 }
}
