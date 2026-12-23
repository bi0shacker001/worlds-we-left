package com.oniimediaworks.wwlboundary.detached;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Cheap, actual native SURFACE_COMPLETE_PRE_CARVERS patch scout.
 * Sparse exact 16x16 patches are a ranking proxy, not complete site evidence,
 * final grade, or permission to write. Full site survey and actual CARVERS
 * support/structure/publication confirmation remain mandatory.
 */
public final class NativeSitePatchScout {
 private NativeSitePatchScout(){}
 public static final String STAGE="SPARSE_PRECARVER_PATCH_RANKING_NOT_FINAL";
 public static final class WorkersNotQuiescent extends IllegalStateException{WorkersNotQuiescent(){super("native patch scout workers not quiescent; no fallback in this JVM");}}
 public record SurveyWindow(int id,int minX,int maxX,int minZ,int maxZ){
  public SurveyWindow{
   long width=(long)maxX-minX+1,length=(long)maxZ-minZ+1;
   if(id<0||width<16||length<16||width>1536||length>1536||width*length>2_000_000L||
      Math.floorMod(minX,16)!=0||Math.floorMod(minZ,16)!=0||Math.floorMod(maxX,16)!=15||Math.floorMod(maxZ,16)!=15)
    throw new IllegalArgumentException("bounded aligned survey window");
  }
 }
 public record Focus(int x,int z,int orientation,int mainPatches,int ruralPatches,
  double wholeWet,double mainWet,double ruralWet,double wholeFillPerColumn,double mainHeightStdev,
  double mainSlope,double mainPatchDevelopable,double ruralPatchDevelopable,int proxyBudgetMisses,double score,String tie){}
 public record Ranked(SurveyWindow window,Focus focus,int sampledPatches,int consideredFocuses,String patchDigest){}
 public record Unscouted(SurveyWindow window,String reason){}
 public record Result(List<Ranked> ranked,List<Unscouted> unscouted,int sampledPatches,long elapsedMillis,boolean timeBudgetExpired,String stage){
  public Result{ranked=List.copyOf(ranked);unscouted=List.copyOf(unscouted);}
 }
 private record Coord(int x,int z){}
 private record Patch(int centerX,int centerZ,int wet,long fill,long sum,long squares,int min,int max,long slopes,int edges,boolean developable,String digest){}
 private record Aggregate(int patches,long wet,long fill,long sum,long squares,long slopes,long edges,int developable){
  static Aggregate empty(){return new Aggregate(0,0,0,0,0,0,0,0);}
  Aggregate add(Patch p){return new Aggregate(patches+1,wet+p.wet,fill+p.fill,sum+p.sum,squares+p.squares,slopes+p.slopes,edges+p.edges,developable+(p.developable?1:0));}
  Aggregate plus(Aggregate a){return new Aggregate(patches+a.patches,wet+a.wet,fill+a.fill,sum+a.sum,squares+a.squares,slopes+a.slopes,edges+a.edges,developable+a.developable);}
  long n(){return (long)patches*256;}
  double wetFraction(){return (double)wet/n();}
  double fillPerColumn(){return (double)fill/n();}
  double stdev(){double mean=(double)sum/n();return Math.sqrt(Math.max(0,(double)squares/n()-mean*mean));}
  double slope(){return edges==0?0:(double)slopes/edges;}
  double dev(){return (double)developable/patches;}
 }
 private static final Comparator<Focus> FOCUS_ORDER=Comparator.comparingInt(Focus::proxyBudgetMisses).thenComparingDouble(Focus::score).thenComparing(Focus::tie);
 private static String sha(String s){return RegistryFingerprint.sha(s.getBytes(StandardCharsets.UTF_8));}
 /** 8x8 stratified chunk-center lattice by default, at most grid^2<=64.
  * Center choice uses native chunk coords, stable for negative positions. */
 static List<Coord> coordinates(SurveyWindow w,int grid){
  int x0=Math.floorDiv(w.minX,16),z0=Math.floorDiv(w.minZ,16),nx=(w.maxX-w.minX+1)/16,nz=(w.maxZ-w.minZ+1)/16;
  int gx=Math.min(nx,grid),gz=Math.min(nz,grid);List<Coord> out=new ArrayList<>();
  for(int i=0;i<gx;i++)for(int j=0;j<gz;j++)out.add(new Coord(x0+(2*i+1)*nx/(2*gx),z0+(2*j+1)*nz/(2*gz)));
  if(new HashSet<>(out).size()!=out.size())throw new IllegalStateException("duplicate scout patches");
  return List.copyOf(out);
 }
 private static Patch measure(NativeSeedProfile.SurfaceChunk chunk){
  if(!NativeSeedProfile.SURFACE_STAGE.equals(chunk.stage())||chunk.columns().size()!=256)throw new IllegalArgumentException("incomplete actual preliminary patch");
  int[][] heights=new int[16][16];boolean[][] seen=new boolean[16][16];
  int wet=0,lo=Integer.MAX_VALUE,hi=Integer.MIN_VALUE;long fill=0,sum=0,sq=0,slopes=0;int edges=0;
  for(var c:chunk.columns()){
   if(c.lx()<0||c.lx()>15||c.lz()<0||c.lz()>15||seen[c.lx()][c.lz()])throw new IllegalArgumentException("invalid native patch coverage");
   seen[c.lx()][c.lz()]=true;heights[c.lx()][c.lz()]=c.ground();lo=Math.min(lo,c.ground());hi=Math.max(hi,c.ground());
   sum+=c.ground();sq+=(long)c.ground()*c.ground();
   if(c.water()!=null&&c.water()>c.ground()){wet++;fill+=c.water()+1L-c.ground();}
  }
  for(int x=0;x<16;x++)for(int z=0;z<16;z++){
   if(x<15){slopes+=Math.abs((long)heights[x][z]-heights[x+1][z]);edges++;}
   if(z<15){slopes+=Math.abs((long)heights[x][z]-heights[x][z+1]);edges++;}
  }
  // Coarse analog of Python's 33x33 local developability window, NOT the
  // same metric. One exact 16x16 patch, <=16 height relief and <=1% wet.
  boolean dev=hi-lo<=16&&wet*100<=256;
  return new Patch(chunk.cx()*16+8,chunk.cz()*16+8,wet,fill,sum,sq,lo,hi,slopes,edges,dev,chunk.digest());
 }
 private static List<Integer> origins(int lo,int hi,int stride){
  if(lo>hi)return List.of();SortedSet<Integer> set=new TreeSet<>();
  for(long p=lo;p<=hi;p+=stride)set.add((int)p);
  set.add(hi);set.add(lo+(hi-lo)/2);return List.copyOf(set);
 }
 private static Focus bestFocus(long seed,SurveyWindow w,List<Patch> patches,int cw,int cl,int rural,int ring,int stride,int[] considered){
  Focus best=null;
  for(int o=0;o<4;o++){
   int width=o%2==0?cw:cl,height=o%2==0?cl:cw;
   for(int x:origins(w.minX+ring,w.maxX-ring-width+1,stride))for(int z:origins(w.minZ+ring,w.maxZ-ring-height+1,stride)){
    if(++considered[0]>8192)throw new IllegalArgumentException("focus proxy search bound");
    Aggregate main=Aggregate.empty(),ruralAgg=Aggregate.empty();
    for(Patch p:patches){
     int dx=p.centerX-x,dz=p.centerZ-z;
     if(dx<0||dx>=width||dz<0||dz>=height)continue;
     // Exact orientation semantics from gentle_site17.world_point: rural
     // occupies the final local-v strip. Patch-center classification only.
     boolean ruralSide=switch(o){case 0->dz>=cl-rural;case 1->dx<rural;case 2->dz<rural;case 3->dx>=cl-rural;default->throw new AssertionError();};
     if(ruralSide)ruralAgg=ruralAgg.add(p);else main=main.add(p);
    }
    if(main.patches<4||ruralAgg.patches<2||main.patches+ruralAgg.patches<8)continue;
    Aggregate whole=main.plus(ruralAgg);
    double fw=whole.wetFraction(),fm=main.wetFraction(),fr=ruralAgg.wetFraction();
    double vf=whole.fillPerColumn(),std=main.stdev(),edge=main.slope(),md=main.dev(),rd=ruralAgg.dev();
    // Informative proxy analogs of gentle_site17 budgets; do not discard a
    // candidate or claim passing exact grade based on sparse patches.
    int misses=0;
    if(fw>.18)misses++;if(fm>.12)misses++;if(fr>.30)misses++;if(vf>2.0)misses++;
    if(std>12.0)misses++;if(edge>2.5)misses++;if(md<.60)misses++;if(rd<.30)misses++;
    double score=100*fm+40*fw+20*fr+2*vf+1.7*std+1.5*edge+22*(1-md)+8*(1-rd);
    String tie=sha("wwl-native-site-patch-scout/v1:"+seed+":"+w.id+":"+x+":"+z+":"+o);
    Focus focus=new Focus(x,z,o*90,main.patches,ruralAgg.patches,fw,fm,fr,vf,std,edge,md,rd,misses,score,tie);
    if(best==null||FOCUS_ORDER.compare(focus,best)<0)best=focus;
   }
  }
  return best;
 }
 public static double surveyPriority(Focus focus){return focus.score()+0.5*focus.proxyBudgetMisses();}
 /** Rank original deterministic candidate windows, never change their full
  * survey extents by default. Unscouted/time-budget-expired windows remain
  * fallback candidates in original order. At most 64 patches/window, 12 windows.
  *
  * Work is bounded by deterministic sample counts. Wall target is an
  * advisory timing measurement only; never alters ranked candidates.
  * No seed-specific assumptions.
  */
 public static Result rank(VirtualTerrainSource source,List<SurveyWindow> original,int cityWidth,int cityLength,int ruralDepth,int ring,
                          int grid,int translationStride,int workers,long timeBudgetMillis)throws InterruptedException{
  boolean hosted="true".equalsIgnoreCase(System.getenv("GITHUB_ACTIONS"))||"true".equalsIgnoreCase(System.getenv("CI"))||Boolean.getBoolean("wwl.ci.profile-parity");
  if(original.isEmpty()||original.size()>12||new HashSet<>(original.stream().map(SurveyWindow::id).toList()).size()!=original.size()||
     cityWidth<16||cityWidth>1536||cityLength<16||cityLength>1536||ruralDepth<16||ruralDepth>=cityLength||ring<0||ring>256||
     grid<2||grid>8||translationStride<32||translationStride>256||workers<1||workers>(hosted?2:4)||timeBudgetMillis<1000||timeBudgetMillis>180000)
   throw new IllegalArgumentException("bounded patch scout settings");
  long start=System.nanoTime();
  AtomicInteger sequence=new AtomicInteger();ExecutorService pool=Executors.newFixedThreadPool(workers,r->{
   Thread t=new Thread(r,"wwl-native-patch-scout-"+sequence.incrementAndGet());t.setDaemon(true);return t;});
  ThreadLocal<DetachedTerrain.PreliminaryWorker> worker=ThreadLocal.withInitial(source::newPreliminaryWorker);
  List<Ranked> ranked=new ArrayList<>();List<Unscouted> skipped=new ArrayList<>();
  int sampled=0;boolean expired=false,aborted=false;
  ArrayDeque<Future<NativeSeedProfile.SurfaceChunk>> inFlight=new ArrayDeque<>();
  try{
   for(SurveyWindow window:original){
    if(aborted){skipped.add(new Unscouted(window,"prior scout failure; fallback original order"));continue;}
    List<Coord> coords=coordinates(window,grid);List<Patch> patches=new ArrayList<>(coords.size());int submitted=0,consumed=0;
    try{
     while(submitted<coords.size()&&inFlight.size()<2*workers){Coord c=coords.get(submitted++);inFlight.add(pool.submit(()->source.preliminaryProfileOnWorker(worker.get(),c.x,c.z)));}
     while(consumed<coords.size()){
      var chunk=inFlight.getFirst().get();inFlight.removeFirst();
      Coord expected=coords.get(consumed++);
      if(chunk.cx()!=expected.x||chunk.cz()!=expected.z)throw new IllegalStateException("native patch coordinate drift");
      patches.add(measure(chunk));sampled++;
      if(submitted<coords.size()){Coord c=coords.get(submitted++);inFlight.add(pool.submit(()->source.preliminaryProfileOnWorker(worker.get(),c.x,c.z)));}
     }
     int[] considered={0};Focus focus=bestFocus(source.identity().seed(),window,patches,cityWidth,cityLength,ruralDepth,ring,translationStride,considered);
     if(focus==null){skipped.add(new Unscouted(window,"insufficient main/rural sample coverage"));continue;}
     StringBuilder evidence=new StringBuilder("wwl-patch-scout-evidence/v1|").append(source.identity().seed()).append('|').append(window).append('|').append(PreliminaryClimate.POLICY);
     for(Patch p:patches)evidence.append('|').append(p.digest());
     ranked.add(new Ranked(window,focus,patches.size(),considered[0],sha(evidence.toString())));
    }catch(ExecutionException ex){
     if(ex.getCause() instanceof Error fatal)throw fatal;
     aborted=true;skipped.add(new Unscouted(window,"native patch scout declined: "+(ex.getCause()==null?ex:ex.getCause())));
    }catch(RuntimeException|LinkageError ex){
     // Any unqualified native read aborts further scouting, not actual full
     // site planning. Outstanding worker tasks are stopped and awaited first.
     aborted=true;skipped.add(new Unscouted(window,"native patch scout declined: "+(ex.getCause()==null?ex:ex.getCause())));
    }
    if(expired||aborted){for(var f:inFlight)f.cancel(true);inFlight.clear();pool.shutdownNow();}
   }
  }finally{
   for(var f:inFlight)f.cancel(true);
   if(expired||aborted||!inFlight.isEmpty())pool.shutdownNow();else pool.shutdown();
   boolean interrupted=false;long closeDeadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(120);
   try{
    while(!pool.isTerminated()){
     long left=closeDeadline-System.nanoTime();
     if(left<=0)throw new WorkersNotQuiescent();
     try{if(pool.awaitTermination(Math.min(left,TimeUnit.SECONDS.toNanos(1)),TimeUnit.NANOSECONDS))break;}
     catch(InterruptedException ex){interrupted=true;pool.shutdownNow();}
    }
   }finally{if(interrupted)Thread.currentThread().interrupt();}
  }
  // These are sparse 16x16 terrain proxies, not exact 33x33 permit tests.
  // Keep each observed candidate focus unchanged; order whole native survey
  // windows by the continuous terrain/earthwork score with a small soft miss
  // cost instead of lexicographically promoting one marginal proxy threshold.
  // The actual irregular city planner still makes the exact viability decision.
  ranked.sort(Comparator.comparingDouble((Ranked hit)->surveyPriority(hit.focus()))
          .thenComparingInt(hit->hit.focus().proxyBudgetMisses())
          .thenComparing(hit->hit.focus().tie()).thenComparingInt(hit->hit.window().id()));
  return new Result(ranked,skipped,sampled,TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start),expired,STAGE);
 }
}
