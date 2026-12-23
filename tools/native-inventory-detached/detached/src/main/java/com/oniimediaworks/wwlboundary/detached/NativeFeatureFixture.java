package com.oniimediaworks.wwlboundary.detached;
import com.oniimediaworks.wwlboundary.RegionalFeaturePlanner;
import com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.*;
import java.util.*;
import java.util.function.Consumer;

/** Explicit closed two-public-chunk analytical feature reservation. No physical
 * chunks requested; stock dry prefeature terrain is final by this no-grade fixture. */
final class NativeFeatureFixture {
 static final Rect REGION=new Rect(-336,352,-305,367);
 static boolean in(Rect r,int x,int z){return x>=r.minX()&&x<=r.maxX()&&z>=r.minZ()&&z<=r.maxZ();}
 static void run(VirtualTerrainSource source,VirtualConfiguredFeature nativeFeature,Consumer<String> log){
  var a=source.chunk(-21,22);var b=source.chunk(-20,22);
  if(!a.dryReplayEligible()||!b.dryReplayEligible())throw new IllegalArgumentException("native feature dry fixture unavailable");
  String pin=IntegratedVirtualFixture.sha("closed-native-feature-fixture/v1:"+a.digest()+":"+b.digest()+":"+nativeFeature.configDigest());
  VirtualConfiguredFeature.Terrain terrain=terrain(source,a,b,pin,0);
  // Bounded deterministic selection among explicit candidate origins near seam.
  // This tests actual native CONFIGURED placement, not biome PlacedFeature distributions.
  List<Pos> origins=new ArrayList<>();
  for(int z=356;z<=363;z++)for(int x=-321;x<=-320;x++){
   var col=source.sample(x,z).orElseThrow(()->new IllegalArgumentException("unavailable root substrate"));
   origins.add(new Pos(x,col.groundY()+1,z));
  }
  origins.sort(Comparator.comparing(p->IntegratedVirtualFixture.sha(source.identity().seed()+":"+p)));
  Candidate chosen=null;Pos root=null;int examined=0;
  for(Pos p:origins){
   examined++;var r=nativeFeature.transact(terrain,p);
   log.accept("WWL NATIVE FEATURE ATTEMPT origin="+p+" result="+r.reason()+" reads="+r.reads()+" attemptedWrites="+r.attemptedWrites());
   if(r.candidate().isEmpty())continue;
   Candidate c=r.candidate().orElseThrow();
   if(c.footprint().keySet().stream().noneMatch(v->v.x()<=-321)||c.footprint().keySet().stream().noneMatch(v->v.x()>=-320))continue;
   var repeat=nativeFeature.transact(terrain,p);
   if(!repeat.candidate().equals(r.candidate()))throw new IllegalStateException("native transaction nondeterministic");
   chosen=c;root=p;break;
  }
  if(chosen==null)throw new IllegalStateException("no actual native complete cross-edge mushroom");
  final Candidate accepted=chosen;final Pos origin=root;
  Pin plannerPin=new Pin(source.identity().seed(),"wwl-native-configured-feature/v1",pin,source.identity().registryDigest(),nativeFeature.configDigest());
  Context context=new Context(){
   public Pin pin(){return plannerPin;}
   public boolean complete(Rect r){return r.minX()>=REGION.minX()-12&&r.maxX()<=REGION.maxX()+12&&r.minZ()>=REGION.minZ()-12&&r.maxZ()<=REGION.maxZ()+12;}
   public Ownership ownership(Pos p,String s){return terrain.owner(p);}
   public Emission emission(Pos p,String s){return Emission.UNPUBLISHED;}
   public Collection<Candidate> enumerate(Rect origins){return in(origins,origin.x(),origin.z())?List.of(accepted):List.of();}
  };
  Rect left=new Rect(-336,352,-321,367),right=new Rect(-320,352,-305,367);
  var l=RegionalFeaturePlanner.plan(context,left,3,4,4096);var r=RegionalFeaturePlanner.plan(context,right,3,4,4096);
  var reverseR=RegionalFeaturePlanner.plan(context,right,3,4,4096);var reverseL=RegionalFeaturePlanner.plan(context,left,3,4,4096);
  Map<Pos,String> union=new HashMap<>(l.writes());
  r.writes().forEach((p,s)->{if(union.put(p,s)!=null)throw new IllegalStateException("overlap");});
  if(!union.equals(accepted.footprint())||l.writes().isEmpty()||r.writes().isEmpty()||!l.equals(reverseL)||!r.equals(reverseR))
   throw new IllegalStateException("native feature slice union/order mismatch");
  // Simulated old ownership is explicit, not a mutable world lookup; transaction
  // must reject complete footprint. No staged writes escape either attempt.
  var old=nativeFeature.transact(terrain(source,a,b,pin,origin.x()< -320?1:-1),origin);
  if(old.candidate().isPresent())throw new IllegalStateException("native feature accepted crossing old ownership");
  var tokens=new TreeMap<String,String>();union.forEach((p,s)->tokens.put(p.x()+","+p.y()+","+p.z(),s));
  String footprint=IntegratedVirtualFixture.sha(tokens.toString());
  log.accept("WWL NATIVE FEATURE PASS configured="+VirtualConfiguredFeature.ID+" config="+nativeFeature.configDigest()+" origin="+origin+
   " examined="+examined+" cells="+union.size()+" left="+l.writes().size()+" right="+r.writes().size()+" footprint="+footprint+
   " source="+pin+" oldRejected="+old.reason()+" no physical requests/writes");
 }
 private static VirtualConfiguredFeature.Terrain terrain(VirtualTerrainSource source,VirtualTerrainSource.ChunkEvidence a,VirtualTerrainSource.ChunkEvidence b,String pin,int oldSide){
  return new VirtualConfiguredFeature.Terrain(){
   public String digest(){return oldSide==0?pin:IntegratedVirtualFixture.sha(pin+":old-side="+oldSide);}
   public long seed(){return source.identity().seed();}public int minY(){return -64;}public int maxY(){return 319;}
   public Ownership owner(Pos p){if(!in(REGION,p.x(),p.z()))return Ownership.RESERVED;return (oldSide>0&&p.x()>=-320)||(oldSide<0&&p.x()< -320)?Ownership.OLD:Ownership.AVAILABLE;}
   public String state(Pos p){if(!in(REGION,p.x(),p.z())||p.y()< -64||p.y()>319)throw new IllegalArgumentException("outside complete immutable native evidence");
    var s=(p.x()< -320?a:b).snapshot();
    return s.blocks().get(((p.y()+64)*16+Math.floorMod(p.z(),16))*16+Math.floorMod(p.x(),16));}
  };
 }
}
