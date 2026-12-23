package com.oniimediaworks.wwlboundary.detached;
import com.oniimediaworks.wwlboundary.RegionalFeaturePlanner;
import com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.*;
import java.util.*;
import java.util.function.Consumer;

/** Bounded actual native configured-tree capture; leaf-tick intents quarantine
 * placement until exact publication support exists, never silently discarded. */
final class NativeTreeFixture {
 static void run(VirtualTerrainSource source,VirtualSpruceTransaction tree,DetachedTerrain sampler,Consumer<String> log){
  var a=source.chunk(-21,22);var b=source.chunk(-20,22);
  if(!a.dryReplayEligible()||!b.dryReplayEligible())throw new IllegalArgumentException("dry native fixture unavailable");
  String pin=IntegratedVirtualFixture.sha("closed-native-spruce/v1:"+a.digest()+":"+b.digest()+":"+tree.certificate().configDigest());
  var terrain=NativeFeatureFixture.terrain(source,a,b,pin,0);
  List<Pos> origins=new ArrayList<>();
  for(int z=358;z<=361;z++)for(int x=-321;x<=-320;x++){
   var col=source.sample(x,z).orElseThrow(()->new IllegalArgumentException("unavailable root substrate"));
   origins.add(new Pos(x,col.groundY()+1,z));
  }
  origins.sort(Comparator.comparing(p->IntegratedVirtualFixture.sha(source.identity().seed()+":"+p)));
  for(Pos origin:origins){
   var result=tree.transact(terrain,origin);
   log.accept("WWL NATIVE SPRUCE ATTEMPT origin="+origin+" result="+result.reason()+" reads="+result.reads()+" attemptedWrites="+result.attemptedWrites()+" leafTickCalls="+result.ticks().size());
   if(result.completePreview().isEmpty())continue;
   Candidate c=result.completePreview().orElseThrow();
   Map<Pos,String> l=new HashMap<>(),r=new HashMap<>();c.footprint().forEach((p,s)->(p.x()<-320?l:r).put(p,s));
   if(l.isEmpty()||r.isEmpty())continue;
   var repeat=tree.transact(terrain,origin);if(!repeat.completePreview().equals(result.completePreview())||!repeat.ticks().equals(result.ticks()))throw new IllegalStateException("native spruce transaction nondeterministic");
   // Quarantined preview slices audited in both orders; actual planner receives
   // UNSAFE ownership when effects cannot be published, so never emits slices.
   Map<Pos,String> forward=new HashMap<>(l),reverse=new HashMap<>(r);
   forward.putAll(r);reverse.putAll(l);if(!forward.equals(c.footprint())||!reverse.equals(forward))throw new IllegalStateException("native spruce union");
   var old=tree.transact(NativeFeatureFixture.terrain(source,a,b,pin,origin.x()<-320?1:-1),origin);
   if(old.completePreview().isPresent())throw new IllegalStateException("native spruce crossed old ownership");
   Pin plannerPin=new Pin(source.identity().seed(),"wwl-native-configured-spruce/v1",pin,source.identity().registryDigest(),tree.certificate().configDigest());
   boolean publishable=result.publishable().isPresent();
   Context context=new Context(){
    public Pin pin(){return plannerPin;}
    public boolean complete(Rect area){return area.minX()>=-336-16&&area.maxX()<=-305+16&&area.minZ()>=352-16&&area.maxZ()<=367+16;}
    public Ownership ownership(Pos p,String s){return publishable?terrain.owner(p):Ownership.UNSAFE;}
    public Emission emission(Pos p,String s){return Emission.UNPUBLISHED;}
    public Collection<Candidate> enumerate(Rect area){return NativeFeatureFixture.in(area,origin.x(),origin.z())?List.of(c):List.of();}
   };
   Rect left=new Rect(-336,352,-321,367),right=new Rect(-320,352,-305,367);
   var ls=RegionalFeaturePlanner.plan(context,left,4,4,8192);var rs=RegionalFeaturePlanner.plan(context,right,4,4,8192);
   var rr=RegionalFeaturePlanner.plan(context,right,4,4,8192);var rl=RegionalFeaturePlanner.plan(context,left,4,4,8192);
   if(!ls.equals(rl)||!rs.equals(rr))throw new IllegalStateException("native spruce regional order");
   if(!publishable&&(!ls.writes().isEmpty()||!rs.writes().isEmpty()||ls.rejectedIds().isEmpty()||rs.rejectedIds().isEmpty()))
    throw new IllegalStateException("unqualified native spruce effects admitted");
   if(publishable&&(!ls.writes().equals(l)||!rs.writes().equals(r)))throw new IllegalStateException("qualified native spruce union differs");
   TreeMap<String,String> tokens=new TreeMap<>();forward.forEach((p,s)->tokens.put(p.x()+","+p.y()+","+p.z(),s));
   String footprint=IntegratedVirtualFixture.sha(tokens.toString());
   String tickDigest=IntegratedVirtualFixture.sha(result.ticks().toString());
   log.accept("WWL NATIVE SPRUCE COMPLETE PREVIEW configured="+VirtualSpruceTransaction.ID+" config="+tree.certificate().configDigest()+
    " cells="+forward.size()+" left="+l.size()+" right="+r.size()+" orderedLeafTickCalls="+result.ticks().size()+" distinctLeafTickPositions="+result.ticks().stream().map(VirtualSpruceTransaction.TickIntent::pos).distinct().count()+
    " footprint="+footprint+" tickDigest="+tickDigest+" source="+pin+" oldRejected="+old.reason()+" publishable="+publishable+" admittedSlices="+ls.writes().size()+","+rs.writes().size());
   if(!result.ticks().isEmpty())new LeafTickReplay().proveDetached(sampler,c,result.ticks(),log);
   return;
  }
  throw new IllegalStateException("no complete cross-edge native spruce preview");
 }
}
