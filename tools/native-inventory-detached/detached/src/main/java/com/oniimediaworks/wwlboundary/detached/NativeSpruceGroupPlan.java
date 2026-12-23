package com.oniimediaworks.wwlboundary.detached;

import com.oniimediaworks.wwlboundary.RegionalFeaturePlanner;
import com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.*;
import java.util.*;
import java.util.function.Consumer;

/** Explicit new effect-bearing CI fixture. Reuses validated graded/structure-only
 * snapshots; discards prior authored foliage output, never emits it. Whole native
 * spruce and exact leaf tick calls are globally confirmed before chunk slices.
 */
final class NativeSpruceGroupPlan {
 static final Rect REGION=new Rect(-336,352,-305,367),BUILDING=IntegratedVirtualFixture.BUILDING;
 record Entry(IntegratedVirtualFixture.Entry geometry,LeafTickReplay.Partition partition,
              Candidate nativeFeature,List<VirtualSpruceTransaction.TickIntent> rawTicks){}
 private final Map<Integer,Entry> entries;
 private NativeSpruceGroupPlan(Map<Integer,Entry> entries){this.entries=Map.copyOf(entries);}
 Entry entry(int cx,int cz){if(cz!=22||!entries.containsKey(cx))throw new IllegalArgumentException("outside native spruce group");return entries.get(cx);}
 static NativeSpruceGroupPlan prepare(VirtualTerrainSource source,IntegratedVirtualFixture base,VirtualSpruceTransaction tree,Consumer<String> log){
  var a=base.entry(-21,22);var b=base.entry(-20,22);
  int grade=base.grade();
  String pin=IntegratedVirtualFixture.sha("native-spruce-effect-group/v1:"+source.identity().seed()+":"+a.sourceDigest()+":"+b.sourceDigest()+":"+base.digest()+":"+tree.certificate().configDigest());
  VirtualConfiguredFeature.Terrain terrain=new VirtualConfiguredFeature.Terrain(){
   public String digest(){return pin;}public long seed(){return source.identity().seed();}
   public int minY(){return -64;}public int maxY(){return 319;}
   public Ownership owner(Pos p){return !IntegratedVirtualFixture.in(REGION,p.x(),p.z())||IntegratedVirtualFixture.in(BUILDING,p.x(),p.z())?Ownership.RESERVED:Ownership.AVAILABLE;}
   public String state(Pos p){if(!IntegratedVirtualFixture.in(REGION,p.x(),p.z())||p.y()< -64||p.y()>319)return null;
    return (p.x()< -320?a:b).structure().blocks().get(IntegratedVirtualFixture.idx(p.x(),p.y(),p.z()));}
  };
  List<Pos> origins=new ArrayList<>();for(int z=363;z<=364;z++)for(int x=-321;x<=-320;x++)origins.add(new Pos(x,grade+1,z));
  origins.sort(Comparator.comparing(p->IntegratedVirtualFixture.sha(source.identity().seed()+":"+p+":native-group")));
  LeafTickReplay replay=new LeafTickReplay();
  for(Pos root:origins){
   var result=tree.transact(terrain,root);
   log.accept("WWL NATIVE GROUP ATTEMPT origin="+root+" result="+result.reason()+" leafCalls="+result.ticks().size());
   if(result.completePreview().isEmpty()||result.ticks().isEmpty())continue;
   Candidate c=result.completePreview().orElseThrow();
   if(result.publishable().isPresent())throw new IllegalStateException("general dry effect policy unexpectedly admitted tick-bearing tree");
   var repeat=tree.transact(terrain,root);
   if(!repeat.completePreview().equals(result.completePreview())||!repeat.ticks().equals(result.ticks()))throw new IllegalStateException("native group input nondeterminism");
   // Native effect halo: every involved leaf has six-neighbor complete fresh
   // evidence inside this two-chunk reservation. No exterior/old leaf adjacency,
   // no pillar/roof writes, no effect target beyond this region.
   boolean halo=true;
   int[][] d={{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
   for(var e:c.footprint().entrySet()){
    Pos p=e.getKey();if(terrain.owner(p)!=Ownership.AVAILABLE){halo=false;break;}
    if(!e.getValue().startsWith("minecraft:spruce_leaves["))continue;
    for(int[] step:d){
     Pos n=new Pos(p.x()+step[0],p.y()+step[1],p.z()+step[2]);
     if(!IntegratedVirtualFixture.in(REGION,n.x(),n.z())){halo=false;break;}
     String state=c.footprint().getOrDefault(n,terrain.state(n));
     if(state.contains("_leaves[")&&!c.footprint().containsKey(n)){halo=false;break;}
    }
   }
   if(!halo){log.accept("WWL NATIVE GROUP REJECT unclosed leaf halo "+root);continue;}
   var lp=replay.normalize(-21,22,result.ticks(),c);var rp=replay.normalize(-20,22,result.ticks(),c);
   if(lp.saved().isEmpty()||rp.saved().isEmpty())continue;
   // Only this closed scratch group has the explicit experimentally qualified
   // pending queue path; general configured feature certificate remains unchanged.
   String rawDigest=IntegratedVirtualFixture.sha(result.ticks().toString());
   Pin plannerPin=new Pin(source.identity().seed(),"wwl-native-spruce-group/v1",pin,source.identity().registryDigest(),tree.certificate().configDigest());
   Context context=new Context(){
    public Pin pin(){return plannerPin;}
    public boolean complete(Rect area){return area.minX()>=-352&&area.maxX()<=-289&&area.minZ()>=336&&area.maxZ()<=383;}
    public Ownership ownership(Pos p,String s){return terrain.owner(p);}
    public Emission emission(Pos p,String s){return Emission.UNPUBLISHED;}
    public Collection<Candidate> enumerate(Rect origins){return IntegratedVirtualFixture.in(origins,root.x(),root.z())?List.of(c):List.of();}
   };
   Rect lrect=new Rect(-336,352,-321,367),rrect=new Rect(-320,352,-305,367);
   var l=RegionalFeaturePlanner.plan(context,lrect,4,4,8192);var r=RegionalFeaturePlanner.plan(context,rrect,4,4,8192);
   if(!r.equals(RegionalFeaturePlanner.plan(context,rrect,4,4,8192))||!l.equals(RegionalFeaturePlanner.plan(context,lrect,4,4,8192)))
    throw new IllegalStateException("native group slice reverse mismatch");
   Map<Pos,String> union=new HashMap<>(l.writes());r.writes().forEach((p,s)->{if(union.put(p,s)!=null)throw new IllegalStateException("native group overlap");});
   if(!union.equals(c.footprint())||l.writes().isEmpty()||r.writes().isEmpty())throw new IllegalStateException("incomplete native feature group");
   TreeMap<String,String> exact=new TreeMap<>();union.forEach((p,s)->exact.put(p.x()+","+p.y()+","+p.z(),s));
   String digest=IntegratedVirtualFixture.sha(pin+exact+rawDigest+lp.digest()+rp.digest());
   Map<Integer,Entry> entries=new HashMap<>();
   for(int cx:new int[]{-21,-20}){
    var old=cx==-21?a:b;var slice=cx==-21?l:r;
    var blocks=new ArrayList<>(old.structure().blocks());
    for(var e:slice.writes().entrySet()){
     Pos p=e.getKey();int i=IntegratedVirtualFixture.idx(p.x(),p.y(),p.z());
     // Do not overwrite a native carved position even if apparent air.
     if(i/64<old.structure().airCarvingMask().size()&&(old.structure().airCarvingMask().get(i/64)&(1L<<(i%64)))!=0)
      throw new IllegalArgumentException("native group feature intersects carving mask");
     blocks.set(i,e.getValue());
    }
    var finalSnap=new DetachedTerrain.Snapshot(List.copyOf(blocks),old.structure().biomes(),old.structure().postprocess(),old.structure().airCarvingMask(),0,0,0,0);
    var geometry=new IntegratedVirtualFixture.Entry(old.terrain(),old.structure(),finalSnap,old.sourceDigest(),digest,old.marks(),old.fluids());
    entries.put(cx,new Entry(geometry,cx==-21?lp:rp,c,result.ticks()));
   }
   log.accept("WWL NATIVE GROUP PLAN configured="+VirtualSpruceTransaction.ID+" origin="+root+" cells="+union.size()+" left="+l.writes().size()+" right="+r.writes().size()+
    " leafCalls="+result.ticks().size()+" pending="+lp.saved().size()+","+rp.saved().size()+" raw="+rawDigest+" plan="+digest+" closedHalo=true");
   return new NativeSpruceGroupPlan(entries);
  }
  throw new IllegalArgumentException("no complete native effect-bearing spruce within reserved halo");
 }
}
